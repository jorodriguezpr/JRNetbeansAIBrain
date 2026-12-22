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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.microrepair.jrnetbeansaibrain.core.expert.Inflector;
import net.microrepair.jrnetbeansaibrain.core.expert.LaravelIndex;

/**
 * The project context for one online request, gathered by the IDE before the first AI call: the models,
 * table columns, routes and views the request is about, and the current text of the files it most likely
 * touches. The AI then starts working at once instead of spending round trips on list_dir / grep /
 * read_file, and it does not invent column, route or method names. Files shown are marked as read, so
 * edit_file can change them directly.
 */
public final class AutoContext {

    /** What was gathered. */
    public static final class Result {
        /** The text to add to the user's message ("" when nothing useful was found). */
        public String text = "";
        /** Project-relative files whose content is in {@link #text}. */
        public final List<String> files = new ArrayList<>();
        /** Model names described. */
        public final List<String> models = new ArrayList<>();
        public long millis;

        public boolean isEmpty() {
            return text.isEmpty();
        }

        /** "3 files, 2 models" for the chat. */
        public String summary() {
            List<String> parts = new ArrayList<>();
            if (!files.isEmpty()) {
                parts.add(files.size() + " file" + (files.size() == 1 ? "" : "s"));
            }
            if (!models.isEmpty()) {
                parts.add(models.size() + " model" + (models.size() == 1 ? "" : "s"));
            }
            return String.join(", ", parts);
        }
    }

    /** Longest file shown whole; longer ones are only named. */
    static final int MAX_FILE_CHARS = 16_000;
    static final int MAX_FILES = 8;
    private static final Pattern WORD = Pattern.compile("[\\p{L}][\\p{L}\\p{N}_]{2,}");
    private static final Pattern NAMED_FILE = Pattern.compile("[\\w./\\\\-]+\\.(?:blade\\.php|php|js|ts|vue|css|json)\\b");
    private static final Set<String> STOP = Set.of("the", "and", "for", "with", "that", "this", "from", "into", "page",
            "add", "make", "create", "change", "show", "list", "when", "then", "should", "would", "could", "can", "all",
            "new", "file", "files", "code", "use", "using", "how", "what", "why", "where", "which", "not", "does",
            "las", "los", "del", "para", "con", "que", "una", "uno", "por", "como", "cuando", "esta", "este", "pagina",
            "agrega", "crear", "cambia", "muestra", "todo", "todos", "nuevo", "nueva", "archivo");

    private AutoContext() {
    }

    /**
     * @param x            the Laravel index of the project, or null (plain PHP: only the files)
     * @param editorRel    the file open in the editor (project-relative), or ""
     * @param alreadySent  file -> hash of the text already given in this chat; unchanged files are not repeated
     *                     (updated with what this result shows)
     * @param privacy      the privacy filter is on: data files are never shown
     * @param budget       most characters of file text to add
     */
    public static Result build(Tools tools, LaravelIndex x, String question, String editorRel,
            Map<String, Integer> alreadySent, boolean privacy, int budget) {
        long t0 = System.currentTimeMillis();
        Result r = new Result();
        Path root = tools.ws.root();
        Set<String> words = words(question);
        StringBuilder facts = new StringBuilder();
        List<String> candidates = new ArrayList<>();
        if (editorRel != null && !editorRel.isBlank()) {
            candidates.add(editorRel.replace('\\', '/'));
        }
        Matcher nf = NAMED_FILE.matcher(question);
        while (nf.find()) {
            String n = nf.group().replace('\\', '/');
            if (Files.isRegularFile(root.resolve(n))) {
                candidates.add(n);
            } else {
                candidates.addAll(findByName(tools, n));
            }
        }
        if (x != null) {
            List<LaravelIndex.Model> models = models(x, words, candidates);
            if (!models.isEmpty()) {
                facts.append("## Models\n");
                for (LaravelIndex.Model m : models) {
                    r.models.add(m.name);
                    facts.append("- ").append(m.name).append(" (").append(m.file).append(")");
                    Map<String, String> cols = m.table.isEmpty() ? null : x.tables.get(m.table);
                    if (m.table.isEmpty() || cols == null) {
                        cols = x.tables.get(Inflector.table(m.name));
                    }
                    String table = m.table.isEmpty() ? Inflector.table(m.name) : m.table;
                    facts.append(", table ").append(table);
                    if (cols != null && !cols.isEmpty()) {
                        facts.append(": ");
                        int k = 0;
                        for (Map.Entry<String, String> c : cols.entrySet()) {
                            facts.append(k++ == 0 ? "" : ", ").append(c.getKey()).append(' ').append(c.getValue());
                        }
                    } else {
                        facts.append(" (columns unknown: no migration or database structure found)");
                    }
                    if (!m.fillable.isEmpty()) {
                        facts.append(" | fillable: ").append(String.join(", ", m.fillable));
                    }
                    if (!m.relations.isEmpty()) {
                        facts.append(" | relations: ").append(String.join(", ", m.relations.keySet()));
                    }
                    facts.append('\n');
                    candidates.add(m.file);
                    candidates.addAll(migrations(root, table.replaceFirst("^.*\\.", "")));
                    String ctl = x.classFiles.get(x.classNamed(m.name + "Controller"));
                    if (ctl != null) {
                        candidates.add(ctl);
                    }
                    for (String req : new String[] {"Store" + m.name + "Request", "Update" + m.name + "Request",
                        m.name + "Request"}) {
                        String f = x.classFiles.get(x.classNamed(req));
                        if (f != null) {
                            candidates.add(f);
                        }
                    }
                }
                List<String> routes = routes(x, models, words);
                if (!routes.isEmpty()) {
                    facts.append("## Routes\n");
                    routes.forEach(s -> facts.append("- ").append(s).append('\n'));
                }
                List<String> views = new ArrayList<>();
                for (LaravelIndex.Model m : models) {
                    String base = (m.table.isEmpty() ? Inflector.table(m.name) : m.table).replaceFirst("^.*\\.", "");
                    for (Map.Entry<String, LaravelIndex.Loc> v : x.views.entrySet()) {
                        if (v.getKey().startsWith(base + ".") && views.size() < 20) {
                            views.add(v.getKey() + " (" + v.getValue().file + ")");
                            String leaf = v.getKey().substring(base.length() + 1);
                            if (leaf.matches("index|create|edit|show|_?form|partials\\._?form")) {
                                candidates.add(v.getValue().file);
                            }
                        }
                    }
                }
                if (!views.isEmpty()) {
                    facts.append("## Views\n");
                    views.forEach(s -> facts.append("- ").append(s).append('\n'));
                }
            }
        }
        try {
            candidates.addAll(ProjectIndex.of(root).search(question, 5));
        } catch (RuntimeException ex) {
            // no search index: the named files only
        }

        StringBuilder shown = new StringBuilder();
        List<String> named = new ArrayList<>();
        List<String> same = new ArrayList<>();
        int used = 0;
        Tools.Tool read = tools.get("read_file");
        java.util.ArrayDeque<String> queue = new java.util.ArrayDeque<>(new LinkedHashSet<>(candidates));
        Set<String> seen = new java.util.HashSet<>();
        while (!queue.isEmpty()) {
            String rel = queue.poll();
            if (!seen.add(rel)) {
                continue;
            }
            if (r.files.size() >= MAX_FILES || read == null) {
                break;
            }
            Path p = root.resolve(rel).normalize();
            if (!p.startsWith(root) || !Files.isRegularFile(p) || Workspace.isSecretFile(p)
                    || privacy && PrivacyGuard.isDataFile(rel) || rel.startsWith("vendor/")
                    || rel.startsWith("node_modules/")) {
                continue;
            }
            String text;
            try {
                text = tools.text(p);
            } catch (Workspace.ToolError | java.io.IOException | RuntimeException ex) {
                continue;
            }
            Integer h = alreadySent == null ? null : alreadySent.get(rel);
            if (h != null && h == Tools.hash(text)) {
                tools.known.putIfAbsent(p, h);
                same.add(rel);
                continue;
            }
            if (text.length() > MAX_FILE_CHARS || used + text.length() > budget) {
                named.add(rel + " (" + text.split("\n", -1).length + " lines)");
                continue;
            }
            String out;
            try {
                out = read.run(Json.obj("path", rel, "limit", 1500));
            } catch (Workspace.ToolError | java.io.IOException | RuntimeException ex) {
                continue;
            }
            used += text.length();
            r.files.add(rel);
            if (rel.endsWith(".blade.php")) {
                // the components and partials the view uses come right after it (forms often live there)
                List<String> parts = viewsUsedBy(root, text);
                java.util.Collections.reverse(parts);
                parts.forEach(queue::addFirst);
            }
            if (alreadySent != null) {
                alreadySent.put(rel, Tools.hash(text));
            }
            shown.append("### ").append(rel).append("\n```\n").append(out.replace("```", "'''").strip()).append("\n```\n");
        }
        if (facts.length() == 0 && shown.length() == 0 && named.isEmpty()) {
            r.millis = System.currentTimeMillis() - t0;
            return r;
        }
        StringBuilder b = new StringBuilder("# Context the IDE gathered for this request\n"
                + "(Current content, read just now. The files shown below count as read: edit them directly with "
                + "edit_file. Use these names, columns and routes; read other files with the tools only when you "
                + "need more.)\n");
        b.append(facts);
        if (shown.length() > 0) {
            b.append("## Files\n").append(shown);
        }
        if (!same.isEmpty()) {
            b.append("## Already shown earlier in this chat, unchanged since\n").append(String.join(", ", same))
                    .append('\n');
        }
        if (!named.isEmpty()) {
            b.append("## Other files that may matter (not shown: long; read the parts you need)\n")
                    .append(String.join(", ", named)).append('\n');
        }
        r.text = b.toString();
        r.millis = System.currentTimeMillis() - t0;
        return r;
    }

    /** Words of the question that can name a model, table, route or file. */
    static Set<String> words(String question) {
        Set<String> out = new LinkedHashSet<>();
        Matcher m = WORD.matcher(question.toLowerCase(Locale.ROOT));
        while (m.find()) {
            String w = m.group();
            if (!STOP.contains(w)) {
                out.add(w);
                String s = Inflector.singular(w);
                if (!s.isEmpty()) {
                    out.add(s.toLowerCase(Locale.ROOT));
                }
            }
        }
        return out;
    }

    /** Models the question names (by class, table, or a word of either), and the models of the named files. */
    static List<LaravelIndex.Model> models(LaravelIndex x, Set<String> words, List<String> files) {
        Map<String, LaravelIndex.Model> out = new LinkedHashMap<>();
        for (LaravelIndex.Model m : x.models.values()) {
            String name = m.name.toLowerCase(Locale.ROOT);
            String table = (m.table.isEmpty() ? Inflector.table(m.name) : m.table).replaceFirst("^.*\\.", "")
                    .toLowerCase(Locale.ROOT);
            String snake = Inflector.snake(m.name).toLowerCase(Locale.ROOT);
            boolean hit = words.contains(name) || words.contains(table) || words.contains(snake)
                    || words.contains(snake.replace("_", "")) || words.contains(Inflector.singular(table));
            for (String f : files) {
                String base = f.replaceFirst("^.*/", "").replaceFirst("\\..*$", "").toLowerCase(Locale.ROOT);
                if (f.equals(m.file) || base.startsWith(name) && base.length() > name.length()
                        && base.substring(name.length()).matches("(controller|request|policy|resource|factory|seeder|test)")
                        || f.startsWith("resources/views/" + table + "/")) {
                    hit = true;
                }
            }
            if (hit && out.size() < 4) {
                out.put(m.name, m);
            }
        }
        // the related models of what was found, so foreign keys and relations are known (at most 4 in all)
        for (LaravelIndex.Model m : new ArrayList<>(out.values())) {
            for (String rel : m.relations.keySet()) {
                LaravelIndex.Model o = x.models.get(Inflector.studly(Inflector.singular(rel)));
                if (o != null && out.size() < 4) {
                    out.putIfAbsent(o.name, o);
                }
            }
        }
        return new ArrayList<>(out.values());
    }

    private static List<String> routes(LaravelIndex x, List<LaravelIndex.Model> models, Set<String> words) {
        Set<String> keys = new LinkedHashSet<>();
        for (LaravelIndex.Model m : models) {
            keys.add((m.table.isEmpty() ? Inflector.table(m.name) : m.table).replaceFirst("^.*\\.", "")
                    .toLowerCase(Locale.ROOT));
            keys.add(Inflector.kebab(Inflector.singular(m.name)).toLowerCase(Locale.ROOT));
        }
        for (String w : words) {
            if (w.length() >= 4) {
                keys.add(w);
            }
        }
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, LaravelIndex.Loc> e : x.routes.entrySet()) {
            String n = e.getKey().toLowerCase(Locale.ROOT);
            boolean hit = false;
            for (String k : keys) {
                if (n.equals(k) || n.startsWith(k + ".") || n.contains("." + k + ".") || n.endsWith("." + k)) {
                    hit = true;
                    break;
                }
            }
            if (hit && out.size() < 30) {
                LaravelIndex.Loc l = e.getValue();
                out.add(e.getKey() + (l.detail.isEmpty() ? "" : " -> " + l.detail) + " (" + l.file + ":" + l.line + ")");
            }
        }
        return out;
    }

    private static final Pattern USES_VIEW = Pattern.compile("@include(?:If|When)?\\(\\s*['\"]([\\w.-]+)['\"]|<x-([\\w.-]+)");

    /** The project's Blade files that a view includes (@include) or uses as components (x-name), at most 4. */
    static List<String> viewsUsedBy(Path root, String text) {
        List<String> out = new ArrayList<>();
        Matcher m = USES_VIEW.matcher(text);
        while (m.find() && out.size() < 4) {
            String rel = m.group(1) != null ? "resources/views/" + m.group(1).replace('.', '/') + ".blade.php"
                    : "resources/views/components/" + m.group(2).replace('.', '/') + ".blade.php";
            if (Files.isRegularFile(root.resolve(rel)) && !out.contains(rel)) {
                out.add(rel);
            } else if (m.group(2) != null) {
                String idx = rel.replace(".blade.php", "/index.blade.php");
                if (Files.isRegularFile(root.resolve(idx)) && !out.contains(idx)) {
                    out.add(idx);
                }
            }
        }
        return out;
    }

    /** The migrations that create or change a table (defaults, nullable and indexes are only there), at most 3. */
    static List<String> migrations(Path root, String table) {
        List<String> out = new ArrayList<>();
        Path dir = root.resolve("database/migrations");
        if (table.isEmpty() || !Files.isDirectory(dir)) {
            return out;
        }
        Pattern p = Pattern.compile("Schema::(?:create|table)\\(\\s*['\"]" + Pattern.quote(table) + "['\"]");
        try (java.util.stream.Stream<Path> s = Files.list(dir)) {
            s.filter(f -> f.toString().endsWith(".php")).sorted().forEach(f -> {
                try {
                    if (out.size() < 3 && Files.size(f) < 40_000 && p.matcher(Files.readString(f)).find()) {
                        out.add(root.relativize(f).toString().replace('\\', '/'));
                    }
                } catch (java.io.IOException | RuntimeException ex) {
                    // unreadable migration
                }
            });
        } catch (java.io.IOException ex) {
            // no list
        }
        return out;
    }

    private static List<String> findByName(Tools tools, String name) {
        String leaf = name.replaceFirst("^.*/", "");
        List<String> out = new ArrayList<>();
        Path root = tools.ws.root();
        for (String d : new String[] {"app", "resources", "routes", "database", "config", "tests"}) {
            Path dir = root.resolve(d);
            if (!Files.isDirectory(dir)) {
                continue;
            }
            try (java.util.stream.Stream<Path> s = Files.walk(dir, 8)) {
                s.filter(f -> f.getFileName().toString().equals(leaf)).limit(2)
                        .forEach(f -> out.add(root.relativize(f).toString().replace('\\', '/')));
            } catch (java.io.IOException | RuntimeException ex) {
                // unreadable folder
            }
            if (out.size() >= 2) {
                break;
            }
        }
        return out;
    }
}
