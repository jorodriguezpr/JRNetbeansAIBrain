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
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.microrepair.jrnetbeansaibrain.core.Json;
import net.microrepair.jrnetbeansaibrain.core.expert.CrudGenerator;
import net.microrepair.jrnetbeansaibrain.core.expert.Inflector;
import net.microrepair.jrnetbeansaibrain.core.expert.LaravelProfile;

/**
 * Livewire output of a design (Livewire 3, or 2 when the project has it): a component class and its view, and for
 * pages and modules a page that shows the component (Route::view). The form's values live in one array property,
 * {@code $form}, so no field name can clash with Livewire's own names; uploads are properties of their own. No AI.
 */
public final class LivewireWriter {

    private final LaravelProfile p;
    private final String css;
    private final int version;

    public LivewireWriter(LaravelProfile p, String css) {
        this.p = p;
        this.css = css;
        this.version = version(p);
    }

    /** The Livewire major version of the project: 3 (also when it is not installed yet) or 2. */
    public static int version(LaravelProfile p) {
        Matcher m = Pattern.compile("\"name\":\\s*\"livewire/livewire\",\\s*\"version\":\\s*\"v?(\\d+)").matcher(
                p.read("composer.lock"));
        if (m.find()) {
            return Integer.parseInt(m.group(1)) <= 2 ? 2 : 3;
        }
        m = Pattern.compile("\"livewire/livewire\"\\s*:\\s*\"[^\\d\"]*(\\d+)").matcher(p.read("composer.json"));
        return m.find() && Integer.parseInt(m.group(1)) <= 2 ? 2 : 3;
    }

    public static boolean installed(LaravelProfile p) {
        return p.read("composer.json").contains("\"livewire/livewire\"");
    }

    public int version() {
        return version;
    }

    public static String className(Map<String, Object> d) {
        String c = Inflector.studly(Json.str(d, "name", "page").replace('-', '_'));
        return Character.isDigit(c.charAt(0)) ? "Page" + c : c;
    }

    public String classPath(Map<String, Object> d) {
        return (version == 2 ? "app/Http/Livewire/" : "app/Livewire/") + className(d) + ".php";
    }

    public static String viewPath(Map<String, Object> d) {
        return "resources/views/livewire/" + Json.str(d, "name", "page") + ".blade.php";
    }

    /** The page that shows the component (pages and modules). */
    public static String hostPath(Map<String, Object> d) {
        return "resources/views/" + Json.str(d, "view", "pages.page").replace('.', '/')
                + (Design.kind(d).equals("module") ? "/index" : "") + ".blade.php";
    }

    public static String tag(Map<String, Object> d) {
        return "<livewire:" + Json.str(d, "name", "page") + " />";
    }

    /** The files in order: the component's view, the class, and the page that shows it. */
    public Map<String, PageWriter.Output> files(Map<String, Object> d) {
        Map<String, PageWriter.Output> out = new LinkedHashMap<>();
        BladeWriter bw = new BladeWriter(p, css).livewire(version);
        String kind = Design.kind(d);
        String view;
        switch (kind) {
            case "module": view = bw.livewireModule(d); break;
            case "modal": view = bw.livewireModal(d); break;
            default: view = bw.livewirePage(d);
        }
        Map<String, String[]> data = new LinkedHashMap<>(bw.data());
        out.put(viewPath(d), new PageWriter.Output(view, "The Livewire component's view"));
        out.put(classPath(d), new PageWriter.Output(component(d, data), "The Livewire component: "
                + (kind.equals("module") ? "list, search, filters, sorting, add, change and delete" : "checks"
                + (saves(d) ? " and saves" : "") + " the form")));
        if (!kind.equals("modal")) {
            String host = "{{-- Made with the Visual Builder (" + BladeWriter.MARK + Json.str(d, "name", "") + "). --}}\n"
                    + CrudGenerator.wrapPage(p, Json.str(d, "title", ""), tag(d) + "\n");
            out.put(hostPath(d), new PageWriter.Output(host, "The page that shows the component"));
        }
        return out;
    }

    /** The route of the page that shows the component ("" for a modal). */
    public String routeLines(Map<String, Object> d) {
        if (Design.kind(d).equals("modal")) {
            return "";
        }
        String view = Json.str(d, "view", "pages.page") + (Design.kind(d).equals("module") ? ".index" : "");
        return "Route::view('" + Json.str(d, "route", "/") + "', '" + view + "')" + (p.auth ? "->middleware('auth')" : "")
                + "->name('" + Json.str(d, "name", "") + "');\n";
    }

    /** What the developer must know (Livewire missing, Livewire 2 layout tags). */
    public List<String> notes(Map<String, Object> d) {
        List<String> n = new ArrayList<>();
        if (!installed(p)) {
            n.add("Livewire is not in this project yet: run composer require livewire/livewire in a terminal.");
        } else if (version == 2) {
            String layout = p.read("resources/views/layouts/app.blade.php");
            if (!layout.contains("@livewireScripts") && !layout.contains("<livewire:scripts")) {
                n.add("Livewire 2 needs @livewireStyles in the <head> and @livewireScripts before </body> of your layout.");
            }
            if (!Design.all(d).stream().filter(x -> Design.type(x).equals("tabs")).toList().isEmpty()) {
                n.add("The tabs use Alpine.js (it comes with Livewire 3; with Livewire 2 add Alpine to the layout).");
            }
        }
        if (Design.kind(d).equals("modal")) {
            n.add("Put " + tag(d) + " in any page to show the button and the modal.");
        }
        if (Design.forms(d).size() > 1) {
            n.add("A Livewire component saves its first form; the other forms call the same save().");
        }
        if (Json.bool(d, "has_files", false) || Design.fields(d).stream().anyMatch(f -> Design.type(f).equals("file"))) {
            n.add("Uploaded files go to storage/app/public/uploads: run php artisan storage:link once to show them.");
        }
        return n;
    }

    private static boolean saves(Map<String, Object> d) {
        return !Json.str(d, "save", "none").equals("none") && !Json.str(d, "model", "").isEmpty();
    }

    // ---------------------------------------------------------------- the class

    private List<Map<String, Object>> fields(Map<String, Object> d) {
        List<Map<String, Object>> forms = Design.forms(d);
        return Design.fields(forms.isEmpty() ? d : forms.get(0));
    }

    /** PHP value of a field's start value. */
    private static String start(Map<String, Object> f) {
        String t = Design.type(f);
        String def = Json.str(f, "default", "");
        switch (t) {
            case "checkbox": case "toggle": return def.matches("(?i)1|true|yes|on") ? "true" : "false";
            case "multiselect": case "checkboxes": return "[]";
            case Design.REPEATER: {
                int min = Json.num(f, "min_rows", 1);
                List<String> rows = new ArrayList<>();
                for (int k = 0; k < min; k++) {
                    rows.add(line(f));
                }
                return "[" + String.join(", ", rows) + "]";
            }
            default: return "'" + BladeWriter.php(def) + "'";
        }
    }

    /** An empty line of line items. */
    private static String line(Map<String, Object> rep) {
        List<String> kv = new ArrayList<>();
        for (Map<String, Object> c : Design.children(rep)) {
            kv.add("'" + Json.str(c, "name", "") + "' => " + start(c));
        }
        return "[" + String.join(", ", kv) + "]";
    }

    private static String rulesArray(List<Map<String, Object>> fields, boolean update, Set<String> uses, String pad) {
        StringBuilder b = new StringBuilder();
        for (Map<String, Object> f : fields) {
            boolean file = Design.type(f).equals("file");
            String prefix = file ? "" : "form.";
            for (String[] x : PageWriter.rules(f, update)) {
                String key = file ? BladeWriter.upload(Json.str(f, "name", "")) + x[0].substring(Json.str(f, "name", "")
                        .length()) : prefix + x[0];
                b.append(pad).append("'").append(key).append("' => [").append(x[1]).append("],\n");
                if (x[1].contains("Rule::")) {
                    uses.add("Illuminate\\Validation\\Rule");
                }
            }
        }
        return b.toString();
    }

    private String component(Map<String, Object> d, Map<String, String[]> data) {
        String kind = Design.kind(d);
        String model = Json.str(d, "model", "");
        boolean module = kind.equals("module");
        boolean saves = saves(d);
        List<Map<String, Object>> fields = fields(d);
        Set<String> uses = new LinkedHashSet<>();
        uses.add("Livewire\\Component");
        List<String> traits = new ArrayList<>();
        List<String> uploads = new ArrayList<>();
        List<Map<String, Object>> reps = new ArrayList<>();
        for (Map<String, Object> f : fields) {
            if (Design.type(f).equals("file")) {
                uploads.add(BladeWriter.upload(Json.str(f, "name", "")));
            }
            if (Design.type(f).equals(Design.REPEATER)) {
                reps.add(f);
            }
        }
        if (!uploads.isEmpty()) {
            uses.add("Livewire\\WithFileUploads");
            traits.add("WithFileUploads");
        }
        if (module) {
            uses.add("Livewire\\WithPagination");
            traits.add("WithPagination");
        }
        if (saves || module) {
            uses.add("App\\Models\\" + model);
        }
        StringBuilder b = new StringBuilder();
        if (!traits.isEmpty()) {
            b.append("    use ").append(String.join(", ", traits)).append(";\n\n");
        }
        if (module && css.equals("bootstrap")) {
            b.append("    protected $paginationTheme = 'bootstrap';\n\n");
        }
        b.append("    /** The form's values. */\n    public array $form = [];\n");
        for (String u : uploads) {
            b.append("\n    public $").append(u).append(" = null;\n");
        }
        if (module) {
            Map<String, Object> l = Design.list(d);
            String sort = Json.str(l, "sort", "");
            b.append("\n    public string $search = '';\n\n    public array $filters = [];\n\n    public string $sortField = '")
                    .append(sort).append("';\n\n    public string $sortDir = '").append(Json.str(l, "dir", "desc"))
                    .append("';\n\n    public bool $showForm = false;\n\n    /** The key of the record being changed (null = a new one). */\n"
                            + "    public $editingId = null;\n");
        }
        if (kind.equals("modal")) {
            b.append("\n    public bool $open = false;\n");
        }
        // mount and blank
        b.append("\n    public function mount(): void\n    {\n        $this->form = $this->blank();\n    }\n");
        b.append("\n    /** The form when empty. */\n    protected function blank(): array\n    {\n        return [\n");
        for (Map<String, Object> f : fields) {
            if (!Design.type(f).equals("file")) {
                b.append("            '").append(Json.str(f, "name", "")).append("' => ").append(start(f)).append(",\n");
            }
        }
        b.append("        ];\n    }\n");
        // rules
        b.append("\n    protected function rules(): array\n    {\n");
        if (module) {
            b.append("        if ($this->editingId !== null) {\n            return [\n")
                    .append(rulesArray(fields, true, uses, "                ")).append("            ];\n        }\n\n");
        }
        b.append("        return [\n").append(rulesArray(fields, false, uses, "            ")).append("        ];\n    }\n");
        b.append("\n    protected function validationAttributes(): array\n    {\n        return [\n");
        for (Map<String, Object> f : fields) {
            String n = Json.str(f, "name", "");
            String key = Design.type(f).equals("file") ? BladeWriter.upload(n) : "form." + n;
            b.append("            '").append(key).append("' => '").append(BladeWriter.php(Json.str(f, "label", n)
                    .toLowerCase())).append("',\n");
            if (Design.type(f).equals(Design.REPEATER)) {
                for (Map<String, Object> c : Design.children(f)) {
                    b.append("            'form.").append(n).append(".*.").append(Json.str(c, "name", "")).append("' => '")
                            .append(BladeWriter.php(Json.str(c, "label", "").toLowerCase())).append("',\n");
                }
            }
        }
        b.append("        ];\n    }\n");
        // module: list actions
        if (module) {
            b.append("\n    public function updatingSearch(): void\n    {\n        $this->resetPage();\n    }\n")
                    .append("\n    public function updatingFilters(): void\n    {\n        $this->resetPage();\n    }\n")
                    .append("\n    public function sortBy(string $field): void\n    {\n")
                    .append("        $this->sortDir = $this->sortField === $field && $this->sortDir === 'asc' ? 'desc' : 'asc';\n")
                    .append("        $this->sortField = $field;\n    }\n")
                    .append("\n    public function create(): void\n    {\n        $this->resetValidation();\n")
                    .append("        $this->form = $this->blank();\n        $this->editingId = null;\n        $this->showForm = true;\n    }\n");
            b.append("\n    public function edit(string $id): void\n    {\n        $this->resetValidation();\n        $record = ")
                    .append(model).append("::findOrFail($id);\n        $this->editingId = $record->getKey();\n        $this->form = $this->blank();\n")
                    .append("        foreach (array_keys($this->form) as $key) {\n            if ($record->getAttribute($key) !== null) {\n")
                    .append("                $this->form[$key] = $record->getAttribute($key);\n            }\n        }\n");
            for (Map<String, Object> f : fields) {
                String t = Design.type(f);
                String n = Json.str(f, "name", "");
                String fmt = t.equals("date") ? "Y-m-d" : t.equals("datetime") ? "Y-m-d\\\\TH:i" : t.equals("time") ? "H:i" : "";
                if (!fmt.isEmpty()) {
                    b.append("        $this->form['").append(n).append("'] = $record->").append(n)
                            .append(" ? \\Illuminate\\Support\\Carbon::parse($record->").append(n).append(")->format('").append(fmt)
                            .append("') : '';\n");
                }
                if (t.equals("password")) {
                    b.append("        $this->form['").append(n).append("'] = '';\n");
                }
                if (t.equals(Design.REPEATER) && !Json.str(f, "model", "").isEmpty()) {
                    List<String> keys = new ArrayList<>();
                    for (Map<String, Object> c : Design.children(f)) {
                        keys.add("'" + Json.str(c, "name", "") + "'");
                    }
                    b.append("        $this->form['").append(n).append("'] = $record->").append(PageWriter.relation(Json.str(f,
                            "model", ""))).append("()->get()->map(fn ($line) => $line->only([").append(String.join(", ", keys))
                            .append("]))->all();\n");
                }
            }
            b.append("        $this->showForm = true;\n    }\n");
            b.append("\n    public function cancel(): void\n    {\n        $this->showForm = false;\n    }\n");
            b.append("\n    public function delete(string $id): void\n    {\n        ").append(model)
                    .append("::findOrFail($id)->delete();\n        session()->flash('success', 'Deleted.');\n    }\n");
        }
        // save
        b.append("\n    public function save(): void\n    {\n        $valid = $this->validate();\n        $data = $this->clean($valid['form'] ?? []);\n");
        for (Map<String, Object> f : fields) {
            String t = Design.type(f);
            String n = Json.str(f, "name", "");
            if (t.equals("file")) {
                String u = BladeWriter.upload(n);
                if (Json.bool(f, "multiple", false)) {
                    b.append("        if ($this->").append(u).append(") {\n            $data['").append(n).append("'] = collect($this->")
                            .append(u).append(")->map(fn ($file) => $file->store('uploads', 'public'))->all();\n        }\n");
                } else {
                    b.append("        if ($this->").append(u).append(") {\n            $data['").append(n).append("'] = $this->")
                            .append(u).append("->store('uploads', 'public');\n        }\n");
                }
            }
            if (t.equals("password") && module) {
                b.append("        if (empty($data['").append(n).append("'])) {\n            unset($data['").append(n)
                        .append("']); // empty = keep the old one\n        }\n");
            }
        }
        List<String[]> lines = new ArrayList<>();
        if (saves || module) {
            for (Map<String, Object> f : reps) {
                if (!Json.str(f, "model", "").isEmpty()) {
                    String n = Json.str(f, "name", "");
                    lines.add(new String[] {n, Inflector.camel(n), PageWriter.relation(Json.str(f, "model", ""))});
                    b.append("        $").append(Inflector.camel(n)).append(" = $data['").append(n).append("'] ?? [];\n        unset($data['")
                            .append(n).append("']);\n");
                }
            }
        }
        if (module) {
            b.append("\n        if ($this->editingId !== null) {\n            $record = ").append(model)
                    .append("::findOrFail($this->editingId);\n            $record->update($data);\n");
            for (String[] x : lines) {
                b.append("            $record->").append(x[2]).append("()->delete();\n");
            }
            b.append("        } else {\n            $record = ").append(model).append("::create($data);\n        }\n");
            for (String[] x : lines) {
                b.append("        $record->").append(x[2]).append("()->createMany($").append(x[1]).append(");\n");
            }
            b.append("\n        session()->flash('success', $this->editingId !== null ? 'Changed.' : 'Saved.');\n")
                    .append("        $this->showForm = false;\n");
        } else {
            if (saves) {
                b.append("        ").append(lines.isEmpty() ? "" : "$record = ").append(model).append("::create($data);\n");
                for (String[] x : lines) {
                    b.append("        $record->").append(x[2]).append("()->createMany($").append(x[1]).append(");\n");
                }
            } else {
                b.append("        // Save $data here, for example: Model::create($data);\n");
            }
            List<Map<String, Object>> forms = Design.forms(d);
            String msg = forms.isEmpty() ? "Saved." : Json.str(forms.get(0), "success", "Saved.");
            b.append("\n        session()->flash('success', '").append(BladeWriter.php(msg)).append("');\n");
            if (kind.equals("modal")) {
                b.append("        $this->open = false;\n");
            }
        }
        b.append("        $this->form = $this->blank();\n");
        if (!uploads.isEmpty()) {
            b.append("        $this->reset(").append(String.join(", ", uploads.stream().map(u -> "'" + u + "'").toList()))
                    .append(");\n");
        }
        b.append("    }\n");
        b.append("\n    /** Empty texts become null, as a form request does (Livewire sends them as \\\"\\\"). */\n")
                .append("    protected function clean(array $data): array\n    {\n")
                .append("        return array_map(fn ($value) => is_array($value) ? $this->clean($value) : ($value === '' ? null : $value), $data);\n")
                .append("    }\n");
        // line items
        if (!reps.isEmpty()) {
            b.append("\n    public function addLine(string $field): void\n    {\n        $empty = [\n");
            for (Map<String, Object> f : reps) {
                b.append("            '").append(Json.str(f, "name", "")).append("' => ").append(line(f)).append(",\n");
            }
            b.append("        ];\n        $this->form[$field][] = $empty[$field] ?? [];\n    }\n");
            b.append("\n    public function removeLine(string $field, int $index): void\n    {\n        unset($this->form[$field][$index]);\n")
                    .append("        $this->form[$field] = array_values($this->form[$field]);\n    }\n");
        }
        // render
        StringBuilder vars = new StringBuilder();
        for (Map.Entry<String, String[]> e : data.entrySet()) {
            uses.add("App\\Models\\" + e.getValue()[1]);
            vars.append("            '").append(e.getKey()).append("' => ").append(e.getValue()[0]).append(",\n");
        }
        String view = "livewire." + Json.str(d, "name", "page");
        b.append("\n    public function render()\n    {\n");
        if (module) {
            Map<String, Object> l = Design.list(d);
            b.append("        $query = ").append(model).append("::query();\n");
            List<String> search = Design.names(l.get("search"));
            if (!search.isEmpty()) {
                b.append("        if ($search = trim($this->search)) {\n            $query->where(function ($q) use ($search) {\n");
                for (int k = 0; k < search.size(); k++) {
                    b.append("                $q->").append(k == 0 ? "where" : "orWhere").append("('").append(search.get(k))
                            .append("', 'like', '%' . $search . '%');\n");
                }
                b.append("            });\n        }\n");
            }
            List<String> filters = Design.names(l.get("filters"));
            if (!filters.isEmpty()) {
                b.append("        foreach (['").append(String.join("', '", filters)).append("'] as $filter) {\n")
                        .append("            if (($this->filters[$filter] ?? '') !== '') {\n")
                        .append("                $query->where($filter, $this->filters[$filter]);\n            }\n        }\n");
            }
            List<String> cols = Design.names(l.get("columns"));
            String allowed = cols.isEmpty() ? "" : "'" + String.join("', '", cols) + "'";
            b.append("        $sort = in_array($this->sortField, [").append(allowed)
                    .append("], true) ? $this->sortField : $query->getModel()->getKeyName();\n")
                    .append("        $query->orderBy($sort, $this->sortDir === 'asc' ? 'asc' : 'desc');\n\n");
            vars.insert(0, "            'records' => $query->paginate(" + Json.num(l, "per_page", 15) + "),\n");
        }
        b.append("        return view('").append(view).append("'").append(vars.length() == 0 ? "" : ", [\n" + vars + "        ]")
                .append(");\n    }\n");
        StringBuilder head = new StringBuilder("<?php\n\nnamespace ").append(version == 2 ? "App\\Http\\Livewire" : "App\\Livewire")
                .append(";\n\n");
        uses.stream().sorted().forEach(u -> head.append("use ").append(u).append(";\n"));
        head.append("\n/**\n * Made with the Visual Builder (").append(BladeWriter.MARK).append(Json.str(d, "name", ""))
                .append("): building the page again replaces this file.\n */\nclass ").append(className(d))
                .append(" extends Component\n{\n");
        return head + b.toString() + "}\n";
    }
}
