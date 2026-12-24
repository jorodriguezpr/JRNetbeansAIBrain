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
package net.microrepair.jrnetbeansaibrain.core.builder;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.microrepair.jrnetbeansaibrain.core.Json;
import net.microrepair.jrnetbeansaibrain.core.expert.EntitySpec;
import net.microrepair.jrnetbeansaibrain.core.expert.Inflector;

/**
 * The page the visual builder edits ("jrbuilder/1"), saved in resources/builder/NAME.json:
 *
 * <pre>
 * { "schema": "jrbuilder/1", "name": "customer-intake", "title": "Customer intake",
 *   "view": "customers.intake", "route": "/customers/intake", "controller": "CustomerIntakeController",
 *   "save": "none | model | new", "model": "Customer", "table": "customers",
 *   "items": [ { "id": "n1", "type": "form", "children": [
 *       { "id": "n2", "type": "row", "children": [
 *           { "id": "n3", "type": "col", "span": 6, "children": [
 *               { "id": "n4", "type": "text", "name": "first_name", "label": "First name", "required": true } ] } ] },
 *       { "id": "n5", "type": "select", "name": "status", "options": [{"value": "active", "label": "Active"}] },
 *       { "id": "n6", "type": "select", "name": "category_id", "source": {"model": "Category", "label": "name"} },
 *       { "id": "n7", "type": "submit", "text": "Save" } ] } ] }
 * </pre>
 *
 * Containers: form, card (title), row (children are col with span 1-12), tabs (children are tab with title).
 * Fields: see {@link #FIELDS}. Others: heading, paragraph, divider, alert, button, submit, table.
 */
public final class Design {

    public static final String VERSION = "jrbuilder/1";

    /** Inputs that send a value with the form. */
    public static final Set<String> FIELDS = Set.of("text", "email", "password", "number", "tel", "url", "date", "time",
            "datetime", "textarea", "notes", "select", "multiselect", "checkbox", "checkboxes", "radio", "toggle", "file",
            "hidden", "color");
    /** Fields with a list of options. */
    public static final Set<String> CHOICE = Set.of("select", "multiselect", "checkboxes", "radio");
    /** Fields that send a list. */
    public static final Set<String> MANY = Set.of("multiselect", "checkboxes");
    /** box = an element of a page read from a file, kept as written (its tag and attributes) around its parts. */
    public static final Set<String> CONTAINERS = Set.of("form", "card", "row", "col", "tabs", "tab", "box");
    public static final Set<String> OTHERS = Set.of("heading", "paragraph", "divider", "alert", "button", "submit",
            "table", "html", "tabnav", "include");
    /** Line items: a list of rows, each with the fields in its children. */
    public static final String REPEATER = "repeater";
    /** The fields a line of a repeater can have. */
    public static final Set<String> ROW_FIELDS = Set.of("text", "email", "number", "tel", "url", "date", "time",
            "datetime", "select", "checkbox", "toggle", "hidden", "color", "textarea");
    /** page = one page; module = list, create, edit, show and delete; modal = a Blade component with a dialog. */
    public static final Set<String> KINDS = Set.of("page", "module", "modal", "api");
    public static final Set<String> SAVE = Set.of("none", "model", "new");

    private Design() {
    }

    // ---------------------------------------------------------------- reading

    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> children(Map<String, Object> node) {
        Object c = node.get(node.containsKey("items") && !node.containsKey("type") ? "items" : "children");
        if (c instanceof List) {
            List<Map<String, Object>> out = new ArrayList<>();
            for (Object o : (List<Object>) c) {
                if (o instanceof Map) {
                    out.add((Map<String, Object>) o);
                }
            }
            return out;
        }
        return List.of();
    }

    public static String type(Map<String, Object> n) {
        return Json.str(n, "type", "");
    }

    /** Every node under {@code root} in page order (depth first). */
    public static List<Map<String, Object>> all(Map<String, Object> root) {
        List<Map<String, Object>> out = new ArrayList<>();
        walk(root, out);
        return out;
    }

    private static void walk(Map<String, Object> n, List<Map<String, Object>> out) {
        for (Map<String, Object> c : children(n)) {
            out.add(c);
            walk(c, out);
        }
    }

    /** The fields under a node (a form, or the whole page); a repeater counts as one field (its lines not). */
    public static List<Map<String, Object>> fields(Map<String, Object> node) {
        List<Map<String, Object>> out = new ArrayList<>();
        collectFields(node, out);
        return out;
    }

    private static void collectFields(Map<String, Object> node, List<Map<String, Object>> out) {
        for (Map<String, Object> c : children(node)) {
            String t = type(c);
            if (FIELDS.contains(t) || t.equals(REPEATER)) {
                out.add(c);
            } else if (!t.equals("include")) {
                collectFields(c, out); // an include opened here is another file's parts
            }
        }
    }

    /** Every node of this file (not inside includes opened here), in page order. */
    public static List<Map<String, Object>> own(Map<String, Object> root) {
        List<Map<String, Object>> out = new ArrayList<>();
        ownWalk(root, out);
        return out;
    }

    private static void ownWalk(Map<String, Object> n, List<Map<String, Object>> out) {
        for (Map<String, Object> c : children(n)) {
            out.add(c);
            if (!type(c).equals("include")) {
                ownWalk(c, out);
            }
        }
    }

    /** The included files opened for editing in this page (an include with its parts): each as its own design. */
    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> openIncludes(Map<String, Object> d) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> n : own(d)) {
            if (type(n).equals("include") && Json.bool(n, "open", false) && n.get("include_design") instanceof Map) {
                Map<String, Object> inc = copy((Map<String, Object>) n.get("include_design"));
                inc.put("items", n.get("children") instanceof List ? n.get("children") : new ArrayList<>());
                out.add(inc);
            }
        }
        return out;
    }

    public static String kind(Map<String, Object> d) {
        String k = Json.str(d, "kind", "page");
        return KINDS.contains(k) ? k : "page";
    }

    /** A module's list page: {"columns": [names], "search": [names], "filters": [names], "per_page", "sort", "dir"}. */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> list(Map<String, Object> d) {
        Object l = d.get("list");
        if (!(l instanceof Map)) {
            l = new java.util.LinkedHashMap<String, Object>();
            d.put("list", l);
        }
        return (Map<String, Object>) l;
    }

    @SuppressWarnings("unchecked")
    public static List<String> names(Object o) {
        List<String> out = new ArrayList<>();
        if (o instanceof List) {
            for (Object x : (List<Object>) o) {
                if (x != null && !x.toString().isBlank()) {
                    out.add(x.toString().strip());
                }
            }
        }
        return out;
    }

    /** The forms of the page. */
    public static List<Map<String, Object>> forms(Map<String, Object> design) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> n : own(design)) {
            if (type(n).equals("form")) {
                out.add(n);
            }
        }
        return out;
    }

    /** The controller method of a form: "store" for the first, then "store2", "store3" ... */
    public static String handler(Map<String, Object> design, Map<String, Object> form) {
        int k = forms(design).indexOf(form);
        return k <= 0 ? "store" : "store" + (k + 1);
    }

    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> options(Map<String, Object> field) {
        List<Map<String, Object>> out = new ArrayList<>();
        Object o = field.get("options");
        if (o instanceof List) {
            for (Object x : (List<Object>) o) {
                if (x instanceof Map) {
                    out.add((Map<String, Object>) x);
                } else if (x != null) {
                    String v = x.toString();
                    String value = slug(v, "_");
                    out.add(Json.obj("value", value.isEmpty() ? v : value, "label", v));
                }
            }
        }
        return out;
    }

    /** A field's options come from a model ({"model": "Category", "label": "name", "value": "id"}), or null. */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> source(Map<String, Object> field) {
        Object s = field.get("source");
        if (s instanceof Map && !Json.str((Map<String, Object>) s, "model", "").isBlank()) {
            return (Map<String, Object>) s;
        }
        return null;
    }

    // ---------------------------------------------------------------- normalizing

    /**
     * Fixes what the page cannot use, in place: missing ids, names and labels, unknown types (removed), duplicate
     * names, columns outside a row, tabs outside tabs, the page's view, route and controller. Returns the warnings.
     */
    public static List<String> normalize(Map<String, Object> d) {
        List<String> warn = new ArrayList<>();
        d.put("schema", VERSION);
        String title = Json.str(d, "title", "").strip();
        String name = slug(Json.str(d, "name", ""), "-");
        if (name.isEmpty()) {
            name = slug(title, "-");
        }
        if (name.isEmpty()) {
            name = "new-page";
        }
        d.put("name", name);
        if (title.isEmpty()) {
            title = Inflector.label(name.replace('-', '_'));
        }
        d.put("title", title);
        String view = Json.str(d, "view", "").strip().replace('/', '.').replaceAll("\\.blade\\.php$", "");
        view = view.replaceAll("[^A-Za-z0-9_.\\-]", "").replaceAll("\\.+", ".").replaceAll("^\\.|\\.$", "");
        if (view.isEmpty()) {
            view = "pages." + name;
        }
        d.put("view", view);
        String route = Json.str(d, "route", "").strip();
        route = "/" + route.replaceAll("[^A-Za-z0-9_\\-/{}]", "").replaceAll("/+", "/").replaceAll("^/|/$", "");
        if (route.equals("/")) {
            route = "/" + view.replace('.', '/');
        }
        d.put("route", route);
        String ctl = Inflector.studly(Json.str(d, "controller", "").replaceAll("[^A-Za-z0-9_]", ""));
        if (ctl.isEmpty()) {
            ctl = Inflector.studly(name.replace('-', '_'));
        }
        if (!ctl.endsWith("Controller")) {
            ctl += "Controller";
        }
        if (Character.isDigit(ctl.charAt(0))) {
            ctl = "Page" + ctl;
        }
        d.put("controller", ctl);
        String save = Json.str(d, "save", "none");
        if (!SAVE.contains(save)) {
            save = "none";
        }
        String model = Inflector.studly(Json.str(d, "model", "").replaceAll("[^A-Za-z0-9_]", ""));
        if (!save.equals("none") && model.isEmpty()) {
            warn.add("Saving needs a model name: the form will not save until one is chosen.");
            save = "none";
        }
        d.put("save", save);
        d.put("model", model);
        String table = slug(Json.str(d, "table", ""), "_");
        if (save.equals("new") && table.isEmpty()) {
            table = Inflector.table(model);
        }
        d.put("table", table);
        Set<String> ids = new HashSet<>();
        int[] next = {1};
        for (Map<String, Object> n : all(d)) {
            String id = Json.str(n, "id", "");
            if (!id.isEmpty()) {
                ids.add(id);
            }
        }
        d.put("items", fix(d, "page", false, ids, next, warn, new HashSet<>()));
        String kind = kind(d);
        d.put("kind", kind);
        String stack = Json.str(d, "stack", "blade");
        if (kind.equals("api") || Json.bool(d, "only_view", false)) {
            d.remove("stack");
        } else {
            d.put("stack", stack.equals("livewire") ? "livewire" : "blade");
        }
        if (!kind.equals("module")) {
            d.remove("api");
        }
        if (kind.equals("module") || kind.equals("api")) {
            if (kind.equals("module")) {
                fixList(d);
            }
            if (save.equals("none")) {
                warn.add("A " + kind + " works with records: choose \"Saves with an existing model\" or \"Saves in a new table\" in the "
                        + "Page tab.");
            }
        } else {
            d.remove("list");
        }
        if (kind.equals("modal")) {
            String trigger = Json.str(d, "trigger", "Open").strip();
            d.put("trigger", trigger.isEmpty() ? "Open" : trigger);
            String v = Json.str(d, "view", "");
            if (!v.startsWith("components.")) {
                d.put("view", "components." + (v.startsWith("pages.") ? v.substring(6) : v));
            }
        }
        return warn;
    }

    private static List<Object> fix(Map<String, Object> parent, String parentType, boolean inForm, Set<String> ids,
            int[] next, List<String> warn, Set<String> names) {
        List<Object> out = new ArrayList<>();
        Map<String, Object> pendingRow = null;
        for (Map<String, Object> n : children(parent)) {
            String t = type(n).toLowerCase(Locale.ROOT);
            n.put("type", t);
            if (!FIELDS.contains(t) && !CONTAINERS.contains(t) && !OTHERS.contains(t) && !t.equals(REPEATER)) {
                warn.add("A part of type '" + t + "' is not known and was left out.");
                continue;
            }
            String id = Json.str(n, "id", "");
            if (id.isEmpty() || !id.matches("[A-Za-z0-9_\\-]+")) {
                do {
                    id = "n" + next[0]++;
                } while (ids.contains(id));
                ids.add(id);
                n.put("id", id);
            }
            // structure: col only in row, tab only in tabs, row/tabs hold only col/tab, no form in a form
            if (t.equals("col") && !parentType.equals("row")) {
                if (pendingRow == null) {
                    pendingRow = Json.obj("id", newId(ids, next), "type", "row", "children", new ArrayList<>());
                    out.add(pendingRow);
                }
                @SuppressWarnings("unchecked")
                List<Object> cols = (List<Object>) pendingRow.get("children");
                cols.add(n);
                n.put("span", Math.max(1, Math.min(12, Json.num(n, "span", 6))));
                n.put("children", fix(n, t, inForm, ids, next, warn, names));
                continue;
            }
            pendingRow = null;
            if (t.equals("tab") && !parentType.equals("tabs")) {
                t = "card";
                n.put("type", t);
            }
            boolean wrapIt = parentType.equals("row") && !t.equals("col") || parentType.equals("tabs")
                    && !t.equals("tab");
            if (t.equals("form") && inForm) {
                n.put("type", "card");
                t = "card";
                warn.add("A form inside another form became a card.");
            }
            if (t.equals("col")) {
                int span = Json.num(n, "span", 6);
                n.put("span", Math.max(1, Math.min(12, span)));
            }
            if (t.equals("heading")) {
                n.put("level", Math.max(1, Math.min(4, Json.num(n, "level", 2))));
                n.putIfAbsent("text", "Heading");
            }
            if (FIELDS.contains(t) || t.equals(REPEATER)) {
                fixField(n, t, names, warn);
            }
            if (t.equals(REPEATER)) {
                n.put("children", fixRows(n, ids, next, warn));
                n.put("min_rows", Math.max(0, Math.min(100, Json.num(n, "min_rows", 1))));
                n.put("max_rows", Math.max(1, Math.min(500, Json.num(n, "max_rows", 50))));
                n.put("model", Inflector.studly(Json.str(n, "model", "").replaceAll("[^A-Za-z0-9_]", "")));
            }
            if (t.equals("html")) {
                n.put("html", Json.str(n, "html", ""));
            }
            if (t.equals("box")) {
                String tag = Json.str(n, "tag", "div").toLowerCase(Locale.ROOT);
                n.put("tag", tag.matches("[a-z][a-z0-9\\-:.]*") ? tag : "div");
            }
            if (t.equals("include")) {
                String view = Json.str(n, "view", "").strip();
                n.put("view", view.replaceAll("[^A-Za-z0-9_.\\-:/]", ""));
                if (Json.str(n, "directive", "").isBlank()) {
                    n.put("directive", "@include('" + n.get("view") + "')");
                }
            }
            if (t.equals("table")) {
                fixTable(n);
            }
            if (t.equals("button") || t.equals("submit")) {
                String text = Json.str(n, "text", "").strip();
                n.put("text", text.isEmpty() ? (t.equals("submit") ? "Save" : "Button") : text);
                String style = Json.str(n, "style", "");
                n.put("style", Set.of("primary", "secondary", "danger", "link").contains(style) ? style
                        : t.equals("submit") ? "primary" : "secondary");
            }
            if (t.equals("alert")) {
                String style = Json.str(n, "style", "info");
                n.put("style", Set.of("info", "success", "warning", "danger").contains(style) ? style : "info");
            }
            if (CONTAINERS.contains(t)) {
                // field names are the keys of one form's request: unique within a form
                n.put("children", fix(n, t, inForm || t.equals("form"), ids, next, warn, t.equals("form") ? new HashSet<>()
                        : names));
            } else if (t.equals("include") && Json.bool(n, "open", false)) {
                // an included file opened here: its own parts, with names of their own
                n.put("children", fix(n, "page", false, ids, next, warn, new HashSet<>()));
            } else if (!t.equals(REPEATER)) {
                n.remove("children");
            }
            if (wrapIt) {
                boolean row = parentType.equals("row");
                out.add(Json.obj("id", newId(ids, next), "type", row ? "col" : "tab", row ? "span" : "title",
                        row ? 6 : "Tab", "children", new ArrayList<>(List.of(n))));
            } else {
                out.add(n);
            }
        }
        return out;
    }

    /** The fields of a repeater's line: only simple inputs, names unique within the line. */
    private static List<Object> fixRows(Map<String, Object> rep, Set<String> ids, int[] next, List<String> warn) {
        List<Object> out = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (Map<String, Object> c : children(rep)) {
            String t = type(c).toLowerCase(Locale.ROOT);
            c.put("type", t);
            if (!ROW_FIELDS.contains(t)) {
                warn.add("Line items can hold simple fields only: a " + t + " was left out of '" + Json.str(rep, "name", "")
                        + "'.");
                continue;
            }
            String id = Json.str(c, "id", "");
            if (id.isEmpty() || !id.matches("[A-Za-z0-9_\\-]+")) {
                c.put("id", newId(ids, next));
            }
            fixField(c, t, names, warn);
            c.remove("children");
            out.add(c);
        }
        if (out.isEmpty()) {
            warn.add("The line items '" + Json.str(rep, "name", "") + "' have no fields yet: drop fields into them.");
        }
        return out;
    }

    /** Fills a module's list settings: columns, search, filters from the fields when not chosen. */
    private static void fixList(Map<String, Object> d) {
        Map<String, Object> l = list(d);
        List<Map<String, Object>> forms = forms(d);
        List<Map<String, Object>> fs = fields(forms.isEmpty() ? d : forms.get(0));
        Set<String> known = new HashSet<>();
        for (Map<String, Object> f : fs) {
            known.add(Json.str(f, "name", ""));
        }
        List<String> cols = keep(names(l.get("columns")), known);
        if (cols.isEmpty()) {
            for (Map<String, Object> f : fs) {
                String t = type(f);
                if (cols.size() < 5 && !t.matches("textarea|notes|password|file|hidden|repeater|multiselect|checkboxes")) {
                    cols.add(Json.str(f, "name", ""));
                }
            }
        }
        List<String> search = keep(names(l.get("search")), known);
        if (!l.containsKey("search")) {
            for (Map<String, Object> f : fs) {
                if (type(f).matches("text|email|tel|url") && search.size() < 4) {
                    search.add(Json.str(f, "name", ""));
                }
            }
        }
        List<String> filters = keep(names(l.get("filters")), known);
        if (!l.containsKey("filters")) {
            for (Map<String, Object> f : fs) {
                String t = type(f);
                if ((t.equals("select") || t.equals("radio") || t.equals("checkbox") || t.equals("toggle"))
                        && filters.size() < 3) {
                    filters.add(Json.str(f, "name", ""));
                }
            }
        }
        l.put("columns", cols);
        l.put("search", search);
        l.put("filters", filters);
        l.put("per_page", Math.max(5, Math.min(200, Json.num(l, "per_page", 15))));
        String sort = slug(Json.str(l, "sort", ""), "_");
        l.put("sort", known.contains(sort) ? sort : "");
        l.put("dir", Json.str(l, "dir", "desc").equals("asc") ? "asc" : "desc");
    }

    private static List<String> keep(List<String> names, Set<String> known) {
        List<String> out = new ArrayList<>();
        for (String n : names) {
            if (known.contains(n) && !out.contains(n)) {
                out.add(n);
            }
        }
        return out;
    }

    private static String newId(Set<String> ids, int[] next) {
        String id;
        do {
            id = "n" + next[0]++;
        } while (ids.contains(id));
        ids.add(id);
        return id;
    }

    private static void fixField(Map<String, Object> n, String t, Set<String> names, List<String> warn) {
        String label = Json.str(n, "label", "").strip();
        String name = slug(Json.str(n, "name", ""), "_");
        if (name.isEmpty()) {
            name = slug(label, "_");
        }
        if (name.isEmpty()) {
            name = t.equals("notes") ? "notes" : "field";
        }
        if (Character.isDigit(name.charAt(0))) {
            name = "f_" + name;
        }
        String base = name;
        for (int k = 2; names.contains(name); k++) {
            name = base + "_" + k;
        }
        if (!name.equals(base)) {
            warn.add("Two fields were named '" + base + "': the second is now '" + name + "'.");
        }
        names.add(name);
        n.put("name", name);
        n.put("label", label.isEmpty() ? Inflector.label(name) : label);
        n.put("required", Json.bool(n, "required", false));
        if (CHOICE.contains(t)) {
            List<Map<String, Object>> opts = new ArrayList<>();
            for (Map<String, Object> o : options(n)) {
                String v = Json.str(o, "value", "").strip();
                String l = Json.str(o, "label", "").strip();
                if (v.isEmpty() && l.isEmpty()) {
                    continue;
                }
                opts.add(Json.obj("value", v.isEmpty() ? slug(l, "_") : v, "label", l.isEmpty() ? v : l));
            }
            n.put("options", opts);
            Map<String, Object> src = source(n);
            if (src != null) {
                src.put("model", Inflector.studly(Json.str(src, "model", "").replaceAll("[^A-Za-z0-9_]", "")));
                src.put("label", slug(Json.str(src, "label", "name"), "_"));
                src.put("value", slug(Json.str(src, "value", "id"), "_"));
            } else {
                n.remove("source");
                if (opts.isEmpty() && Json.str(n, "options_expr", "").isBlank()) {
                    warn.add("'" + name + "' has no options yet.");
                }
            }
        } else {
            n.remove("options");
            n.remove("source");
        }
        if (t.equals("textarea") || t.equals("notes")) {
            n.put("rows", Math.max(2, Math.min(30, Json.num(n, "rows", t.equals("notes") ? 6 : 3))));
        }
    }

    @SuppressWarnings("unchecked")
    private static void fixTable(Map<String, Object> n) {
        List<Map<String, Object>> cols = new ArrayList<>();
        Object c = n.get("columns");
        if (c instanceof List) {
            for (Object o : (List<Object>) c) {
                Map<String, Object> m = o instanceof Map ? (Map<String, Object>) o
                        : o == null ? null : Json.obj("field", o.toString());
                if (m == null) {
                    continue;
                }
                String f = slug(Json.str(m, "field", ""), "_");
                if (f.isEmpty()) {
                    continue;
                }
                String l = Json.str(m, "label", "").strip();
                cols.add(Json.obj("field", f, "label", l.isEmpty() ? Inflector.label(f) : l));
            }
        }
        n.put("columns", cols);
        n.put("model", Inflector.studly(Json.str(n, "model", "").replaceAll("[^A-Za-z0-9_]", "")));
        n.put("per_page", Math.max(0, Math.min(500, Json.num(n, "per_page", 15))));
    }

    /** Lowercase words joined by {@code sep}: "First Name" -> first_name. */
    public static String slug(String s, String sep) {
        if (s == null) {
            return "";
        }
        String t = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .replaceAll("([a-z0-9])([A-Z])", "$1 $2").toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", " ").strip();
        if (t.length() > 60) {
            t = t.substring(0, 60).strip();
        }
        return t.replace(" ", sep);
    }

    // ---------------------------------------------------------------- new pages

    /** An empty page with one form. */
    public static Map<String, Object> blank(String title) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("schema", VERSION);
        d.put("title", title == null || title.isBlank() ? "New page" : title);
        d.put("save", "none");
        List<Object> form = new ArrayList<>();
        form.add(Json.obj("type", "submit", "text", "Save"));
        d.put("items", new ArrayList<>(List.of(Json.obj("type", "form", "children", form))));
        normalize(d);
        return d;
    }

    /** The builder part for a column: email -> email, text -> textarea, enum -> select ... */
    public static Map<String, Object> fieldFor(EntitySpec.Field f) {
        String n = f.name.toLowerCase(Locale.ROOT);
        String t;
        switch (f.type) {
            case "email": t = "email"; break;
            case "url": t = "url"; break;
            case "text": t = n.matches(".*(note|comment|remark|observ).*") ? "notes" : "textarea"; break;
            case "integer": case "bigInteger": case "decimal": case "float": t = "number"; break;
            case "boolean": t = "checkbox"; break;
            case "date": t = "date"; break;
            case "datetime": case "timestamp": t = "datetime"; break;
            case "time": t = "time"; break;
            case "enum": t = f.options.size() <= 3 ? "radio" : "select"; break;
            case "foreign": t = "select"; break;
            default:
                t = n.contains("password") ? "password" : n.matches(".*(phone|tel|mobile|celular|telefono).*") ? "tel"
                        : n.matches(".*(color|colour)$") ? "color" : "text";
        }
        Map<String, Object> m = Json.obj("type", t, "name", f.name, "label", Inflector.label(f.name), "required",
                f.required || !f.optional());
        if (f.type.equals("enum")) {
            List<Object> opts = new ArrayList<>();
            for (String o : f.options) {
                opts.add(Json.obj("value", o, "label", Inflector.label(o)));
            }
            m.put("options", opts);
        }
        if (f.isForeign()) {
            m.put("source", Json.obj("model", f.relatedModel(), "label", "name", "value", f.refColumn));
        }
        if (f.type.equals("decimal") || f.type.equals("float")) {
            m.put("step", "0.01");
        }
        if (f.length > 0 && (t.equals("text") || t.equals("email") || t.equals("tel") || t.equals("url"))) {
            m.put("maxlength", f.length);
        }
        if (f.defaultValue != null && !f.defaultValue.equalsIgnoreCase("null")) {
            m.put("default", f.defaultValue);
        }
        return m;
    }

    /** A page with a form of these columns: short inputs two to a row, long ones on their own row. */
    public static Map<String, Object> fromFields(String title, List<EntitySpec.Field> columns) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("schema", VERSION);
        d.put("title", title);
        d.put("save", "none");
        List<Object> form = new ArrayList<>();
        List<Map<String, Object>> half = new ArrayList<>();
        for (EntitySpec.Field f : columns) {
            if (f.type.equals("json") || f.type.equals("uuid") || f.name.matches("(?i)id|created_at|updated_at|deleted_at|"
                    + "remember_token|email_verified_at")) {
                continue;
            }
            Map<String, Object> m = fieldFor(f);
            String t = type(m);
            boolean wide = t.equals("textarea") || t.equals("notes") || t.equals("radio") || t.equals("checkbox");
            if (wide) {
                flush(form, half);
                form.add(m);
            } else {
                half.add(m);
                if (half.size() == 2) {
                    flush(form, half);
                }
            }
        }
        flush(form, half);
        form.add(Json.obj("type", "submit", "text", "Save"));
        d.put("items", new ArrayList<>(List.of(Json.obj("type", "form", "children", form))));
        normalize(d);
        return d;
    }

    private static void flush(List<Object> form, List<Map<String, Object>> half) {
        if (half.isEmpty()) {
            return;
        }
        if (half.size() == 1) {
            form.add(half.get(0));
        } else {
            List<Object> cols = new ArrayList<>();
            for (Map<String, Object> f : half) {
                cols.add(Json.obj("type", "col", "span", 12 / half.size(), "children", new ArrayList<>(List.of(f))));
            }
            form.add(Json.obj("type", "row", "children", cols));
        }
        half.clear();
    }

    /** Deep copy through JSON (the builder's undo and the AI's edits never touch the original). */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> copy(Map<String, Object> d) {
        return (Map<String, Object>) Json.parse(Json.write(d));
    }
}
