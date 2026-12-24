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

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import net.microrepair.jrnetbeansaibrain.core.Json;
import net.microrepair.jrnetbeansaibrain.core.expert.Change;
import net.microrepair.jrnetbeansaibrain.core.expert.CrudGenerator;
import net.microrepair.jrnetbeansaibrain.core.expert.EntitySpec;
import net.microrepair.jrnetbeansaibrain.core.expert.Inflector;
import net.microrepair.jrnetbeansaibrain.core.expert.LaravelProfile;

/**
 * The files of a builder design, by its kind:
 * <ul>
 * <li>page: the Blade view, a controller that shows it and checks (and saves) each form, the routes;</li>
 * <li>module: list (search, filters, pages), create, edit and show views, a resource controller, Route::resource;</li>
 * <li>modal: a Blade component with a dialog, a controller that checks (and saves) its form, the route.</li>
 * </ul>
 * Always the design (resources/builder/NAME.json); for "save in a new table" the migration and model, and for line
 * items with a line model its table too. "Only the view" (pages read from an existing Blade file) writes just the
 * view. Files the builder did not write are never replaced, except a page read from that very file. No AI.
 */
public final class PageWriter {

    /** What building gives. */
    public static final class Result {
        public final List<Change> changes = new ArrayList<>();
        public final List<String> notes = new ArrayList<>();
        public final List<String> warnings = new ArrayList<>();
        public String message = "";
        public String url = "";
        /** Nothing can be written (a file of the developer is in the way). */
        public boolean blocked;
    }

    /** A generated file: its text and why it is written. */
    public static final class Output {
        public final String text;
        public final String why;

        Output(String text, String why) {
            this.text = text;
            this.why = why;
        }
    }

    private final LaravelProfile p;
    private LocalDateTime clock = LocalDateTime.now();

    public PageWriter(LaravelProfile p) {
        this.p = p;
    }

    /** For tests: a fixed time for the migration names. */
    public PageWriter at(LocalDateTime t) {
        this.clock = t;
        return this;
    }

    public static String designPath(Map<String, Object> d) {
        return "resources/builder/" + Json.str(d, "name", "page") + ".json";
    }

    /** Livewire output (pages, modules and modals; not a page read from a file). */
    static boolean livewire(Map<String, Object> d) {
        return Json.str(d, "stack", "blade").equals("livewire") && !Design.kind(d).equals("api") && !onlyView(d);
    }

    /** The main view: the page, the module's list, or the modal component ("" for an API). */
    public static String viewPath(Map<String, Object> d) {
        if (Design.kind(d).equals("api")) {
            return "";
        }
        if (livewire(d)) {
            return Design.kind(d).equals("modal") ? LivewireWriter.viewPath(d) : LivewireWriter.hostPath(d);
        }
        String base = "resources/views/" + Json.str(d, "view", "pages.page").replace('.', '/');
        return Design.kind(d).equals("module") ? base + "/index.blade.php" : base + ".blade.php";
    }

    /** Every view the design writes. */
    public static List<String> viewPaths(Map<String, Object> d) {
        if (Design.kind(d).equals("api")) {
            return List.of();
        }
        if (livewire(d)) {
            return Design.kind(d).equals("modal") ? List.of(LivewireWriter.viewPath(d)) : List.of(LivewireWriter.viewPath(d),
                    LivewireWriter.hostPath(d));
        }
        List<String> out = new ArrayList<>();
        if (!Design.kind(d).equals("module")) {
            out.add(viewPath(d));
        } else {
            String base = "resources/views/" + Json.str(d, "view", "records").replace('.', '/') + "/";
            out.addAll(List.of(base + "index.blade.php", base + "create.blade.php", base + "edit.blade.php",
                    base + "show.blade.php"));
        }
        for (Map<String, Object> inc : Design.openIncludes(d)) {
            for (String v : viewPaths(inc)) {
                if (!out.contains(v)) {
                    out.add(v);
                }
            }
        }
        return out;
    }

    /** The design as saved: included files opened here are saved in their own design, not in this one. */
    static Map<String, Object> saved(Map<String, Object> d) {
        Map<String, Object> c = Design.copy(d);
        for (Map<String, Object> n : Design.own(c)) {
            if (Design.type(n).equals("include")) {
                n.remove("children");
                n.remove("open");
                n.remove("include_design");
            }
        }
        return c;
    }

    public static String controllerPath(Map<String, Object> d) {
        return "app/Http/Controllers/" + Json.str(d, "controller", "PageController") + ".php";
    }

    static boolean onlyView(Map<String, Object> d) {
        return Json.bool(d, "only_view", false) && Design.kind(d).equals("page");
    }

    /** Why the views cannot be written ("" = they can). */
    public String viewBlocked(Map<String, Object> d) {
        String name = Json.str(d, "name", "");
        for (Map<String, Object> inc : Design.openIncludes(d)) {
            Design.normalize(inc);
            String why = viewBlocked(inc);
            if (!why.isEmpty()) {
                return why;
            }
        }
        for (String path : viewPaths(d)) {
            if (Design.openIncludes(d).stream().anyMatch(inc -> viewPaths(inc).contains(path))) {
                continue;
            }
            if (!p.exists(path)) {
                continue;
            }
            String by = BladeWriter.madeBy(p.read(path));
            if (by.isEmpty()) {
                if (Json.str(d, "source_view", "").equals(path)) {
                    continue; // the page was read from this file: building it again replaces it (after the review)
                }
                return path + " already exists and was not made with the Visual Builder: choose another view name.";
            }
            if (!by.equals(name)) {
                return path + " belongs to the builder page '" + by + "': choose another view name.";
            }
        }
        return "";
    }

    /**
     * The generated files in order (no migrations, no routes): design, views, controller. {@code d} must be
     * normalized. Used by the preview, the live view and the build.
     */
    public Map<String, Output> files(Map<String, Object> d, String css) {
        Map<String, Output> out = new LinkedHashMap<>();
        Map<String, Output> apiOut = new LinkedHashMap<>();
        out.put(designPath(d), new Output(Json.write(saved(d)) + "\n", "The builder's design (open it again in the Visual "
                + "Builder)"));
        // included files opened in this page: each written to its own file (with its own design)
        Map<String, Output> includes = new LinkedHashMap<>();
        for (Map<String, Object> inc : Design.openIncludes(d)) {
            Design.normalize(inc);
            for (Map.Entry<String, Output> e : files(inc, css).entrySet()) {
                includes.putIfAbsent(e.getKey(), e.getValue());
            }
        }
        String theCss = css == null || css.isBlank() ? Json.str(d, "css", "") : css;
        BladeWriter bw = new BladeWriter(p, theCss);
        String kind = Design.kind(d);
        if (ApiWriter.wanted(d)) {
            for (Change c : new ApiWriter(p).at(clock).build(d).changes) {
                if (c.create) {
                    apiOut.put(c.path, new Output(c.after, c.why));
                }
            }
        }
        if (kind.equals("api")) {
            out.putAll(apiOut);
            apiOut.clear();
            return out;
        }
        if (livewire(d)) {
            out.putAll(new LivewireWriter(p, bw.css()).files(d));
            out.putAll(apiOut);
            apiOut.clear();
            includes.forEach(out::putIfAbsent);
            return out;
        }
        if (kind.equals("module")) {
            List<String> vp = viewPaths(d);
            Map<String, String[]> indexData = new LinkedHashMap<>();
            Map<String, String[]> formData = new LinkedHashMap<>();
            String[] which = {"index", "create", "edit", "show"};
            String[] why = {"The list: search, filters, pages, and Show / Edit / Delete", "The page to add a record",
                "The page to change a record", "The page that shows a record"};
            for (int k = 0; k < 4; k++) {
                out.put(vp.get(k), new Output(bw.modulePage(d, which[k]), why[k]));
                (k == 0 ? indexData : formData).putAll(bw.data());
            }
            out.put(controllerPath(d), new Output(moduleController(d, indexData, formData), "List, add, show, change and "
                    + "delete " + Inflector.label(Inflector.table(Json.str(d, "model", "record"))).toLowerCase()));
        } else if (kind.equals("modal")) {
            out.put(viewPath(d), new Output(bw.modal(d), "The modal component: " + BladeWriter.modalTag(d)));
            out.put(controllerPath(d), new Output(controller(d, Map.of(), true), "Checks" + (saves(d) ? " and saves" : "")
                    + " what the modal's form sends"));
        } else {
            out.put(viewPath(d), new Output(bw.page(d), "The page"));
            if (!onlyView(d)) {
                Map<String, String[]> data = new LinkedHashMap<>(bw.data());
                out.put(controllerPath(d), new Output(controller(d, data, false), "Shows the page and checks"
                        + (saves(d) ? " and saves" : "") + " what the form sends"));
            }
        }
        out.putAll(apiOut);
        includes.forEach(out::putIfAbsent);
        return out;
    }

    private static boolean saves(Map<String, Object> d) {
        return !Json.str(d, "save", "none").equals("none") && !Json.str(d, "model", "").isEmpty();
    }

    /** All the changes (normalizes {@code d} first). */
    public Result build(Map<String, Object> d, String css) {
        Result r = new Result();
        r.warnings.addAll(Design.normalize(d));
        String name = Json.str(d, "name", "");
        String kind = Design.kind(d);
        String blocked = viewBlocked(d);
        if (blocked.isEmpty() && (kind.equals("module") || kind.equals("api")) && !saves(d)) {
            blocked = "A " + (kind.equals("api") ? "JSON API" : "module") + " needs a model: in the Page tab choose \"Saves "
                    + "with an existing model\" or \"Saves in a new table\".";
        }
        String ctlPath = controllerPath(d);
        Map<String, Output> files = files(d, css);
        List<String> views = viewPaths(d);
        for (String path : files.keySet()) {
            if (!blocked.isEmpty() || views.contains(path) || path.equals(designPath(d)) || path.startsWith("docs/openapi/")
                    || !path.endsWith(".php") || path.contains("/Api/") || path.contains("/Resources/")
                    || path.contains("/Requests/") || path.startsWith("tests/")) {
                continue;
            }
            String before = p.read(path);
            if (!before.isEmpty() && !before.contains("(" + BladeWriter.MARK + name + ")")) {
                blocked = path + " already exists and was not made for this builder page: choose another "
                        + (path.startsWith("app/Http/Controllers/") ? "controller" : "design") + " name.";
            }
        }
        if (!blocked.isEmpty()) {
            r.blocked = true;
            r.message = blocked;
            return r;
        }
        if (!Json.str(d, "source_view", "").isEmpty() && !p.read(Json.str(d, "source_view", "")).isEmpty()
                && BladeWriter.madeBy(p.read(Json.str(d, "source_view", ""))).isEmpty()) {
            r.notes.add("This page was read from " + Json.str(d, "source_view", "") + " and is written again from the "
                    + "design: check the diff. Parts the builder could not read were kept as Blade code.");
        }
        if (p.layout.equals("none") && !p.exists("resources/views/layouts/app.blade.php") && !kind.equals("modal")) {
            r.changes.add(CrudGenerator.layoutChange(p, r.notes));
        }
        Map<String, Output> later = new LinkedHashMap<>();
        for (Map.Entry<String, Output> e : files.entrySet()) {
            if (e.getKey().equals(ctlPath)) {
                later.put(e.getKey(), e.getValue()); // after the models, as in the other generators
            } else {
                put(r, e.getKey(), e.getValue().text, e.getValue().why);
            }
        }
        String save = Json.str(d, "save", "none");
        if (!onlyView(d)) {
            if (save.equals("new")) {
                newTable(d, r);
            } else if (save.equals("model")) {
                checkModel(d, Json.str(d, "model", ""), r);
            }
            lineModels(d, r);
        }
        for (Map.Entry<String, Output> e : later.entrySet()) {
            put(r, e.getKey(), e.getValue().text, e.getValue().why);
        }
        if (ApiWriter.wanted(d)) {
            ApiWriter.Result api = new ApiWriter(p).at(clock).build(d);
            for (Change c : api.changes) {
                if (!c.create) {
                    r.changes.add(c);
                }
            }
            r.notes.addAll(api.notes);
        }
        if (livewire(d)) {
            r.notes.addAll(new LivewireWriter(p, "").notes(d));
        }
        if (!onlyView(d)) {
            for (String model : usedModels(d)) {
                if (!p.exists("app/Models/" + model + ".php") && r.changes.stream().noneMatch(c -> c.path.equals(
                        "app/Models/" + model + ".php"))) {
                    r.notes.add("The page uses the model " + model + ", which is not in app/Models yet.");
                }
            }
            routes(d, r);
        }
        r.url = Json.str(d, "route", "/");
        int fields = Design.fields(d).size();
        String what = kind.equals("api") ? "The JSON API \"" + Json.str(d, "title", "") + "\" at /api/"
                + ApiWriter.resource(d) + " (with " + ApiWriter.openApiPath(d) + ")" : kind.equals("module") ? "The module \"" + Json.str(d, "title", "") + "\" (list, add, show, change, "
                + "delete) at " + r.url : kind.equals("modal") ? "The modal \"" + Json.str(d, "title", "") + "\": put "
                + BladeWriter.modalTag(d) + " in any page" : "The page \"" + Json.str(d, "title", "") + "\""
                + (onlyView(d) ? " (only the view)" : " at " + r.url);
        if (livewire(d)) {
            what += " (Livewire " + new LivewireWriter(p, "").version() + ")";
        }
        r.message = what + "; " + fields + " field" + (fields == 1 ? "" : "s") + ", built from the design without AI.";
        if (kind.equals("modal") && !livewire(d)) {
            r.notes.add("Put " + BladeWriter.modalTag(d) + " in a page to show its button (" + BladeWriter.modalTag(d)
                    .replace(" />", " trigger=\"Another text\" />") + " changes the text; :trigger=\"false\" hides it and "
                    + "document.getElementById('" + BladeWriter.modalId(d) + "').showModal() opens it).");
        }
        return r;
    }

    private void put(Result r, String path, String text, String why) {
        String before = p.read(path);
        if (before.isEmpty() && !p.exists(path)) {
            r.changes.add(Change.create(path, text, why));
        } else if (!before.equals(text)) {
            r.changes.add(Change.edit(path, before, text, why));
        }
    }

    private static Set<String> usedModels(Map<String, Object> d) {
        Set<String> out = new LinkedHashSet<>();
        for (Map<String, Object> n : Design.all(d)) {
            Map<String, Object> src = Design.source(n);
            if (src != null) {
                out.add(Json.str(src, "model", ""));
            }
            if (Design.type(n).equals("table") && !Json.str(n, "model", "").isEmpty()) {
                out.add(Json.str(n, "model", ""));
            }
        }
        if (saves(d) && Json.str(d, "save", "").equals("model")) {
            out.add(Json.str(d, "model", ""));
        }
        return out;
    }

    // ---------------------------------------------------------------- controllers

    private String header(Map<String, Object> d, Set<String> uses) {
        StringBuilder b = new StringBuilder("<?php\n\nnamespace App\\Http\\Controllers;\n\n");
        uses.stream().sorted().forEach(u -> b.append("use ").append(u).append(";\n"));
        b.append("\n/**\n * Made with the Visual Builder (").append(BladeWriter.MARK).append(Json.str(d, "name", "")).append(
                "): building the page again replaces this file.\n */\nclass ").append(Json.str(d, "controller", "PageController"))
                .append(" extends Controller\n{\n");
        return b.toString();
    }

    private String flashKey() {
        return p.flashInLayout.isEmpty() ? "success" : p.flashInLayout;
    }

    private static String vars(Map<String, String[]> data, Set<String> uses, String pad) {
        StringBuilder vars = new StringBuilder();
        for (Map.Entry<String, String[]> e : data.entrySet()) {
            uses.add("App\\Models\\" + e.getValue()[1]);
            vars.append(pad).append("'").append(e.getKey()).append("' => ").append(e.getValue()[0]).append(",\n");
        }
        return vars.toString();
    }

    /** A page's controller (show + one method per form), or a modal's (only the form's method). */
    String controller(Map<String, Object> d, Map<String, String[]> data, boolean modal) {
        String name = Json.str(d, "name", "page");
        String model = Json.str(d, "model", "");
        Set<String> uses = new LinkedHashSet<>(List.of("Illuminate\\Http\\RedirectResponse", "Illuminate\\Http\\Request"));
        StringBuilder m = new StringBuilder();
        if (!modal) {
            uses.add("Illuminate\\View\\View");
            String vars = vars(data, uses, "            ");
            m.append("    /**\n     * Show the page.\n     */\n    public function show(): View\n    {\n        return view('")
                    .append(Json.str(d, "view", "")).append("'").append(vars.isEmpty() ? "" : ", [\n" + vars + "        ]")
                    .append(");\n    }\n");
        }
        List<Map<String, Object>> forms = Design.forms(d);
        for (Map<String, Object> form : forms) {
            String handler = modal ? "store" : Design.handler(d, form);
            if (modal && form != forms.get(0)) {
                break;
            }
            boolean saves = saves(d) && handler.equals("store");
            m.append(m.length() == 0 ? "" : "\n").append("    /**\n     * Check").append(saves ? " and save" : "")
                    .append(" what the form sends.\n     */\n    public function ").append(handler)
                    .append("(Request $request): RedirectResponse\n    {\n");
            m.append(validate(Design.fields(form), false, uses));
            m.append(files(Design.fields(form), false));
            List<String[]> lines = lineSaves(d, form);
            for (String[] l : lines) {
                m.append("        $").append(l[1]).append(" = $data['").append(l[0]).append("'] ?? [];\n        unset($data['")
                        .append(l[0]).append("']);\n");
            }
            if (saves) {
                uses.add("App\\Models\\" + model);
                m.append("        ").append(lines.isEmpty() ? "" : "$record = ").append(model).append("::create($data);\n");
                for (String[] l : lines) {
                    m.append("        $record->").append(l[2]).append("()->createMany($").append(l[1]).append(");\n");
                }
            } else {
                m.append("        // Save $data here, for example: Model::create($data);\n");
            }
            m.append("\n        return ").append(modal ? "back()" : "redirect()->route('" + name + "')").append("->with('")
                    .append(flashKey()).append("', '").append(BladeWriter.php(Json.str(form, "success", "Saved.")))
                    .append("');\n    }\n");
        }
        if (modal && forms.isEmpty()) {
            m.append("    public function store(Request $request): RedirectResponse\n    {\n        return back();\n    }\n");
        }
        return header(d, uses) + m + "}\n";
    }

    /** A module's resource controller. */
    String moduleController(Map<String, Object> d, Map<String, String[]> indexData, Map<String, String[]> formData) {
        String name = Json.str(d, "name", "records");
        String model = Json.str(d, "model", "Record");
        String folder = Json.str(d, "view", "records");
        Map<String, Object> l = Design.list(d);
        List<Map<String, Object>> forms = Design.forms(d);
        List<Map<String, Object>> fields = Design.fields(forms.isEmpty() ? d : forms.get(0));
        Map<String, Object> form = forms.isEmpty() ? d : forms.get(0);
        Set<String> uses = new LinkedHashSet<>(List.of("App\\Models\\" + model, "Illuminate\\Http\\RedirectResponse",
                "Illuminate\\Http\\Request", "Illuminate\\View\\View"));
        String one = Inflector.label(Inflector.snake(model)).toLowerCase();
        StringBuilder m = new StringBuilder();
        // index
        m.append("    /**\n     * The list, with search, filters and pages.\n     */\n    public function index(Request $request): View\n"
                + "    {\n        $query = ").append(model).append("::query();\n");
        List<String> search = Design.names(l.get("search"));
        if (!search.isEmpty()) {
            m.append("        if ($search = trim((string) $request->query('q'))) {\n            $query->where(function ($q) use ($search) {\n");
            for (int k = 0; k < search.size(); k++) {
                m.append("                $q->").append(k == 0 ? "where" : "orWhere").append("('").append(search.get(k))
                        .append("', 'like', '%' . $search . '%');\n");
            }
            m.append("            });\n        }\n");
        }
        for (String f : Design.names(l.get("filters"))) {
            m.append("        if ($request->filled('").append(f).append("')) {\n            $query->where('").append(f)
                    .append("', $request->query('").append(f).append("'));\n        }\n");
        }
        String sort = Json.str(l, "sort", "");
        String dir = Json.str(l, "dir", "desc");
        m.append("        $query->").append(sort.isEmpty() ? "orderBy($query->getModel()->getKeyName(), '" + dir + "')"
                : "orderBy('" + sort + "', '" + dir + "')").append(";\n\n");
        String iv = vars(indexData, uses, "            ");
        m.append("        return view('").append(folder).append(".index', [\n            'records' => $query->paginate(")
                .append(Json.num(l, "per_page", 15)).append(")->withQueryString(),\n").append(iv).append("        ]);\n    }\n");
        String fv = vars(formData, uses, "            ");
        // create
        m.append("\n    /**\n     * The page to add a ").append(one).append(".\n     */\n    public function create(): View\n    {\n")
                .append("        return view('").append(folder).append(".create'").append(fv.isEmpty() ? "" : ", [\n" + fv
                + "        ]").append(");\n    }\n");
        // store
        List<String[]> lines = lineSaves(d, form);
        m.append("\n    /**\n     * Check and save a new ").append(one).append(".\n     */\n")
                .append("    public function store(Request $request): RedirectResponse\n    {\n")
                .append(validate(fields, false, uses)).append(files(fields, false));
        for (String[] x : lines) {
            m.append("        $").append(x[1]).append(" = $data['").append(x[0]).append("'] ?? [];\n        unset($data['")
                    .append(x[0]).append("']);\n");
        }
        m.append("        ").append(lines.isEmpty() ? "" : "$record = ").append(model).append("::create($data);\n");
        for (String[] x : lines) {
            m.append("        $record->").append(x[2]).append("()->createMany($").append(x[1]).append(");\n");
        }
        m.append("\n        return redirect()->route('").append(name).append(".index')->with('").append(flashKey())
                .append("', '").append(BladeWriter.php(Character.toUpperCase(one.charAt(0)) + one.substring(1))).append(" saved.');\n    }\n");
        // show
        m.append("\n    /**\n     * Show a ").append(one).append(".\n     */\n    public function show(").append(model)
                .append(" $record): View\n    {\n        return view('").append(folder).append(".show', ['record' => $record]);\n    }\n");
        // edit
        m.append("\n    /**\n     * The page to change a ").append(one).append(".\n     */\n    public function edit(").append(model)
                .append(" $record): View\n    {\n        return view('").append(folder).append(".edit', [\n            'record' => $record,\n")
                .append(fv).append("        ]);\n    }\n");
        // update
        m.append("\n    /**\n     * Check and save the changes.\n     */\n    public function update(Request $request, ").append(model)
                .append(" $record): RedirectResponse\n    {\n").append(validate(fields, true, uses)).append(files(fields, true));
        for (Map<String, Object> f : fields) {
            if (Design.type(f).equals("password")) {
                String n = Json.str(f, "name", "");
                m.append("        if (empty($data['").append(n).append("'])) {\n            unset($data['").append(n)
                        .append("']); // empty = keep the old one\n        }\n");
            }
        }
        for (String[] x : lines) {
            m.append("        $").append(x[1]).append(" = $data['").append(x[0]).append("'] ?? [];\n        unset($data['")
                    .append(x[0]).append("']);\n");
        }
        m.append("        $record->update($data);\n");
        for (String[] x : lines) {
            m.append("        $record->").append(x[2]).append("()->delete();\n        $record->").append(x[2])
                    .append("()->createMany($").append(x[1]).append(");\n");
        }
        m.append("\n        return redirect()->route('").append(name).append(".index')->with('").append(flashKey())
                .append("', '").append(BladeWriter.php(Character.toUpperCase(one.charAt(0)) + one.substring(1))).append(" changed.');\n    }\n");
        // destroy
        m.append("\n    /**\n     * Delete a ").append(one).append(".\n     */\n    public function destroy(").append(model)
                .append(" $record): RedirectResponse\n    {\n        $record->delete();\n\n        return redirect()->route('")
                .append(name).append(".index')->with('").append(flashKey()).append("', '")
                .append(BladeWriter.php(Character.toUpperCase(one.charAt(0)) + one.substring(1))).append(" deleted.');\n    }\n");
        return header(d, uses) + m + "}\n";
    }

    private static String validate(List<Map<String, Object>> fields, boolean update, Set<String> uses) {
        StringBuilder rules = new StringBuilder();
        for (Map<String, Object> f : fields) {
            for (String[] x : rules(f, update)) {
                rules.append("            '").append(x[0]).append("' => [").append(x[1]).append("],\n");
                if (x[1].contains("Rule::")) {
                    uses.add("Illuminate\\Validation\\Rule");
                }
            }
        }
        return rules.length() == 0 ? "        $data = [];\n" : "        $data = $request->validate([\n" + rules + "        ]);\n";
    }

    /** Uploaded files: stored on the public disk; on update an empty upload keeps the old file. */
    private static String files(List<Map<String, Object>> fields, boolean update) {
        StringBuilder m = new StringBuilder();
        for (Map<String, Object> f : fields) {
            if (!Design.type(f).equals("file")) {
                continue;
            }
            String n = Json.str(f, "name", "");
            if (Json.bool(f, "multiple", false)) {
                m.append("        if ($request->hasFile('").append(n).append("')) {\n            $data['").append(n)
                        .append("'] = collect($request->file('").append(n)
                        .append("'))->map(fn ($file) => $file->store('uploads', 'public'))->all();\n        }")
                        .append(update ? " else {\n            unset($data['" + n + "']);\n        }\n" : "\n");
            } else {
                m.append("        if ($request->hasFile('").append(n).append("')) {\n            $data['").append(n)
                        .append("'] = $request->file('").append(n).append("')->store('uploads', 'public');\n        }")
                        .append(update ? " else {\n            unset($data['" + n + "']);\n        }\n" : "\n");
            }
        }
        return m.toString();
    }

    /** Line items saved in their own table: [field, variable, relation method] each. */
    private List<String[]> lineSaves(Map<String, Object> d, Map<String, Object> form) {
        List<String[]> out = new ArrayList<>();
        if (!saves(d)) {
            return out;
        }
        for (Map<String, Object> f : Design.fields(form)) {
            if (Design.type(f).equals(Design.REPEATER) && !Json.str(f, "model", "").isEmpty()) {
                String n = Json.str(f, "name", "lines");
                out.add(new String[] {n, Inflector.camel(n), relation(Json.str(f, "model", ""))});
            }
        }
        return out;
    }

    /** The parent's relation to its lines: InvoiceLine -> invoiceLines (as the CRUD generator names it). */
    static String relation(String lineModel) {
        return Inflector.camel(Inflector.plural(Inflector.snake(lineModel)));
    }

    /** The validation rules of a field: [key, PHP array items] (more for lists and line items). */
    static List<String[]> rules(Map<String, Object> f) {
        return rules(f, false);
    }

    static List<String[]> rules(Map<String, Object> f, boolean update) {
        String t = Design.type(f);
        String name = Json.str(f, "name", "");
        boolean req = Json.bool(f, "required", false) && !(update && (t.equals("file") || t.equals("password")));
        List<String> r = new ArrayList<>();
        String each = null;
        r.add(req ? "'required'" : "'nullable'");
        Map<String, Object> src = Design.source(f);
        String in = in(f, src);
        switch (t) {
            case Design.REPEATER: {
                r.add("'array'");
                int min = Json.num(f, "min_rows", 0);
                if (min > 0 && req) {
                    r.add("'min:" + min + "'");
                }
                r.add("'max:" + Json.num(f, "max_rows", 50) + "'");
                List<String[]> out = new ArrayList<>();
                out.add(new String[] {name, String.join(", ", r)});
                for (Map<String, Object> c : Design.children(f)) {
                    for (String[] x : rules(c, false)) {
                        out.add(new String[] {name + ".*." + x[0], x[1]});
                    }
                }
                return out;
            }
            case "email": r.add("'email'"); r.add("'max:" + max(f, 255) + "'"); break;
            case "url": r.add("'url'"); r.add("'max:" + max(f, 255) + "'"); break;
            case "number": {
                String step = Json.str(f, "step", "");
                r.add(step.contains(".") ? "'numeric'" : "'integer'");
                String min = Json.str(f, "min", "");
                String mx = Json.str(f, "max", "");
                if (min.matches("-?[0-9.]+")) {
                    r.add("'min:" + min + "'");
                }
                if (mx.matches("-?[0-9.]+")) {
                    r.add("'max:" + mx + "'");
                }
                break;
            }
            case "date": case "datetime": r.add("'date'"); break;
            case "time": r.add("'date_format:H:i'"); break;
            case "password": r.add("'string'"); r.add("'min:8'"); break;
            case "textarea": case "notes": r.add("'string'"); if (max(f, 0) > 0) {
                    r.add("'max:" + max(f, 0) + "'");
                }
                break;
            case "select": case "radio": if (in != null) {
                    r.add(in);
                }
                break;
            case "multiselect": case "checkboxes": r.add("'array'"); each = in; break;
            case "checkbox": case "toggle": r.set(0, req ? "'accepted'" : "'nullable'"); r.add("'boolean'"); break;
            case "file":
                if (Json.bool(f, "multiple", false)) {
                    r.add("'array'");
                    each = "'file', 'max:10240'";
                } else {
                    r.add("'file'");
                    r.add("'max:10240'");
                }
                break;
            case "color": r.add("'string'"); r.add("'max:7'"); break;
            default: r.add("'string'"); r.add("'max:" + max(f, 255) + "'");
        }
        for (String x : Json.str(f, "rules", "").split("\\|")) {
            String y = x.strip();
            if (!y.isEmpty() && y.matches("[A-Za-z_]+(:[^']*)?") && !r.contains("'" + y + "'")) {
                r.add("'" + y + "'");
            }
        }
        List<String[]> out = new ArrayList<>();
        out.add(new String[] {name, String.join(", ", r)});
        if (each != null) {
            out.add(new String[] {name + ".*", each});
        }
        return out;
    }

    private static int max(Map<String, Object> f, int def) {
        int m = Json.num(f, "maxlength", 0);
        return m > 0 ? m : def;
    }

    /** Rule::in([...]) of the options, or 'exists:table,column' of the model, or null. */
    private static String in(Map<String, Object> f, Map<String, Object> src) {
        if (src != null) {
            return "'exists:" + Inflector.table(Json.str(src, "model", "")) + "," + Json.str(src, "value", "id") + "'";
        }
        List<Map<String, Object>> opts = Design.options(f);
        if (opts.isEmpty()) {
            return null;
        }
        List<String> vs = new ArrayList<>();
        for (Map<String, Object> o : opts) {
            vs.add("'" + BladeWriter.php(Json.str(o, "value", "")) + "'");
        }
        return "Rule::in([" + String.join(", ", vs) + "])";
    }

    // ---------------------------------------------------------------- tables

    /** A table column for a builder field. */
    static EntitySpec.Field column(Map<String, Object> f) {
        EntitySpec.Field c = new EntitySpec.Field();
        c.name = Json.str(f, "name", "");
        String t = Design.type(f);
        Map<String, Object> src = Design.source(f);
        switch (t) {
            case "email": c.type = "email"; break;
            case "url": c.type = "url"; break;
            case "number": c.type = Json.str(f, "step", "").contains(".") ? "decimal" : "integer"; break;
            case "date": c.type = "date"; break;
            case "datetime": c.type = "datetime"; break;
            case "time": c.type = "time"; break;
            case "textarea": case "notes": c.type = "text"; break;
            case "checkbox": case "toggle": c.type = "boolean"; break;
            case "multiselect": case "checkboxes": case Design.REPEATER: c.type = "json"; break;
            case "file": c.type = Json.bool(f, "multiple", false) ? "json" : "string"; break;
            case "select": case "radio":
                if (src != null) {
                    c.type = "foreign";
                    c.references = Inflector.table(Json.str(src, "model", ""));
                    c.refModel = Json.str(src, "model", "");
                    c.refColumn = Json.str(src, "value", "id");
                } else if (!Design.options(f).isEmpty()) {
                    c.type = "enum";
                    for (Map<String, Object> o : Design.options(f)) {
                        c.options.add(Json.str(o, "value", ""));
                    }
                } else {
                    c.type = "string";
                }
                break;
            default: c.type = "string";
        }
        c.required = Json.bool(f, "required", false) && !t.equals("checkbox") && !t.equals("toggle")
                && !t.equals(Design.REPEATER);
        c.nullable = !c.required && !c.type.equals("boolean");
        if (c.type.equals("boolean")) {
            c.defaultValue = "false";
        }
        int ml = Json.num(f, "maxlength", 0);
        if (ml > 0 && c.type.matches("string|email|url")) {
            c.length = ml;
        }
        return c;
    }

    /** The columns of a new table for the fields of the first form (line items with a line model left out). */
    static EntitySpec spec(Map<String, Object> d) {
        EntitySpec s = new EntitySpec();
        s.model = Json.str(d, "model", "");
        s.table = Json.str(d, "table", Inflector.table(s.model));
        List<Map<String, Object>> forms = Design.forms(d);
        for (Map<String, Object> f : Design.fields(forms.isEmpty() ? d : forms.get(0))) {
            if (Design.type(f).equals(Design.REPEATER) && !Json.str(f, "model", "").isEmpty()) {
                continue;
            }
            s.fields.add(column(f));
        }
        return s;
    }

    private void newTable(Map<String, Object> d, Result r) {
        EntitySpec s = spec(d);
        if (s.fields.isEmpty()) {
            r.notes.add("The form has no fields, so no table was made.");
            return;
        }
        if (p.exists("app/Models/" + s.model + ".php")) {
            r.notes.add("app/Models/" + s.model + ".php already exists: choose \"Saves with an existing model\" to use it, or "
                    + "another model name. No migration or model was made.");
            return;
        }
        CrudGenerator g = new CrudGenerator(p, s).at(clock);
        for (Change c : g.generate()) {
            if (c.path.startsWith("database/migrations/") || c.path.equals("app/Models/" + s.model + ".php")
                    || c.path.equals("database/factories/" + s.model + "Factory.php")) {
                r.changes.add(c);
            }
        }
        r.notes.add("After applying: run php artisan migrate in a terminal to make the table " + s.table + ".");
    }

    /** Line items with a line model: its table and model, and the parent's hasMany relation. */
    private void lineModels(Map<String, Object> d, Result r) {
        if (!saves(d)) {
            return;
        }
        String parent = Json.str(d, "model", "");
        String parentTable = Json.str(d, "save", "").equals("new") ? Json.str(d, "table", Inflector.table(parent))
                : Inflector.table(parent);
        List<Map<String, Object>> forms = Design.forms(d);
        int k = 1;
        for (Map<String, Object> f : Design.fields(forms.isEmpty() ? d : forms.get(0))) {
            String lm = Json.str(f, "model", "");
            if (!Design.type(f).equals(Design.REPEATER) || lm.isEmpty()) {
                if (Design.type(f).equals(Design.REPEATER) && Json.str(d, "save", "").equals("model")) {
                    r.notes.add("The line items '" + Json.str(f, "name", "") + "' are saved as a list in one column: the "
                            + parent + " model must cast it ('" + Json.str(f, "name", "") + "' => 'array'), or give the "
                            + "line items a line model.");
                }
                continue;
            }
            String fk = Inflector.snake(parent) + "_id";
            String rel = relation(lm);
            if (p.exists("app/Models/" + lm + ".php")) {
                r.notes.add("The line model " + lm + " already exists: it must have " + fk + " and the fields of the lines.");
            } else {
                EntitySpec s = new EntitySpec();
                s.model = lm;
                s.table = Inflector.table(lm);
                EntitySpec.Field key = new EntitySpec.Field();
                key.name = fk;
                key.type = "foreign";
                key.references = parentTable;
                key.refModel = parent;
                key.required = true;
                s.fields.add(key);
                for (Map<String, Object> c : Design.children(f)) {
                    s.fields.add(column(c));
                }
                CrudGenerator g = new CrudGenerator(p, s).at(clock.plusSeconds(k++));
                for (Change c : g.generate()) {
                    if (c.path.startsWith("database/migrations/") || c.path.equals("app/Models/" + lm + ".php")
                            || c.path.equals("app/Models/" + parent + ".php")) {
                        r.changes.add(c);
                    }
                }
                r.notes.add("The lines of '" + Json.str(f, "name", "") + "' are saved in the table " + s.table + " ("
                        + lm + ", with " + fk + ").");
            }
            // the parent's relation, when the parent model is new here (an existing one got it from the generator)
            for (int i = 0; i < r.changes.size(); i++) {
                Change c = r.changes.get(i);
                if (c.path.equals("app/Models/" + parent + ".php") && c.create && !c.after.contains("function " + rel + "(")) {
                    r.changes.set(i, Change.create(c.path, hasMany(c.after, lm, rel), c.why));
                }
            }
            String existing = p.read("app/Models/" + parent + ".php");
            if (!existing.isEmpty() && !existing.contains("function " + rel + "(") && r.changes.stream().noneMatch(c -> c.path
                    .equals("app/Models/" + parent + ".php"))) {
                r.changes.add(Change.edit("app/Models/" + parent + ".php", existing, hasMany(existing, lm, rel), "The " + rel
                        + "() relation on " + parent));
            }
        }
    }

    static String hasMany(String model, String lineModel, String rel) {
        int end = model.lastIndexOf('}');
        if (end < 0) {
            return model;
        }
        String m = "\n    /**\n     * The lines (" + lineModel + ").\n     *\n     * @return HasMany<" + lineModel + ", $this>\n"
                + "     */\n    public function " + rel + "(): HasMany\n    {\n        return $this->hasMany(" + lineModel
                + "::class);\n    }\n";
        return CrudGenerator.withUse(model.substring(0, end).stripTrailing() + "\n" + m + "}\n",
                "Illuminate\\Database\\Eloquent\\Relations\\HasMany");
    }

    private void checkModel(Map<String, Object> d, String model, Result r) {
        String path = "app/Models/" + model + ".php";
        String text = p.read(path);
        if (text.isEmpty()) {
            r.notes.add(path + " was not found: the form saves with " + model + "::create(), so make the model first (or "
                    + "choose \"Saves in a new table\").");
            return;
        }
        if (Pattern.compile("\\$guarded\\s*=\\s*\\[\\s*\\]").matcher(text).find()) {
            return;
        }
        List<String> missing = new ArrayList<>();
        List<Map<String, Object>> forms = Design.forms(d);
        for (Map<String, Object> f : Design.fields(forms.isEmpty() ? d : forms.get(0))) {
            String n = Json.str(f, "name", "");
            if (Design.type(f).equals(Design.REPEATER) && !Json.str(f, "model", "").isEmpty()) {
                continue;
            }
            if (!text.contains("'" + n + "'") && !text.contains("\"" + n + "\"")) {
                missing.add(n);
            }
        }
        if (!missing.isEmpty()) {
            r.notes.add(model + " does not list " + String.join(", ", missing) + " in $fillable: add them, or "
                    + model + "::create() leaves them out.");
        }
    }

    // ---------------------------------------------------------------- routes

    String routeLines(Map<String, Object> d) {
        if (Design.kind(d).equals("api")) {
            return "";
        }
        if (livewire(d)) {
            return new LivewireWriter(p, "").routeLines(d);
        }
        String ctl = Json.str(d, "controller", "");
        String name = Json.str(d, "name", "");
        String url = Json.str(d, "route", "/");
        String mw = p.auth ? "->middleware('auth')" : "";
        StringBuilder lines = new StringBuilder();
        switch (Design.kind(d)) {
            case "module": {
                String path = url.replaceAll("^/", "");
                String last = path.substring(path.lastIndexOf('/') + 1);
                lines.append("Route::resource('").append(path).append("', ").append(ctl).append("::class)->names('")
                        .append(name).append("')->parameters(['").append(last).append("' => 'record'])").append(mw).append(";\n");
                break;
            }
            case "modal":
                lines.append("Route::post('").append(url).append("', [").append(ctl).append("::class, 'store'])").append(mw)
                        .append("->name('").append(name).append(".store');\n");
                break;
            default:
                lines.append("Route::get('").append(url).append("', [").append(ctl).append("::class, 'show'])").append(mw)
                        .append("->name('").append(name).append("');\n");
                for (Map<String, Object> form : Design.forms(d)) {
                    String h = Design.handler(d, form);
                    lines.append("Route::post('").append(url).append(h.equals("store") ? "" : "/" + h).append("', [")
                            .append(ctl).append("::class, '").append(h).append("'])").append(mw).append("->name('")
                            .append(name).append(".").append(h).append("');\n");
                }
        }
        return lines.toString();
    }

    private void routes(Map<String, Object> d, Result r) {
        String path = "routes/web.php";
        String before = p.read(path);
        String ctl = Json.str(d, "controller", "");
        String name = Json.str(d, "name", "");
        String lines = routeLines(d);
        if (lines.isEmpty()) {
            return;
        }
        if (before.isEmpty()) {
            r.notes.add("routes/web.php was not found: add these routes yourself:\n" + lines);
            return;
        }
        String start = "// Visual Builder: " + name + "\n";
        String block = start + lines;
        String after;
        int at = before.indexOf(start);
        if (at >= 0) {
            int end = at + start.length();
            while (end < before.length()) {
                int nl = before.indexOf('\n', end);
                String line = before.substring(end, nl < 0 ? before.length() : nl);
                if (!line.startsWith("Route::") || !line.contains(ctl + "::class") && !line.contains("->name('" + name)) {
                    break;
                }
                end = nl < 0 ? before.length() : nl + 1;
            }
            after = before.substring(0, at) + block + before.substring(end);
        } else {
            if (before.contains(ctl + "::class")) {
                r.notes.add("routes/web.php already uses " + ctl + ": check its routes match:\n" + lines);
                return;
            }
            after = before.stripTrailing() + "\n\n" + block;
        }
        if (lines.contains(ctl + "::class")) {
            after = CrudGenerator.withUse(after, "App\\Http\\Controllers\\" + ctl);
        }
        if (!after.equals(before)) {
            r.changes.add(Change.edit(path, before, after, "The routes of the page"));
        }
    }
}
