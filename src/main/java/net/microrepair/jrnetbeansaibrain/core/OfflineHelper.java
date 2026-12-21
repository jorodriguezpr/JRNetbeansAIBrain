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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The offline helper: one question to a small local model. A 7B model is not reliable as an agent (it answers
 * without opening the files), so here the plugin finds the code, puts it in the prompt, asks once, and turns the
 * code in the answer into proposed changes. Every change is shown as a diff; no command is run.
 */
public final class OfflineHelper {

    /** What the developer asked and where the cursor was. */
    public static final class Request {
        public String question = "";
        /** File in the editor (project-relative or absolute), or "". */
        public String file = "";
        public int line;
        public String selection = "";
        /** File of the selection, "" = {@link #file}. */
        public String selectionFile = "";
        /** True = propose changes (Agent mode); false = only answer. */
        public boolean edit;
        public String previousQuestion = "";
        public String previousAnswer = "";
    }

    /** The code to change: whole lines of one file. */
    static final class Target {
        Path path;
        String text = "";
        int start;
        int end;
        /** Function name, "" for a selection or a whole file. */
        String function = "";
        /** Docblock and attributes before the function. */
        String lead = "";
        boolean wholeFile;
        /** A long file without a function to work on: the model sees all of it and answers with SEARCH/REPLACE. */
        boolean searchReplace;

        String code() {
            return text.substring(start, end);
        }
    }

    /** The prompt and what was put in it. */
    public static final class Prepared {
        public List<Map<String, Object>> messages;
        /** Names of the files given to the model. */
        public final List<String> files = new ArrayList<>();
        public String note = "";
        Target target;
        /** Files of the project that were given to the model complete, so it may change them too. */
        final Map<String, Path> whole = new LinkedHashMap<>();

        /** Knowledge cards were given to the model. */
        public boolean cards;

        /** True when the prompt needs the larger context of the offline model (a long file is given whole). */
        public boolean bigContext() {
            return target != null && target.searchReplace;
        }
    }

    /** A file change proposed by the model. */
    public static final class Proposal {
        public Path path;
        public String before = "";
        public String after = "";
        public boolean create;
        /** Why the change is made, shown above its diff; "" = a change of the offline model. */
        public String why = "";
    }

    static final int MAX_CODE = 12_000;
    static final int MAX_TARGET = 5_000;
    private static final int WHOLE_FILE = 3_500;
    /** The longest file the offline model reads whole and changes with SEARCH/REPLACE blocks (16k context). */
    static final int MAX_SEARCH_FILE = 24_000;
    private static final String GAP = "// [part of the file not shown]";
    private static final Pattern PATH_WORD = Pattern.compile(
            "[\\w./\\\\-]+\\.(?:blade\\.php|php|js|ts|vue|css|scss|json|xml|yml|yaml|md|html)\\b");
    private static final Pattern CLASS_WORD = Pattern.compile("\\b[A-Z][a-z0-9]+(?:[A-Z][A-Za-z0-9]*)+\\b");
    private static final Set<String> STOP = Set.of("this", "that", "with", "from", "what", "which", "where", "when",
            "does", "have", "code", "file", "project", "please", "explain", "write", "make", "into", "about", "there",
            "work", "works", "para", "como", "donde", "esta", "este", "hace", "archivo", "codigo", "proyecto", "laravel",
            "function", "class", "they", "them", "then", "should", "would", "could", "using", "used", "show", "handled");

    private final Tools tools;

    public OfflineHelper(Tools tools) {
        this.tools = tools;
    }

    // ---------------------------------------------------------------- prompt

    public Prepared prepare(Request r) throws IOException, Workspace.ToolError {
        Prepared p = new Prepared();
        Map<String, String> code = new LinkedHashMap<>();
        int left = MAX_CODE;
        List<Path> named = named(r.question);
        Target t = target(r, !named.isEmpty());
        if (t != null) {
            p.target = t;
            left -= t.code().length();
            p.files.add(tools.ws.rel(t.path) + (t.wholeFile || t.searchReplace ? "" : t.function.isEmpty() ? " (part)"
                    : " (" + t.function + "())"));
        }
        if (t != null && !t.function.isEmpty() && t.text.length() <= WHOLE_FILE) {
            left -= addFile(code, t.path, r.question, left); // the class around the function
        }
        for (Path f : named) {
            if (left > 600 && (t == null || !t.wholeFile || !t.path.equals(f))) {
                left -= addFile(code, f, r.question, left);
            }
        }
        // the classes these files use that the request is about: "validate store" -> StoreTaskRequest
        Set<String> qw = words(r.question);
        List<String> seen = new ArrayList<>(code.values());
        if (t != null) {
            seen.add(t.text);
        }
        for (String c : seen) {
            for (Path f : usedClasses(c)) {
                String n = f.getFileName().toString().toLowerCase(Locale.ROOT);
                if (left > 600 && qw.stream().anyMatch(n::contains) && (t == null || !t.path.equals(f))) {
                    left -= addFile(code, f, r.question, Math.min(left, 4500));
                }
            }
        }
        if (t == null && code.isEmpty()) {
            for (Path f : search(r.question)) {
                if (left > 600) {
                    left -= addFile(code, f, r.question, Math.min(left, 4500));
                }
            }
        }
        p.files.addAll(code.keySet());
        if (r.edit) {
            code.forEach((n, c) -> {
                if (!c.contains(GAP)) {
                    try {
                        p.whole.put(n, tools.ws.resolve(n));
                    } catch (Workspace.ToolError ex) {
                        // not a file of the project
                    }
                }
            });
        }
        // the code first and the parts that change with each question last: Ollama and the built-in runner keep
        // what they already read (the start of the prompt), so a follow-up question about the same code starts
        // writing much sooner
        StringBuilder b = new StringBuilder();
        if (!code.isEmpty()) {
            b.append("# Project code\n");
            code.forEach((n, c) -> b.append("File: ").append(n).append(p.whole.containsKey(n) ? " (complete)" : "")
                    .append("\n```\n").append(c).append("\n```\n\n"));
        }
        if (t != null) {
            b.append(!r.edit ? "# The code in the editor" : t.searchReplace
                    ? "# TARGET: the file to change (long: answer with SEARCH/REPLACE blocks)" : "# TARGET: the code to work on")
                    .append("\nFile: ")
                    .append(tools.ws.rel(t.path)).append("\n```\n").append(t.code().stripTrailing())
                    .append("\n```\n\n");
        }
        String tables = tables(r.question + " " + (t == null ? "" : t.code()));
        if (!tables.isEmpty()) {
            b.append("# Database tables (from the migrations)\n").append(tables).append('\n');
        }
        // RAG: the knowledge cards (and the downloaded Laravel docs) of the project's version that fit the request
        String cards = laravelCards(r.question + " " + (t == null ? "" : t.function + " " + tools.ws.rel(t.path)),
                left > 6000 ? 3000 : left > 2500 ? 1600 : 0);
        if (!cards.isEmpty()) {
            b.append("# Laravel notes for this project (follow them)\n").append(cards);
            p.cards = true;
        }
        if (!r.previousAnswer.isBlank() && left > 1500) {
            b.append("# Before this\nThe developer asked: ").append(cut(r.previousQuestion, 400))
                    .append("\nThe answer was: ").append(cut(r.previousAnswer, 1000)).append("\n\n");
        }
        if (p.files.isEmpty()) {
            b.append("(No file of the project matched this request.)\n\n");
            p.note = "No project file matched the question. Open the file, select the code, or name the file in the "
                    + "question for a better answer.";
        }
        b.append("# Request\n").append(r.question);
        if (t != null && t.searchReplace) {
            b.append("\n\nWrite the SEARCH/REPLACE blocks that make this change in ").append(tools.ws.rel(t.path))
                    .append(".");
        }
        p.messages = List.of(Json.obj("role", "system", "content", t != null && t.searchReplace ? searchSystem()
                : system(r.edit, t != null, !p.whole.isEmpty())),
                Json.obj("role", "user", "content", b.toString()));
        return p;
    }

    /** The knowledge cards for a request ("" when the project is not Laravel, none fit, or there is no room). */
    String laravelCards(String text, int maxChars) {
        if (maxChars <= 0 || !Files.isRegularFile(tools.ws.root().resolve("artisan"))) {
            return "";
        }
        try {
            return Knowledge.text(Knowledge.load(tools.ws.root()).find(text, 2, maxChars));
        } catch (RuntimeException ex) {
            return "";
        }
    }

    private static String searchSystem() {
        return "You help a PHP and Laravel developer inside the NetBeans IDE. You work offline: you cannot open "
                + "files, search or run commands. The only project code you know is in the message.\n"
                + "- The TARGET file is long. Do not write the whole file. Write one short sentence, then one block for "
                + "each place to change:\n<<<<<<< SEARCH\n<lines copied exactly from the TARGET, enough to be unique>\n"
                + "=======\n<the same lines after the change>\n>>>>>>> REPLACE\n"
                + "- To add lines, SEARCH the line before them and REPLACE it with that line plus the new lines.\n"
                + "- Copy the SEARCH lines exactly, with the same spaces. Change only what the request asks; keep the "
                + "file's style (Blade components, classes, old() values, @error messages).\n"
                + "- Do the change: write the blocks. Do not only describe it. Never write '...'.\n"
                + "- Answer in the language of the request.\n";
    }

    /** The problem with the SEARCH/REPLACE blocks for a long TARGET, or null when they fit (or none are needed). */
    public static String searchProblem(Prepared p, String answer) {
        String a = searchBlocks(answer);
        if (p.target == null || !p.target.searchReplace || !a.contains("<<<<<<< SEARCH")) {
            return null;
        }
        List<String> problems = new ArrayList<>();
        return GuidedAgent.replaced(p.target.text, a, problems) == null ? String.join(" ", problems) : null;
    }

    private static final Pattern S_START = Pattern.compile("(?i)^(?:<{3,9}\\s*SEARCH|<SEARCH>|\\[SEARCH]|SEARCH:?)$");
    private static final Pattern S_END = Pattern.compile("(?i)^(?:</SEARCH>|\\[/SEARCH])$");
    private static final Pattern R_START = Pattern.compile("(?i)^(?:={3,9}|<REPLACE>|\\[REPLACE]|REPLACE:?)$");
    private static final Pattern R_END = Pattern.compile("(?i)^(?:>{3,9}\\s*REPLACE|</REPLACE>|\\[/REPLACE])$");

    /**
     * Small models write the blocks in their own way: "<SEARCH> ... <REPLACE> ...", "SEARCH: ... REPLACE: ...", a
     * block that ends with the code fence. They are written again as {@code <<<<<<< SEARCH / ======= / >>>>>>>
     * REPLACE}, without the empty lines at their ends. An answer without such blocks is returned as it is.
     */
    static String searchBlocks(String answer) {
        String[] lines = answer.replace("\r\n", "\n").split("\n", -1);
        StringBuilder out = new StringBuilder();
        List<String> search = new ArrayList<>();
        List<String> replace = new ArrayList<>();
        int state = 0; // 0 outside, 1 in SEARCH, 2 in REPLACE
        boolean any = false;
        for (String line : lines) {
            String l = line.trim();
            if (state == 0 && S_START.matcher(l).matches()) {
                state = 1;
                any = true;
            } else if (state == 1 && (S_END.matcher(l).matches() || l.startsWith("```"))) {
                // wait for REPLACE ("SEARCH:" and "REPLACE:" each with its own fenced block)
            } else if (state == 2 && l.startsWith("```") && replace.stream().allMatch(String::isBlank)) {
                // the fence that opens the REPLACE part
            } else if (state == 1 && R_START.matcher(l).matches()) {
                state = 2;
            } else if (state == 2 && (R_END.matcher(l).matches() || l.startsWith("```") || S_START.matcher(l).matches())) {
                block(out, search, replace);
                state = S_START.matcher(l).matches() ? 1 : 0;
                if (l.startsWith("```")) {
                    out.append(line).append('\n');
                }
            } else if (state == 1) {
                search.add(line);
            } else if (state == 2) {
                replace.add(line);
            } else {
                out.append(line).append('\n');
            }
        }
        if (state == 2) {
            block(out, search, replace);
        }
        return any ? out.toString() : answer;
    }

    private static void block(StringBuilder out, List<String> search, List<String> replace) {
        trimBlank(search);
        trimBlank(replace);
        out.append("<<<<<<< SEARCH\n").append(String.join("\n", search)).append("\n=======\n");
        if (!replace.isEmpty()) {
            out.append(String.join("\n", replace)).append('\n');
        }
        out.append(">>>>>>> REPLACE\n");
        search.clear();
        replace.clear();
    }

    private static void trimBlank(List<String> l) {
        while (!l.isEmpty() && l.get(0).isBlank()) {
            l.remove(0);
        }
        while (!l.isEmpty() && l.get(l.size() - 1).isBlank()) {
            l.remove(l.size() - 1);
        }
    }

    /** The second message when the SEARCH blocks did not fit the file. */
    public static String fixSearch(String problem) {
        return "Your blocks could not be used: " + problem + "\nWrite them again. Copy each SEARCH line exactly from the "
                + "TARGET file shown above.";
    }

    private static String system(boolean edit, boolean hasTarget, boolean wholeFiles) {
        String s = "You help a PHP and Laravel developer inside the NetBeans IDE. You work offline: you cannot open "
                + "files, search or run commands. The only project code you know is in the message.\n"
                + "- Never invent the content of a file, class, route or table you were not given. If you need one, "
                + "say which file is missing.\n"
                + "- Answer in the language of the request. Be short and exact.\n";
        if (!edit) {
            return s + "- Name the file when you talk about its code.\n";
        }
        return s + (hasTarget ? "- To change the TARGET: write one short sentence, then ONE fenced code block with the "
                + "complete new version of the TARGET, from its first line to its last line. Keep everything that does "
                + "not need to change. Never write '...' or leave code out. Do not add code from outside the TARGET.\n"
                : "")
                + (wholeFiles ? "- To change a file of the project code marked (complete): write the line "
                + "'File: path/of/the/file.php' and then ONE fenced code block with the complete new file. Keep "
                + "everything that does not need to change. Never write '...'.\n" : "")
                + "- Do the change: write the code. Do not only describe what should be changed.\n"
                + "- To create a new file (a test, a Form Request...): write the line 'File: path/Name.php' and then "
                + "a fenced code block with the complete file, with its namespace.\n"
                + "- If nothing needs to change, say so without a code block.\n";
    }

    private Target target(Request r, boolean otherFiles) throws IOException, Workspace.ToolError {
        boolean sel = !r.selection.isBlank();
        String name = sel && !r.selectionFile.isEmpty() ? r.selectionFile : r.file;
        if (name.isEmpty()) {
            return null;
        }
        Path p;
        try {
            p = tools.ws.resolve(name);
        } catch (Workspace.ToolError ex) {
            return null; // the editor shows a file of another project
        }
        if (!Files.isRegularFile(p) || Workspace.isSecretFile(p)) {
            return null;
        }
        Target t = new Target();
        t.path = p;
        t.text = tools.text(p).replace("\r\n", "\n");
        int caret = lineStart(t.text, Math.max(1, r.line));
        if (sel) {
            String s = r.selection.replace("\r\n", "\n");
            int at = -1;
            for (int k = t.text.indexOf(s); k >= 0; k = t.text.indexOf(s, k + 1)) {
                if (at < 0 || Math.abs(k - caret) < Math.abs(at - caret)) {
                    at = k;
                }
            }
            if (at < 0) {
                throw new Workspace.ToolError("The selected code is no longer in " + name + ". Select it again.");
            }
            t.start = t.text.lastIndexOf('\n', at - 1) + 1;
            int e = at + s.length();
            if (t.text.charAt(e - 1) != '\n') {
                int nl = t.text.indexOf('\n', e);
                e = nl < 0 ? t.text.length() : nl + 1;
            }
            t.end = e;
        } else if (t.text.length() <= WHOLE_FILE && !(r.edit && t.text.length() > 1200
                && enclosingFunction(t.text, caret) != null)) {
            t.end = t.text.length();
            t.wholeFile = true;
        } else {
            int[] f = enclosingFunction(t.text, caret);
            if (f != null) {
                t.start = f[0];
                t.end = f[2];
                t.lead = t.text.substring(f[0], f[1]);
                t.function = functionName(t.text.substring(f[1], f[2]));
            } else if (otherFiles) {
                return null; // the question is about the files it names
            } else if (r.edit && t.text.length() <= MAX_SEARCH_FILE) {
                t.end = t.text.length();
                t.searchReplace = true; // a long view, config or class part: change only the lines that need it
                return t;
            } else if (r.edit) {
                throw new Workspace.ToolError(tools.ws.rel(p) + " is too long for the offline model (" + t.text.length()
                        + " characters, at most " + MAX_SEARCH_FILE + "). Select the code to work on.");
            } else {
                t.start = lineStart(t.text, Math.max(1, r.line - 50));
                t.end = lineStart(t.text, r.line + 50);
            }
        }
        if (t.end - t.start > MAX_TARGET) {
            if (r.edit) {
                throw new Workspace.ToolError("This is too much code for the offline model (" + (t.end - t.start)
                        + " characters, at most " + MAX_TARGET + "). Select a smaller part.");
            }
            t.end = t.start + MAX_TARGET;
        }
        return t;
    }

    static int lineStart(String s, int line) {
        int at = 0;
        for (int k = 1; k < line; k++) {
            int nl = s.indexOf('\n', at);
            if (nl < 0) {
                return s.length();
            }
            at = nl + 1;
        }
        return at;
    }

    private static final Pattern FUNCTION = Pattern.compile("(?m)^[ \\t]*(?:(?:abstract|final|public|protected|private"
            + "|static|async|export|default)\\s+)*function\\s+&?\\s*(\\w+)\\s*\\(");
    private static final Pattern CLASS = Pattern.compile("(?m)^\\s*(?:(?:abstract|final|readonly)\\s+)*class\\s+\\w+");

    static String functionName(String code) {
        Matcher m = FUNCTION.matcher(code);
        return m.find() ? m.group(1) : "";
    }

    /** {start with docblock, start of the function line, end} of the named function around {@code at}, or null. */
    static int[] enclosingFunction(String s, int at) {
        Matcher m = FUNCTION.matcher(s);
        int[] best = null;
        while (m.find()) {
            int lead = lead(s, m.start());
            if (lead > at) {
                break;
            }
            int end = blockEnd(s, m.end());
            if (end > at) {
                best = new int[] {lead, m.start(), end};
            }
        }
        return best;
    }

    static int[] functionNamed(String s, String name) {
        Matcher m = FUNCTION.matcher(s);
        while (m.find()) {
            if (m.group(1).equals(name)) {
                int end = blockEnd(s, m.end());
                return end < 0 ? null : new int[] {lead(s, m.start()), m.start(), end};
            }
        }
        return null;
    }

    /** Go up over the docblock and attribute lines that belong to the function. */
    private static int lead(String s, int start) {
        int at = start;
        boolean doc = false;
        while (at > 0) {
            int prev = at < 2 ? 0 : s.lastIndexOf('\n', at - 2) + 1;
            String l = s.substring(prev, at).trim();
            if (doc) {
                doc = !l.startsWith("/*");
            } else if (l.endsWith("*/") && (l.startsWith("/*") || l.startsWith("*"))) {
                doc = !l.startsWith("/*");
            } else if (!l.startsWith("#[")) {
                break;
            }
            at = prev;
        }
        return doc ? start : at;
    }

    /** The end (after its line) of the first {...} block after {@code from}, or -1. Skips strings and comments. */
    static int blockEnd(String s, int from) {
        int depth = 0;
        int n = s.length();
        for (int k = from; k < n; k++) {
            char c = s.charAt(k);
            char next = k + 1 < n ? s.charAt(k + 1) : 0;
            if (c == '\'' || c == '"' || c == '`') {
                for (k++; k < n && s.charAt(k) != c; k++) {
                    if (s.charAt(k) == '\\') {
                        k++;
                    }
                }
            } else if (c == '/' && next == '/' || c == '#' && next != '[') {
                int nl = s.indexOf('\n', k);
                k = nl < 0 ? n : nl;
            } else if (c == '/' && next == '*') {
                int e = s.indexOf("*/", k + 2);
                k = e < 0 ? n : e + 1;
            } else if (c == ';' && depth == 0) {
                return -1; // abstract or interface method
            } else if (c == '{') {
                depth++;
            } else if (c == '}' && --depth == 0) {
                int nl = s.indexOf('\n', k);
                return nl < 0 ? n : nl + 1;
            }
        }
        return -1;
    }

    // ---------------------------------------------------------------- finding code

    private int addFile(Map<String, String> code, Path f, String question, int max) {
        try {
            String t = tools.text(f).replace("\r\n", "\n").stripTrailing();
            String name = tools.ws.rel(f);
            if (t.length() > max) {
                t = parts(t, words(question), max);
            }
            if (t.isBlank() || code.containsKey(name)) {
                return 0;
            }
            code.put(name, t);
            return t.length() + name.length() + 20;
        } catch (IOException | Workspace.ToolError ex) {
            return 0;
        }
    }

    /** The lines around the words of the question, or the start of the file. */
    static String parts(String t, Set<String> words, int max) {
        String[] lines = t.split("\n", -1);
        boolean[] keep = new boolean[lines.length];
        int room = max - 400;
        int size = 0;
        for (int k = 0; k < lines.length; k++) {
            String l = lines[k].toLowerCase(Locale.ROOT);
            if (words.stream().anyMatch(l::contains)) {
                for (int j = Math.max(0, k - 4); j < Math.min(lines.length, k + 18); j++) {
                    if (!keep[j] && size + lines[j].length() + 1 <= room) {
                        keep[j] = true;
                        size += lines[j].length() + 1;
                    }
                }
            }
        }
        for (int k = 0, n = 0; size == 0 && k < lines.length && (n += lines[k].length() + 1) <= room; k++) {
            keep[k] = true;
        }
        StringBuilder b = new StringBuilder();
        boolean gap = false;
        for (int k = 0; k < lines.length && b.length() < max - 50; k++) {
            if (keep[k]) {
                b.append(lines[k]).append('\n');
                gap = false;
            } else if (!gap) {
                b.append(GAP).append('\n');
                gap = true;
            }
        }
        return b.toString().stripTrailing();
    }

    /** Files that the question names: "routes/web.php", "PostController". */
    private List<Path> named(String q) {
        Set<String> paths = new LinkedHashSet<>();
        Matcher m = PATH_WORD.matcher(q);
        while (m.find()) {
            paths.add(m.group().replace('\\', '/').toLowerCase(Locale.ROOT));
        }
        Set<String> classes = new LinkedHashSet<>();
        Matcher c = CLASS_WORD.matcher(q);
        while (c.find()) {
            classes.add(c.group().toLowerCase(Locale.ROOT) + ".php");
        }
        List<Path> out = new ArrayList<>();
        if (paths.isEmpty() && classes.isEmpty()) {
            return out;
        }
        walk((p, rel) -> {
            String r = rel.toLowerCase(Locale.ROOT);
            String n = r.substring(r.lastIndexOf('/') + 1);
            if (classes.contains(n) || paths.stream().anyMatch(x -> r.equals(x) || r.endsWith("/" + x))) {
                out.add(p);
            }
        });
        return out.size() > 5 ? out.subList(0, 5) : out;
    }

    private static final Pattern USE = Pattern.compile("(?m)^use\\s+(App\\\\[\\w\\\\]+)\\s*;");

    /** The project files of the App\\... classes that the code imports. */
    private List<Path> usedClasses(String code) {
        List<Path> out = new ArrayList<>();
        Matcher m = USE.matcher(code);
        while (m.find() && out.size() < 6) {
            try {
                Path f = tools.ws.resolve("app" + m.group(1).substring(3).replace('\\', '/') + ".php");
                if (Files.isRegularFile(f) && !Workspace.isSecretFile(f)) {
                    out.add(f);
                }
            } catch (Workspace.ToolError ex) {
                // not in the project
            }
        }
        return out;
    }

    static Set<String> words(String q) {
        Set<String> w = new LinkedHashSet<>();
        for (String s : q.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}_]+")) {
            if (s.length() >= 4 && !STOP.contains(s)) {
                w.add(s.endsWith("s") && s.length() > 4 ? s.substring(0, s.length() - 1) : s);
            }
        }
        return w;
    }

    /**
     * The three files that fit the question best, from the project index (files are read again only when they
     * changed, so the second question is fast).
     */
    private List<Path> search(String q) {
        if (words(q).isEmpty()) {
            return List.of();
        }
        Map<String, Path> current = new LinkedHashMap<>();
        walk((p, rel) -> current.put(rel, p));
        ProjectIndex idx = ProjectIndex.of(tools.ws.root());
        idx.refresh(current);
        List<Path> out = new ArrayList<>();
        for (String rel : idx.search(q, 3)) {
            Path p = current.get(rel);
            if (p != null) {
                out.add(p);
            }
        }
        return out;
    }

    private void walk(java.util.function.BiConsumer<Path, String> visit) {
        int[] n = {0};
        try {
            Files.walkFileTree(tools.ws.root(), new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path d, BasicFileAttributes a) {
                    return !d.equals(tools.ws.root()) && tools.ws.skipped(d) ? FileVisitResult.SKIP_SUBTREE
                            : FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path f, BasicFileAttributes a) {
                    String rel = tools.ws.rel(f);
                    if (PATH_WORD.matcher(rel).find() && !Workspace.isSecretFile(f) && !PrivacyGuard.isDataFile(rel)
                            && !rel.endsWith("-lock.json") && !rel.endsWith(".min.js")) {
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

    /** The columns of the tables the request or the code mentions. */
    private String tables(String text) {
        String t = text.toLowerCase(Locale.ROOT);
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, Map<String, String>> e : LaravelFacts.tables(tools.ws.root()).entrySet()) {
            String n = e.getKey().toLowerCase(Locale.ROOT);
            String one = n.endsWith("s") ? n.substring(0, n.length() - 1) : n;
            if (b.length() < 1200 && Pattern.compile("(?<![a-z])" + Pattern.quote(one)).matcher(t).find()) {
                b.append("- ").append(e.getKey()).append(": ").append(String.join(", ", e.getValue().keySet()))
                        .append('\n');
            }
        }
        return b.toString();
    }

    private static String cut(String s, int max) {
        String t = s.strip();
        return t.length() > max ? t.substring(0, max) + "..." : t;
    }

    // ---------------------------------------------------------------- the answer

    static final Pattern BLOCK = Pattern.compile(
            "(?ms)^[ \\t]*```[ \\t]*[\\w+-]*[ \\t]*\\n(.*?)\\n?^[ \\t]*```[ \\t]*$");
    private static final Pattern FILE_LINE = Pattern.compile(
            "(?i)(?:file|archivo)\\s*:[\\s`*\"]*([\\w./\\\\-]+\\.[A-Za-z]+)[\\s`*\":]*$");
    static final Pattern LEFT_OUT = Pattern.compile("(?m)^\\s*(?://|#|\\{\\{--|/\\*)?\\s*(?:\\.\\.\\.|…)");

    /** The changes in the answer. {@code notes} says which code blocks were only shown, and why. */
    public List<Proposal> proposals(Prepared p, String answer, List<String> notes) throws IOException {
        List<Proposal> out = new ArrayList<>();
        String a = answer.replace("\r\n", "\n");
        if (p.target != null && p.target.searchReplace) {
            a = searchBlocks(a);
        }
        String targetPath = p.target == null ? "" : tools.ws.rel(p.target.path);
        boolean targetDone = false;
        Set<String> wholeDone = new LinkedHashSet<>();
        if (p.target != null && p.target.searchReplace && a.contains("<<<<<<< SEARCH")) {
            targetDone = true;
            List<String> problems = new ArrayList<>();
            String after = GuidedAgent.replaced(p.target.text, a, problems);
            if (after == null) {
                notes.add("The model's changes do not fit " + targetPath + ", so nothing was changed: "
                        + cut(String.join(" ", problems), 300));
            } else if (after.equals(p.target.text)) {
                notes.add("The model's blocks do not change " + targetPath + ".");
            } else {
                Proposal x = new Proposal();
                x.path = p.target.path;
                x.before = p.target.text;
                x.after = after;
                out.add(x);
            }
        }
        Matcher m = BLOCK.matcher(a);
        while (m.find()) {
            String code = m.group(1);
            if (code.isBlank() || code.contains("<<<<<<<") || code.contains(">>>>>>>")) {
                continue;
            }
            if (LEFT_OUT.matcher(code).find()) {
                notes.add("A code block leaves parts out (\"...\"), so it was not offered as a change.");
                continue;
            }
            String before = a.substring(0, m.start()).stripTrailing();
            Matcher fl = FILE_LINE.matcher(before.substring(before.lastIndexOf('\n') + 1));
            String path = fl.find() ? fl.group(1).replace('\\', '/') : pathOf(code);
            if (p.target != null && (path.isEmpty() || targetPath.equalsIgnoreCase(path)
                    || targetPath.toLowerCase(Locale.ROOT).endsWith("/" + path.toLowerCase(Locale.ROOT)))) {
                if (targetDone) {
                    notes.add("Only the first version of " + targetPath + " is offered as a change.");
                    continue;
                }
                targetDone = true;
                Proposal x = forTarget(p.target, code);
                if (x == null) {
                    notes.add("The model's code does not fit the code it was given, so it was not offered as a change.");
                } else if (!x.after.equals(x.before)) {
                    out.add(x);
                } else {
                    notes.add("The model wrote " + targetPath + " again without any change.");
                }
                continue;
            }
            String known = wholeFile(p, path);
            if (known != null) {
                if (!wholeDone.add(known)) {
                    notes.add("Only the first version of " + known + " is offered as a change.");
                    continue;
                }
                Target w = new Target();
                w.path = p.whole.get(known);
                try {
                    w.text = tools.text(w.path).replace("\r\n", "\n");
                } catch (Workspace.ToolError ex) {
                    notes.add(ex.getMessage());
                    continue;
                }
                w.end = w.text.length();
                w.wholeFile = true;
                Proposal x = forTarget(w, code);
                if (x == null) {
                    notes.add("The model's code for " + known + " is not the complete file, so it was not offered as a "
                            + "change.");
                } else if (!x.after.equals(x.before)) {
                    out.add(x);
                } else {
                    notes.add("The model wrote " + known + " again without any change.");
                }
                continue;
            }
            if (path.isEmpty()) {
                notes.add("A code block names no file, so it is only shown. Use Insert at cursor.");
                continue;
            }
            try {
                Path f = tools.ws.resolve(path);
                if (Files.exists(f)) {
                    notes.add(tools.ws.rel(f) + " already exists and the model did not get all of it, so it was not "
                            + "changed. Open it in the editor (put the cursor in the function to change) and ask again.");
                } else if (Workspace.isSecretFile(f) || inSkipped(f)) {
                    notes.add(path + " is not a place for new files.");
                } else {
                    Proposal x = new Proposal();
                    x.path = f;
                    x.create = true;
                    x.after = code.stripTrailing() + "\n";
                    out.add(x);
                }
            } catch (Workspace.ToolError ex) {
                notes.add(ex.getMessage());
            }
        }
        return out;
    }

    /** The name of the complete file the code block is for, or null. Without a name: the only complete file. */
    private static String wholeFile(Prepared p, String path) {
        if (p.whole.isEmpty()) {
            return null;
        }
        if (path.isEmpty()) {
            return p.target == null && p.whole.size() == 1 ? p.whole.keySet().iterator().next() : null;
        }
        String low = path.toLowerCase(Locale.ROOT);
        for (String n : p.whole.keySet()) {
            String l = n.toLowerCase(Locale.ROOT);
            if (l.equals(low) || l.endsWith("/" + low)) {
                return n;
            }
        }
        return null;
    }

    /** True when the answer has no code but the model talks about changing code. */
    public static boolean onlyDescribed(String answer) {
        return !answer.isBlank() && !answer.contains("```") && !searchBlocks(answer).contains("<<<<<<< SEARCH")
                && !answer.toUpperCase(Locale.ROOT).contains("NO CHANGE");
    }

    /** The second message when the model only described the change. */
    public static String writeItNow() {
        return "Now do it: write the code of the change, as the rules say (the 'File:' line and ONE fenced code block "
                + "with the complete new code). If nothing needs to change, answer only: NO CHANGE";
    }

    /** True when the question asks for a change (for the hint in Ask mode). */
    public static boolean asksForChange(String q) {
        return Pattern.compile("(?iu)\\b(add|change|fix|create|remove|delete|rename|replace|make|update|refactor|"
                + "agrega|añade|anade|cambia|arregla|corrige|crea|elimina|borra|quita|renombra|reemplaza|haz|actualiza)\\b")
                .matcher(q).find();
    }

    private boolean inSkipped(Path f) {
        for (Path d = f.getParent(); d != null && !d.equals(tools.ws.root()); d = d.getParent()) {
            if (tools.ws.skipped(d)) {
                return true;
            }
        }
        return false;
    }

    /** "namespace App\Http\Requests; class StorePost" is app/Http/Requests/StorePost.php; "" when unknown. */
    static String pathOf(String code) {
        Matcher n = Pattern.compile("(?m)^\\s*namespace\\s+([\\w\\\\]+)\\s*;").matcher(code);
        Matcher c = Pattern.compile("(?m)^\\s*(?:(?:abstract|final|readonly)\\s+)*(?:class|interface|trait|enum)\\s+(\\w+)")
                .matcher(code);
        if (!n.find() || !c.find()) {
            return "";
        }
        String ns = n.group(1).replace('\\', '/');
        for (String[] r : new String[][] {{"App", "app"}, {"Tests", "tests"},
            {"Database/Factories", "database/factories"}, {"Database/Seeders", "database/seeders"}}) {
            if (ns.equals(r[0]) || ns.startsWith(r[0] + "/")) {
                return r[1] + ns.substring(r[0].length()) + "/" + c.group(1) + ".php";
            }
        }
        return "";
    }

    private static Proposal forTarget(Target t, String code) {
        String c = code.stripTrailing() + "\n";
        if (t.searchReplace && c.length() < t.text.length() * 0.6) {
            return null; // a part of the long file, not all of it
        }
        if ((t.wholeFile || t.searchReplace) && !CLASS.matcher(c).find() && CLASS.matcher(t.text).find()) {
            // only the changed methods of the class: put each one in its place
            String all = methodsInto(t.text, c.replaceFirst("^\\s*<\\?php[ \\t]*\\n+", ""));
            if (all == null) {
                return null;
            }
            c = all;
        } else if (t.wholeFile || t.searchReplace) {
            if (t.text.stripLeading().startsWith("<?php") && !c.stripLeading().startsWith("<?php")
                    || CLASS.matcher(t.text).find() && !CLASS.matcher(c).find()) {
                return null; // only a part of the file
            }
        } else {
            String old = t.code();
            String fn = t.function.isEmpty() ? functionName(old) : t.function;
            if (!fn.isEmpty() && CLASS.matcher(c).find() && !CLASS.matcher(old).find()) {
                // the model wrapped the method in its class: take the method out again
                int[] f = functionNamed(c, fn);
                if (f == null) {
                    return null;
                }
                c = c.substring(f[0], f[2]);
            }
            if (!old.contains("<?php")) {
                c = c.replaceFirst("^\\s*<\\?php[ \\t]*\\n+", "").replaceFirst("\\n\\?>\\s*$", "\n");
            }
            if (!t.function.isEmpty() && functionNamed(c, t.function) == null) {
                return null;
            }
            c = indentLike(c, old.substring(t.lead.length()));
            String first = c.stripLeading();
            if (!t.lead.isBlank() && !first.startsWith("/*") && !first.startsWith("#[")) {
                c = t.lead + c;
            }
        }
        Proposal x = new Proposal();
        x.path = t.path;
        x.before = t.text;
        x.after = t.text.substring(0, t.start) + (t.code().endsWith("\n") ? c : c.stripTrailing())
                + t.text.substring(t.end);
        return x;
    }

    /** {@code text} with the functions of {@code code} replaced, or null when one is new or there are other lines. */
    private static String methodsInto(String text, String code) {
        String s = text;
        int at = 0;
        boolean any = false;
        while (at < code.length() && !code.substring(at).isBlank()) {
            Matcher m = FUNCTION.matcher(code);
            if (!m.find(at)) {
                return null;
            }
            int lead = Math.max(at, lead(code, m.start()));
            int end = blockEnd(code, m.end());
            int[] old = functionNamed(s, m.group(1));
            if (end < 0 || old == null || !code.substring(at, lead).isBlank()) {
                return null;
            }
            boolean ownLead = !code.substring(lead, m.start()).isBlank();
            String body = indentLike(code.substring(ownLead ? lead : m.start(), end).stripTrailing() + "\n",
                    s.substring(old[1], old[2]));
            s = s.substring(0, ownLead ? old[0] : old[1]) + body + s.substring(old[2]);
            at = end;
            any = true;
        }
        return any ? s : null;
    }

    /** Give the new code the indentation of the old code. */
    static String indentLike(String code, String old) {
        String want = indent(old);
        String has = indent(code);
        if (has.equals(want)) {
            return code;
        }
        String[] lines = code.split("\n", -1);
        // a first line without indentation over a body that already has it
        boolean onlyFirst = has.isEmpty() && lines.length > 1;
        for (int k = 1; k < lines.length && onlyFirst; k++) {
            onlyFirst = lines[k].isBlank() || lines[k].startsWith(want);
        }
        StringBuilder b = new StringBuilder();
        for (int k = 0; k < lines.length; k++) {
            String l = lines[k];
            if (!l.isBlank()) {
                l = onlyFirst ? (k == 0 ? want + l : l) : want + l.substring(has.length());
            }
            b.append(k == 0 ? "" : "\n").append(l);
        }
        return b.toString();
    }

    /** The smallest indentation of the non-blank lines. */
    private static String indent(String s) {
        String min = null;
        for (String l : s.split("\n")) {
            if (!l.isBlank()) {
                String i = l.substring(0, l.length() - l.stripLeading().length());
                if (min == null || i.length() < min.length()) {
                    min = i;
                }
            }
        }
        return min == null ? "" : min;
    }

    /**
     * Ask about each change (always, whatever the permission mode) and write the accepted ones. They go in the
     * journal's current turn, so "Undo these changes" works.
     */
    public List<String> apply(List<Proposal> list, Gate.Approver approver) throws IOException {
        List<String> done = new ArrayList<>();
        WriteTools w = new WriteTools(tools);
        for (Proposal x : list) {
            String rel = tools.ws.rel(x.path);
            String warn = w.checkText(x.path, x.after);
            Gate.Decision d = approver.ask(new Gate.Change(x.create ? Gate.Kind.CREATE : Gate.Kind.EDIT, rel, x.before,
                    x.after, "", (x.why.isEmpty() ? "OFFLINE model: check this change with care." : x.why) + (warn.isEmpty() ? ""
                    : " WARNING: " + warn), false));
            if (!d.allowed) {
                continue;
            }
            String raw = null;
            if (!x.create) {
                try {
                    if (!tools.text(x.path).replace("\r\n", "\n").equals(x.before)) {
                        throw new IOException(rel + " changed while the model was working, so it was not touched. Ask "
                                + "again.");
                    }
                    raw = Tools.readText(x.path);
                } catch (Workspace.ToolError ex) {
                    throw new IOException(ex.getMessage(), ex);
                }
            } else if (Files.exists(x.path)) {
                throw new IOException(rel + " was created in the meantime, so nothing was overwritten.");
            }
            w.apply(x.path, x.after, raw);
            done.add(rel);
        }
        return done;
    }
}
