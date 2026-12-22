// JR NetBeans AI Brain (JRNetbeansAIBrain)
// Copyright 2026 Jose Rodriguez Arroyo
// Developer: Jose Rodriguez Arroyo - https://microrepair.net
// Project: https://github.com/jorodriguezpr/JRNetbeansAIBrain
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//     http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.
//
// SPDX-License-Identifier: Apache-2.0
package net.microrepair.jrnetbeansaibrain.core;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The guided agent for Laravel tasks. A small model cannot run a long agent loop reliably, so the plugin leads: the
 * model writes a short plan (one step per file) that the plugin checks against the real project, then the model
 * writes one file per call with only what that step needs (the file, the files it asked to see, the changes made
 * so far and a few Laravel knowledge cards). Each change is checked (php -l, Blade directives) and sent back once
 * or twice when it fails, then shown as a diff to accept. At the end the tests run and failures go back to the
 * model for at most two rounds. All the changes are one turn of the journal, so Undo takes them all back.
 */
public final class GuidedAgent {

    /** What the chat shows and asks. */
    public interface Listener {
        void status(String text);

        void note(String text);

        /** Show the plan; false = do not do it. {@link Plan#runTests} may be changed here. */
        boolean approvePlan(Plan plan);

        Gate.Decision ask(Gate.Change change);

        /** A step started ("working"), or ended ("done", "skipped", "failed: why"). */
        default void step(int index, Step step, String state) {
        }
    }

    /** One file to create or change. */
    public static final class Step {
        public String action = "edit";
        public String file = "";
        public String what = "";
        public final List<String> see = new ArrayList<>();
        public String state = "";
    }

    /** The checked plan. */
    public static final class Plan {
        public String summary = "";
        public String question = "";
        public final List<Step> steps = new ArrayList<>();
        public final List<String> notes = new ArrayList<>();
        public boolean runTests = true;
    }

    /** What was done. */
    public static final class Result {
        public Plan plan;
        public final List<String> changed = new ArrayList<>();
        public final List<String> notes = new ArrayList<>();
        public TestRunner.Report tests;
        public ChangeJournal.Turn turn;
        public boolean stopped;
        public String privacy = "";
        public int calls;
        /** The model that did the work at the end (the fallback when it was needed). */
        public String model = "";
        public long millis;
    }

    private static final int MAX_STEPS = 12;
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy_MM_dd_HHmmss");
    /** Existing files up to this size are rewritten whole by a step; longer ones get SEARCH/REPLACE blocks. */
    static final int WHOLE_FILE_MAX = 6_000;
    private static final Pattern SEARCH_REPLACE = Pattern.compile(
            "(?s)<{5,9}\\s*SEARCH[ \\t]*\\n(.*?)\\n?={5,9}[ \\t]*\\n(.*?)\\n?>{5,9}\\s*REPLACE");
    private static final Pattern BAD_ESCAPE = Pattern.compile("(?<!\\\\)\\\\(?![\"\\\\/bfnrtu])");
    private static final Pattern MIGRATION_DATE = Pattern.compile("^\\d{4}_\\d{2}_\\d{2}_\\d{6}_");

    private volatile ChatClient client;
    private volatile ChatClient fallback;
    private Listener listener;
    private final Tools tools;
    private final PrivacyGuard.Vault vault;
    private final List<String> words;
    private final Knowledge knowledge;
    private final ProjectInfo info;
    private final boolean small;
    private final CommandRunner runner = new CommandRunner();
    private volatile boolean stopped;
    private final Map<String, String> changes = new LinkedHashMap<>();
    private Result result;

    /**
     * @param vault privacy vault (null = send as is)
     * @param small true for a local model: smaller prompts and complete files only for short files
     */
    public GuidedAgent(ChatClient client, Tools tools, ProjectInfo info, PrivacyGuard.Vault vault, List<String> words,
            boolean small) {
        this.client = client;
        this.tools = tools;
        this.info = info == null ? new ProjectInfo() : info;
        this.vault = vault;
        this.words = words == null ? List.of() : words;
        this.small = small;
        this.knowledge = Knowledge.load(tools.ws.root());
    }

    /** A second model, used for the rest of the task when the first one fails (unavailable, no usable plan, a step). */
    public void setFallback(ChatClient c) {
        fallback = c;
    }

    /** Switch to the fallback model; false when there is none or it is already in use. */
    private boolean useFallback(String why) {
        ChatClient f = fallback;
        if (f == null || f == client || stopped) {
            return false;
        }
        String was = client.model();
        client = f;
        String n = was + " " + why + "; " + f.model() + " continues the task.";
        result.notes.add(n);
        if (listener != null) {
            listener.note(n);
        }
        return true;
    }

    public void stop() {
        stopped = true;
        ChatClient f = fallback;
        if (f != null) {
            f.cancel();
        }
        client.cancel();
        runner.stop();
    }

    // ---------------------------------------------------------------- the whole task

    public Result run(String task, Listener l) throws IOException {
        long start = System.currentTimeMillis();
        result = new Result();
        listener = l;
        Map<String, Integer> vaultBefore = vault == null ? Map.of() : vault.counts();
        try {
            l.status("Planning the task ...");
            Plan plan = plan(task);
            result.plan = plan;
            result.notes.addAll(plan.notes);
            if (plan.steps.isEmpty()) {
                result.notes.add(plan.question.isEmpty() ? "The AI found nothing to change for this task."
                        : "The AI asks: " + plan.question);
                return result;
            }
            if (stopped || !l.approvePlan(plan)) {
                result.stopped = true;
                result.notes.add("The plan was not accepted; nothing was changed.");
                return result;
            }
            tools.journal().begin();
            try {
                for (int i = 0; i < plan.steps.size() && !stopped; i++) {
                    Step s = plan.steps.get(i);
                    s.state = "working";
                    l.step(i, s, s.state);
                    l.status("Step " + (i + 1) + " of " + plan.steps.size() + ": " + s.file + " ...");
                    try {
                        s.state = doStep(task, plan, i, l);
                        if (s.state.startsWith("failed:") && !stopped
                                && useFallback("could not write " + s.file + " (" + cut(s.state.substring(7), 120) + ")")) {
                            s.state = doStep(task, plan, i, l);
                        }
                    } catch (ChatClient.CancelledException ex) {
                        throw ex;
                    } catch (IOException | Workspace.ToolError ex) {
                        s.state = "failed: " + ex.getMessage();
                    }
                    l.step(i, s, s.state);
                }
                if (!stopped && plan.runTests && !result.changed.isEmpty()) {
                    test(task, l);
                }
            } finally {
                result.turn = tools.journal().end();
            }
        } catch (ChatClient.CancelledException ex) {
            result.stopped = true;
        } finally {
            result.stopped |= stopped;
            result.millis = System.currentTimeMillis() - start;
            result.model = client.model();
            if (vault != null) {
                Map<String, Integer> added = new LinkedHashMap<>();
                vault.counts().forEach((k, v) -> {
                    int was = vaultBefore.getOrDefault(k, 0);
                    if (v > was) {
                        added.put(k, v - was);
                    }
                });
                result.privacy = PrivacyGuard.describe(added);
            }
        }
        return result;
    }

    // ---------------------------------------------------------------- the plan

    Plan plan(String task) throws IOException {
        String system = "You are a senior Laravel developer. You plan a change for this project; another call writes "
                + "each file later, one step at a time.\n"
                + "Answer ONLY with JSON in this shape:\n"
                + "{\"summary\":\"what will be done, one sentence\",\"steps\":[{\"action\":\"edit|create\",\"file\":"
                + "\"path/from/the/project/root\",\"what\":\"the exact change in this file: names, values, rules\","
                + "\"see\":[\"other files whose content is needed to write this one\"]}]}\n"
                + "Rules:\n"
                + "- One step per file; at most " + MAX_STEPS + " steps. Only the files the task really needs.\n"
                + "- Use the real paths of the file list. Edit the existing files; create a file only when it does "
                + "not exist.\n"
                + "- Order: migration, enum, model, form requests, controller, routes, views, factory, tests.\n"
                + "- Never edit a migration that exists: add a new migration with file "
                + "\"database/migrations/new_<what_it_does>.php\" (the plugin adds the date).\n"
                + "- A new column usually needs: the migration, $fillable (and casts) of the model, the rules in BOTH "
                + "the Store and the Update form request (or the validate call), the form views (create and edit or "
                + "the shared form partial), the factory when it exists, and a feature test.\n"
                + "- In \"what\", say in words exactly what to add or change (names, values, rules), so a junior can "
                + "do it without guessing. No code: the code is written later, in the style of the file.\n"
                + "- Views: a view that shows something through a component or a partial (listed after 'uses') "
                + "often needs the change in that component or partial, not in the view.\n"
                + "- No commands: the developer runs migrations himself.\n"
                + "- If the task is unclear, answer {\"summary\":\"\",\"steps\":[],\"question\":\"what you need to "
                + "know\"}.";
        StringBuilder u = new StringBuilder();
        u.append("# Project\n").append(info.headline()).append(info.dbDriver.isEmpty() ? "" : ", database "
                + info.dbDriver).append(Files.isRegularFile(tools.ws.root().resolve("tests/Pest.php")) ? ", tests with Pest"
                : ", tests with PHPUnit").append("\n\n");
        String tables = tables();
        if (!tables.isEmpty()) {
            u.append("# Tables (from the migrations)\n").append(tables).append('\n');
        }
        u.append("# Files of the project\n").append(fileList()).append('\n');
        if (!info.memory.isBlank()) {
            u.append("# Rules of this project (").append(info.memoryFile).append(")\n")
                    .append(cut(info.memory, small ? 1500 : 4000)).append("\n\n");
        }
        String cards = Knowledge.text(knowledge.find(task, small ? 2 : 4, small ? 2500 : 6000));
        if (!cards.isEmpty()) {
            u.append("# Laravel knowledge\n").append(cards);
        }
        u.append("# Task\n").append(task);
        List<Map<String, Object>> messages = new ArrayList<>();
        messages.add(Json.obj("role", "system", "content", system));
        messages.add(Json.obj("role", "user", "content", u.toString()));
        Plan plan = null;
        List<String> last = List.of();
        for (int round = 0; round < 2; round++) {
            String answer = ask(messages);
            List<String> problems = new ArrayList<>();
            plan = parsePlan(answer, problems);
            last = problems;
            if (problems.isEmpty() || stopped) {
                break;
            }
            if (round == 0) {
                messages.add(Json.obj("role", "assistant", "content", answer));
                messages.add(Json.obj("role", "user", "content", "Problems in the plan:\n- " + String.join("\n- ",
                        problems) + "\nAnswer again with the corrected JSON only."));
            } else {
                plan.notes.addAll(problems);
            }
        }
        if (!last.isEmpty() && plan.steps.isEmpty() && plan.question.isEmpty()
                && useFallback("could not write a usable plan")) {
            return plan(task);
        }
        return plan;
    }

    /** The plan in the answer, checked against the project. Problems are what the model must fix. */
    Plan parsePlan(String answer, List<String> problems) {
        Plan p = new Plan();
        Map<String, Object> o = jsonIn(answer);
        if (o == null) {
            problems.add("The answer is not the JSON object asked for.");
            return p;
        }
        p.summary = Json.str(o, "summary", "").strip();
        p.question = Json.str(o, "question", "").strip();
        Object list = o.get("steps");
        if (!(list instanceof List)) {
            if (p.question.isEmpty()) {
                problems.add("\"steps\" is missing.");
            }
            return p;
        }
        LocalDateTime stamp = LocalDateTime.now();
        Map<String, Step> byFile = new LinkedHashMap<>();
        for (Object x : (List<?>) list) {
            if (!(x instanceof Map)) {
                continue;
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) x;
            Step s = new Step();
            s.action = Json.str(m, "action", "edit").toLowerCase(Locale.ROOT).contains("create") ? "create" : "edit";
            s.file = clean(Json.str(m, "file", ""));
            s.what = Json.str(m, "what", "").strip();
            if (m.get("see") instanceof List) {
                for (Object f : (List<?>) m.get("see")) {
                    String c = clean(String.valueOf(f));
                    if (!c.isEmpty() && !c.equals(s.file)) {
                        s.see.add(c);
                    }
                }
            }
            if (s.file.isEmpty() || s.what.isEmpty()) {
                problems.add("A step has no \"file\" or no \"what\".");
                continue;
            }
            String why = checkStep(s, stamp.plusSeconds(byFile.size()));
            if (why != null) {
                if (!why.isEmpty()) {
                    problems.add(why);
                }
                continue;
            }
            Step same = byFile.get(s.file);
            if (same != null) {
                same.what += " " + s.what;
                same.see.addAll(s.see);
            } else {
                byFile.put(s.file, s);
            }
        }
        p.steps.addAll(byFile.values());
        if (p.steps.size() > MAX_STEPS) {
            p.notes.add("The plan had " + p.steps.size() + " steps; only the first " + MAX_STEPS + " are done.");
            p.steps.subList(MAX_STEPS, p.steps.size()).clear();
        }
        if (p.steps.isEmpty() && p.question.isEmpty() && problems.isEmpty()) {
            problems.add("The plan has no steps.");
        }
        return p;
    }

    /** null = fine (the step may be corrected); "" = drop it silently; else the problem. */
    private String checkStep(Step s, LocalDateTime stamp) {
        Path f;
        try {
            f = tools.ws.resolve(s.file);
        } catch (Workspace.ToolError ex) {
            return s.file + " is outside the project.";
        }
        if (Workspace.isSecretFile(f) || inSkipped(f) || PrivacyGuard.isDataFile(s.file)) {
            return s.file + " may not be changed (secrets, vendor or data).";
        }
        String lower = s.file.toLowerCase(Locale.ROOT);
        boolean migration = lower.startsWith("database/migrations/");
        if (migration && (s.action.equals("create") || !Files.exists(f))) {
            String name = f.getFileName().toString().replaceFirst("(?i)\\.php$", "");
            name = MIGRATION_DATE.matcher(name).replaceFirst("").replaceFirst("^new_", "")
                    .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]+", "_").replaceAll("^_+|_+$", "");
            if (name.isEmpty()) {
                name = "change";
            }
            s.file = "database/migrations/" + STAMP.format(stamp) + "_" + name + ".php";
            s.action = "create";
            return null;
        }
        if (migration) {
            return "Do not edit the existing migration " + s.file + ": add a new migration "
                    + "\"database/migrations/new_<what_it_does>.php\" instead.";
        }
        boolean exists = Files.isRegularFile(f);
        if (s.action.equals("create") && exists) {
            s.action = "edit";
        } else if (s.action.equals("edit") && !exists) {
            String other = findByName(f.getFileName().toString());
            if (other != null) {
                s.file = other;
            } else if (lower.startsWith("tests/") || lower.contains("/requests/") || lower.contains("/enums/")
                    || lower.contains("/policies/") || lower.contains("/factories/")) {
                s.action = "create";
            } else {
                return s.file + " does not exist. Use a file of the list, or \"action\":\"create\" for a new file.";
            }
        }
        return null;
    }

    /** The project path of the only file with this name, or null. */
    private String findByName(String name) {
        List<String> found = new ArrayList<>();
        walk((p, rel) -> {
            if (p.getFileName().toString().equalsIgnoreCase(name)) {
                found.add(rel);
            }
        });
        return found.size() == 1 ? found.get(0) : null;
    }

    // ---------------------------------------------------------------- one step

    /** Do step {@code i}; returns its state. */
    private String doStep(String task, Plan plan, int i, Listener l) throws IOException, Workspace.ToolError {
        Step s = plan.steps.get(i);
        Path f = tools.ws.resolve(s.file);
        boolean create = !Files.exists(f);
        String before = create ? "" : tools.text(f).replace("\r\n", "\n");
        int maxEdit = small ? 18_000 : 80_000;
        if (before.length() > maxEdit) {
            return "skipped: " + s.file + " is too long for the model (" + before.length() + " characters).";
        }
        // 0.9.0: long files are changed with SEARCH/REPLACE blocks (a fraction of the output, so much faster);
        // when the model cannot copy the lines exactly twice, the last try asks for the whole file (up to 16k)
        boolean whole = create || before.length() <= WHOLE_FILE_MAX;
        final boolean wholeLater = !whole && !small && before.length() <= 16_000;
        String system = "You are a senior Laravel developer. You write ONE file for ONE step of a plan. Follow the "
                + "Laravel knowledge and the rules of the project. Keep everything of the file that the step does not "
                + "change (code, comments, formatting, indentation). Change only what the step asks: never change other code "
                + "(for example a cast type or a method into a property). When the file has its own way (a casts() "
                + "method, a rules() array of arrays), add to it in the same way, even if the step says otherwise. "
                + "Never write '...' or leave code out. Answer with "
                + "the code only, in this format:\n"
                + (whole ? "File: " + s.file + "\n```\n<the complete " + (create ? "new" : "changed") + " file>\n```"
                        : "One or more blocks that replace exact lines of the file:\n<<<<<<< SEARCH\n<lines copied "
                        + "exactly from the file, a few before and after the change>\n=======\n<the same lines with the "
                        + "change>\n>>>>>>> REPLACE\nEach SEARCH must appear exactly once in the file.")
                + "\nIf this step needs no change, answer only: NO CHANGE";
        StringBuilder u = new StringBuilder();
        u.append("# Task\n").append(task).append("\n\n# Plan\n");
        for (int k = 0; k < plan.steps.size(); k++) {
            Step o = plan.steps.get(k);
            u.append(k + 1).append(". ").append(o.action).append(' ').append(o.file).append(": ").append(o.what)
                    .append(k == i ? "   <- THIS STEP" : k < i ? "   (" + shortState(o.state) + ")" : "").append('\n');
        }
        u.append('\n');
        String done = changesSoFar(small ? 2_500 : 8_000);
        if (!done.isEmpty()) {
            u.append("# Changes already made in this task\n").append(done).append('\n');
        }
        String other = otherFiles(s, small ? 2 : 4, small ? 3_000 : 8_000);
        if (!other.isEmpty()) {
            u.append("# Other files (read only)\n").append(other);
        }
        String cards = Knowledge.text(knowledge.find(s.what + " " + kindWords(s.file) + " " + task, small ? 2 : 3,
                small ? 2_500 : 5_000));
        if (!cards.isEmpty()) {
            u.append("# Laravel knowledge\n").append(cards);
        }
        if (!info.memory.isBlank()) {
            u.append("# Rules of this project\n").append(cut(info.memory, small ? 1_000 : 3_000)).append("\n\n");
        }
        u.append(create ? "# The file " + s.file + " does not exist yet: create it.\n\n"
                : "# The file " + s.file + " now\n```\n" + before + "\n```\n\n");
        u.append("# This step\n").append(s.action).append(' ').append(s.file).append(": ").append(s.what);
        List<Map<String, Object>> messages = new ArrayList<>();
        messages.add(Json.obj("role", "system", "content", system));
        messages.add(Json.obj("role", "user", "content", u.toString()));
        String after = null;
        String warn = "";
        for (int round = 0; round < 3 && !stopped; round++) {
            String answer = ask(messages);
            if (answer.strip().toUpperCase(Locale.ROOT).startsWith("NO CHANGE")) {
                return "done: no change needed";
            }
            List<String> problems = new ArrayList<>();
            String text = whole || !answer.contains("SEARCH") ? wholeFile(answer, before, create, f, problems)
                    : replaced(before, answer, problems);
            if (text != null && problems.isEmpty()) {
                text = f.toString().endsWith(".php") ? diffMarkers(before, text, problems) : text;
            }
            if (text != null && problems.isEmpty()) {
                text = defaultedRules(f, before, text);
            }
            if (text != null && problems.isEmpty()) {
                if (text.equals(before)) {
                    return "done: no change needed";
                }
                warn = new WriteTools(tools).checkText(f, text);
                if (warn.isEmpty()) {
                    after = text;
                    break;
                }
                problems.add(warn);
                after = text; // used if the model cannot fix it: the developer sees the warning
            }
            if (round < 2) {
                l.status("Step " + (i + 1) + ": the AI fixes its answer (" + cut(problems.get(0), 80) + ") ...");
                messages.add(Json.obj("role", "assistant", "content", answer));
                boolean switchToWhole = round == 1 && wholeLater && !whole && text == null;
                if (switchToWhole) {
                    whole = true;
                }
                messages.add(Json.obj("role", "user", "content", "Problems:\n- " + String.join("\n- ", problems)
                        + (switchToWhole ? "\nInstead of SEARCH/REPLACE blocks, now answer with the complete changed file:"
                        + "\nFile: " + s.file + "\n```\n<the complete changed file>\n```"
                        : "\nWrite the corrected answer, in the same format.")));
            } else if (after == null) {
                return "failed: " + String.join(" ", problems);
            }
        }
        if (after == null) {
            return "failed: stopped";
        }
        return write(f, s, before, after, create, "Step " + (i + 1) + " of " + plan.steps.size() + ": " + s.what
                + (warn.isEmpty() ? "" : "\nWARNING: " + warn), l);
    }

    private String write(Path f, Step s, String before, String after, boolean create, String why, Listener l)
            throws IOException, Workspace.ToolError {
        Gate.Decision d = l.ask(new Gate.Change(create ? Gate.Kind.CREATE : Gate.Kind.EDIT, s.file, before, after, "",
                why, false));
        if (!d.allowed) {
            return "skipped: not accepted" + (d.note.isEmpty() ? "" : " (" + d.note + ")");
        }
        String raw = null;
        if (!create) {
            if (!tools.text(f).replace("\r\n", "\n").equals(before)) {
                return "failed: " + s.file + " changed while the AI was working; it was not touched.";
            }
            raw = Tools.readText(f);
        } else if (Files.exists(f)) {
            return "failed: " + s.file + " was created in the meantime; nothing was overwritten.";
        }
        new WriteTools(tools).apply(f, after, raw);
        changes.put(s.file, small ? (s.what.isEmpty() ? "changed" : s.what) : Diff.of(before, after).unified(1, 80));
        if (!result.changed.contains(s.file)) {
            result.changed.add(s.file);
        }
        return "done";
    }

    /** The complete file in the answer, or null with the problem. */
    static String wholeFile(String answer, String before, boolean create, Path f, List<String> problems) {
        Matcher m = OfflineHelper.BLOCK.matcher(answer.replace("\r\n", "\n"));
        String code = null;
        while (m.find()) {
            if (code == null || m.group(1).length() > code.length()) {
                code = m.group(1);
            }
        }
        if (code == null || code.isBlank()) {
            problems.add("There is no fenced code block with the file.");
            return null;
        }
        if (OfflineHelper.LEFT_OUT.matcher(code).find()) {
            problems.add("The code leaves parts out with '...'. Write the complete file.");
            return null;
        }
        String n = f.getFileName().toString().toLowerCase(Locale.ROOT);
        if (n.endsWith(".php") && !n.endsWith(".blade.php") && !code.stripLeading().startsWith("<?php")
                && (create || before.stripLeading().startsWith("<?php"))) {
            problems.add("The file must start with <?php: write the complete file, not a part.");
            return null;
        }
        if (!create && code.length() < before.length() * 0.6) {
            problems.add("The code is much shorter than the file (" + code.length() + " of " + before.length()
                    + " characters): write the complete file and keep what does not change.");
            return null;
        }
        return code.stripTrailing() + "\n";
    }

    private static final Pattern MARKED = Pattern.compile("^([+-])([ \\t]+\\S.*)$");

    /**
     * Small models copy the "+" and "-" of the diffs they were shown into the code ("+    'a' => 1," is valid PHP).
     * New lines that start with "+" lose it; new lines that start with "-" are a problem. Lines that were already
     * in the file are left alone.
     */
    static String diffMarkers(String before, String after, List<String> problems) {
        java.util.Set<String> old = new java.util.HashSet<>(List.of(before.split("\n", -1)));
        String[] lines = after.split("\n", -1);
        boolean changed = false;
        for (int k = 0; k < lines.length; k++) {
            Matcher m = MARKED.matcher(lines[k]);
            if (!old.contains(lines[k]) && m.matches()) {
                if (m.group(1).equals("-")) {
                    problems.add("A line starts with '-' like in a diff: \"" + cut(lines[k], 80) + "\". Write plain "
                            + "code without + or - at the start of lines, and leave out the lines to remove.");
                    return null;
                }
                lines[k] = m.group(2).startsWith(" ") ? m.group(2).substring(1) : m.group(2);
                changed = true;
            }
        }
        return changed ? String.join("\n", lines) : after;
    }

    private static final Pattern NULLABLE = Pattern.compile("(?<=['\"|])nullable(?=['\"|])");

    /**
     * A Form Request rule should not make a column that has a default and is not nullable 'nullable': an empty
     * value from a form would then be saved as NULL and fail. Such rules on new lines become 'sometimes' (the
     * field is checked when it is sent; when it is not, the column default is used).
     */
    String defaultedRules(Path f, String before, String after) {
        String rel = tools.ws.root().relativize(f).toString().replace('\\', '/');
        if (!rel.startsWith("app/Http/Requests/") || !rel.endsWith(".php")) {
            return after;
        }
        return defaultedRules(defaultedColumns(tools.ws.root()), before, after, result.notes, rel);
    }

    static String defaultedRules(java.util.Set<String> cols, String before, String after, List<String> notes,
            String file) {
        if (cols.isEmpty()) {
            return after;
        }
        java.util.Set<String> old = new java.util.HashSet<>(List.of(before.split("\n", -1)));
        String[] lines = after.split("\n", -1);
        boolean changed = false;
        for (int k = 0; k < lines.length; k++) {
            Matcher m = Pattern.compile("^\\s*['\"](\\w+)['\"]\\s*=>").matcher(lines[k]);
            if (old.contains(lines[k]) || !m.find() || !cols.contains(m.group(1)) || lines[k].contains("sometimes")
                    || !NULLABLE.matcher(lines[k]).find()) {
                continue;
            }
            lines[k] = NULLABLE.matcher(lines[k]).replaceAll("sometimes");
            changed = true;
            notes.add(file + ": the rule for '" + m.group(1) + "' uses 'sometimes' instead of 'nullable', because the "
                    + "column has a default and cannot be empty.");
        }
        return changed ? String.join("\n", lines) : after;
    }

    /** Columns that a migration of the project creates with a default and without nullable(). */
    static java.util.Set<String> defaultedColumns(Path root) {
        java.util.Set<String> cols = new java.util.HashSet<>();
        java.util.Set<String> nullable = new java.util.HashSet<>();
        Path dir = root.resolve("database/migrations");
        if (!Files.isDirectory(dir)) {
            return cols;
        }
        Pattern col = Pattern.compile("\\$table->\\w+\\(\\s*['\"](\\w+)['\"]");
        try (java.util.stream.Stream<Path> s = Files.list(dir)) {
            for (Path p : (Iterable<Path>) s.filter(x -> x.toString().endsWith(".php")).sorted()::iterator) {
                for (String st : Files.readString(p).split(";")) {
                    Matcher m = col.matcher(st);
                    if (!m.find()) {
                        continue;
                    }
                    if (st.contains("->nullable(")) {
                        nullable.add(m.group(1));
                    } else if (st.contains("->default(")) {
                        cols.add(m.group(1));
                    }
                }
            }
        } catch (IOException e) {
            return cols;
        }
        cols.removeAll(nullable);
        return cols;
    }

    /** The file with the SEARCH/REPLACE blocks of the answer applied, or null with the problems. */
    static String replaced(String before, String answer, List<String> problems) {
        Matcher m = SEARCH_REPLACE.matcher(answer.replace("\r\n", "\n"));
        String text = before;
        int n = 0;
        while (m.find()) {
            n++;
            String search = m.group(1);
            String replace = m.group(2);
            int at = text.indexOf(search);
            if (at >= 0 && text.indexOf(search, at + 1) < 0 && !search.isBlank() && (at == 0 || text.charAt(at - 1) == '\n')
                    && (at + search.length() == text.length() || text.charAt(at + search.length()) == '\n')) {
                text = text.substring(0, at) + replace + text.substring(at + search.length());
                continue;
            }
            String fixed = byTrimmedLines(text, search, replace);
            if (fixed == null) {
                problems.add("SEARCH block " + n + " is not exactly once in the file. Copy the lines exactly:\n"
                        + cut(search, 300));
                return null;
            }
            text = fixed;
        }
        if (n == 0) {
            problems.add("There is no SEARCH/REPLACE block.");
            return null;
        }
        return text;
    }

    /** Find the lines ignoring their indentation; the replacement gets the indentation of the file. */
    private static String byTrimmedLines(String text, String search, String replace) {
        String[] lines = text.split("\n", -1);
        String[] want = search.strip().split("\n");
        int found = -1;
        for (int k = 0; k + want.length <= lines.length; k++) {
            boolean ok = true;
            for (int j = 0; j < want.length && ok; j++) {
                ok = lines[k + j].strip().equals(want[j].strip());
            }
            if (ok) {
                if (found >= 0) {
                    return null;
                }
                found = k;
            }
        }
        if (found < 0 || want.length == 0 || want[0].isBlank()) {
            return null;
        }
        String r = OfflineHelper.indentLike(replace.stripTrailing(), lines[found]);
        List<String> out = new ArrayList<>(List.of(lines).subList(0, found));
        if (!replace.isBlank()) {
            out.addAll(List.of(r.split("\n", -1)));
        }
        out.addAll(List.of(lines).subList(found + want.length, lines.length));
        return String.join("\n", out);
    }

    // ---------------------------------------------------------------- tests

    private void test(String task, Listener l) {
        Path root = tools.ws.root();
        if (TestRunner.command(root).isEmpty()) {
            result.notes.add("The tests were not run: this project has no Pest or PHPUnit in vendor/bin.");
            return;
        }
        String risk = TestRunner.databaseRisk(root);
        if (!risk.isEmpty()) {
            result.notes.add("The tests were not run: " + risk);
            return;
        }
        int limit = 2; // fix rounds; the fallback model gets 2 more when the tests still fail
        for (int round = 0; !stopped; round++) {
            l.status(round == 0 ? "Running the tests ..." : "Running the tests again (round " + (round + 1) + ") ...");
            TestRunner.Report rep;
            try {
                rep = TestRunner.run(root, runner, 600, line -> l.status("Tests: " + cut(line.strip(), 100)));
            } catch (IOException ex) {
                result.notes.add("The tests could not run: " + ex.getMessage());
                return;
            }
            result.tests = rep;
            if (rep.passed() || rep.stopped || stopped) {
                return;
            }
            if (round >= limit) {
                if (!useFallback("could not make the tests pass (" + rep.summary() + ")")) {
                    return;
                }
                limit += 2;
            }
            l.note("Tests: " + rep.summary() + ". " + client.model() + " tries to fix it (round " + (round + 1) + " of "
                    + limit + ").");
            try {
                if (!fixTests(task, rep, l)) {
                    if (!useFallback("found no fix for the failed tests")) {
                        return;
                    }
                    limit = Math.max(limit, round + 2);
                    round--; // the tests run again and their result goes to the fallback model
                }
            } catch (IOException | Workspace.ToolError ex) {
                result.notes.add("Fixing the tests failed: " + ex.getMessage());
                return;
            }
        }
    }

    /** One round of fixes for failed tests; false when nothing was changed. */
    private boolean fixTests(String task, TestRunner.Report rep, Listener l) throws IOException, Workspace.ToolError {
        List<String> files = new ArrayList<>(result.changed);
        for (TestRunner.Failure x : rep.failures) {
            if (!x.file.isEmpty() && !files.contains(x.file) && files.size() < 6) {
                files.add(x.file);
            }
        }
        StringBuilder u = new StringBuilder();
        u.append("# Task\n").append(task).append("\n\n# Test result\n").append(rep.describe(small ? 2_500 : 6_000))
                .append("\n\n# Files (you may change these)\n");
        int left = small ? 9_000 : 40_000;
        for (String n : files) {
            try {
                Path f = tools.ws.resolve(n);
                if (Files.isRegularFile(f) && left > 500) {
                    String t = cut(tools.text(f).replace("\r\n", "\n"), Math.min(left, small ? 5_000 : 16_000));
                    left -= t.length();
                    u.append("File: ").append(n).append("\n```\n").append(t).append("\n```\n\n");
                }
            } catch (Workspace.ToolError ex) {
                // not a project file
            }
        }
        String cards = Knowledge.text(knowledge.find(rep.describe(1_500) + " test", 2, small ? 2_000 : 4_000));
        if (!cards.isEmpty()) {
            u.append("# Laravel knowledge\n").append(cards);
        }
        u.append("Fix the cause of the failures. Change the code when the code is wrong, the test when the test is "
                + "wrong. Do not delete or weaken tests. When the tests contradict the task or each other (for example "
                + "a field that is required but also expected to get a default when it is not sent), follow the task "
                + "and make the rules and the tests agree.");
        String system = "You are a senior Laravel developer fixing failed tests. For EACH file you change, write the "
                + "line 'File: path' and then SEARCH/REPLACE blocks:\n<<<<<<< SEARCH\n<exact lines>\n=======\n<new "
                + "lines>\n>>>>>>> REPLACE\nOnly the files shown. Answer with the changes only.";
        List<Map<String, Object>> messages = new ArrayList<>();
        messages.add(Json.obj("role", "system", "content", system));
        messages.add(Json.obj("role", "user", "content", u.toString()));
        // the model may answer in another format: ask again with the problems, then with the fallback model
        for (int attempt = 0; attempt < 3 && !stopped; attempt++) {
            String answer = ask(messages);
            Map<String, String> parts = perFile(answer, files);
            List<String> problems = new ArrayList<>();
            List<Object[]> ready = new ArrayList<>();
            if (parts.isEmpty()) {
                problems.add("No 'File: path' line followed by SEARCH/REPLACE blocks for a file shown.");
            }
            for (Map.Entry<String, String> e : parts.entrySet()) {
                Path f = tools.ws.resolve(e.getKey());
                String before = tools.text(f).replace("\r\n", "\n");
                List<String> p = new ArrayList<>();
                String after = e.getValue().contains("SEARCH") ? replaced(before, e.getValue(), p)
                        : wholeFile(e.getValue(), before, false, f, p);
                if (after != null && f.toString().endsWith(".php")) {
                    after = diffMarkers(before, after, p);
                }
                if (after != null) {
                    after = defaultedRules(f, before, after);
                }
                if (after != null && !after.equals(before)) {
                    ready.add(new Object[] {e.getKey(), f, before, after});
                } else {
                    p.forEach(x -> problems.add(e.getKey() + ": " + x));
                }
            }
            if (!ready.isEmpty()) {
                boolean any = false;
                for (Object[] x : ready) {
                    Path f = (Path) x[1];
                    String after = (String) x[3];
                    String warn = new WriteTools(tools).checkText(f, after);
                    Step s = new Step();
                    s.file = (String) x[0];
                    String state = write(f, s, (String) x[2], after, false, "Fix for the failed tests"
                            + (warn.isEmpty() ? "" : "\nWARNING: " + warn), l);
                    any |= state.equals("done");
                }
                problems.forEach(x -> l.note("A fix could not be used: " + cut(x, 200)));
                return any;
            }
            if (attempt == 0) {
                l.status("The AI writes its fix again in the right format ...");
                messages.add(Json.obj("role", "assistant", "content", answer));
                messages.add(Json.obj("role", "user", "content", "Problems:\n- " + String.join("\n- ", problems)
                        + "\nFor each file: the line 'File: path', then SEARCH/REPLACE blocks whose SEARCH lines are "
                        + "copied exactly from the file shown. No other code blocks."));
            } else if (attempt == 1 && useFallback("could not write a usable fix for the tests")) {
                messages = new ArrayList<>(messages.subList(0, 2));
            } else {
                problems.forEach(x -> l.note("A fix could not be used: " + cut(x, 200)));
                return false;
            }
        }
        return false;
    }

    /** The parts of the answer per "File: path" line, only for the allowed files. */
    static Map<String, String> perFile(String answer, List<String> allowed) {
        Map<String, String> out = new LinkedHashMap<>();
        Matcher m = Pattern.compile("(?m)^[ \\t*#`]*File\\s*:[\\s*`]*([\\w./\\\\-]+)[`*: \\t]*$").matcher(answer);
        List<int[]> at = new ArrayList<>();
        List<String> names = new ArrayList<>();
        while (m.find()) {
            at.add(new int[] {m.start(), m.end()});
            names.add(m.group(1).replace('\\', '/'));
        }
        for (int k = 0; k < at.size(); k++) {
            String n = names.get(k);
            int end = k + 1 < at.size() ? at.get(k + 1)[0] : answer.length();
            String part = answer.substring(at.get(k)[1], end);
            for (String a : allowed) {
                if (a.equalsIgnoreCase(n) || a.toLowerCase(Locale.ROOT).endsWith("/" + n.toLowerCase(Locale.ROOT))) {
                    out.merge(a, part, (x, y) -> x + "\n" + y);
                }
            }
        }
        if (out.isEmpty() && allowed.size() == 1 && answer.contains("SEARCH")) {
            out.put(allowed.get(0), answer);
        }
        return out;
    }

    // ---------------------------------------------------------------- the model

    private String ask(List<Map<String, Object>> messages) throws IOException {
        if (stopped) {
            throw new ChatClient.CancelledException();
        }
        List<Map<String, Object>> out = messages;
        if (vault != null) {
            out = new ArrayList<>();
            for (Map<String, Object> m : messages) {
                Map<String, Object> c = new LinkedHashMap<>(m);
                c.put("content", PrivacyGuard.scrub(String.valueOf(m.get("content")), vault, words).text);
                out.add(c);
            }
        }
        ChatClient.Stream quiet = new ChatClient.Stream() {
            @Override
            public void content(String t) {
            }
        };
        ChatClient.Reply r;
        try {
            r = client.chat(out, null, quiet);
        } catch (ChatClient.CancelledException ex) {
            throw ex;
        } catch (IOException ex) {
            if (!useFallback("did not answer (" + cut(ex.getMessage(), 120) + ")")) {
                throw ex;
            }
            r = client.chat(out, null, quiet);
        }
        result.calls++;
        String a = r.content.toString();
        if (Boolean.getBoolean("jrbrain.debug")) {
            System.err.println("=== ANSWER (" + r.promptTokens + " in, " + r.outputTokens + " out, " + r.doneReason + ")\n" + a);
        }
        return vault == null ? a : PrivacyGuard.restore(a, vault);
    }

    /** The JSON object in an answer (also inside a code fence), or null. */
    static Map<String, Object> jsonIn(String answer) {
        int a = answer.indexOf('{');
        int b = answer.lastIndexOf('}');
        if (a < 0 || b <= a) {
            return null;
        }
        String j = answer.substring(a, b + 1);
        Map<String, Object> o = Json.parseObjectOrNull(j);
        if (o == null) {
            // PHP namespaces written without escaping: "Illuminate\Support" -> "Illuminate\\Support"
            o = Json.parseObjectOrNull(BAD_ESCAPE.matcher(j).replaceAll("\\\\\\\\"));
        }
        return o;
    }

    // ---------------------------------------------------------------- context

    private String changesSoFar(int max) {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : changes.entrySet()) {
            String part = small ? "- " + e.getKey() + ": " + e.getValue().strip() + "\n"
                    : e.getKey() + ":\n" + e.getValue().strip() + "\n\n";
            if (b.length() + part.length() > max) {
                b.append(e.getKey()).append(": changed (diff left out)\n");
            } else {
                b.append(part);
            }
        }
        return b.toString();
    }

    private String otherFiles(Step s, int maxFiles, int maxChars) {
        List<String> names = new ArrayList<>(s.see);
        StringBuilder b = new StringBuilder();
        int n = 0;
        int left = maxChars;
        for (String name : names) {
            if (n >= maxFiles || left < 400) {
                break;
            }
            try {
                Path f = tools.ws.resolve(name);
                if (!Files.isRegularFile(f) || Workspace.isSecretFile(f) || PrivacyGuard.isDataFile(name)) {
                    continue;
                }
                String t = tools.text(f).replace("\r\n", "\n").stripTrailing();
                if (t.length() > left) {
                    t = OfflineHelper.parts(t, OfflineHelper.words(s.what), left);
                }
                b.append("File: ").append(tools.ws.rel(f)).append("\n```\n").append(t).append("\n```\n\n");
                left -= t.length();
                n++;
            } catch (IOException | Workspace.ToolError ex) {
                // not readable
            }
        }
        return b.toString();
    }

    private static String kindWords(String file) {
        String f = file.toLowerCase(Locale.ROOT);
        if (f.startsWith("database/migrations/")) {
            return "migration column table";
        }
        if (f.contains("/requests/")) {
            return "request validation rules";
        }
        if (f.contains("/models/")) {
            return "model fillable casts";
        }
        if (f.contains("/controllers/")) {
            return "controller";
        }
        if (f.endsWith(".blade.php")) {
            return "blade view form";
        }
        if (f.startsWith("routes/")) {
            return "routes route";
        }
        if (f.startsWith("tests/")) {
            return "feature test";
        }
        if (f.contains("/factories/")) {
            return "factory";
        }
        return "";
    }

    private String tables() {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, Map<String, String>> e : LaravelFacts.tables(tools.ws.root()).entrySet()) {
            if (b.length() > (small ? 1_500 : 5_000)) {
                b.append("...\n");
                break;
            }
            b.append("- ").append(e.getKey()).append(": ").append(String.join(", ", e.getValue().keySet())).append('\n');
        }
        return b.toString();
    }

    /** The paths that matter for Laravel work, one per line. */
    String fileList() {
        List<String> files = new ArrayList<>();
        List<String> migrations = new ArrayList<>();
        walk((p, rel) -> {
            if (rel.startsWith("database/migrations/")) {
                migrations.add(rel);
            } else if (rel.startsWith("app/") || rel.startsWith("routes/") || rel.startsWith("resources/views/")
                    || rel.startsWith("database/") || rel.startsWith("tests/") || rel.equals("bootstrap/app.php")
                    || rel.startsWith("config/") && small == false || rel.startsWith("resources/js/")
                    || rel.startsWith("resources/css/")) {
                files.add(rel);
            }
        });
        migrations.sort(null);
        files.sort(null);
        int keep = small ? 12 : 40;
        StringBuilder b = new StringBuilder();
        if (migrations.size() > keep) {
            b.append("(").append(migrations.size() - keep).append(" older migrations not listed)\n");
        }
        migrations.subList(Math.max(0, migrations.size() - keep), migrations.size()).forEach(x -> b.append(x)
                .append('\n'));
        int max = small ? 150 : 400;
        for (int k = 0; k < files.size() && k < max; k++) {
            String f = files.get(k);
            b.append(f);
            if (f.endsWith(".blade.php")) {
                List<String> uses = viewUses(f);
                if (!uses.isEmpty()) {
                    b.append("  (uses: ").append(String.join(", ", uses)).append(')');
                }
            }
            b.append('\n');
        }
        if (files.size() > max) {
            b.append("(").append(files.size() - max).append(" more files not listed)\n");
        }
        return b.toString();
    }

    private static final Pattern COMPONENT = Pattern.compile("<x-([\\w.-]+)");
    private static final Pattern INCLUDE = Pattern.compile("@(?:include|includeIf|includeWhen|extends|each)\\(\\s*"
            + "(?:[^,'\"]+,\\s*)?['\"]([\\w.-]+)['\"]");

    /** The component and partial files a view uses ("resources/views/components/tasks/card.blade.php"). */
    List<String> viewUses(String view) {
        List<String> out = new ArrayList<>();
        try {
            String t = Tools.readText(tools.ws.resolve(view));
            Matcher m = COMPONENT.matcher(t);
            while (m.find() && out.size() < 8) {
                String n = m.group(1);
                if (n.startsWith("slot")) {
                    continue;
                }
                String p = "resources/views/components/" + n.replace('.', '/') + ".blade.php";
                if (!out.contains(p) && Files.isRegularFile(tools.ws.root().resolve(p))) {
                    out.add(p);
                } else if (!out.contains(p)) {
                    String idx = "resources/views/components/" + n.replace('.', '/') + "/index.blade.php";
                    if (Files.isRegularFile(tools.ws.root().resolve(idx)) && !out.contains(idx)) {
                        out.add(idx);
                    }
                }
            }
            m = INCLUDE.matcher(t);
            while (m.find() && out.size() < 8) {
                String p = "resources/views/" + m.group(1).replace('.', '/') + ".blade.php";
                if (!out.contains(p) && Files.isRegularFile(tools.ws.root().resolve(p))) {
                    out.add(p);
                }
            }
        } catch (IOException | Workspace.ToolError ex) {
            // not readable
        }
        return out;
    }

    private void walk(java.util.function.BiConsumer<Path, String> visit) {
        int[] n = {0};
        try {
            Files.walkFileTree(tools.ws.root(), new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path d, BasicFileAttributes a) {
                    String name = d.getFileName() == null ? "" : d.getFileName().toString();
                    return !d.equals(tools.ws.root()) && (tools.ws.skipped(d) || name.startsWith(".")
                            || name.equals("storage") || name.equals("public")) ? FileVisitResult.SKIP_SUBTREE
                            : FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path f, BasicFileAttributes a) {
                    String rel = tools.ws.rel(f);
                    if (!Workspace.isSecretFile(f) && !PrivacyGuard.isDataFile(rel)) {
                        visit.accept(f, rel);
                        if (++n[0] > 5000) {
                            return FileVisitResult.TERMINATE;
                        }
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path f, IOException ex) {
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException ex) {
            // what was found so far
        }
    }

    private boolean inSkipped(Path f) {
        for (Path d = f.getParent(); d != null && !d.equals(tools.ws.root()); d = d.getParent()) {
            if (tools.ws.skipped(d)) {
                return true;
            }
        }
        return false;
    }

    private static String clean(String p) {
        String s = p == null ? "" : p.strip().replace('\\', '/').replaceAll("^[`'\"]+|[`'\"]+$", "");
        while (s.startsWith("./") || s.startsWith("/")) {
            s = s.substring(s.startsWith("./") ? 2 : 1);
        }
        return s;
    }

    private static String shortState(String s) {
        return s == null || s.isEmpty() ? "not done" : s.startsWith("done") ? "done" : s.startsWith("skipped")
                ? "skipped" : "failed";
    }

    private static String cut(String s, int max) {
        String t = s == null ? "" : s.strip();
        return t.length() > max ? t.substring(0, max) + " ..." : t;
    }
}
