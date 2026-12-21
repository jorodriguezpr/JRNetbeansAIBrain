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

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * More generators for an existing model, without an AI: a relationship on both sides (with the foreign key and the
 * select of the form), search / filters / sorting / CSV export on its list page, a policy with permissions (Spatie
 * roles when the project uses them), a factory and a seeder from its table, and feature tests for its controller.
 * Every generator gives changes to accept one by one; files are never overwritten.
 */
public final class Generators {

    /** What a generator did. */
    public static final class Result {
        public final String message;
        public final List<Change> changes = new ArrayList<>();
        public final List<String> notes = new ArrayList<>();
        public boolean migration;
        public boolean tests;

        Result(String message) {
            this.message = message;
        }
    }

    private final LaravelProfile p;
    private final LaravelIndex idx;
    private LocalDateTime clock = LocalDateTime.now();

    public Generators(LaravelProfile p) {
        this.p = p;
        this.idx = LaravelIndex.of(p);
    }

    Generators at(LocalDateTime t) {
        this.clock = t;
        return this;
    }

    /** The models of the project (for the dialog). */
    public List<String> models() {
        return new ArrayList<>(idx.models.keySet());
    }

    // ---------------------------------------------------------------- a model's columns

    /** The model's table as an entity (columns from the migrations or the database), or null. */
    EntitySpec specOf(String model) {
        LaravelIndex.Model m = idx.models.get(model);
        String table = m != null ? m.table : Inflector.table(model);
        Map<String, String> cols = null;
        for (Map.Entry<String, Map<String, String>> e : p.tables.entrySet()) {
            if (e.getKey().equalsIgnoreCase(table) || e.getKey().replaceFirst("^.*\\.", "").equalsIgnoreCase(table)) {
                cols = e.getValue();
                table = e.getKey();
            }
        }
        if (cols == null) {
            return null;
        }
        EntitySpec s = new EntitySpec();
        s.model = model;
        s.table = table;
        if (!Inflector.table(model).equals(table)) {
            s.routeBase = Inflector.table(model);
        }
        String pk = "id";
        for (Map.Entry<String, String> c : cols.entrySet()) {
            String n = c.getKey();
            String t = c.getValue();
            if (t.equals("id") || t.equals("increments") || t.equals("bigIncrements")) {
                pk = n;
                continue;
            }
            if (n.equals("created_at") || n.equals("updated_at") || n.equals("deleted_at") || n.equals("remember_token")
                    || n.equals("email_verified_at") || n.equals("password") || t.equals("binary")) {
                continue;
            }
            EntitySpec.Field f = new EntitySpec.Field();
            f.name = n;
            f.type = switch (t) {
                case "foreignId", "foreignIdFor", "unsignedBigInteger" -> n.endsWith("_id") ? "foreign" : "integer";
                case "text", "longText", "mediumText", "tinyText" -> "text";
                case "integer", "unsignedInteger", "smallInteger", "tinyInteger", "mediumInteger", "bigInteger" -> "integer";
                case "decimal", "float", "double", "unsignedDecimal" -> "decimal";
                case "boolean" -> "boolean";
                case "date" -> "date";
                case "dateTime", "dateTimeTz", "timestamp", "timestampTz" -> "datetime";
                case "time" -> "time";
                case "json", "jsonb" -> "json";
                case "uuid", "foreignUuid" -> "uuid";
                case "enum" -> "string";
                default -> n.toLowerCase(Locale.ROOT).contains("email") ? "email" : "string";
            };
            if (f.isForeign()) {
                f.references = Inflector.plural(n.replaceFirst("_id$", ""));
                LaravelIndex.Model other = idx.modelOfTable(f.references);
                if (other != null) {
                    f.refModel = other.name;
                }
            }
            s.fields.add(f);
        }
        s.primaryKey = pk;
        s.timestamps = cols.containsKey("created_at");
        return s;
    }

    private String modelFile(String model) {
        LaravelIndex.Model m = idx.models.get(model);
        return m != null ? m.file : "app/Models/" + model + ".php";
    }

    /** A model name from a word of a request: "invoices", "Invoice", "facturas" -> the model, or "". */
    public String modelNamed(String word) {
        String w = word.strip();
        for (String m : idx.models.keySet()) {
            if (m.equalsIgnoreCase(w) || Inflector.table(m).equalsIgnoreCase(w) || m.equalsIgnoreCase(Inflector.model(w))) {
                return m;
            }
        }
        return "";
    }

    // ---------------------------------------------------------------- relationships

    private static final Pattern BELONGS = Pattern.compile("(?iu)\\b(\\w+)\\s+(?:belongs?\\s+to|pertenece\\s+a|"
            + "pertenecen\\s+a)\\s+(?:an?\\s+|una?\\s+)?(\\w+)");
    private static final Pattern HAS_MANY = Pattern.compile("(?iu)\\b(\\w+)\\s+(?:has\\s+many|tiene\\s+muchos?|"
            + "tiene\\s+varios?|tiene\\s+varias?)\\s+(\\w+)");

    /** "Invoice belongs to Customer" / "Customer has many invoices": {child, parent}, or null. */
    public String[] relationIn(String request) {
        Matcher b = BELONGS.matcher(request);
        if (b.find()) {
            String c = modelNamed(b.group(1));
            String pa = modelNamed(b.group(2));
            if (!c.isEmpty() && !pa.isEmpty()) {
                return new String[] {c, pa};
            }
        }
        Matcher h = HAS_MANY.matcher(request);
        if (h.find()) {
            String pa = modelNamed(h.group(1));
            String c = modelNamed(h.group(2));
            if (!c.isEmpty() && !pa.isEmpty()) {
                return new String[] {c, pa};
            }
        }
        return null;
    }

    /** {@code child} belongs to {@code parent}: the foreign key (when missing), belongsTo, hasMany, the select. */
    public Result relationship(String child, String parent) {
        EntitySpec cs = specOf(child);
        LaravelIndex.Model pm = idx.models.get(parent);
        if (cs == null || pm == null) {
            return new Result("**Laravel expert** - " + (cs == null ? "the table of " + child : "the model " + parent)
                    + " was not found, so the relationship was not made.");
        }
        String fk = Inflector.snake(parent) + "_id";
        List<Change> changes = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        boolean hasColumn = cs.field(fk) != null;
        StringBuilder m = new StringBuilder("**Laravel expert** - **" + child + "** belongs to **" + parent + "** ("
                + parent + " has many " + Inflector.plural(Inflector.snake(child)).replace('_', ' ') + "):\n\n");
        if (!hasColumn) {
            EntitySpec s = new EntitySpec();
            s.model = child;
            s.table = cs.table;
            EntitySpec.Field f = new EntitySpec.Field();
            f.name = fk;
            f.type = "foreign";
            f.references = pm.table;
            f.refModel = parent;
            f.nullable = true;
            s.fields.add(f);
            FieldAdder a = new FieldAdder(p, s).at(clock);
            changes.addAll(a.generate());
            notes.addAll(a.notes);
            m.append("- a new column `").append(fk).append("` in `").append(cs.table).append("` (optional, so the rows that "
                    + "exist keep working), with the belongsTo relation, the rules and a select in the form\n");
        } else {
            String file = modelFile(child);
            String before = p.read(file);
            String rel = Inflector.camel(Inflector.snake(parent));
            if (!before.isEmpty() && !before.contains("function " + rel + "(")) {
                String method = "    /**\n     * The " + Inflector.label(Inflector.snake(parent)).toLowerCase(Locale.ROOT) + " of this "
                        + Inflector.label(Inflector.snake(child)).toLowerCase(Locale.ROOT) + ".\n     *\n     * @return BelongsTo<"
                        + parent + ", $this>\n     */\n    public function " + rel + "(): BelongsTo\n    {\n"
                        + "        return $this->belongsTo(" + parent + "::class);\n    }\n";
                String after = CrudGenerator.withUse(PhpEdit.addMember(before, method),
                        "Illuminate\\Database\\Eloquent\\Relations\\BelongsTo");
                changes.add(Change.edit(file, before, after, "The " + rel + "() relation on " + child));
            }
            m.append("- `").append(fk).append("` already exists: only the relation methods are added\n");
        }
        // the other side
        String file = pm.file;
        String before = p.read(file);
        String method = Inflector.camel(Inflector.plural(Inflector.snake(child)));
        if (!before.isEmpty() && !before.contains("function " + method + "(")) {
            String body = "    /**\n     * The " + Inflector.label(Inflector.plural(Inflector.snake(child))).toLowerCase(Locale.ROOT)
                    + " of this " + Inflector.label(Inflector.snake(parent)).toLowerCase(Locale.ROOT) + ".\n     *\n"
                    + "     * @return HasMany<" + child + ", $this>\n     */\n    public function " + method
                    + "(): HasMany\n    {\n        return $this->hasMany(" + child + "::class);\n    }\n";
            String after = CrudGenerator.withUse(PhpEdit.addMember(before, body), "Illuminate\\Database\\Eloquent\\Relations\\HasMany");
            changes.add(Change.edit(file, before, after, "The " + method + "() relation on " + parent));
            m.append("- `").append(method).append("()` (hasMany) on ").append(parent).append('\n');
        }
        Result r = new Result(m.append("\n").append(changes.size()).append(" files; each one is shown for you to accept:")
                .toString());
        r.changes.addAll(changes);
        r.notes.addAll(notes);
        r.migration = !hasColumn;
        r.tests = true;
        return r;
    }

    // ---------------------------------------------------------------- search, filters, sorting, CSV export

    /** The list page of a model gets a search box, filters, sortable columns and a CSV export. */
    public Result listTools(String model) {
        EntitySpec s = specOf(model);
        String ctlFile = "app/Http/Controllers/" + model + "Controller.php";
        String ctl = p.read(ctlFile);
        if (s == null || ctl.isEmpty()) {
            return new Result("**Laravel expert** - " + (s == null ? "the table of " + model : ctlFile) + " was not found.");
        }
        Result r = new Result("");
        List<String> searchCols = new ArrayList<>();
        List<String> filterCols = new ArrayList<>();
        List<String> sortCols = new ArrayList<>();
        for (EntitySpec.Field f : s.fields) {
            switch (f.type) {
                case "string", "email", "text", "url" -> searchCols.add(f.name);
                case "boolean", "foreign" -> filterCols.add(f.name);
                default -> {
                }
            }
            if (!f.type.equals("text") && !f.type.equals("json")) {
                sortCols.add(f.name);
            }
        }
        if (s.timestamps) {
            sortCols.add("created_at");
        }
        // the model: scopes
        String mf = modelFile(model);
        String mb = p.read(mf);
        if (mb.contains("function scopeSearch(")) {
            return new Result("**Laravel expert** - " + model + " already has a search scope (scopeSearch), so nothing was "
                    + "added.");
        }
        StringBuilder scopes = new StringBuilder();
        scopes.append("    /**\n     * Rows whose text columns contain the words searched (the list page's search box).\n")
                .append("     */\n    public function scopeSearch(Builder $query, ?string $term): Builder\n    {\n")
                .append("        $term = trim((string) $term);\n        if ($term === '') {\n            return $query;\n        }\n\n")
                .append("        return $query->where(function (Builder $q) use ($term) {\n");
        for (int i = 0; i < searchCols.size(); i++) {
            scopes.append("            $q->").append(i == 0 ? "where" : "orWhere").append("('").append(searchCols.get(i))
                    .append("', 'like', '%'.$term.'%');\n");
        }
        if (searchCols.isEmpty()) {
            scopes.append("            $q->where('").append(s.primaryKey).append("', $term);\n");
        }
        scopes.append("        });\n    }\n\n");
        scopes.append("    /**\n     * Rows that match the filters of the list page.\n     *\n     * @param  array<string, mixed>  $filters\n")
                .append("     */\n    public function scopeFilter(Builder $query, array $filters): Builder\n    {\n")
                .append("        foreach (").append(phpList(filterCols)).append(" as $column) {\n")
                .append("            if (isset($filters[$column]) && $filters[$column] !== '') {\n")
                .append("                $query->where($column, $filters[$column]);\n            }\n        }\n\n")
                .append("        return $query;\n    }\n\n");
        scopes.append("    /**\n     * The list page's sorting: only the columns allowed here.\n     */\n")
                .append("    public function scopeSort(Builder $query, ?string $column, ?string $direction): Builder\n    {\n")
                .append("        $allowed = ").append(phpList(sortCols)).append(";\n")
                .append("        if (! in_array($column, $allowed, true)) {\n            return $query->")
                .append(s.timestamps ? "latest()" : "orderByDesc('" + s.primaryKey + "')").append(";\n        }\n\n")
                .append("        return $query->orderBy($column, $direction === 'desc' ? 'desc' : 'asc');\n    }\n");
        String ma = CrudGenerator.withUse(PhpEdit.addMember(mb, scopes.toString()), "Illuminate\\Database\\Eloquent\\Builder");
        r.changes.add(Change.edit(mf, mb, ma, "Search, filter and sort scopes on " + model));
        // the controller: index uses them, and an export
        Matcher idxM = Pattern.compile("public function index\\(([^)]*)\\)(\\s*:\\s*\\w+)?\\s*\\{").matcher(ctl);
        if (!idxM.find()) {
            r.notes.add(ctlFile + " has no index() method: use the scopes yourself, e.g. " + model
                    + "::query()->search($request->query('q'))->filter($request->only(...))->sort(...).");
            return finish(r, model, s);
        }
        int bodyStart = idxM.end();
        int bodyEnd = PhpEdit.closing(ctl, bodyStart - 1);
        String body = ctl.substring(bodyStart, bodyEnd);
        String chain = "->search($request->query('q'))\n            ->filter($request->only(" + phpList(filterCols)
                + "))\n            ->sort($request->query('sort'), $request->query('direction'))";
        String newBody = body;
        Matcher q = Pattern.compile(Pattern.quote(model) + "::query\\(\\)").matcher(body);
        Matcher latest = Pattern.compile(Pattern.quote(model) + "::(latest\\(\\)|orderBy(?:Desc)?\\([^)]*\\))").matcher(body);
        Matcher all = Pattern.compile(Pattern.quote(model) + "::(all|get)\\(\\)").matcher(body);
        Matcher pag = Pattern.compile(Pattern.quote(model) + "::paginate\\(").matcher(body);
        if (q.find()) {
            newBody = body.substring(0, q.end()) + "\n            " + chain + body.substring(q.end());
            newBody = newBody.replaceFirst("\\n(\\s*)->latest\\(\\)", "").replaceFirst("\\n(\\s*)->orderByDesc\\('"
                    + Pattern.quote(s.primaryKey) + "'\\)", "");
        } else if (latest.find()) {
            newBody = body.substring(0, latest.start()) + model + "::query()\n            " + chain + body.substring(latest.end());
        } else if (pag.find()) {
            newBody = body.substring(0, pag.start()) + model + "::query()\n            " + chain + "\n            ->paginate("
                    + body.substring(pag.end());
        } else if (all.find()) {
            newBody = body.substring(0, all.start()) + model + "::query()\n            " + chain + "\n            ->paginate(15)"
                    + body.substring(all.end());
            r.notes.add("index() used " + model + "::" + all.group(1) + "(); it now pages the rows (15 a page): the list view "
                    + "can show {{ $...->links() }}.");
        } else {
            r.notes.add("index() of " + ctlFile + " does not start a " + model + " query the expert can read; add "
                    + "->search(...)->filter(...)->sort(...) to it yourself.");
        }
        newBody = newBody.replaceFirst("->paginate\\((\\d*)\\)(?!->withQueryString)", "->paginate($1)->withQueryString()");
        String params = idxM.group(1).strip();
        String sig = "public function index(" + (params.contains("Request") ? params : (params.isEmpty() ? "" : params + ", ")
                + "Request $request") + ")" + (idxM.group(2) == null ? "" : idxM.group(2)) + "\n    {";
        String ctlAfter = ctl.substring(0, idxM.start()) + sig + newBody + ctl.substring(bodyEnd);
        ctlAfter = CrudGenerator.withUse(ctlAfter, "Illuminate\\Http\\Request");
        // export
        String v = s.variable();
        StringBuilder head = new StringBuilder();
        StringBuilder row = new StringBuilder();
        List<EntitySpec.Field> exported = new ArrayList<>();
        for (EntitySpec.Field f : s.fields) {
            if (!f.type.equals("json")) {
                exported.add(f);
            }
        }
        head.append("'").append(s.primaryKey).append("'");
        row.append("$").append(v).append("->").append(s.primaryKey);
        for (EntitySpec.Field f : exported) {
            head.append(", '").append(Inflector.label(f.name)).append("'");
            row.append(", $").append(v).append("->").append(f.name).append(f.type.matches("date|datetime") ? "?->format('Y-m-d"
                    + (f.type.equals("datetime") ? " H:i" : "") + "')" : "");
        }
        String export = "    /**\n     * The rows of the list (with its search, filters and sorting) as a CSV file.\n     */\n"
                + "    public function export(Request $request): StreamedResponse\n    {\n"
                + "        $query = " + model + "::query()\n            " + chain + ";\n\n"
                + "        return response()->streamDownload(function () use ($query) {\n"
                + "            $out = fopen('php://output', 'w');\n"
                + "            fputcsv($out, [" + head + "]);\n"
                + "            $query->chunk(500, function ($rows) use ($out) {\n"
                + "                foreach ($rows as $" + v + ") {\n"
                + "                    fputcsv($out, [" + row + "]);\n                }\n            });\n"
                + "            fclose($out);\n        }, '" + s.routeName() + "-'.now()->format('Y-m-d').'.csv', ['Content-Type' => 'text/csv']);\n"
                + "    }\n";
        if (!ctlAfter.contains("function export(")) {
            ctlAfter = CrudGenerator.withUse(PhpEdit.addMember(ctlAfter, export), "Symfony\\Component\\HttpFoundation\\StreamedResponse");
        }
        r.changes.add(Change.edit(ctlFile, ctl, ctlAfter, "index() searches, filters and sorts; export() gives the CSV"));
        // the route, before the resource so /x/export is not taken by show
        String routes = p.read("routes/web.php");
        String route = "Route::get('" + s.routeName() + "/export', [" + model + "Controller::class, 'export'])->name('"
                + s.routeName() + ".export')" + (p.auth ? "->middleware('auth')" : "") + ";";
        Matcher res = Pattern.compile("(?m)^([ \\t]*)Route::resource\\(\\s*['\"]" + Pattern.quote(s.routeName()) + "['\"]").matcher(routes);
        if (!routes.contains(s.routeName() + ".export")) {
            String ra = res.find() ? routes.substring(0, res.start()) + res.group(1) + route + "\n" + routes.substring(res.start())
                    : CrudGenerator.withUse(routes, "App\\Http\\Controllers\\" + model + "Controller").stripTrailing() + "\n\n" + route + "\n";
            r.changes.add(Change.edit("routes/web.php", routes, ra, "The CSV export route"));
        }
        // the list view
        String view = "resources/views/" + s.viewFolder() + "/index.blade.php";
        String vb = p.read(view);
        if (!vb.isEmpty() && !vb.contains("name=\"q\"")) {
            Ui ui = Ui.of(p.css);
            StringBuilder form = new StringBuilder();
            form.append("<form method=\"GET\" action=\"{{ route('").append(s.routeName()).append(".index') }}\"")
                    .append(Ui.cls(ui.buttons)).append(">\n")
                    .append("    <input type=\"search\" name=\"q\" value=\"{{ request('q') }}\" placeholder=\"{{ __('Search') }}\"")
                    .append(Ui.cls(ui.input)).append(">\n");
            for (String fc : filterCols) {
                EntitySpec.Field f = s.field(fc);
                if (f.type.equals("boolean")) {
                    form.append("    <select name=\"").append(fc).append("\"").append(Ui.cls(ui.select)).append(">\n")
                            .append("        <option value=\"\">").append(Inflector.label(fc)).append(": {{ __('All') }}</option>\n")
                            .append("        <option value=\"1\" @selected(request('").append(fc).append("') === '1')>{{ __('Yes') }}</option>\n")
                            .append("        <option value=\"0\" @selected(request('").append(fc).append("') === '0')>{{ __('No') }}</option>\n")
                            .append("    </select>\n");
                }
            }
            form.append("    <button type=\"submit\"").append(Ui.cls(ui.secondary)).append(">{{ __('Search') }}</button>\n")
                    .append("    <a href=\"{{ route('").append(s.routeName()).append(".export', request()->query()) }}\"")
                    .append(Ui.cls(ui.link)).append(">{{ __('Export CSV') }}</a>\n</form>\n");
            int at = vb.indexOf("@if ($");
            if (at < 0) {
                at = vb.indexOf("<table");
            }
            String va = vb;
            if (at >= 0) {
                int ls = vb.lastIndexOf('\n', at) + 1;
                String ind = vb.substring(ls, at).replaceAll("\\S.*", "");
                va = vb.substring(0, ls) + CrudGenerator.indent(form.toString(), ind.length()) + "\n" + vb.substring(ls);
            }
            // sortable headers: a header with a column's label becomes a link
            for (String sc : sortCols) {
                String label = Inflector.label(sc);
                Matcher th = Pattern.compile("(<th\\b[^>]*>)\\s*" + Pattern.quote(CrudGenerator.esc(label)) + "\\s*(</th>)").matcher(va);
                if (th.find()) {
                    va = va.substring(0, th.start()) + th.group(1) + "<a href=\"{{ request()->fullUrlWithQuery(['sort' => '" + sc
                            + "', 'direction' => request('sort') === '" + sc + "' && request('direction') !== 'desc' ? 'desc' : 'asc']) }}\">"
                            + CrudGenerator.esc(label) + "</a>" + th.group(2) + va.substring(th.end());
                }
            }
            if (!va.equals(vb)) {
                r.changes.add(Change.edit(view, vb, va, "The search box, filters, sortable headers and the export link"));
            }
        }
        return finish(r, model, s);
    }

    private Result finish(Result r, String model, EntitySpec s) {
        Result out = new Result("**Laravel expert** - the " + Inflector.label(s.tableLabel()).toLowerCase(Locale.ROOT)
                + " list of **" + model + "** gets a search box, filters, sortable columns and a CSV export (the export "
                + "uses the same search and filters). " + r.changes.size() + " files; each one is shown for you to accept:");
        out.changes.addAll(r.changes);
        out.notes.addAll(r.notes);
        out.tests = true;
        return out;
    }

    private static String phpList(List<String> items) {
        List<String> q = new ArrayList<>();
        items.forEach(i -> q.add("'" + i + "'"));
        return "[" + String.join(", ", q) + "]";
    }

    // ---------------------------------------------------------------- policy and permissions

    /** True when the project uses spatie/laravel-permission (roles and permissions in the database). */
    public boolean spatie() {
        return p.read("composer.json").contains("spatie/laravel-permission");
    }

    /** A policy for the model, the controller asks it before each action, and the permissions (Spatie). */
    public Result policy(String model) {
        EntitySpec s = specOf(model);
        String path = "app/Policies/" + model + "Policy.php";
        if (p.exists(path)) {
            return new Result("**Laravel expert** - " + path + " already exists, so nothing was changed.");
        }
        boolean spatie = spatie();
        boolean owner = s != null && s.field("user_id") != null;
        String v = Inflector.camel(model);
        String things = s == null ? Inflector.table(model) : s.routeName().replace('-', ' ');
        Map<String, String[]> abilities = new LinkedHashMap<>();
        abilities.put("viewAny", new String[] {"view " + things, "See the list"});
        abilities.put("view", new String[] {"view " + things, "See one " + Inflector.label(Inflector.snake(model)).toLowerCase(Locale.ROOT)});
        abilities.put("create", new String[] {"create " + things, "Create new ones"});
        abilities.put("update", new String[] {"edit " + things, "Change one"});
        abilities.put("delete", new String[] {"delete " + things, "Delete one"});
        StringBuilder b = new StringBuilder("<?php\n\nnamespace App\\Policies;\n\nuse App\\Models\\" + model + ";\nuse App\\Models\\User;\n\n"
                + "class " + model + "Policy\n{\n");
        for (Map.Entry<String, String[]> a : abilities.entrySet()) {
            boolean one = !a.getKey().equals("viewAny") && !a.getKey().equals("create");
            String check;
            if (spatie) {
                check = "$user->can('" + a.getValue()[0] + "')";
            } else if (owner && one && !a.getKey().equals("view")) {
                check = "$user->id === $" + v + "->user_id";
            } else {
                check = "true";
            }
            b.append("    /**\n     * ").append(a.getValue()[1]).append(".\n     */\n    public function ").append(a.getKey())
                    .append("(User $user").append(one ? ", " + model + " $" + v : "").append("): bool\n    {\n        return ")
                    .append(check).append(";\n    }\n\n");
        }
        Result r = new Result("");
        r.changes.add(Change.create(path, b.toString().stripTrailing() + "\n}\n", "Who may do what with " + model));
        // the controller asks the policy
        String ctlFile = "app/Http/Controllers/" + model + "Controller.php";
        String ctl = p.read(ctlFile);
        if (!ctl.isEmpty()) {
            boolean thisAuthorize = !p.modern() || p.controllerAuthorizes;
            String after = ctl;
            String[][] map = {{"index", "viewAny", ""}, {"create", "create", ""}, {"store", "create", ""}, {"show", "view", "1"},
                {"edit", "update", "1"}, {"update", "update", "1"}, {"destroy", "delete", "1"}};
            int added = 0;
            for (String[] mm : map) {
                Matcher me = Pattern.compile("public function " + mm[0] + "\\(([^)]*)\\)[^{]*\\{").matcher(after);
                if (!me.find()) {
                    continue;
                }
                int close = PhpEdit.closing(after, me.end() - 1);
                String body = after.substring(me.end(), close);
                if (body.contains("authorize(")) {
                    continue;
                }
                Matcher var = Pattern.compile(Pattern.quote(model) + "\\s+\\$(\\w+)").matcher(me.group(1));
                String arg = mm[2].isEmpty() ? model + "::class" : var.find() ? "$" + var.group(1) : model + "::class";
                String line = (thisAuthorize ? "$this->authorize('" : "Gate::authorize('") + mm[1] + "', " + arg + ");";
                after = after.substring(0, me.end()) + "\n        " + line + "\n" + (body.startsWith("\n\n") ? body.substring(1)
                        : body.startsWith("\n") ? "\n" + body.substring(1) : body) + after.substring(close);
                added++;
            }
            if (added > 0) {
                if (!thisAuthorize) {
                    after = CrudGenerator.withUse(after, "Illuminate\\Support\\Facades\\Gate");
                }
                r.changes.add(Change.edit(ctlFile, ctl, after, "The controller asks the policy before each action"));
            }
        }
        if (spatie) {
            String seeder = "database/seeders/" + model + "PermissionSeeder.php";
            StringBuilder perms = new StringBuilder();
            for (String[] a : new LinkedHashMap<>(abilities).values()) {
                if (perms.indexOf("'" + a[0] + "'") < 0) {
                    perms.append("            '").append(a[0]).append("',\n");
                }
            }
            r.changes.add(Change.create(seeder, "<?php\n\nnamespace Database\\Seeders;\n\nuse Illuminate\\Database\\Seeder;\n"
                    + "use Spatie\\Permission\\Models\\Permission;\nuse Spatie\\Permission\\Models\\Role;\nuse Spatie\\Permission\\PermissionRegistrar;\n\n"
                    + "class " + model + "PermissionSeeder extends Seeder\n{\n    public function run(): void\n    {\n"
                    + "        app()[PermissionRegistrar::class]->forgetCachedPermissions();\n\n"
                    + "        foreach ([\n" + perms + "        ] as $name) {\n"
                    + "            Permission::firstOrCreate(['name' => $name, 'guard_name' => 'web']);\n        }\n\n"
                    + "        // the admin role gets them all\n"
                    + "        Role::where('name', 'admin')->first()?->givePermissionTo([\n" + perms + "        ]);\n    }\n}\n",
                    "The permissions of " + model + " (Spatie)"));
            r.notes.add("Run `php artisan db:seed --class=" + model + "PermissionSeeder` to create the permissions, then give "
                    + "them to roles (the admin role gets them all).");
        } else if (!owner) {
            r.notes.add("The project does not use roles (spatie/laravel-permission) and " + model + " has no user_id, so every "
                    + "logged-in user may do everything: change the true values in " + path + " to your rule.");
        }
        r.notes.add("In the views, show the buttons only to who may use them: @can('update', $" + v + ") ... @endcan.");
        Result out = new Result("**Laravel expert** - a policy for **" + model + "**" + (spatie ? " with permissions (Spatie: "
                + String.join(", ", abilities.values().stream().map(a -> "`" + a[0] + "`").distinct().toList()) + ")"
                : owner ? " (only the user who owns a row may change or delete it)" : "") + "; the controller asks it before "
                + "each action (a 403 page when not allowed). Laravel finds App\\Policies\\" + model + "Policy by its name. "
                + r.changes.size() + " files; each one is shown for you to accept:");
        out.changes.addAll(r.changes);
        out.notes.addAll(r.notes);
        out.tests = true;
        return out;
    }

    // ---------------------------------------------------------------- factory and seeder

    public Result factoryAndSeeder(String model, int count) {
        EntitySpec s = specOf(model);
        if (s == null) {
            return new Result("**Laravel expert** - the table of " + model + " was not found (no migration creates it).");
        }
        Result r = new Result("");
        String factory = "database/factories/" + model + "Factory.php";
        CrudGenerator g = new CrudGenerator(p, s);
        if (!p.exists(factory)) {
            Set<String> uses = new TreeSet<>(List.of("Illuminate\\Database\\Eloquent\\Factories\\Factory"));
            StringBuilder defs = new StringBuilder();
            for (EntitySpec.Field f : s.fields) {
                String v = g.fake(f, uses);
                if (v != null) {
                    defs.append("            '").append(f.name).append("' => ").append(v).append(",\n");
                }
            }
            r.changes.add(Change.create(factory, "<?php\n\nnamespace Database\\Factories;\n\n" + CrudGenerator.useLines(uses)
                    + "\n/**\n * @extends Factory<\\App\\Models\\" + model + ">\n */\nclass " + model + "Factory extends Factory\n{\n"
                    + "    /**\n     * Define the model's default state.\n     *\n     * @return array<string, mixed>\n     */\n"
                    + "    public function definition(): array\n    {\n        return [\n" + defs + "        ];\n    }\n}\n",
                    "Test data for " + model));
            r.notes.addAll(g.notes);
        }
        String mf = modelFile(model);
        String mb = p.read(mf);
        if (!mb.isEmpty() && !mb.contains("HasFactory")) {
            String ma = mb.replaceFirst("(class\\s+" + Pattern.quote(model) + "\\b[^{]*\\{\\n)", "$1    use HasFactory;\n\n");
            ma = CrudGenerator.withUse(ma, "Illuminate\\Database\\Eloquent\\Factories\\HasFactory");
            r.changes.add(Change.edit(mf, mb, ma, model + " uses its factory"));
        }
        String seeder = "database/seeders/" + model + "Seeder.php";
        if (!p.exists(seeder)) {
            r.changes.add(Change.create(seeder, "<?php\n\nnamespace Database\\Seeders;\n\nuse App\\Models\\" + model + ";\n"
                    + "use Illuminate\\Database\\Seeder;\n\nclass " + model + "Seeder extends Seeder\n{\n"
                    + "    public function run(): void\n    {\n        " + model + "::factory()->count(" + count + ")->create();\n"
                    + "    }\n}\n", count + " sample rows of " + model));
        }
        String ds = p.read("database/seeders/DatabaseSeeder.php");
        Matcher run = Pattern.compile("public function run\\(\\)[^{]*\\{").matcher(ds);
        if (!ds.isEmpty() && !ds.contains(model + "Seeder::class") && run.find()) {
            int close = PhpEdit.closing(ds, run.end() - 1);
            String da = ds.substring(0, close).stripTrailing() + "\n\n        $this->call(" + model + "Seeder::class);\n    "
                    + ds.substring(close);
            r.changes.add(Change.edit("database/seeders/DatabaseSeeder.php", ds, da, "php artisan db:seed runs it"));
        }
        Result out = new Result("**Laravel expert** - a factory and a seeder for **" + model + "** (" + count + " rows from "
                + "the columns of `" + s.table + "`). Run `php artisan db:seed --class=" + model + "Seeder`. "
                + r.changes.size() + " files; each one is shown for you to accept:");
        out.changes.addAll(r.changes);
        out.notes.addAll(r.notes);
        return out;
    }

    // ---------------------------------------------------------------- feature tests for a controller

    /** Feature tests for the routes of an existing controller (pages or API), from its validation rules. */
    public Result controllerTests(String model) {
        String ctlName = model + "Controller";
        List<String[]> routes = new ArrayList<>(); // {name, action}
        for (Map.Entry<String, LaravelIndex.Loc> e : idx.routes.entrySet()) {
            String a = idx.actionOf(e.getKey());
            if (a.startsWith(ctlName + "@")) {
                routes.add(new String[] {e.getKey(), a.substring(ctlName.length() + 1)});
            }
        }
        List<String> order = List.of("index", "create", "store", "show", "edit", "update", "destroy");
        routes.sort((x, y) -> Integer.compare(order.indexOf(x[1]) < 0 ? 99 : order.indexOf(x[1]),
                order.indexOf(y[1]) < 0 ? 99 : order.indexOf(y[1])));
        if (routes.isEmpty()) {
            return new Result("**Laravel expert** - no named route of the project goes to " + ctlName + ", so no tests were "
                    + "written.");
        }
        EntitySpec s = specOf(model);
        String path = "tests/Feature/" + model + "ControllerTest.php";
        if (p.exists(path)) {
            return new Result("**Laravel expert** - " + path + " already exists, so nothing was changed.");
        }
        boolean factory = p.exists("database/factories/" + model + "Factory.php");
        boolean api = routes.stream().allMatch(r -> !r[1].equals("create") && !r[1].equals("edit"))
                && p.read("app/Http/Controllers/" + ctlName + ".php").contains("Resource");
        String v = Inflector.camel(model);
        List<String> required = requiredFields(model);
        boolean auth = p.auth && p.userFactory;
        List<String[]> tests = new ArrayList<>();
        for (String[] r : routes) {
            String name = r[0];
            boolean one = r[1].matches("show|edit|update|destroy");
            String make = one ? "$" + v + " = " + model + "::factory()->create();\n\n" : "";
            String arg = one ? ", $" + v : "";
            switch (r[1]) {
                case "index", "create", "show", "edit" -> tests.add(new String[] {"opens_" + name.replace('.', '_').replace('-', '_'),
                    make + "$this->get" + (api ? "Json" : "") + "(route('" + name + "'" + arg + "))->assertOk();"});
                case "store" -> {
                    if (factory) {
                        tests.add(new String[] {"stores_a_" + Inflector.snake(model), "$data = " + model + "::factory()->make()->toArray();\n\n"
                            + "$this->post" + (api ? "Json" : "") + "(route('" + name + "'), $data)\n    ->assertSessionHasNoErrors();\n\n"
                            + "$this->assertDatabaseCount('" + (s == null ? Inflector.table(model) : s.table) + "', 1);"});
                    }
                    if (!required.isEmpty()) {
                        tests.add(new String[] {"store_needs_the_required_fields", "$this->post" + (api ? "Json" : "") + "(route('"
                            + name + "'), [])\n    ->" + (api ? "assertJsonValidationErrors" : "assertSessionHasErrors") + "(["
                            + String.join(", ", required.stream().map(f -> "'" + f + "'").toList()) + "]);"});
                    }
                }
                case "update" -> {
                    if (factory) {
                        tests.add(new String[] {"updates_a_" + Inflector.snake(model), make + "$data = " + model
                            + "::factory()->make()->toArray();\n\n$this->put" + (api ? "Json" : "") + "(route('" + name + "'" + arg
                            + "), $data)\n    ->assertSessionHasNoErrors();"});
                    }
                }
                case "destroy" -> tests.add(new String[] {"deletes_a_" + Inflector.snake(model), make + "$this->delete"
                    + (api ? "Json" : "") + "(route('" + name + "'" + arg + "));\n\n$this->assertModelMissing($" + v + ");"});
                default -> {
                }
            }
        }
        boolean needsFactory = tests.stream().anyMatch(t -> t[1].contains("::factory()"));
        StringBuilder b = new StringBuilder("<?php\n\n");
        if (p.pest) {
            b.append("use App\\Models\\").append(model).append(";\n").append(auth ? "use App\\Models\\User;\n" : "")
                    .append("use Illuminate\\Foundation\\Testing\\RefreshDatabase;\n\nuses(RefreshDatabase::class);\n\n")
                    .append("beforeEach(function () {\n").append(api ? "" : "    $this->withoutVite();\n")
                    .append(auth ? "    $this->actingAs(User::factory()->create());\n" : "").append("});\n");
            for (String[] t : tests) {
                b.append("\nit('").append(t[0].replace('_', ' ')).append("', function () {\n")
                        .append(CrudGenerator.indent(t[1], 4)).append("});\n");
            }
        } else {
            b.append("namespace Tests\\Feature;\n\nuse App\\Models\\").append(model).append(";\n")
                    .append(auth ? "use App\\Models\\User;\n" : "")
                    .append("use Illuminate\\Foundation\\Testing\\RefreshDatabase;\nuse Tests\\TestCase;\n\nclass ")
                    .append(model).append("ControllerTest extends TestCase\n{\n    use RefreshDatabase;\n\n")
                    .append("    protected function setUp(): void\n    {\n        parent::setUp();\n")
                    .append(api ? "" : "        $this->withoutVite();\n")
                    .append(auth ? "        $this->actingAs(User::factory()->create());\n" : "").append("    }\n");
            for (String[] t : tests) {
                b.append("\n    public function test_").append(t[0]).append("(): void\n    {\n")
                        .append(CrudGenerator.indent(t[1], 8)).append("    }\n");
            }
            b.append("}\n");
        }
        Result out = new Result("**Laravel expert** - " + tests.size() + " feature tests for **" + ctlName + "** (its "
                + routes.size() + " named routes" + (required.isEmpty() ? "" : "; required fields from its validation: "
                + String.join(", ", required)) + ").");
        out.changes.add(Change.create(path, b.toString(), "Feature tests of " + ctlName));
        if (needsFactory && !factory) {
            out.notes.add(model + " has no factory, so the tests that need rows were left out: ask *factory and seeder for "
                    + model + "* first.");
        }
        out.notes.add("The tests use RefreshDatabase: they need a test database (phpunit.xml / .env.testing), never the real "
                + "one.");
        out.tests = true;
        return out;
    }

    /** The fields a Store request (or the controller's validate call) marks 'required'. */
    List<String> requiredFields(String model) {
        String text = p.read("app/Http/Requests/Store" + model + "Request.php");
        if (text.isEmpty()) {
            text = p.read("app/Http/Controllers/" + model + "Controller.php");
        }
        List<String> out = new ArrayList<>();
        Matcher m = Pattern.compile("['\"]([\\w.]+)['\"]\\s*=>\\s*(\\[[^\\]]*\\]|['\"][^'\"]*['\"])").matcher(text);
        while (m.find()) {
            if (m.group(2).matches("(?s).*['\"|]required['\"|].*") && !m.group(1).contains(".")) {
                out.add(m.group(1));
            }
        }
        return out;
    }
}
