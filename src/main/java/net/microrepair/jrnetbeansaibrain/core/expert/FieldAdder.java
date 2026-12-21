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
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Adds fields to a model that already exists, everywhere a developer would: a new migration, the model ($fillable,
 * casts, defaults, relation), the Form Requests or the controller's validate(), the form (a copy of one of its own
 * fields, so the new one looks the same), the list, the detail page, the factory, and the data the existing tests
 * send. What cannot be found is said in a note instead of guessed.
 */
public final class FieldAdder {

    private final LaravelProfile p;
    private final EntitySpec s;
    private final CrudGenerator gen;
    /** file -> text after the changes so far. */
    private final Map<String, String> edited = new LinkedHashMap<>();
    private final Map<String, String> originals = new LinkedHashMap<>();
    private final Map<String, String> why = new LinkedHashMap<>();
    private final List<Change> created = new ArrayList<>();
    public final List<String> notes = new ArrayList<>();
    private LocalDateTime clock = LocalDateTime.now();

    /** {@code s} holds the existing model and table and only the new fields. */
    public FieldAdder(LaravelProfile p, EntitySpec s) {
        this.p = p;
        this.s = s;
        this.gen = new CrudGenerator(p, s);
    }

    public FieldAdder at(LocalDateTime t) {
        this.clock = t;
        return this;
    }

    /**
     * The target of "add a priority field to tasks": the table or model the request names, or null. Only tables
     * that a migration creates count.
     */
    public static EntitySpec target(String request, LaravelProfile p) {
        String q = SpecParser.plain(request).toLowerCase(Locale.ROOT);
        String best = null;
        int bestAt = Integer.MAX_VALUE;
        int bestEnd = -1;
        for (String table : p.tables.keySet()) {
            String model = Inflector.model(table);
            for (String w : new String[] {table, Inflector.singular(table), Inflector.snake(model),
                Inflector.snake(model).replace('_', ' '), table.replace('_', ' ')}) {
                Matcher m = Pattern.compile("\\b(?:to|into|a|al|en|in|on|para|del|de|of)\\s+(?:the\\s+|la\\s+|el\\s+|los\\s+"
                        + "|las\\s+|each\\s+|cada\\s+)?" + Pattern.quote(w) + "\\b").matcher(q);
                // the first place the request names a table: "add priority to tasks ... shown in the task list"
                if (m.find() && (m.start() < bestAt || m.start() == bestAt && m.end() > bestEnd)) {
                    bestAt = m.start();
                    bestEnd = m.end();
                    best = table;
                }
            }
        }
        if (best == null) {
            return null;
        }
        EntitySpec s = new EntitySpec();
        s.table = best;
        s.model = modelOf(p, best);
        // the field text: what is between the verb and " to <table>", and what follows it in the same sentence
        // ("to tasks (low, normal, high; default normal). It must be ..." -> the options)
        String after = request.substring(Math.min(request.length(), bestEnd));
        Matcher stop = Pattern.compile("[.!?](?:\\s|$)|\\n").matcher(after);
        after = stop.find() ? after.substring(0, stop.start()) : after;
        after = after.replaceFirst("(?i)^\\s*(?:table|tabla|model|modelo)\\b", "");
        String fieldText = (request.substring(0, Math.min(request.length(), bestAt)) + " " + after).replaceFirst(
                "(?i)^\\s*(?:please\\s+|por\\s+favor\\s+)?(?:add|agrega|agregar|anade|añade|añadir|create|crea|put|pon|"
                + "include|incluye|incluir|new|nuevo|nueva)\\s+", "").replaceFirst(
                "(?i)^(?:a|an|un|una|the|el|la|los|las|new|nuevo|nueva|nuevos|nuevas)\\s+", "").replaceFirst(
                "(?i)^(?:new\\s+)?(?:fields?|columns?|campos?|columnas?|attributes?|atributos?|properties|property|"
                + "propiedad(?:es)?)\\s*(?:called|named|llamad[oa]s?)?\\s*:?\\s*", "");
        for (EntitySpec.Field f : SpecParser.fields(fieldText, s.ignored)) {
            if (p.tables.get(best).containsKey(f.name) || p.tables.get(best).containsKey(f.name + "_id")) {
                s.ignored.add(f.name + " (already a column of " + best + ")");
                continue;
            }
            SpecParser.add(s, f, p);
        }
        return s;
    }

    /** The model class of a table: the one in app/Models whose name or $table matches. */
    static String modelOf(LaravelProfile p, String table) {
        String guess = Inflector.model(table);
        if (p.exists("app/Models/" + guess + ".php")) {
            return guess;
        }
        Path dir = p.root.resolve("app/Models");
        if (Files.isDirectory(dir)) {
            try (Stream<Path> st = Files.list(dir)) {
                for (Path f : (Iterable<Path>) st::iterator) {
                    String t = Files.readString(f);
                    if (t.contains("$table = '" + table + "'") || t.contains("$table = \"" + table + "\"")) {
                        String n = f.getFileName().toString();
                        return n.substring(0, n.length() - 4);
                    }
                }
            } catch (IOException ex) {
                // keep the guess
            }
        }
        return guess;
    }

    public List<Change> generate() {
        if (s.fields.isEmpty()) {
            return List.of();
        }
        migration();
        model();
        validation();
        views();
        factory();
        tests();
        List<Change> out = new ArrayList<>(created);
        for (Map.Entry<String, String> e : edited.entrySet()) {
            if (!e.getValue().equals(originals.get(e.getKey()))) {
                out.add(Change.edit(e.getKey(), originals.get(e.getKey()), e.getValue(), why.get(e.getKey())));
            }
        }
        return out;
    }

    private String names() {
        List<String> n = new ArrayList<>();
        s.fields.forEach(f -> n.add(f.name));
        return String.join(", ", n);
    }

    private String text(String rel) {
        return edited.computeIfAbsent(rel, r -> {
            String t = p.read(r);
            originals.put(r, t);
            return t;
        });
    }

    private void put(String rel, String text, String reason) {
        if (text == null) {
            return;
        }
        edited.put(rel, text);
        why.merge(rel, reason, (a, b) -> a.contains(b) ? a : a + "; " + b);
    }

    // ---------------------------------------------------------------- migration

    private void migration() {
        StringBuilder up = new StringBuilder();
        List<String> drops = new ArrayList<>();
        List<String> foreignDrops = new ArrayList<>();
        for (EntitySpec.Field f : s.fields) {
            EntitySpec.Field col = f;
            if (!f.nullable && f.defaultValue == null && !f.type.equals("boolean")) {
                // the table may already have rows: a NOT NULL column without a default cannot be added to them
                col = copy(f);
                col.nullable = true;
                notes.add("'" + f.name + "' is nullable in the table (rows that already exist have no value) but "
                        + "required in the form and the validation.");
            }
            up.append("            ").append(CrudGenerator.column(col)).append(";\n");
            if (f.isForeign()) {
                foreignDrops.add(f.name);
            } else {
                drops.add("'" + f.name + "'");
            }
        }
        StringBuilder down = new StringBuilder();
        for (String fd : foreignDrops) {
            down.append("            $table->dropConstrainedForeignId('").append(fd).append("');\n");
        }
        if (!drops.isEmpty()) {
            down.append("            $table->dropColumn(").append(drops.size() == 1 ? drops.get(0) : "[" + String.join(", ",
                    drops) + "]").append(");\n");
        }
        String what = s.fields.size() == 1 ? s.fields.get(0).name : s.fields.size() == 2 ? s.fields.get(0).name + "_and_"
                + s.fields.get(1).name : "fields";
        String path = "database/migrations/" + clock.format(DateTimeFormatter.ofPattern("yyyy_MM_dd_HHmmss")) + "_add_"
                + what + "_to_" + s.table + "_table.php";
        created.add(Change.create(path, "<?php\n\nuse Illuminate\\Database\\Migrations\\Migration;\n"
                + "use Illuminate\\Database\\Schema\\Blueprint;\nuse Illuminate\\Support\\Facades\\Schema;\n\n"
                + "return new class extends Migration\n{\n    public function up(): void\n    {\n"
                + "        Schema::table('" + s.table + "', function (Blueprint $table) {\n" + up + "        });\n    }\n\n"
                + "    public function down(): void\n    {\n        Schema::table('" + s.table
                + "', function (Blueprint $table) {\n" + down + "        });\n    }\n};\n", "The new column"
                + (s.fields.size() == 1 ? "" : "s") + " in " + s.table));
    }

    private static EntitySpec.Field copy(EntitySpec.Field f) {
        EntitySpec.Field c = new EntitySpec.Field();
        c.name = f.name;
        c.type = f.type;
        c.nullable = f.nullable;
        c.unique = f.unique;
        c.defaultValue = f.defaultValue;
        c.options.addAll(f.options);
        c.references = f.references;
        return c;
    }

    // ---------------------------------------------------------------- model

    private void model() {
        String rel = "app/Models/" + s.model + ".php";
        String t = text(rel);
        if (t.isEmpty()) {
            notes.add("The model " + s.model + " was not found in app/Models; add " + names() + " to its $fillable.");
            return;
        }
        String r = "Model: " + names();
        int fill = PhpEdit.arrayAfter(t, "protected\\s+\\$fillable\\s*=\\s*\\[");
        if (fill >= 0) {
            for (EntitySpec.Field f : s.fields) {
                if (!PhpEdit.hasEntry(t, fill, f.name)) {
                    t = PhpEdit.addEntry(t, fill, "'" + f.name + "',");
                    fill = PhpEdit.arrayAfter(t, "protected\\s+\\$fillable\\s*=\\s*\\[");
                }
            }
        } else if (!t.contains("$guarded")) {
            notes.add(s.model + " has neither $fillable nor $guarded: the new fields are not mass assignable.");
        }
        // casts
        for (EntitySpec.Field f : s.fields) {
            String c = CrudGenerator.cast(f);
            if (c == null) {
                continue;
            }
            String entry = "'" + f.name + "' => '" + c + "',";
            int arr = castsArray(t);
            if (arr >= 0) {
                if (!PhpEdit.hasEntry(t, arr, f.name)) {
                    t = PhpEdit.addEntry(t, arr, entry);
                }
            } else {
                t = PhpEdit.addMember(t, p.modern() ? "    /**\n     * Get the attributes that should be cast.\n     *\n"
                        + "     * @return array<string, string>\n     */\n    protected function casts(): array\n    {\n"
                        + "        return [\n            " + entry + "\n        ];\n    }"
                        : "    /**\n     * The attributes that should be cast.\n     *\n     * @var array<string, string>\n"
                        + "     */\n    protected $casts = [\n        " + entry + "\n    ];");
            }
        }
        // defaults of new models, when the model keeps them
        int attrs = PhpEdit.arrayAfter(t, "protected\\s+\\$attributes\\s*=\\s*\\[");
        for (EntitySpec.Field f : s.fields) {
            if (f.defaultValue != null && attrs >= 0 && !PhpEdit.hasEntry(t, attrs, f.name)) {
                t = PhpEdit.addEntry(t, attrs, "'" + f.name + "' => " + CrudGenerator.phpValue(f, f.defaultValue) + ",");
                attrs = PhpEdit.arrayAfter(t, "protected\\s+\\$attributes\\s*=\\s*\\[");
            }
        }
        for (EntitySpec.Field f : s.fields) {
            if (f.isForeign() && !t.contains("function " + f.relationName() + "(")) {
                String rm = f.relatedModel();
                t = PhpEdit.addMember(t, "    /**\n     * @return BelongsTo<" + rm + ", $this>\n     */\n"
                        + "    public function " + f.relationName() + "(): BelongsTo\n    {\n        return $this->belongsTo("
                        + rm + "::class);\n    }");
                t = CrudGenerator.withUse(t, "Illuminate\\Database\\Eloquent\\Relations\\BelongsTo");
            }
        }
        put(rel, t, r);
    }

    static int castsArray(String t) {
        Matcher m = Pattern.compile("function\\s+casts\\s*\\(\\s*\\)\\s*(?::\\s*array\\s*)?\\{").matcher(t);
        if (m.find()) {
            int ret = t.indexOf("return", m.end());
            int open = ret < 0 ? -1 : t.indexOf('[', ret);
            if (open > 0 && t.substring(ret, open).matches("return\\s*")) {
                return open;
            }
            return -1;
        }
        return PhpEdit.arrayAfter(t, "protected\\s+\\$casts\\s*=\\s*\\[");
    }

    // ---------------------------------------------------------------- validation

    private void validation() {
        boolean any = false;
        for (boolean update : new boolean[] {false, true}) {
            String cls = requestClass(update);
            if (cls == null) {
                continue;
            }
            String rel = "app/Http/Requests/" + cls + ".php";
            String t = text(rel);
            Matcher m = Pattern.compile("function\\s+rules\\s*\\(").matcher(t);
            int open = -1;
            if (m.find()) {
                int ret = t.indexOf("return", m.end());
                open = ret < 0 ? -1 : t.indexOf('[', ret);
            }
            if (open < 0) {
                notes.add(rel + ": no rules() array was found; add the rules of " + names() + " yourself.");
                continue;
            }
            boolean rule = false;
            for (EntitySpec.Field f : s.fields) {
                List<String> r = gen.rules(f, update);
                if (r.isEmpty() || PhpEdit.hasEntry(t, open, f.name)) {
                    continue;
                }
                rule |= String.join("", r).contains("Rule::");
                t = PhpEdit.addEntry(t, open, "'" + f.name + "' => [" + String.join(", ", r) + "],");
                open = t.indexOf('[', t.indexOf("return", Pattern.compile("function\\s+rules\\s*\\(").matcher(t).results()
                        .findFirst().get().end()));
            }
            if (rule) {
                t = CrudGenerator.withUse(t, "Illuminate\\Validation\\Rule");
            }
            put(rel, t, "Validation of " + names());
            any = true;
        }
        if (!any) {
            inlineValidation();
        }
    }

    /** Store{Model}Request / Update{Model}Request, or the request class the controller's store/update use. */
    private String requestClass(boolean update) {
        String c = (update ? "Update" : "Store") + s.model + "Request";
        if (p.exists("app/Http/Requests/" + c + ".php")) {
            return c;
        }
        String ctrl = p.read("app/Http/Controllers/" + s.model + "Controller.php");
        Matcher m = Pattern.compile("function\\s+" + (update ? "update" : "store") + "\\s*\\(\\s*(\\w+Request)\\s+\\$")
                .matcher(ctrl);
        if (m.find() && !m.group(1).equals("Request") && p.exists("app/Http/Requests/" + m.group(1) + ".php")) {
            return m.group(1);
        }
        return null;
    }

    /**
     * The controller's own rules: a rules() method that store and update share ("return [ ... ]"), or
     * $request->validate([...]) in store() and update().
     */
    private void inlineValidation() {
        String rel = "app/Http/Controllers/" + s.model + "Controller.php";
        String t = text(rel);
        if (t.isEmpty()) {
            notes.add("No Form Request or controller for " + s.model + " was found: validate " + names() + " yourself.");
            return;
        }
        Matcher shared = Pattern.compile("function\\s+(\\w*[rR]ules)\\s*\\(").matcher(t);
        if (shared.find()) {
            String fn = shared.group(1);
            boolean rule = false;
            for (EntitySpec.Field f : s.fields) {
                Matcher m = Pattern.compile("function\\s+" + fn + "\\s*\\(").matcher(t);
                m.find();
                int brace = t.indexOf('{', m.end());
                int end = brace < 0 ? -1 : PhpEdit.closing(t, brace);
                int ret = end < 0 ? -1 : t.lastIndexOf("return [", end);
                if (ret < brace) {
                    break;
                }
                int open = ret + 7;
                List<String> r = gen.rules(f, false);
                if (!r.isEmpty() && !PhpEdit.hasEntry(t, open, f.name)) {
                    rule |= String.join("", r).contains("Rule::");
                    t = PhpEdit.addEntry(t, open, "'" + f.name + "' => [" + String.join(", ", r) + "],");
                }
            }
            if (rule) {
                t = CrudGenerator.withUse(t, "Illuminate\\Validation\\Rule");
            }
            if (!t.equals(originals.get(rel))) {
                put(rel, t, "Validation of " + names() + " (in " + fn + "())");
                return;
            }
        }
        boolean done = false;
        for (String method : new String[] {"store", "update"}) {
            Matcher m = Pattern.compile("function\\s+" + method + "\\s*\\(").matcher(t);
            if (!m.find()) {
                continue;
            }
            Matcher v = Pattern.compile("->validate\\(\\s*\\[").matcher(t);
            if (!v.find(m.end())) {
                continue;
            }
            int open = v.end() - 1;
            int nextFn = t.indexOf("function ", m.end());
            if (nextFn > 0 && open > nextFn) {
                continue;
            }
            for (EntitySpec.Field f : s.fields) {
                List<String> r = gen.rules(f, method.equals("update"));
                if (!r.isEmpty() && !PhpEdit.hasEntry(t, open, f.name)) {
                    if (String.join("", r).contains("Rule::")) {
                        t = CrudGenerator.withUse(t, "Illuminate\\Validation\\Rule");
                        v = Pattern.compile("->validate\\(\\s*\\[").matcher(t);
                        m = Pattern.compile("function\\s+" + method + "\\s*\\(").matcher(t);
                        m.find();
                        v.find(m.end());
                        open = v.end() - 1;
                    }
                    t = PhpEdit.addEntry(t, open, "'" + f.name + "' => [" + String.join(", ", r) + "],");
                    done = true;
                }
            }
        }
        if (done) {
            put(rel, t, "Validation of " + names());
        } else {
            notes.add("No validation was found for " + s.model + " (Form Request or $request->validate in store and "
                    + "update): validate " + names() + " yourself.");
        }
    }

    // ---------------------------------------------------------------- views

    private List<String> viewFiles() {
        List<String> out = new ArrayList<>();
        String[] folders = {Inflector.kebab(s.table), s.table, Inflector.snake(s.model), Inflector.kebab(s.model)};
        for (String base : new String[] {"resources/views/", "resources/views/components/",
            "resources/views/livewire/"}) {
            for (String f : new LinkedHashSet<>(List.of(folders))) {
                Path dir = p.root.resolve(base + f);
                if (Files.isDirectory(dir)) {
                    try (Stream<Path> st = Files.list(dir)) {
                        st.filter(x -> x.toString().endsWith(".blade.php")).sorted()
                                .forEach(x -> out.add(base + f + "/" + x.getFileName()));
                    } catch (IOException ex) {
                        // skip the folder
                    }
                }
            }
        }
        return out;
    }

    private void views() {
        List<String> files = viewFiles();
        if (files.isEmpty()) {
            notes.add("No views for " + s.table + " were found: show " + names() + " in your pages yourself.");
            return;
        }
        boolean form = false;
        boolean list = false;
        boolean detail = false;
        for (String rel : files) {
            String t = text(rel);
            String n = rel.substring(rel.lastIndexOf('/') + 1);
            if (hasFieldInputs(t) && isRecordForm(t)) {
                // a create/edit page that only includes a form partial or component has no inputs of its own
                String after = form(t);
                if (after != null) {
                    put(rel, after, "Form: " + names());
                    form = true;
                }
            } else if (t.contains("@foreach") || t.contains("<table") || n.matches(".*(card|row|item|list).*")) {
                String after = list(t);
                if (after != null) {
                    put(rel, after, "List: " + names());
                    list = true;
                }
            } else if (n.startsWith("show")) {
                String after = detail(t);
                if (after != null) {
                    put(rel, after, "Detail page: " + names());
                    detail = true;
                }
            }
        }
        if (!form) {
            notes.add("No form with the fields of " + s.table + " was found: add " + names() + " to the form yourself.");
        }
        if (!list && !detail) {
            notes.add("The new field" + (s.fields.size() == 1 ? " is" : "s are") + " not shown in the list or detail "
                    + "pages (no place was found).");
        }
    }

    private static final Pattern NAME_ATTR = Pattern.compile("\\bname=\"(\\w+)(?:\\[\\])?\"");

    /**
     * True when the file's inputs are a record's form: inside a POST form, or a partial without a form tag of its
     * own. A GET search/filter form in a list page is not.
     */
    private boolean isRecordForm(String t) {
        if (fieldNames(t).isEmpty()) {
            return false;
        }
        if (!t.contains("<form")) {
            return true;
        }
        Matcher f = Pattern.compile("(?is)<form\\b[^>]*>").matcher(t);
        while (f.find()) {
            if (!f.group().toLowerCase(Locale.ROOT).matches("(?s).*method\\s*=\\s*[\"']?post.*")) {
                continue;
            }
            int end = t.indexOf("</form>", f.end());
            if (!fieldNames(t.substring(f.end(), end < 0 ? t.length() : end)).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasFieldInputs(String t) {
        return t.contains("<input") || t.contains("<select") || t.contains("<textarea") || t.contains("<x-text-input");
    }

    private Set<String> fieldNames(String t) {
        Set<String> out = new LinkedHashSet<>();
        Map<String, String> cols = p.tables.get(s.table);
        Matcher m = NAME_ATTR.matcher(t);
        while (m.find()) {
            if (cols != null && cols.containsKey(m.group(1))) {
                out.add(m.group(1));
            }
        }
        return out;
    }

    /** The kind of control of a field: select, textarea, checkbox or input. */
    static String kind(EntitySpec.Field f) {
        switch (f.type) {
            case "enum": case "foreign": return "select";
            case "text": return "textarea";
            case "boolean": return "checkbox";
            default: return "input";
        }
    }

    private static String kindIn(String block, String name) {
        int at = block.indexOf("name=\"" + name + "\"");
        int sel = block.lastIndexOf("<select", at);
        int ta = block.lastIndexOf("<textarea", at);
        int in = block.lastIndexOf("<input", at);
        int max = Math.max(sel, Math.max(ta, in));
        if (max < 0) {
            return "input";
        }
        if (max == sel) {
            return "select";
        }
        if (max == ta) {
            return "textarea";
        }
        return block.substring(in, Math.min(block.length(), PhpEdit.tagEnd(block, in) < 0 ? block.length()
                : PhpEdit.tagEnd(block, in))).contains("type=\"checkbox\"") ? "checkbox" : "input";
    }

    /** {start, end} of the element that holds only the field {@code name}: its wrapper div. */
    static int[] block(String t, String name, Set<String> others) {
        int at = t.indexOf("name=\"" + name + "\"");
        if (at < 0) {
            return null;
        }
        String ind = PhpEdit.indentOf(t, at);
        int pos = PhpEdit.lineStart(t, at);
        while (pos > 0) {
            int prev = PhpEdit.lineStart(t, pos - 1);
            String line = t.substring(prev, pos);
            String li = PhpEdit.indentOf(t, prev);
            if (line.strip().startsWith("<div") && li.length() < ind.length()) {
                int end = divEnd(t, prev);
                if (end > at) {
                    String b = t.substring(prev, end);
                    for (String o : others) {
                        if (!o.equals(name) && b.contains("name=\"" + o + "\"")) {
                            return null; // a row of several fields
                        }
                    }
                    return new int[] {prev, end};
                }
                return null;
            }
            if (line.strip().startsWith("<form") || line.strip().startsWith("@if") || line.strip().startsWith("</div")) {
                return null;
            }
            pos = prev;
        }
        return null;
    }

    /** The end (after its line) of the div that starts on the line at {@code start}. */
    static int divEnd(String t, int start) {
        int depth = 0;
        Matcher m = Pattern.compile("<div\\b|</div\\s*>").matcher(t);
        int from = start;
        while (m.find(from)) {
            depth += m.group().startsWith("</") ? -1 : 1;
            from = m.end();
            if (depth == 0) {
                return PhpEdit.lineEnd(t, m.end());
            }
        }
        return -1;
    }

    /** The form with a copy of one of its fields for each new field, after its last field. */
    String form(String t) {
        Set<String> existing = fieldNames(t);
        if (existing.isEmpty()) {
            return null;
        }
        String out = t;
        for (EntitySpec.Field f : s.fields) {
            if (f.type.equals("json") || f.type.equals("uuid") || out.contains("name=\"" + f.name + "\"")) {
                continue;
            }
            String want = kind(f);
            String source = null;
            int sourceScore = -1;
            String fallback = null;
            int[] lastBlock = null;
            for (String n : fieldNames(out)) {
                int[] b = block(out, n, fieldNames(out));
                if (b == null) {
                    continue;
                }
                if (lastBlock == null || b[1] > lastBlock[1]) {
                    lastBlock = b;
                }
                String blockText = out.substring(b[0], b[1]);
                String k = kindIn(blockText, n);
                if (k.equals(want)) {
                    // the closest field: same HTML type (number with decimals for a price...), then the first one
                    int score = sameInput(blockText, f) ? 2 : 1;
                    if (score > sourceScore) {
                        source = n;
                        sourceScore = score;
                    }
                }
                if (fallback == null && k.equals("input")) {
                    fallback = n;
                }
            }
            String src = source != null ? source : fallback;
            if (src == null || lastBlock == null) {
                return null;
            }
            int[] b = block(out, src, fieldNames(out));
            String copy = clone(out.substring(b[0], b[1]), src, f, source == null);
            if (copy == null) {
                return null;
            }
            // a field like the new one: right after it, in the same group; otherwise after the last field
            int at = source != null ? b[1] : lastBlock[1];
            out = out.substring(0, at) + "\n" + copy + out.substring(at);
        }
        return out.equals(t) ? null : out;
    }

    /** True when the block's input has the HTML type the field needs (number with decimals for a decimal...). */
    static boolean sameInput(String block, EntitySpec.Field f) {
        String type = inputType(f);
        boolean decimals = f.type.equals("decimal") || f.type.equals("float");
        if (kind(f).equals("input")) {
            if (!block.contains("type=\"" + type + "\"")) {
                return false;
            }
            return !type.equals("number") || decimals == block.matches("(?s).*step=\"0?\\.\\d+\".*");
        }
        return true;
    }

    /** A field block of the form made for the new field. */
    String clone(String block, String src, EntitySpec.Field f, boolean otherKind) {
        String c = block;
        // the variable of the form: old('title', $task?->title)
        Matcher v = Pattern.compile("old\\(\\s*'" + src + "'\\s*,\\s*(\\$\\w+)(\\?->|->)" + src).matcher(c);
        String var = v.find() ? v.group(1) : "$" + s.variable();
        String arrow = v.find(0) ? v.group(2) : "->";
        if (otherKind) {
            int at = c.indexOf("name=\"" + src + "\"");
            int start = Math.max(c.lastIndexOf("<input", at), Math.max(c.lastIndexOf("<select", at),
                    c.lastIndexOf("<textarea", at)));
            if (start < 0) {
                return null;
            }
            int end;
            if (c.startsWith("<select", start)) {
                end = c.indexOf("</select>", start) + 9;
            } else if (c.startsWith("<textarea", start)) {
                end = c.indexOf("</textarea>", start) + 11;
            } else {
                end = PhpEdit.tagEnd(c, start);
            }
            if (end < start) {
                return null;
            }
            String old = c.substring(start, end);
            Matcher cls = Pattern.compile("class=\"([^\"]*)\"").matcher(old);
            String klass = cls.find() ? cls.group(1).replace(" @error('" + src + "')", " @error('" + f.name + "')") : "";
            String ind = PhpEdit.indentOf(c, start);
            c = c.substring(0, start) + control(f, var, arrow, klass, ind).stripLeading() + c.substring(end);
        }
        // the name where it is a value: name="", id="", for="", old(''), @error(''), has('') and ->title; never an
        // attribute's own name (name="name" stays name="cost")
        c = Pattern.compile("(?<=[\"'])" + Pattern.quote(src) + "(?=[\"'])").matcher(c).replaceAll(f.name);
        c = Pattern.compile("->" + Pattern.quote(src) + "(?![\\w])").matcher(c).replaceAll("->" + f.name);
        // the label: its first text ("Unit Price (USD)", "Title") becomes the new field's label
        c = label(c, f);
        // help text of the other field does not fit: <p>/<small> outside @error ... @enderror
        c = withoutHelp(c);
        // the new value: dates are formatted, defaults shown on new records
        String acc = var + arrow + f.name;
        if (f.type.equals("date") && !c.contains(acc + "?->format")) {
            c = c.replace("old('" + f.name + "', " + acc + ")", "old('" + f.name + "', " + acc + "?->format('Y-m-d'))");
        }
        if (f.defaultValue != null && !f.type.equals("boolean")) {
            c = c.replace("old('" + f.name + "', " + acc + ")", "old('" + f.name + "', " + acc + " ?? "
                    + CrudGenerator.phpValue(f, f.defaultValue) + ")");
        }
        if (!otherKind && kind(f).equals("input")) {
            c = c.replaceFirst("type=\"[\\w-]+\"", "type=\"" + inputType(f) + "\"");
            if (f.type.equals("decimal") || f.type.equals("float")) {
                c = c.contains("step=\"") ? c.replaceFirst("step=\"[^\"]*\"", "step=\"0.01\"")
                        : c.replaceFirst("(type=\"number\")", "$1 step=\"0.01\"");
            } else if (f.type.equals("integer") || f.type.equals("bigInteger")) {
                c = c.replaceFirst("step=\"[^\"]*\"", "step=\"1\"");
            }
        }
        // placeholders of the other field do not fit
        c = c.replaceAll("\\s+placeholder=\"[^\"]*\"", "");
        if (!f.optional()) {
            c = c.replaceAll("\\s*<span[^>]*>\\s*\\(optional\\)\\s*</span>", "");
        }
        return c;
    }

    /** The first text of the block's label (or __('...') of a label component) replaced by the field's label. */
    static String label(String c, EntitySpec.Field f) {
        String lab = Inflector.label(f.name);
        Matcher comp = Pattern.compile("(<x-[\\w.-]*label\\b[^>]*__\\(')[^']*('\\))").matcher(c);
        if (comp.find()) {
            return c.substring(0, comp.start()) + comp.group(1) + lab.replace("'", "\\'") + comp.group(2)
                    + c.substring(comp.end());
        }
        Matcher open = Pattern.compile("<label\\b[^>]*>").matcher(c);
        if (!open.find()) {
            return c;
        }
        int close = c.indexOf("</label>", open.end());
        if (close < 0) {
            return c;
        }
        String inner = c.substring(open.end(), close);
        Matcher text = Pattern.compile("[^<>\\s][^<>]*?(?=\\s*(?:<|$))").matcher(inner);
        if (!text.find()) {
            return c;
        }
        String fixed = inner.substring(0, text.start()) + CrudGenerator.esc(lab) + inner.substring(text.end());
        if (f.optional()) {
            // no "required" star on an optional field
            fixed = fixed.replaceAll("\\s*<span[^>]*>\\s*\\*\\s*</span>", "").replaceAll("\\s*\\*\\s*$", "");
        }
        return c.substring(0, open.end()) + fixed + c.substring(close);
    }

    /** The block without help texts (<p> and <small> that are not the @error message). */
    static String withoutHelp(String c) {
        StringBuilder b = new StringBuilder();
        Matcher err = Pattern.compile("(?s)@error\\b.*?@enderror").matcher(c);
        int last = 0;
        while (err.find()) {
            b.append(stripHelp(c.substring(last, err.start()))).append(err.group());
            last = err.end();
        }
        b.append(stripHelp(c.substring(last)));
        return b.toString().replaceAll("\\n[ \\t]*\\n([ \\t]*\\n)+", "\n\n");
    }

    private static String stripHelp(String s) {
        return s.replaceAll("(?s)\\n?[ \\t]*<(p|small)\\b[^>]*>(?:(?!</\\1>).)*?</\\1>[ \\t]*", "");
    }

    static String inputType(EntitySpec.Field f) {
        switch (f.type) {
            case "email": return "email";
            case "url": return "url";
            case "integer": case "bigInteger": case "decimal": case "float": return "number";
            case "date": return "date";
            case "datetime": case "timestamp": return "datetime-local";
            case "time": return "time";
            default: return "text";
        }
    }

    /** A new control for the field with the classes of the control it replaces. */
    private String control(EntitySpec.Field f, String var, String arrow, String klass, String ind) {
        String n = f.name;
        String cls = klass.isEmpty() ? "" : " class=\"" + klass + "\"";
        String acc = var + arrow + n;
        String def = f.defaultValue != null ? " ?? " + CrudGenerator.phpValue(f, f.defaultValue) : "";
        switch (kind(f)) {
            case "select":
                if (f.isForeign()) {
                    String list = Inflector.camel(Inflector.plural(f.relationName()));
                    notes.add("The form uses $" + list + " for the '" + n + "' choices: pass it from the controller's "
                            + "create() and edit(), for example '" + list + "' => " + f.relatedModel()
                            + "::query()->pluck('" + gen.titleOf(f.references) + "', 'id').");
                    return ind + "<select id=\"" + n + "\" name=\"" + n + "\"" + cls + ">\n"
                            + ind + "    <option value=\"\"></option>\n"
                            + ind + "    @foreach ($" + list + " ?? [] as $id => $label)\n"
                            + ind + "        <option value=\"{{ $id }}\" @selected((string) old('" + n + "', " + acc
                            + ") === (string) $id)>{{ $label }}</option>\n" + ind + "    @endforeach\n" + ind + "</select>";
                }
                return ind + "<select id=\"" + n + "\" name=\"" + n + "\"" + cls + ">\n"
                        + (f.optional() && f.defaultValue == null ? ind + "    <option value=\"\"></option>\n" : "")
                        + ind + "    @foreach ([" + CrudGenerator.options(f) + "] as $option)\n"
                        + ind + "        <option value=\"{{ $option }}\" @selected(old('" + n + "', " + acc + def
                        + ") === $option)>{{ ucfirst($option) }}</option>\n" + ind + "    @endforeach\n" + ind + "</select>";
            case "textarea":
                return ind + "<textarea id=\"" + n + "\" name=\"" + n + "\" rows=\"3\"" + cls + ">{{ old('" + n + "', "
                        + acc + ") }}</textarea>";
            case "checkbox":
                return ind + "<input type=\"hidden\" name=\"" + n + "\" value=\"0\">\n" + ind + "<input type=\"checkbox\" id=\""
                        + n + "\" name=\"" + n + "\" value=\"1\"" + cls + " @checked(old('" + n + "', " + acc + def + "))>";
            default:
                return ind + "<input type=\"" + inputType(f) + "\" id=\"" + n + "\" name=\"" + n + "\" value=\"{{ old('"
                        + n + "', " + acc + ") }}\"" + cls + ">";
        }
    }

    // ---------------------------------------------------------------- list and detail

    /** The text colour class the project uses for secondary text, for the new lines of a card. */
    private static String muted(String t, String css) {
        if (!css.equals("tailwind")) {
            return css.equals("bootstrap") ? "small text-muted" : "";
        }
        Matcher m = Pattern.compile("text-(slate|gray|zinc|neutral|stone)-(400|500)").matcher(t);
        return "mt-1 block text-xs " + (m.find() ? m.group() : "text-gray-500");
    }

    /** A list: a new column in a table, or a new line under the title in a card. */
    String list(String t) {
        String out = t;
        // the loop over this table's rows: its variable is used with the table's columns ($item->sku)
        Matcher var = Pattern.compile("@(?:foreach|forelse)\\s*\\(\\s*\\$\\w+\\s+as\\s+(\\$\\w+)\\s*\\)").matcher(t);
        Map<String, String> cols = p.tables.getOrDefault(s.table, Map.of());
        String loopVar = null;
        while (var.find() && loopVar == null) {
            Matcher use = Pattern.compile(Pattern.quote(var.group(1)) + "->(\\w+)").matcher(t);
            while (use.find()) {
                if (cols.containsKey(use.group(1))) {
                    loopVar = var.group(1);
                    break;
                }
            }
        }
        Matcher prop = Pattern.compile("@props\\(\\s*\\[\\s*'(\\w+)'").matcher(t);
        String v = loopVar != null ? loopVar : prop.find() ? "$" + prop.group(1) : "$" + s.variable();
        List<EntitySpec.Field> order = new ArrayList<>(s.fields);
        if (!(t.contains("<table") && t.contains("<th"))) {
            java.util.Collections.reverse(order); // each new card line goes right under the title
        }
        for (EntitySpec.Field f : order) {
            if (f.type.equals("json") || f.type.equals("text") && t.contains("<table")) {
                continue;
            }
            String shown = gen.display(f, v.substring(1));
            if (out.contains(v + "->" + f.name)) {
                continue;
            }
            Matcher headerArray = Pattern.compile("@foreach\\s*\\(\\s*\\[").matcher(out);
            int headerOpen = -1;
            while (headerArray.find()) {
                int open = headerArray.end() - 1;
                int close = PhpEdit.closing(out, open);
                // an array of the table's columns and their labels: 'sku' => 'SKU', 'name' => 'Name'
                if (close > 0 && Pattern.compile("'(\\w+)'\\s*=>\\s*'[^']*'").matcher(out.substring(open, close)).find()
                        && out.indexOf("<th", close) > 0 && out.indexOf("<th", close) - close < 600) {
                    headerOpen = open;
                    break;
                }
            }
            if (out.contains("<table") && headerOpen >= 0) {
                // headers made in a loop over an array: one more entry; the cell after the last cell that shows a field
                Matcher tdm = Pattern.compile("(?m)^([ \\t]*)<td\\b[^>]*>[^\\n]*" + Pattern.quote(v) + "->(\\w+)[^\\n]*</td>[ \\t]*$")
                        .matcher(out);
                int lastEnd = -1;
                String tdLine = null;
                while (tdm.find()) {
                    lastEnd = tdm.end();
                    tdLine = tdm.group();
                }
                if (tdLine == null) {
                    return null;
                }
                String newTd = tdLine.replaceFirst(">[^\\n]*</td>", ">" + Matcher.quoteReplacement(shown) + "</td>")
                        .replaceAll("<a\\b[^>]*>|</a>", "");
                out = out.substring(0, lastEnd) + "\n" + newTd + out.substring(lastEnd);
                out = PhpEdit.addEntry(out, headerOpen, "'" + f.name + "' => '" + Inflector.label(f.name).replace("'", "\\'")
                        + "',");
                out = colspan(out);
            } else if (out.contains("<table") && out.contains("<th")) {
                // a new column after the last column that shows a field of the table
                Matcher tdm = Pattern.compile("(?m)^([ \\t]*)<td\\b[^>]*>[^\\n]*" + Pattern.quote(v) + "->(\\w+)[^\\n]*</td>[ \\t]*$")
                        .matcher(out);
                int lastTd = -1;
                int lastTdEnd = -1;
                String tdLine = null;
                int count = 0;
                int idx = -1;
                while (tdm.find()) {
                    lastTd = tdm.start();
                    lastTdEnd = tdm.end();
                    tdLine = tdm.group();
                    idx = count++;
                }
                if (tdLine == null) {
                    return null;
                }
                // the same position among the <th> of the head
                Matcher thm = Pattern.compile("(?m)^[ \\t]*<th\\b[^\\n]*</th>[ \\t]*$").matcher(out);
                int k = 0;
                int thEnd = -1;
                String thLine = null;
                // the td index counts only data cells: find its index among all <td> lines of its row
                int rowStart = out.lastIndexOf("<tr", lastTd);
                int tdIndex = 0;
                Matcher any = Pattern.compile("<td\\b").matcher(out);
                int from = rowStart;
                while (any.find(from) && any.start() < lastTd) {
                    tdIndex++;
                    from = any.end();
                }
                while (thm.find()) {
                    if (k++ == tdIndex) {
                        thEnd = thm.end();
                        thLine = thm.group();
                        break;
                    }
                }
                if (thLine == null) {
                    return null;
                }
                String newTd = tdLine.replaceFirst(">[^\\n]*</td>", ">" + Matcher.quoteReplacement(shown) + "</td>");
                newTd = newTd.replaceAll("<a\\b[^>]*>|</a>", "");
                out = out.substring(0, lastTdEnd) + "\n" + newTd + out.substring(lastTdEnd);
                String newTh = thLine.replaceFirst(">[^<\\n]*</th>", ">" + Matcher.quoteReplacement(
                        CrudGenerator.esc(Inflector.label(f.name))) + "</th>");
                out = out.substring(0, thEnd) + "\n" + newTh + out.substring(thEnd);
                out = colspan(out);
                idx++;
            } else {
                // a card: a small line after the line that shows the title
                EntitySpec.Field title = null;
                for (String c : p.tables.getOrDefault(s.table, Map.of()).keySet()) {
                    if (c.matches("name|title|nombre|titulo|subject")) {
                        title = new EntitySpec.Field();
                        title.name = c;
                        break;
                    }
                }
                Matcher line = Pattern.compile("(?m)^[^\\n]*\\{\\{\\s*" + Pattern.quote(v) + "->"
                        + (title == null ? "\\w+" : title.name) + "\\s*\\}\\}[^\\n]*$").matcher(out);
                if (!line.find()) {
                    return null;
                }
                int end = line.end();
                // a multi-line element: after its closing tag
                String ln = line.group();
                String ind = PhpEdit.indentOf(out, line.start());
                Matcher open = Pattern.compile("^\\s*<(\\w+)").matcher(ln);
                if (open.find() && !ln.contains("</" + open.group(1) + ">")) {
                    int close = out.indexOf("</" + open.group(1) + ">", line.end());
                    if (close > 0) {
                        end = PhpEdit.lineEnd(out, close) - 1;
                    }
                } else if (ln.strip().startsWith(">") || ln.strip().startsWith("{{")) {
                    ind = PhpEdit.indentOf(out, out.lastIndexOf('<', line.start()));
                }
                String kls = muted(out, p.css);
                out = out.substring(0, end) + "\n" + ind + (kls.isEmpty() ? "<span>" : "<span class=\"" + kls + "\">")
                        + CrudGenerator.esc(Inflector.label(f.name)) + ": " + shown + "</span>" + out.substring(end);
            }
        }
        return out.equals(t) ? null : out;
    }

    /** The empty-list cell that spans every column gets one more. */
    static String colspan(String t) {
        Matcher m = Pattern.compile("(<td\\b[^>]*\\bcolspan=\")(\\d+)(\")").matcher(t);
        StringBuilder b = new StringBuilder();
        while (m.find()) {
            m.appendReplacement(b, m.group(1) + (Integer.parseInt(m.group(2)) + 1) + m.group(3));
        }
        m.appendTail(b);
        return b.toString();
    }

    /** A detail page: a new dt/dd pair (or line) after the last one. */
    String detail(String t) {
        String out = t;
        Matcher var = Pattern.compile("\\{\\{\\s*(\\$\\w+)->").matcher(t);
        if (!var.find()) {
            return null;
        }
        String v = var.group(1);
        for (EntitySpec.Field f : s.fields) {
            if (out.contains(v + "->" + f.name)) {
                continue;
            }
            int dd = out.lastIndexOf("</dd>");
            if (dd < 0) {
                return list(out);
            }
            int ddLineEnd = PhpEdit.lineEnd(out, dd);
            int dt = out.lastIndexOf("<dt", dd);
            int start = PhpEdit.lineStart(out, dt);
            // the wrapper of the pair, when there is one
            int divOpen = out.lastIndexOf("<div", dt);
            int prevClose = out.lastIndexOf("</d", dt);
            int end = ddLineEnd;
            if (divOpen > prevClose && divOpen > out.lastIndexOf("<dl", dt)) {
                start = PhpEdit.lineStart(out, divOpen);
                end = divEnd(out, start);
            }
            if (end < 0) {
                return null;
            }
            String pair = out.substring(start, end);
            Matcher dtm = Pattern.compile("(<dt\\b[^>]*>)[^<]*(</dt>)").matcher(pair);
            Matcher ddm = Pattern.compile("(<dd\\b[^>]*>)[\\s\\S]*?(</dd>)").matcher(pair);
            if (!dtm.find() || !ddm.find()) {
                return null;
            }
            String shown = f.type.equals("text") ? "{{ " + v + "->" + f.name + " }}" : gen.display(f, v.substring(1));
            String copy = pair.substring(0, dtm.start()) + dtm.group(1) + CrudGenerator.esc(Inflector.label(f.name))
                    + dtm.group(2) + pair.substring(dtm.end(), ddm.start()) + ddm.group(1) + shown + ddm.group(2)
                    + pair.substring(ddm.end());
            out = out.substring(0, end) + copy + out.substring(end);
        }
        return out.equals(t) ? null : out;
    }

    // ---------------------------------------------------------------- factory and tests

    private void factory() {
        String rel = "database/factories/" + s.model + "Factory.php";
        String t = text(rel);
        if (t.isEmpty()) {
            return;
        }
        int open = PhpEdit.arrayAfter(t, "function\\s+definition\\s*\\([^)]*\\)[^{]*\\{\\s*return\\s*\\[");
        if (open < 0) {
            return;
        }
        Set<String> uses = new java.util.TreeSet<>();
        for (EntitySpec.Field f : s.fields) {
            String v = gen.fake(f, uses);
            if (v != null && !PhpEdit.hasEntry(t, open, f.name)) {
                t = PhpEdit.addEntry(t, open, "'" + f.name + "' => " + v + ",");
                open = PhpEdit.arrayAfter(t, "function\\s+definition\\s*\\([^)]*\\)[^{]*\\{\\s*return\\s*\\[");
            }
        }
        for (String u : uses) {
            t = CrudGenerator.withUse(t, u);
        }
        put(rel, t, "Test data: " + names());
    }

    /** A value the tests can send for a field. */
    static String sample(EntitySpec.Field f) {
        switch (f.type) {
            case "enum": return CrudGenerator.quote(f.defaultValue != null ? f.defaultValue : f.options.get(0));
            case "boolean": return "true";
            case "integer": case "bigInteger": return "1";
            case "decimal": case "float": return "9.99";
            case "date": return "'2030-01-15'";
            case "datetime": case "timestamp": return "'2030-01-15 10:00:00'";
            case "time": return "'10:00'";
            case "email": return "'test@example.com'";
            case "url": return "'https://example.com'";
            default: return CrudGenerator.quote("Test " + Inflector.label(f.name).toLowerCase(Locale.ROOT));
        }
    }

    /** The data that the existing tests post to store/update gets the new required fields. */
    private void tests() {
        List<EntitySpec.Field> needed = new ArrayList<>();
        for (EntitySpec.Field f : s.fields) {
            if (!f.optional() && !f.isForeign() && !f.type.equals("json") && !f.type.equals("uuid")) {
                needed.add(f);
            }
        }
        Path dir = p.root.resolve("tests");
        if (needed.isEmpty() || !Files.isDirectory(dir)) {
            return;
        }
        String r = Inflector.kebab(s.table);
        String names = Pattern.quote(r) + "|" + Pattern.quote(s.table);
        // post/put/patch to route('tasks.store'|'tasks.update') or to the URL '/tasks', "/tasks/{$task->id}", with the
        // data as [ ... ] or as a $variable set to [ ... ] before the call
        Pattern call = Pattern.compile("(?:post|put|patch)(?:Json)?\\(\\s*(?:route\\(\\s*'(?:" + names
                + ")\\.(?:store|update)'[^;]*?|['\"]/?(?:" + names + ")(?:/[^'\"]*)?['\"])\\s*,\\s*(\\[|\\$(\\w+))");
        try (Stream<Path> st = Files.walk(dir)) {
            for (Path f : (Iterable<Path>) st.filter(x -> x.toString().endsWith(".php")).sorted()::iterator) {
                String rel = p.root.relativize(f).toString().replace('\\', '/');
                String t = text(rel);
                int from = 0;
                boolean changed = false;
                while (true) {
                    Matcher m = call.matcher(t);
                    if (!m.find(from)) {
                        break;
                    }
                    from = m.end();
                    int open;
                    if (m.group(2) != null) {
                        // the variable's array: the last "$payload = [" before the call, in the same method
                        int fn = t.lastIndexOf("function ", m.start());
                        Matcher def = Pattern.compile("\\$" + m.group(2) + "\\s*=\\s*\\[").matcher(t);
                        open = -1;
                        int pos = Math.max(0, fn);
                        while (def.find(pos) && def.start() < m.start()) {
                            open = def.end() - 1;
                            pos = def.end();
                        }
                        if (open < 0) {
                            continue;
                        }
                    } else {
                        open = m.end() - 1;
                    }
                    int close = PhpEdit.closing(t, open);
                    // an empty array checks the validation: it must stay empty
                    if (close < 0 || t.substring(open + 1, close).isBlank()) {
                        continue;
                    }
                    for (EntitySpec.Field x : needed) {
                        if (!PhpEdit.hasEntry(t, open, x.name)) {
                            t = PhpEdit.addEntry(t, open, "'" + x.name + "' => " + sample(x) + ",");
                            changed = true;
                        }
                    }
                }
                if (changed) {
                    put(rel, t, "The data these tests send now has " + names() + " (it is required)");
                }
            }
        } catch (IOException ex) {
            notes.add("The tests could not be read: send " + names() + " in the tests that save a " + s.model + ".");
        }
    }
}
