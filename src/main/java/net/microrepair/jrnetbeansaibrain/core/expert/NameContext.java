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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Where the cursor is, for the editor: inside the string of route('...'), view('...'), config('...'), __('...'),
 * a column of where('...') or $request->input('...'), a validation rule, or a Blade component tag. Gives the names
 * that fit (for completion) and the place a name is defined (for Ctrl+click), and finds the names a file uses that
 * the project does not have (misspelled routes and views). Pure text: no NetBeans classes, so it is tested alone.
 */
public final class NameContext {

    /** route, view, config, lang, component, column, rule, env. */
    public final String kind;
    /** What was typed of the name so far. */
    public final String typed;
    /** Offset of the name's first character in the document. */
    public final int start;
    /** The model or table the columns belong to, when the code says it (Invoice::where, $invoice->...); "" = any. */
    public final String owner;

    NameContext(String kind, String typed, int start, String owner) {
        this.kind = kind;
        this.typed = typed;
        this.start = start;
        this.owner = owner;
    }

    @Override
    public String toString() {
        return kind + ":" + typed + "@" + start + (owner.isEmpty() ? "" : " (" + owner + ")");
    }

    private static final String Q = "['\"]";
    private static final Pattern[][] CALLS = {
        {Pattern.compile("(?:\\broute|\\bto_route|->route|URL::route|Route::has|->routeIs|request\\(\\)->routeIs|"
                + "\\bRoute::is|@routeIs)\\(\\s*" + Q + "([\\w.-]*)$")},
        {Pattern.compile("(?:\\bview|View::make|View::exists|->view|@include|@includeIf|@includeFirst\\(\\s*\\[[^\\]]*|"
                + "@extends|@each|@component|@livewire|Route::view\\([^,]+,|->markdown|\\bview\\(\\)->exists)\\(\\s*"
                + Q + "([\\w.:-]*)$"), Pattern.compile("@include(?:When|Unless)\\([^,]+,\\s*" + Q + "([\\w.:-]*)$")},
        {Pattern.compile("(?:\\bconfig|Config::get|Config::has|Config::string|Config::integer|Config::boolean|"
                + "config\\(\\)->get)\\(\\s*" + Q + "([\\w.-]*)$")},
        {Pattern.compile("(?:\\b__|\\btrans|\\btrans_choice|@lang|@choice|Lang::get|Lang::has)\\(\\s*" + Q
                + "([^'\"]*)$")},
        {Pattern.compile("\\benv\\(\\s*" + Q + "([A-Z0-9_]*)$")},
    };
    private static final String[] KINDS = {"route", "view", "config", "lang", "env"};
    private static final Pattern COLUMN = Pattern.compile("(?:(\\w+)::|\\$(\\w+)->|->)(?:where|orWhere|whereIn|whereNotIn|"
            + "whereNull|whereNotNull|whereBetween|whereDate|whereLike|orderBy|orderByDesc|latest|oldest|groupBy|pluck|"
            + "value|select|addSelect|sum|avg|max|min|increment|decrement|firstWhere|sortBy|sortByDesc|where\\w*|"
            + "input|get|post|query|string|integer|boolean|date|has|filled|missing|only|except|validated|old|"
            + "file|hasFile|float|enum)\\(\\s*(?:\\[[^\\]]*,\\s*)?" + Q + "([\\w.]*)$");
    private static final Pattern OLD = Pattern.compile("(?:\\bold|@error)\\(\\s*" + Q + "([\\w.]*)$");
    private static final Pattern FIELD_ATTR = Pattern.compile("\\bname\\s*=\\s*" + Q + "([\\w]*)$");
    private static final Pattern RULE = Pattern.compile("(?:" + Q + "|\\|)([\\w]*)$");
    private static final Pattern RULE_LINE = Pattern.compile("(?m)^\\s*" + Q + "[\\w.*]+" + Q + "\\s*=>\\s*(?:\\[[^\\]]*|"
            + Q + "[^'\"]*)$");
    private static final Pattern COMPONENT = Pattern.compile("<x-([\\w.:-]*)$");

    /**
     * The context at {@code caret} in {@code text} (a PHP or Blade file), or null when the cursor is not in a name
     * the plugin knows.
     */
    public static NameContext at(String text, int caret) {
        int from = Math.max(0, caret - 600);
        String before = text.substring(from, Math.min(caret, text.length()));
        int nl = before.lastIndexOf('\n');
        String line = nl < 0 ? before : before.substring(nl + 1);
        for (int k = 0; k < CALLS.length; k++) {
            for (Pattern p : CALLS[k]) {
                Matcher m = p.matcher(line);
                if (m.find()) {
                    return new NameContext(KINDS[k], m.group(1), caret - m.group(1).length(), "");
                }
            }
        }
        Matcher c = COMPONENT.matcher(line);
        if (c.find()) {
            return new NameContext("component", c.group(1), caret - c.group(1).length(), "");
        }
        Matcher col = COLUMN.matcher(line);
        if (col.find()) {
            String owner = col.group(1) != null ? col.group(1) : col.group(2) != null && !col.group(2).equals("this")
                    && !col.group(2).equals("request") && !col.group(2).equals("query") ? col.group(2) : "";
            return new NameContext("column", col.group(3), caret - col.group(3).length(), owner);
        }
        Matcher o = OLD.matcher(line);
        if (o.find()) {
            return new NameContext("column", o.group(1), caret - o.group(1).length(), "");
        }
        Matcher f = FIELD_ATTR.matcher(line);
        if (f.find()) {
            return new NameContext("column", f.group(1), caret - f.group(1).length(), "");
        }
        // a validation rule: inside 'field' => 'required|...' or ['required', '...']
        if (RULE_LINE.matcher(before.substring(before.lastIndexOf('\n') + 1)).find()
                && (text.contains("function rules") || text.contains("validate(") || text.contains("Validator::make"))) {
            Matcher r = RULE.matcher(line);
            if (r.find()) {
                return new NameContext("rule", r.group(1), caret - r.group(1).length(), "");
            }
        }
        return null;
    }

    /** Laravel's validation rules (the ones without a parameter first). */
    public static final List<String> RULES = List.of("required", "nullable", "sometimes", "string", "integer", "numeric",
            "decimal:2", "boolean", "array", "email", "url", "uuid", "date", "date_format:Y-m-d", "after:today",
            "before:today", "min:", "max:255", "between:", "size:", "in:", "not_in:", "exists:", "unique:", "confirmed",
            "same:", "different:", "regex:", "alpha", "alpha_num", "alpha_dash", "digits:", "digits_between:", "file",
            "image", "mimes:jpg,png,pdf", "mimetypes:", "dimensions:", "json", "ip", "ipv4", "ipv6", "accepted",
            "declined", "filled", "present", "prohibited", "required_if:", "required_unless:", "required_with:",
            "required_without:", "exclude", "exclude_if:", "starts_with:", "ends_with:", "lowercase", "uppercase",
            "ulid", "timezone", "active_url", "current_password", "password", "distinct", "gt:", "gte:", "lt:", "lte:",
            "multiple_of:", "bail", "list", "hex_color", "ascii");

    /** The names of the context that start with (or contain) what was typed, with a short detail each. */
    public Map<String, String> names(LaravelIndex x, Path root) {
        Map<String, String> all = new LinkedHashMap<>();
        switch (kind) {
            case "route":
                x.routes.forEach((n, l) -> all.put(n, l.detail));
                break;
            case "view":
                x.views.forEach((n, l) -> all.put(n, l.file));
                break;
            case "config":
                x.config.forEach((n, l) -> all.put(n, l.file + ":" + l.line));
                break;
            case "lang":
                x.lang.forEach((n, l) -> all.put(n, l.file));
                break;
            case "component":
                x.components.forEach((n, l) -> all.put(n, l.file));
                break;
            case "env":
                for (String n : envNames(root)) {
                    all.put(n, ".env");
                }
                break;
            case "rule":
                for (String r : RULES) {
                    all.put(r, "validation rule");
                }
                break;
            case "column":
                Map<String, String> cols = columnsOf(x);
                if (cols != null) {
                    cols.forEach((n, t) -> all.put(n, t + " · " + owner));
                } else {
                    x.tables.forEach((t, cs) -> cs.forEach((n, ty) -> all.putIfAbsent(n, ty + " · " + t)));
                }
                break;
            default:
                break;
        }
        String t = typed.toLowerCase(Locale.ROOT);
        Map<String, String> starts = new LinkedHashMap<>();
        Map<String, String> contains = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : all.entrySet()) {
            String n = e.getKey().toLowerCase(Locale.ROOT);
            if (n.startsWith(t)) {
                starts.put(e.getKey(), e.getValue());
            } else if (!t.isEmpty() && n.contains(t)) {
                contains.put(e.getKey(), e.getValue());
            }
        }
        starts.putAll(contains);
        return starts;
    }

    /** The columns of the model or table the code names, or null when it names none the project knows. */
    private Map<String, String> columnsOf(LaravelIndex x) {
        if (owner.isEmpty()) {
            return null;
        }
        String model = Inflector.studly(Inflector.singular(Inflector.snake(owner)));
        LaravelIndex.Model m = x.models.get(owner) != null ? x.models.get(owner) : x.models.get(model);
        String table = m != null ? m.table : Inflector.table(model);
        for (Map.Entry<String, Map<String, String>> e : x.tables.entrySet()) {
            if (e.getKey().equalsIgnoreCase(table) || e.getKey().replaceFirst("^.*\\.", "").equalsIgnoreCase(table)) {
                return e.getValue();
            }
        }
        return null;
    }

    static List<String> envNames(Path root) {
        List<String> out = new ArrayList<>();
        for (String f : new String[] {".env", ".env.example"}) {
            try {
                Path p = root.resolve(f);
                if (Files.isRegularFile(p)) {
                    Matcher m = Pattern.compile("(?m)^\\s*([A-Z][A-Z0-9_]*)\\s*=").matcher(Files.readString(p));
                    while (m.find()) {
                        if (!out.contains(m.group(1))) {
                            out.add(m.group(1));
                        }
                    }
                }
            } catch (java.io.IOException | RuntimeException ex) {
                // unreadable
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- Ctrl+click

    /** A name in the text and where it is defined. */
    public static final class Target {
        public final int start;
        public final int end;
        public final String kind;
        public final String name;
        /** Relative file (with /) and 1-based line; file "" = not found. */
        public final String file;
        public final int line;
        public final String detail;

        Target(int start, int end, String kind, String name, String file, int line, String detail) {
            this.start = start;
            this.end = end;
            this.kind = kind;
            this.name = name;
            this.file = file;
            this.line = line;
            this.detail = detail;
        }
    }

    /** The name under {@code offset} and its definition, or null when the offset is not on a name the index knows. */
    public static Target target(String text, int offset, LaravelIndex x) {
        if (offset < 0 || offset > text.length()) {
            return null;
        }
        // the string around the offset
        int s = offset;
        while (s > 0 && isNameChar(text.charAt(s - 1))) {
            s--;
        }
        int e = offset;
        while (e < text.length() && isNameChar(text.charAt(e))) {
            e++;
        }
        if (s == e) {
            return null;
        }
        boolean tag = s >= 3 && text.startsWith("<x-", s - 3);
        if (!tag && (s == 0 || "'\"".indexOf(text.charAt(s - 1)) < 0)) {
            return null;
        }
        String name = text.substring(s, e);
        NameContext c = at(text, s + (tag ? 0 : 0));
        if (c == null) {
            return null;
        }
        LaravelIndex.Loc l = null;
        switch (c.kind) {
            case "route":
                l = x.routes.get(name);
                if (l != null) {
                    String action = x.actionOf(name);
                    LaravelIndex.Loc a = action.isEmpty() ? null : x.actions.get(action);
                    if (a != null) {
                        return new Target(s, e, c.kind, name, a.file, a.line, l.detail + " (route in " + l.file + ":"
                                + l.line + ")");
                    }
                }
                break;
            case "view":
                l = x.views.get(name.replace("::", "."));
                break;
            case "config":
                l = x.config.get(name);
                break;
            case "lang":
                l = x.lang.get(name);
                break;
            case "component":
                l = x.components.get(name);
                break;
            default:
                return null;
        }
        return l == null ? new Target(s, e, c.kind, name, "", 0, "not found") : new Target(s, e, c.kind, name, l.file,
                l.line, l.detail);
    }

    private static boolean isNameChar(char ch) {
        return Character.isLetterOrDigit(ch) || ch == '.' || ch == '_' || ch == '-' || ch == ':';
    }

    // ---------------------------------------------------------------- names that do not exist

    /** A route or view name used in a file that the project does not have. */
    public static final class Unknown {
        public final String file;
        public final int line;
        public final String kind;
        public final String name;
        public final List<String> close;

        Unknown(String file, int line, String kind, String name, List<String> close) {
            this.file = file;
            this.line = line;
            this.kind = kind;
            this.name = name;
            this.close = close;
        }
    }

    private static final Pattern USED_ROUTE = Pattern.compile("(?:\\broute|\\bto_route|->route|URL::route)\\(\\s*" + Q
            + "([\\w.-]+)" + Q);
    private static final Pattern USED_VIEW = Pattern.compile("(?:\\bview|View::make|@include|@includeIf|@extends|@each|"
            + "@component|Route::view\\([^,]+,)\\(?\\s*" + Q + "([\\w.-]+)" + Q);

    /** The route and view names the project's PHP and Blade files use that do not exist. */
    public static List<Unknown> unknownNames(LaravelProfile p, LaravelIndex x, int maxFiles) {
        List<Unknown> out = new ArrayList<>();
        List<Path> files = new ArrayList<>();
        for (String d : new String[] {"app", "routes", "resources/views"}) {
            Path dir = p.root.resolve(d);
            if (!Files.isDirectory(dir)) {
                continue;
            }
            try (Stream<Path> s = Files.walk(dir, 10)) {
                s.filter(f -> f.toString().endsWith(".php")).sorted().limit(maxFiles).forEach(files::add);
            } catch (java.io.IOException | RuntimeException ex) {
                // unreadable
            }
        }
        for (Path f : files) {
            String rel = p.root.relativize(f).toString().replace('\\', '/');
            String t = p.read(rel);
            check(t, rel, USED_ROUTE, "route", x.routes.keySet(), out, x);
            check(t, rel, USED_VIEW, "view", x.views.keySet(), out, x);
        }
        return out;
    }

    /** The route and view names one file's text uses that the project does not have. */
    public static List<Unknown> unknownIn(LaravelIndex x, String rel, String text) {
        List<Unknown> out = new ArrayList<>();
        if (text == null || !rel.endsWith(".php")) {
            return out;
        }
        check(text, rel, USED_ROUTE, "route", x.routes.keySet(), out, x);
        check(text, rel, USED_VIEW, "view", x.views.keySet(), out, x);
        return out;
    }

    private static void check(String t, String rel, Pattern used, String kind, java.util.Set<String> known,
            List<Unknown> out, LaravelIndex x) {
        if (kind.equals("route") && known.isEmpty()) {
            return; // routes the index could not read (e.g. loaded by a package): nothing to compare with
        }
        Matcher m = used.matcher(t);
        while (m.find()) {
            String n = m.group(1);
            if (known.contains(n) || kind.equals("view") && (n.contains("::") || n.startsWith("vendor.")
                    || n.matches("(?:errors|pagination|notifications|mail)\\..*"))) {
                continue;
            }
            int line = LaravelIndex.lineAt(t, m.start());
            String lineText = t.split("\n", -1)[line - 1].strip();
            if (lineText.startsWith("//") || lineText.startsWith("*") || lineText.startsWith("{{--")) {
                continue;
            }
            out.add(new Unknown(rel, line, kind, n, LaravelIndex.closest(n, known, 3)));
        }
    }
}
