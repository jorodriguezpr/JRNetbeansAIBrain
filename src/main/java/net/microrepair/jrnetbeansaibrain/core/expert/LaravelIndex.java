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
package net.microrepair.jrnetbeansaibrain.core.expert;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The names a Laravel project uses as strings, which the IDE does not understand: route names, view names,
 * config keys, translation keys, Blade components, models (their tables, relations and fillable columns),
 * controllers and their methods, and the classes under app/. Each name knows the file and line that defines it, for
 * completion, Ctrl+click and the error fixes. Read from the files only (the application is not started); kept
 * per project and read again when a file of the project changed.
 */
public final class LaravelIndex {

    /** Where a name is defined: a file of the project (relative, with /) and a line (1-based). */
    public static final class Loc {
        public final String file;
        public final int line;
        /** Details: "GET /orders  OrderController@index", the class of a model, a config value ... */
        public final String detail;

        Loc(String file, int line, String detail) {
            this.file = file;
            this.line = line;
            this.detail = detail;
        }

        @Override
        public String toString() {
            return file + ":" + line + (detail.isEmpty() ? "" : "  " + detail);
        }
    }

    /** A model class. */
    public static final class Model {
        public final String name;
        public final String file;
        public String table = "";
        public final List<String> fillable = new ArrayList<>();
        /** Relation method -> its line. */
        public final Map<String, Integer> relations = new LinkedHashMap<>();
        /** All methods (relations, scopes, accessors) -> line. */
        public final Map<String, Integer> methods = new LinkedHashMap<>();

        Model(String name, String file) {
            this.name = name;
            this.file = file;
        }
    }

    public final Path root;
    public final Map<String, Loc> routes = new TreeMap<>();
    public final Map<String, Loc> views = new TreeMap<>();
    public final Map<String, Loc> components = new TreeMap<>();
    public final Map<String, Loc> config = new TreeMap<>();
    public final Map<String, Loc> lang = new TreeMap<>();
    public final Map<String, Model> models = new TreeMap<>();
    /** Short class name -> full names (App\Models\Order). */
    public final Map<String, List<String>> classes = new TreeMap<>();
    /** Full class name -> file. */
    public final Map<String, String> classFiles = new TreeMap<>();
    /** "OrderController@index" -> location. */
    public final Map<String, Loc> actions = new TreeMap<>();
    /** Table -> columns, from the migrations (and the real database when it was read). */
    public final Map<String, Map<String, String>> tables;
    private final long stamp;

    private LaravelIndex(LaravelProfile p, long stamp) {
        this.root = p.root;
        this.tables = p.tables;
        this.stamp = stamp;
    }

    private static final Map<Path, LaravelIndex> CACHE = new ConcurrentHashMap<>();

    /** The index of the project, read again when a routes, views, config, lang or app file changed. */
    public static LaravelIndex of(LaravelProfile p) {
        Path key = p.root.toAbsolutePath().normalize();
        long now = stamp(p.root);
        LaravelIndex old = CACHE.get(key);
        if (old != null && old.stamp == now && (p.database() == null || old.tables == p.tables
                || old.tables.keySet().containsAll(p.tables.keySet()))) {
            return old;
        }
        LaravelIndex x = new LaravelIndex(p, now);
        x.build();
        CACHE.put(key, x);
        return x;
    }

    /** Newest change time of the folders the index reads (cheap: folders and files are listed, not read). */
    static long stamp(Path root) {
        long[] t = {0};
        for (String d : new String[] {"routes", "resources/views", "config", "lang", "resources/lang", "app",
            "database/migrations"}) {
            Path dir = root.resolve(d);
            if (!Files.isDirectory(dir)) {
                continue;
            }
            try (Stream<Path> s = Files.walk(dir, 8)) {
                s.forEach(f -> {
                    try {
                        t[0] = Math.max(t[0], Files.getLastModifiedTime(f).toMillis()) + 1;
                    } catch (IOException ex) {
                        // gone meanwhile
                    }
                });
            } catch (IOException | RuntimeException ex) {
                // unreadable folder
            }
        }
        return t[0];
    }

    private void build() {
        readClasses();
        readRoutes();
        readViews();
        readConfig();
        readLang();
    }

    // ---------------------------------------------------------------- files

    private List<Path> files(String dir, String suffix, int depth) {
        List<Path> out = new ArrayList<>();
        Path d = root.resolve(dir);
        if (!Files.isDirectory(d)) {
            return out;
        }
        try (Stream<Path> s = Files.walk(d, depth)) {
            s.filter(f -> f.getFileName().toString().endsWith(suffix) && Files.isRegularFile(f)).sorted().forEach(out::add);
        } catch (IOException | RuntimeException ex) {
            // unreadable
        }
        return out;
    }

    private String rel(Path f) {
        return root.relativize(f).toString().replace('\\', '/');
    }

    private static String read(Path f) {
        try {
            return Files.readString(f, StandardCharsets.UTF_8).replace("\r\n", "\n");
        } catch (IOException | RuntimeException ex) {
            return "";
        }
    }

    /** 1-based line of a character position. */
    static int lineAt(String text, int pos) {
        int n = 1;
        for (int i = 0; i < pos && i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                n++;
            }
        }
        return n;
    }

    // ---------------------------------------------------------------- classes, models, controllers

    private static final Pattern NAMESPACE = Pattern.compile("(?m)^namespace\\s+([\\w\\\\]+)\\s*;");
    private static final Pattern CLASS = Pattern.compile("(?m)^\\s*(?:final\\s+|abstract\\s+|readonly\\s+)*"
            + "(?:class|interface|trait|enum)\\s+(\\w+)");
    private static final Pattern METHOD = Pattern.compile("(?m)^\\s*(?:public|protected|private)?\\s*(?:static\\s+)?"
            + "function\\s+(\\w+)\\s*\\(");
    private static final Pattern RELATION = Pattern.compile("\\$this->(hasOne|hasMany|belongsTo|belongsToMany|"
            + "morphTo|morphOne|morphMany|morphToMany|morphedByMany|hasOneThrough|hasManyThrough)\\s*\\(");
    private static final Pattern TABLE = Pattern.compile("protected\\s+\\$table\\s*=\\s*['\"]([^'\"]+)['\"]");
    private static final Pattern FILLABLE = Pattern.compile("(?s)protected\\s+\\$fillable\\s*=\\s*\\[(.*?)\\]");

    private void readClasses() {
        for (Path f : files("app", ".php", 8)) {
            String t = read(f);
            Matcher c = CLASS.matcher(t);
            if (!c.find()) {
                continue;
            }
            Matcher ns = NAMESPACE.matcher(t);
            String full = (ns.find() ? ns.group(1) + "\\" : "") + c.group(1);
            String file = rel(f);
            classes.computeIfAbsent(c.group(1), k -> new ArrayList<>()).add(full);
            classFiles.put(full, file);
            if (t.contains("extends Model") || t.contains("extends Authenticatable") || t.contains("extends Pivot")
                    || file.startsWith("app/Models/")) {
                Model m = new Model(c.group(1), file);
                Matcher tb = TABLE.matcher(t);
                m.table = tb.find() ? tb.group(1) : Inflector.table(m.name);
                Matcher fl = FILLABLE.matcher(t);
                if (fl.find()) {
                    Matcher q = Pattern.compile("['\"]([^'\"]+)['\"]").matcher(fl.group(1));
                    while (q.find()) {
                        m.fillable.add(q.group(1));
                    }
                }
                Matcher me = METHOD.matcher(t);
                List<int[]> spans = new ArrayList<>();
                List<String> names = new ArrayList<>();
                while (me.find()) {
                    spans.add(new int[] {me.start(), me.end()});
                    names.add(me.group(1));
                }
                for (int i = 0; i < names.size(); i++) {
                    int line = lineAt(t, spans.get(i)[0]);
                    String body = t.substring(spans.get(i)[1], i + 1 < spans.size() ? spans.get(i + 1)[0] : t.length());
                    m.methods.put(names.get(i), line);
                    if (RELATION.matcher(body).find()) {
                        m.relations.put(names.get(i), line);
                    }
                }
                models.put(m.name, m);
            }
            if (file.startsWith("app/Http/Controllers/")) {
                Matcher me = METHOD.matcher(t);
                while (me.find()) {
                    if (!me.group(1).startsWith("__")) {
                        actions.put(c.group(1) + "@" + me.group(1), new Loc(file, lineAt(t, me.start()), full));
                    }
                }
            }
        }
    }

    /** The full name of a class used by its short name ("" when the project has none or several). */
    public String classNamed(String shortName) {
        List<String> l = classes.get(shortName);
        return l != null && l.size() == 1 ? l.get(0) : "";
    }

    /** The model of a table, or null. */
    public Model modelOfTable(String table) {
        for (Model m : models.values()) {
            if (m.table.equalsIgnoreCase(table) || m.table.replaceFirst("^.*\\.", "").equalsIgnoreCase(table)) {
                return m;
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- routes

    private static final Pattern GROUP_PREFIX = Pattern.compile("(?:->|Route::)name\\(\\s*['\"]([\\w.-]+\\.)['\"]\\s*\\)"
            + "|['\"]as['\"]\\s*=>\\s*['\"]([\\w.-]+\\.)['\"]");
    private static final Pattern NAME = Pattern.compile("->name\\(\\s*['\"]([\\w.-]+)['\"]\\s*\\)");
    private static final Pattern VERB = Pattern.compile("Route::(get|post|put|patch|delete|options|any|match|view|redirect)"
            + "\\s*\\(\\s*(?:\\[[^\\]]*\\]\\s*,\\s*)?['\"]([^'\"]*)['\"]");
    private static final Pattern RESOURCE = Pattern.compile("Route::(resource|apiResource)\\s*\\(\\s*['\"]([\\w./-]+)['\"]"
            + "\\s*,\\s*([\\w\\\\]+)::class");
    private static final Pattern ACTION_ARRAY = Pattern.compile("\\[\\s*([\\w\\\\]+)::class\\s*,\\s*['\"](\\w+)['\"]\\s*\\]");
    private static final Pattern ACTION_STRING = Pattern.compile("['\"]([\\w\\\\]+Controller)@(\\w+)['\"]");
    private static final Pattern ONLY = Pattern.compile("->(only|except)\\(\\s*\\[?([^)\\]]*)");

    private void readRoutes() {
        for (Path f : files("routes", ".php", 3)) {
            String t = read(f);
            String file = rel(f);
            // statements end at a ';' outside strings and outside parentheses (a closure's body is inside the
            // parentheses of Route::get(...)); a group's closure starts a new level with its name prefix
            Deque<int[]> groups = new ArrayDeque<>(); // {brace depth, paren depth}
            Deque<String> prefixes = new ArrayDeque<>();
            int depth = 0;
            int paren = 0;
            int start = 0;
            boolean sq = false;
            boolean dq = false;
            for (int i = 0; i < t.length(); i++) {
                char ch = t.charAt(i);
                if (ch == '\\' && (sq || dq)) {
                    i++;
                    continue;
                }
                if (ch == '\'' && !dq) {
                    sq = !sq;
                } else if (ch == '"' && !sq) {
                    dq = !dq;
                }
                if (sq || dq) {
                    continue;
                }
                if (ch == '/' && i + 1 < t.length() && t.charAt(i + 1) == '/') {
                    int end = t.indexOf('\n', i);
                    i = end < 0 ? t.length() : end;
                    continue;
                }
                int base = groups.isEmpty() ? 0 : groups.peek()[1];
                if (ch == '(') {
                    paren++;
                } else if (ch == ')') {
                    paren--;
                } else if (ch == '{') {
                    String head = t.substring(start, i);
                    if (head.contains("group(") && paren > base) {
                        Matcher g = GROUP_PREFIX.matcher(head);
                        StringBuilder pre = new StringBuilder();
                        while (g.find()) {
                            pre.append(g.group(1) != null ? g.group(1) : g.group(2));
                        }
                        groups.push(new int[] {depth, paren});
                        prefixes.push(pre.toString());
                        start = i + 1;
                    }
                    depth++;
                } else if (ch == '}') {
                    depth--;
                    if (!groups.isEmpty() && groups.peek()[0] == depth) {
                        groups.pop();
                        prefixes.pop();
                        start = i + 1;
                    }
                } else if (ch == ';' && paren == base) {
                    String st = t.substring(start, i);
                    route(st, file, lineAt(t, start + leading(st)), prefix(prefixes));
                    start = i + 1;
                }
            }
        }
    }

    private static int leading(String s) {
        int i = 0;
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
            i++;
        }
        return i;
    }

    private static String prefix(Deque<String> prefixes) {
        StringBuilder b = new StringBuilder();
        List<String> l = new ArrayList<>(prefixes);
        for (int i = l.size() - 1; i >= 0; i--) {
            b.append(l.get(i));
        }
        return b.toString();
    }

    private void route(String st, String file, int line, String prefix) {
        Matcher r = RESOURCE.matcher(st);
        if (r.find()) {
            String base = r.group(2).replace('/', '.');
            String ctl = r.group(3).replaceFirst("^.*\\\\", "");
            List<String> verbs = new ArrayList<>(r.group(1).equals("apiResource")
                    ? List.of("index", "store", "show", "update", "destroy")
                    : List.of("index", "create", "store", "show", "edit", "update", "destroy"));
            Matcher o = ONLY.matcher(st);
            while (o.find()) {
                List<String> named = new ArrayList<>();
                Matcher q = Pattern.compile("['\"](\\w+)['\"]").matcher(o.group(2));
                while (q.find()) {
                    named.add(q.group(1));
                }
                if (o.group(1).equals("only")) {
                    verbs.retainAll(named);
                } else {
                    verbs.removeAll(named);
                }
            }
            for (String v : verbs) {
                routes.putIfAbsent(prefix + base + "." + v, new Loc(file, line, ctl + "@" + v));
            }
            return;
        }
        Matcher n = NAME.matcher(st);
        String name = null;
        while (n.find()) {
            name = n.group(1); // the last ->name() of the chain names the route
        }
        if (name == null || name.endsWith(".")) {
            return;
        }
        Matcher v = VERB.matcher(st);
        String detail = v.find() ? v.group(1).toUpperCase(Locale.ROOT) + " /" + v.group(2).replaceFirst("^/", "") : "";
        Matcher a = ACTION_ARRAY.matcher(st);
        Matcher s = ACTION_STRING.matcher(st);
        if (a.find()) {
            detail += "  " + a.group(1).replaceFirst("^.*\\\\", "") + "@" + a.group(2);
        } else if (s.find()) {
            detail += "  " + s.group(1).replaceFirst("^.*\\\\", "") + "@" + s.group(2);
        }
        routes.putIfAbsent(prefix + name, new Loc(file, line, detail.strip()));
    }

    /** The controller method behind a route name ("OrderController@index"), or "". */
    public String actionOf(String route) {
        Loc l = routes.get(route);
        if (l == null) {
            return "";
        }
        Matcher m = Pattern.compile("(\\w+Controller@\\w+)").matcher(l.detail);
        return m.find() ? m.group(1) : "";
    }

    // ---------------------------------------------------------------- views and components

    private void readViews() {
        Path base = root.resolve("resources/views");
        for (Path f : files("resources/views", ".blade.php", 10)) {
            String r = base.relativize(f).toString().replace('\\', '/').replaceFirst("\\.blade\\.php$", "");
            views.put(r.replace('/', '.'), new Loc(rel(f), 1, ""));
            if (r.startsWith("components/")) {
                String c = r.substring("components/".length()).replace('/', '.');
                components.put(c.endsWith(".index") ? c.substring(0, c.length() - 6) : c, new Loc(rel(f), 1, ""));
            }
        }
        for (Path f : files("app/View/Components", ".php", 6)) {
            String r = root.resolve("app/View/Components").relativize(f).toString().replace('\\', '/')
                    .replaceFirst("\\.php$", "");
            StringBuilder b = new StringBuilder();
            for (String part : r.split("/")) {
                b.append(b.length() == 0 ? "" : ".").append(Inflector.kebab(part));
            }
            components.putIfAbsent(b.toString(), new Loc(rel(f), 1, ""));
        }
    }

    // ---------------------------------------------------------------- config and translations

    private void readConfig() {
        for (Path f : files("config", ".php", 1)) {
            String name = f.getFileName().toString().replaceFirst("\\.php$", "");
            arrayKeys(read(f), name, rel(f), config);
        }
    }

    private void readLang() {
        for (String dir : new String[] {"lang", "resources/lang"}) {
            for (Path f : files(dir, ".php", 3)) {
                Path locale = f.getParent();
                if (locale == null || locale.getFileName().toString().equals("vendor")) {
                    continue;
                }
                String name = f.getFileName().toString().replaceFirst("\\.php$", "");
                arrayKeys(read(f), name, rel(f), lang);
            }
            for (Path f : files(dir, ".json", 1)) {
                String t = read(f);
                Matcher m = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)+)\"\\s*:").matcher(t);
                while (m.find()) {
                    lang.putIfAbsent(m.group(1).replace("\\\"", "\""), new Loc(rel(f), lineAt(t, m.start()), ""));
                }
            }
        }
    }

    private static final Pattern KEY = Pattern.compile("['\"]([\\w.-]+)['\"]\\s*=>\\s*(\\[|array\\s*\\()?");

    /** The keys of a PHP file that returns an array: "app.name", "database.connections.mysql.host". */
    static void arrayKeys(String t, String prefix, String file, Map<String, Loc> into) {
        int ret = t.indexOf("return");
        if (ret < 0) {
            return;
        }
        Deque<String> path = new ArrayDeque<>();
        Deque<Integer> opens = new ArrayDeque<>(); // depth at which each path key's array opened
        int depth = 0;
        Matcher k = KEY.matcher(t);
        int i = ret;
        while (i < t.length()) {
            char ch = t.charAt(i);
            if (ch == '/' && i + 1 < t.length() && (t.charAt(i + 1) == '/' || t.charAt(i + 1) == '*')) {
                int end = t.charAt(i + 1) == '/' ? t.indexOf('\n', i) : t.indexOf("*/", i);
                i = end < 0 ? t.length() : end + (t.charAt(i + 1) == '/' ? 1 : 2);
                continue;
            }
            if (ch == '\'' || ch == '"') {
                if (k.find(i) && k.start() == i) {
                    String key = k.group(1);
                    StringBuilder full = new StringBuilder(prefix);
                    List<String> l = new ArrayList<>(path);
                    for (int x = l.size() - 1; x >= 0; x--) {
                        full.append('.').append(l.get(x));
                    }
                    full.append('.').append(key);
                    into.putIfAbsent(full.toString(), new Loc(file, lineAt(t, i), ""));
                    if (k.group(2) != null && path.size() < 4) {
                        path.push(key);
                        depth++;
                        opens.push(depth);
                    } else if (k.group(2) != null) {
                        depth++;
                    }
                    i = k.end();
                    continue;
                }
                int end = i + 1;
                while (end < t.length() && t.charAt(end) != ch) {
                    end += t.charAt(end) == '\\' ? 2 : 1;
                }
                i = end + 1;
                continue;
            }
            if (ch == '[' || ch == '(') {
                depth++;
            } else if (ch == ']' || ch == ')') {
                if (!opens.isEmpty() && opens.peek() == depth) {
                    opens.pop();
                    path.pop();
                }
                depth--;
            }
            i++;
        }
    }

    // ---------------------------------------------------------------- names close to a wrong one

    /** The names of {@code all} closest to {@code wrong} (typos, other case, a missing part), best first. */
    public static List<String> closest(String wrong, Collection<String> all, int max) {
        String w = wrong.toLowerCase(Locale.ROOT);
        List<String[]> scored = new ArrayList<>();
        for (String a : all) {
            String l = a.toLowerCase(Locale.ROOT);
            int d = distance(w, l);
            int limit = Math.max(1, Math.min(3, w.length() / 4));
            boolean part = l.length() > 3 && w.length() > 3 && (l.endsWith("." + w) || w.endsWith("." + l)
                    || l.replace("_", "").replace("-", "").equals(w.replace("_", "").replace("-", "")));
            if (d <= limit || part) {
                scored.add(new String[] {a, String.valueOf(part ? Math.min(d, 1) : d)});
            }
        }
        scored.sort((a, b) -> Integer.parseInt(a[1]) != Integer.parseInt(b[1])
                ? Integer.parseInt(a[1]) - Integer.parseInt(b[1]) : a[0].length() - b[0].length());
        List<String> out = new ArrayList<>();
        for (String[] s : scored) {
            if (out.size() < max) {
                out.add(s[0]);
            }
        }
        return out;
    }

    /** Levenshtein distance. */
    static int distance(String a, String b) {
        if (Math.abs(a.length() - b.length()) > 6) {
            return 99;
        }
        int[] prev = new int[b.length() + 1];
        int[] cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            prev[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int c = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + c);
            }
            int[] x = prev;
            prev = cur;
            cur = x;
        }
        return prev[b.length()];
    }

    /** All columns of all tables (for completion where the table is not known). */
    public List<String> allColumns() {
        List<String> out = new ArrayList<>();
        for (Map<String, String> cols : tables.values()) {
            for (String c : cols.keySet()) {
                if (!out.contains(c)) {
                    out.add(c);
                }
            }
        }
        return out;
    }
}
