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
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.microrepair.jrnetbeansaibrain.core.Json;
import net.microrepair.jrnetbeansaibrain.core.Knowledge;
import net.microrepair.jrnetbeansaibrain.core.ProjectInfo;

/**
 * The Laravel experts behind the chat when it works offline: they read the request, and when it is one they know
 * (a CRUD, a new field, a review, "improve/fix", a version question) they do the work themselves, with the project's
 * own conventions and without an AI. The small local model is only asked for what words cannot settle: the fields
 * of an entity the request does not list. Requests the experts do not know return null and go to the local model,
 * which then gets the knowledge cards of the project's Laravel version.
 */
public final class LaravelExpert {

    /** The local model, for the few things the experts ask it; may be null (no model installed). */
    public interface Ai {
        String ask(List<Map<String, Object>> messages) throws IOException;
    }

    /** What the experts did. */
    public static final class Result {
        /** crud, field, review, improve, version, knowledge. */
        public final String kind;
        /** The answer for the chat (Markdown). */
        public final String message;
        public final List<Change> changes = new ArrayList<>();
        public final List<String> notes = new ArrayList<>();
        public boolean migration;
        /** Suggest running the tests after the changes. */
        public boolean tests;
        /** The local model was asked (for the fields). */
        public boolean usedAi;

        Result(String kind, String message) {
            this.kind = kind;
            this.message = message;
        }
    }

    private final LaravelProfile p;
    private final Ai ai;
    private final Knowledge knowledge;

    public LaravelExpert(Path root, ProjectInfo info, Ai ai) {
        this.p = LaravelProfile.of(root, info);
        this.ai = ai;
        this.knowledge = Knowledge.load(root).forVersion(p.major);
    }

    public LaravelProfile profile() {
        return p;
    }

    /** The real database's structure (read by the plugin), so "pages for the table X" can use a table no migration has. */
    public LaravelExpert withDatabase(DbSchema db) {
        p.withDatabase(db);
        return this;
    }

    // ---------------------------------------------------------------- what the request asks

    private static final Pattern REVIEW = Pattern.compile("(?iu)\\b(?:review|audit|analy[sz]e|inspect|scan|code\\s+smells?|"
            + "revisa|revisar|analiza|analizar|audita|auditar|inspecciona)\\b|\\b(?:check|detect|find|look\\s+for|busca|"
            + "detecta|verifica|comprueba)\\b[^.?!]{0,30}?\\b(?:file|code|project|controller|model|view|problems?|bugs?|"
            + "issues?|errors?|security|performance|vulnerabilit(?:y|ies)|archivo|codigo|código|proyecto|controlador|"
            + "modelo|vista|problemas?|errores|fallos|seguridad|rendimiento)\\b");
    private static final Pattern IMPROVE = Pattern.compile("(?iu)\\b(improve|optimi[sz]e|clean\\s*up|modernize|"
            + "best\\s+practices|fix\\s+(?:the\\s+)?(?:problems|issues|findings|warnings|everything|it\\s+all|all)|"
            + "mejora|mejorar|optimiza|optimizar|limpia|moderniza|buenas\\s+practicas|arregla\\s+(?:los\\s+)?"
            + "(?:problemas|errores|todo)|corrige\\s+(?:los\\s+)?(?:problemas|errores|todo))\\b");
    private static final Pattern ADD_FIELD = Pattern.compile("(?iu)\\b(add|agrega|agregar|anade|añade|añadir|include|"
            + "incluye|incluir|new|nuevo|nueva)\\b[^.?!]{0,80}?\\b(fields?|columns?|campos?|columnas?|attributes?|"
            + "atributos?|propert(?:y|ies)|propiedad(?:es)?)\\b");
    private static final Pattern CRUD = Pattern.compile("(?iu)\\b(crud|scaffold|abm|abc|mantenimiento|"
            + "(?:create|make|generate|build|crea|crear|genera|generar|haz|construye|construir)\\b[^.?!]{0,60}?\\b"
            + "(?:tables?|tablas?|models?|modelos?|entity|entidad|module|modulo|módulo|pages|paginas|páginas|screens|"
            + "pantallas|management|gestion|gestión|resource|recurso|api|section|seccion|sección|catalog|catalogo))\\b");
    private static final Pattern VERSION = Pattern.compile("(?iu)\\b(upgrade|update\\s+(?:to\\s+)?laravel|"
            + "what\\s+laravel|which\\s+laravel|laravel\\s+version|version\\s+of\\s+laravel|actualizar\\s+(?:a\\s+)?"
            + "laravel|migrar\\s+a\\s+laravel|que\\s+version|qué\\s+versión|version\\s+de\\s+laravel|"
            + "versión\\s+de\\s+laravel|deprecated|obsolet[oe])\\b");
    private static final Pattern PROJECT_WIDE = Pattern.compile("(?iu)\\b(project|proyecto|app|application|aplicacion|"
            + "aplicación|codebase|everything|all\\s+(?:the\\s+)?(?:code|files)|todo|todos\\s+los\\s+archivos|whole|"
            + "entero|completo)\\b");
    private static final Pattern NAMED_FILE = Pattern.compile("[\\w./\\\\-]+\\.(?:blade\\.php|php)\\b");

    /**
     * Does the work of a request it knows, or returns null. {@code editorFile} is the file open in the editor
     * (relative to the project), or "".
     */
    public Result handle(String request, String editorFile) {
        if (p.major == 0 && !p.exists("artisan")) {
            return null; // not a Laravel project
        }
        String q = request.strip().replaceFirst("(?i)^/?expert:?\\s*", "");
        Result more = more08(q);
        if (more != null) {
            return more;
        }
        if (VERSION.matcher(q).find() && !CRUD.matcher(q).find() && !ADD_FIELD.matcher(q).find()) {
            return version();
        }
        if (ADD_FIELD.matcher(q).find()) {
            Result r = addField(q);
            if (r != null) {
                return r;
            }
        }
        if (CRUD.matcher(q).find()) {
            Result r = crud(q);
            if (r != null) {
                return r;
            }
        }
        // "improve" alone is general ("improve this file"); a longer request says what to do and goes to the model
        String words = NAMED_FILE.matcher(q).replaceAll("f");
        boolean improve = IMPROVE.matcher(q).find() && words.split("\\s+").length <= 12
                && !Pattern.compile("(?iu)\\b(so\\s+that|so\\s+it|to\\s+(?:also|add|save|send|show|use|return)|para\\s+que|"
                + "que\\s+tambien|que\\s+también)\\b").matcher(q).find();
        if (improve || REVIEW.matcher(q).find()) {
            return review(q, editorFile, improve);
        }
        return null;
    }

    // ---------------------------------------------------------------- 0.8.0: errors, generators, names, docs, tables

    private static final Pattern FIX_LAST = Pattern.compile("(?iu)\\b(?:fix|solve|repair|arregla|corrige|resuelve|"
            + "soluciona)\\b[^.?!]{0,30}\\b(?:last|latest|the|ultimo|último|el)?\\s*(?:error|exception|excepcion|excepción)");
    private static final Pattern LIST_TOOLS = Pattern.compile("(?iu)\\b(?:search|filters?|sort(?:ing|able)?|export|csv|"
            + "busqueda|búsqueda|buscador|filtros?|ordenar|exportar)\\b[^.?!]{0,60}?\\b(?:to|for|in|on|a|al|en|de|para)\\s+"
            + "(?:the\\s+|la\\s+|el\\s+|los\\s+|las\\s+)?(\\w+)");
    private static final Pattern POLICY = Pattern.compile("(?iu)\\b(?:polic(?:y|ies)|permissions?|authori[sz]ation|"
            + "pol[ií]tica|permisos?)\\b[^.?!]{0,30}?\\b(?:for|to|of|on|para|de|a)\\s+(?:the\\s+|la\\s+|el\\s+|los\\s+)?(\\w+)");
    private static final Pattern FACTORY = Pattern.compile("(?iu)\\b(?:factory|seeder|seed|sample\\s+data|test\\s+data|"
            + "datos\\s+de\\s+prueba|datos\\s+de\\s+ejemplo)\\b[^.?!]{0,30}?\\b(?:for|to|of|para|de|a)\\s+"
            + "(?:the\\s+|la\\s+|el\\s+|los\\s+)?(\\w+)");
    private static final Pattern CONTROLLER_TESTS = Pattern.compile("(?iu)\\b(?:feature\\s+)?(?:tests?|pruebas?)\\b"
            + "[^.?!]{0,20}?\\b(?:for|of|para|de)\\s+(?:the\\s+|el\\s+)?(\\w+?)(?:Controller)?\\b");
    private static final Pattern CHECK_NAMES = Pattern.compile("(?iu)\\b(?:check|find|verify|revisa|busca|verifica)\\b"
            + "[^.?!]{0,40}\\b(?:route|view|ruta|vista)s?\\b[^.?!]{0,20}\\b(?:names?|nombres?)\\b|\\b(?:wrong|misspelled|"
            + "broken|mal\\s+escrit[oa]s?)\\b[^.?!]{0,20}\\b(?:routes?|views?|rutas?|vistas?)\\b");
    private static final Pattern DOCS = Pattern.compile("(?is)^/?docs?:?\\s+(.+)");
    private static final Pattern FROM_TABLE = Pattern.compile("(?iu)\\b(?:from|for|of|de|desde|para)\\s+(?:the\\s+|la\\s+)?"
            + "(?:existing\\s+|database\\s+|db\\s+)?(?:table|tabla)\\s+(?:existente\\s+)?([\\w.]+)");

    private Result more08(String q) {
        Matcher d = DOCS.matcher(q);
        if (d.find()) {
            return docs(d.group(1));
        }
        if (FIX_LAST.matcher(q).find() && q.length() < 80) {
            return lastError();
        }
        // a pasted error message
        if (q.length() > 25 && Pattern.compile("(?i)(exception|error|not defined|not found|SQLSTATE|undefined|"
                + "mass assignment|419|does not exist|cannot be null|Attempt to read)").matcher(q).find()) {
            ErrorFixer.Fix f = new ErrorFixer(p).fix(q, framesIn(q));
            if (f != null) {
                return fromFix(f);
            }
        }
        if (CHECK_NAMES.matcher(q).find()) {
            return checkNames();
        }
        Generators g = new Generators(p);
        String[] rel = g.relationIn(q);
        if (rel != null) {
            return from(g.relationship(rel[0], rel[1]), "relation");
        }
        Matcher t = FROM_TABLE.matcher(q);
        if (t.find() && p.database() != null && p.database().table(t.group(1)) != null) {
            return fromTable(p.database().table(t.group(1)), "", Pattern.compile("(?i)\\b(api|rest|json)\\b").matcher(q).find());
        }
        if (ADD_FIELD.matcher(q).find() || CRUD.matcher(q).find()) {
            return null; // "add a field permissions to users" is a new field, not a policy
        }
        for (Object[] x : new Object[][] {{LIST_TOOLS, "list"}, {POLICY, "policy"}, {FACTORY, "factory"},
            {CONTROLLER_TESTS, "tests"}}) {
            Matcher m = ((Pattern) x[0]).matcher(q);
            while (m.find()) {
                String model = g.modelNamed(m.group(1));
                if (model.isEmpty()) {
                    continue;
                }
                switch ((String) x[1]) {
                    case "list": return from(g.listTools(model), "list");
                    case "policy": return from(g.policy(model), "policy");
                    case "factory": return from(g.factoryAndSeeder(model, 20), "factory");
                    default: return from(g.controllerTests(model), "tests");
                }
            }
        }
        return null;
    }

    private static Result from(Generators.Result g, String kind) {
        Result r = new Result(kind, g.message);
        r.changes.addAll(g.changes);
        r.notes.addAll(g.notes);
        r.migration = g.migration;
        r.tests = g.tests && !g.changes.isEmpty();
        return r;
    }

    /** "app/Http/Controllers/X.php:31" lines of a pasted error. */
    static List<String> framesIn(String text) {
        List<String> out = new ArrayList<>();
        Matcher m = Pattern.compile("((?:app|routes|resources|database|config)[\\\\/][\\w./\\\\-]+\\.php)(?::|\\(|\\s+line\\s+|"
                + "\\s+on\\s+line\\s+)(\\d+)").matcher(text);
        while (m.find()) {
            String f = m.group(1).replace('\\', '/') + ":" + m.group(2);
            if (!out.contains(f)) {
                out.add(f);
            }
        }
        Matcher v = Pattern.compile("\\(View: [^)]*?(resources[\\\\/]views[\\\\/][^)]+?\\.blade\\.php)\\)").matcher(text);
        while (v.find()) {
            out.add(0, v.group(1).replace('\\', '/'));
        }
        return out;
    }

    private Result fromFix(ErrorFixer.Fix f) {
        Result r = new Result("error", f.text.toString() + (f.changes.isEmpty() ? "" : "\n\n" + f.changes.size()
                + " file" + (f.changes.size() == 1 ? "" : "s") + "; each one is shown for you to accept:"));
        r.changes.addAll(f.changes);
        for (String c : f.commands) {
            if (!c.equals("php artisan migrate")) {
                r.notes.add("Run `" + c + "` in a terminal (in the project folder).");
            }
        }
        r.migration = f.commands.contains("php artisan migrate") || f.changes.stream().anyMatch(c -> c.path.startsWith(
                "database/migrations/"));
        r.tests = !f.changes.isEmpty();
        return r;
    }

    /** The last error of storage/logs/laravel*.log, fixed when the fixer knows it. */
    private Result lastError() {
        net.microrepair.jrnetbeansaibrain.core.LaravelLog.Entry e;
        try {
            e = net.microrepair.jrnetbeansaibrain.core.LaravelLog.lastError(p.root);
        } catch (java.io.IOException ex) {
            e = null;
        }
        if (e == null) {
            return new Result("error", "**Error fix** - storage/logs has no error. Open the page that fails once (so Laravel "
                    + "writes the error to the log), or paste the error message here.");
        }
        ErrorFixer.Fix f = new ErrorFixer(p).fix(e.message, e.frames);
        String head = "The last error of `" + e.file + "` (" + e.time + "):\n\n> " + e.message.split("\n")[0]
                .replace("\r", "") + "\n\n";
        if (f == null) {
            return new Result("error-unknown", head + "The error fixer does not know this error; ask the AI with the "
                    + "error (Fix with AI...), it gets the message and the files of the error.");
        }
        Result r = fromFix(f);
        Result x = new Result("error", head + r.message);
        x.changes.addAll(r.changes);
        x.notes.addAll(r.notes);
        x.migration = r.migration;
        x.tests = r.tests;
        return x;
    }

    /** Route and view names the code uses that the project does not have, with the fix when it is clear. */
    private Result checkNames() {
        LaravelIndex x = LaravelIndex.of(p);
        List<NameContext.Unknown> u = NameContext.unknownNames(p, x, 3000);
        if (u.isEmpty()) {
            return new Result("names", "**Laravel expert** - every route name (" + x.routes.size() + ") and view name ("
                    + x.views.size() + ") the code uses exists.");
        }
        StringBuilder m = new StringBuilder("**Laravel expert** - names the code uses that do not exist:\n\n"
                + "| Where | Name | Names that exist |\n|---|---|---|\n");
        Map<String, String[]> fixes = new java.util.LinkedHashMap<>();
        for (NameContext.Unknown n : u) {
            m.append("| ").append(n.file).append(':').append(n.line).append(" | ").append(n.kind).append(" `").append(n.name)
                    .append("` | ").append(n.close.isEmpty() ? "-" : String.join(", ", n.close)).append(" |\n");
            if (n.close.size() == 1) {
                String before = fixes.containsKey(n.file) ? fixes.get(n.file)[1] : p.read(n.file);
                String after = before.replaceAll("(['\"])" + Pattern.quote(n.name) + "(['\"])", "$1"
                        + Matcher.quoteReplacement(n.close.get(0)) + "$2");
                fixes.put(n.file, new String[] {fixes.containsKey(n.file) ? fixes.get(n.file)[0] : before, after});
            }
        }
        Result r = new Result("names", m.toString());
        for (Map.Entry<String, String[]> e : fixes.entrySet()) {
            if (!e.getValue()[0].equals(e.getValue()[1])) {
                r.changes.add(Change.edit(e.getKey(), e.getValue()[0], e.getValue()[1], "Names that exist"));
            }
        }
        if (!r.changes.isEmpty()) {
            Result out = new Result("names", m + "\nThe names with one close match are fixed in " + r.changes.size()
                    + " file" + (r.changes.size() == 1 ? "" : "s") + "; each one is shown for you to accept:");
            out.changes.addAll(r.changes);
            out.tests = true;
            return out;
        }
        return r;
    }

    /** An answer from the downloaded Laravel documentation of the project's version (no AI). */
    private Result docs(String question) {
        net.microrepair.jrnetbeansaibrain.core.LaravelDocs d = net.microrepair.jrnetbeansaibrain.core.LaravelDocs.get(p.major);
        String br = net.microrepair.jrnetbeansaibrain.core.LaravelDocs.branch(p.major);
        if (d == null) {
            return new Result("docs", "The Laravel " + br + " documentation is not on this PC yet. [Download it](jrbrain:docs) "
                    + "once (about 3 MB), then it works offline.");
        }
        List<net.microrepair.jrnetbeansaibrain.core.LaravelDocs.Hit> hits = d.search(question, 3);
        if (hits.isEmpty()) {
            return new Result("docs", "Nothing in the Laravel " + br + " documentation matches *" + question + "*.");
        }
        StringBuilder m = new StringBuilder("**Laravel " + br + " documentation** (offline):\n\n");
        for (int i = 0; i < hits.size(); i++) {
            net.microrepair.jrnetbeansaibrain.core.LaravelDocs.Section s = hits.get(i).section;
            String text = s.text.length() > (i == 0 ? 3500 : 700) ? s.text.substring(0, i == 0 ? 3500 : 700) + "\n..." : s.text;
            m.append("### ").append(s.title()).append("\n\n").append(text).append("\n\n[laravel.com](").append(s.url(br))
                    .append(")\n\n");
        }
        return new Result("docs", m.toString().stripTrailing());
    }

    /** Pages (or an API) for a table of the real database, made outside Laravel. */
    public Result fromTable(DbSchema.Table t, String model, boolean api) {
        TableImporter imp = new TableImporter(p, p.database());
        EntitySpec s = imp.spec(t, model, api);
        if (p.exists("app/Http/Controllers/" + s.model + "Controller.php")) {
            return new Result("crud", "**" + s.model + "Controller** already exists, so no pages were made for `" + t.qualified()
                    + "`. Choose another model name.");
        }
        CrudGenerator g = new CrudGenerator(p, s);
        List<Change> changes = g.generate();
        StringBuilder m = new StringBuilder("**Laravel expert** - " + (api ? "JSON API" : "pages") + " for the database "
                + "table `" + t.qualified() + "` (model **" + s.model + "**, key `" + s.primaryKey + "`), written for "
                + p.describe() + ".\n\n| Column | Type | Rules |\n|---|---|---|\n");
        for (EntitySpec.Field f : s.fields) {
            m.append("| ").append(f.name).append(" | ").append(typeText(f)).append(" | ")
                    .append(String.join(", ", g.rules(f, false)).replace("'", "")).append(" |\n");
        }
        m.append("\nNo migration: the table is already in the database. ").append(changes.size())
                .append(" files; each one is shown for you to accept:");
        Result r = new Result("crud", m.toString());
        r.changes.addAll(changes);
        r.notes.addAll(imp.notes);
        r.notes.addAll(g.notes);
        return r;
    }

    // ---------------------------------------------------------------- CRUD

    private Result crud(String q) {
        EntitySpec s = SpecParser.crud(q, p);
        boolean usedAi = false;
        if ((s == null || s.fields.isEmpty()) && ai != null) {
            EntitySpec fromAi = askSpec(q, s);
            if (fromAi != null && !fromAi.fields.isEmpty()) {
                if (s != null) {
                    fromAi.model = s.model;
                    fromAi.table = s.table;
                }
                // pages or API: only the request's own words decide
                fromAi.api = s != null ? s.api : Pattern.compile("(?i)\\b(api|rest|json)\\b").matcher(q).find();
                s = fromAi;
                usedAi = true;
            }
        }
        if (s == null) {
            return null;
        }
        if (s.fields.isEmpty()) {
            EntitySpec.Field f = new EntitySpec.Field();
            f.name = "name";
            f.type = "string";
            s.fields.add(f);
        }
        if (p.tables.containsKey(s.table) && p.exists("app/Http/Controllers/" + s.model + "Controller.php")) {
            return new Result("crud", "**" + s.model + "** already exists in this project (table `" + s.table + "`, "
                    + s.model + "Controller). To add columns ask, for example: *add a field notes (text) to " + s.table
                    + "*.");
        }
        CrudGenerator g = new CrudGenerator(p, s);
        List<Change> changes = g.generate();
        StringBuilder m = new StringBuilder();
        m.append("**Laravel expert** - ").append(s.api ? "JSON API" : "pages").append(" for **").append(s.model)
                .append("** (table `").append(s.table).append("`), written for ").append(p.describe()).append(".\n\n");
        m.append("| Field | Type | Rules |\n|---|---|---|\n");
        for (EntitySpec.Field f : s.fields) {
            m.append("| ").append(f.name).append(" | ").append(typeText(f)).append(" | ")
                    .append(String.join(", ", g.rules(f, false)).replace("'", "")).append(" |\n");
        }
        if (s.fields.stream().anyMatch(f -> f.guessed)) {
            m.append("\nTypes guessed from the names are marked with ~; ask again with the types to change them "
                    + "(for example *price decimal, stock integer default 0*).\n");
        }
        if (usedAi) {
            m.append("\nThe request named no fields, so the offline model suggested them.\n");
        } else if (s.fields.size() == 1 && s.fields.get(0).name.equals("name") && !q.toLowerCase(Locale.ROOT)
                .contains("name")) {
            m.append("\nThe request named no fields, so the table has a `name` column; add more with *add fields "
                    + "... to " + s.table + "*.\n");
        }
        if (!s.ignored.isEmpty()) {
            m.append("\nWords that were not used: ").append(String.join(", ", s.ignored)).append(".\n");
        }
        m.append("\n").append(changes.size()).append(" files; each one is shown for you to accept:");
        Result r = new Result("crud", m.toString());
        r.changes.addAll(changes);
        r.notes.addAll(g.notes);
        r.migration = changes.stream().anyMatch(c -> c.path.startsWith("database/migrations/"));
        r.tests = true;
        r.usedAi = usedAi;
        return r;
    }

    private static String typeText(EntitySpec.Field f) {
        String t = f.isForeign() ? "foreign key to " + f.references : f.type.equals("enum") ? "one of " + f.options
                : f.type;
        return (f.guessed ? "~" : "") + t + (f.nullable ? ", optional" : "") + (f.unique ? ", unique" : "")
                + (f.defaultValue != null ? ", default " + f.defaultValue : "");
    }

    /** The local model reads the request into JSON when the words did not give the fields. */
    EntitySpec askSpec(String q, EntitySpec partial) {
        String sys = "You read a Laravel developer's request and answer ONLY with JSON, no other text:\n"
                + "{\"entity\":\"Product\",\"api\":false,\"fields\":[{\"name\":\"name\",\"type\":\"string\",\"nullable\":false,"
                + "\"unique\":false,\"default\":null,\"options\":[],\"references\":null}]}\n"
                + "type is one of: string, text, integer, decimal, boolean, date, datetime, time, email, url, json, enum, "
                + "foreign. For enum give the options. For foreign give references (the other table, e.g. \"categories\") "
                + "and a name ending in _id. Field names in English snake_case unless the request uses other names. Do not "
                + "add id, created_at or updated_at. When the request lists no fields, choose the usual 3 to 8 fields "
                + "for that entity.";
        String user = (partial == null ? "" : "Entity: " + partial.model + "\n") + "Request: " + q;
        try {
            String a = ai.ask(List.of(Json.obj("role", "system", "content", sys), Json.obj("role", "user", "content", user)));
            Matcher m = Pattern.compile("(?s)\\{.*\\}").matcher(a);
            if (!m.find()) {
                return null;
            }
            Object v = Json.parse(m.group());
            if (!(v instanceof Map)) {
                return null;
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> map = (Map<String, Object>) v;
            if (partial != null && !(map.get("entity") instanceof String)) {
                map.put("entity", partial.model);
            }
            return SpecParser.fromJson(map, p);
        } catch (IOException | RuntimeException ex) {
            return null;
        }
    }

    // ---------------------------------------------------------------- new fields

    private Result addField(String q) {
        EntitySpec s = FieldAdder.target(q, p);
        if (s == null) {
            // say which tables there are, instead of letting the small model guess where the field goes
            List<String> mine = new ArrayList<>();
            for (String t : p.tables.keySet()) {
                if (!t.matches("users|password_reset_tokens|password_resets|sessions|cache|cache_locks|jobs|job_batches|"
                        + "failed_jobs|personal_access_tokens|migrations")) {
                    mine.add("`" + t + "` (" + Inflector.model(t) + ")");
                }
            }
            return new Result("field", "**Laravel expert** - the request names no table of this project, so no field was "
                    + "added. " + (mine.isEmpty() ? "No migration creates a table yet."
                    : "The tables of this project: " + String.join(", ", mine) + ".") + " Ask like this: *add a field "
                    + "cost (decimal) to " + p.tables.keySet().stream().filter(t -> p.exists("app/Http/Controllers/"
                    + Inflector.model(t) + "Controller.php")).findFirst().orElse(mine.isEmpty() ? "products"
                    : mine.get(0).replaceAll("`| \\(.*", "")) + "*.");
        }
        if (s.fields.isEmpty()) {
            return new Result("field", "No new field was found in the request" + (s.ignored.isEmpty() ? ""
                    : " (" + String.join(", ", s.ignored) + ")") + ". Write it like: *add a field priority (low, normal, "
                    + "high; default normal) to " + s.table + "*.");
        }
        FieldAdder a = new FieldAdder(p, s);
        List<Change> changes = a.generate();
        StringBuilder m = new StringBuilder("**Laravel expert** - new field" + (s.fields.size() == 1 ? "" : "s")
                + " for **" + s.model + "** (`" + s.table + "`), in every file that needs " + (s.fields.size() == 1 ? "it"
                : "them") + ":\n\n| Field | Type |\n|---|---|\n");
        for (EntitySpec.Field f : s.fields) {
            m.append("| ").append(f.name).append(" | ").append(typeText(f)).append(" |\n");
        }
        m.append("\nThe form field is a copy of one of your own fields, so it looks the same. ").append(changes.size())
                .append(" files; each one is shown for you to accept:");
        Result r = new Result("field", m.toString());
        r.changes.addAll(changes);
        r.notes.addAll(a.notes);
        r.migration = true;
        r.tests = true;
        return r;
    }

    // ---------------------------------------------------------------- review and improve

    private Result review(String q, String editorFile, boolean improve) {
        Reviewer rv = new Reviewer(p);
        String target = null;
        Matcher named = NAMED_FILE.matcher(q);
        while (named.find()) {
            String n = named.group().replace('\\', '/');
            for (String f : rv.files(2000)) {
                if (f.equals(n) || f.endsWith("/" + n)) {
                    target = f;
                }
            }
        }
        if (target == null && !PROJECT_WIDE.matcher(q).find() && editorFile != null && !editorFile.isEmpty()
                && (editorFile.endsWith(".php")) && p.exists(editorFile)) {
            target = editorFile.replace('\\', '/');
        }
        List<Reviewer.Finding> findings = target == null ? rv.reviewProject(2000) : rv.review(target, p.read(target));
        String where = target == null ? "the project (" + rv.files(2000).size() + " files)" : "`" + target + "`";
        StringBuilder m = new StringBuilder("**Laravel expert** - review of " + where + ", " + p.describe() + ":\n\n");
        m.append(Reviewer.report(findings, 60));
        Result r = new Result(improve ? "improve" : "review", "");
        long fixable = findings.stream().filter(Reviewer.Finding::fixable).count();
        if (improve && fixable > 0) {
            for (Map.Entry<String, String[]> e : rv.fixes(findings).entrySet()) {
                r.changes.add(Change.edit(e.getKey(), e.getValue()[0], e.getValue()[1], "Automatic fixes"));
            }
            m.append("\n\n").append(fixable).append(" of them can be fixed automatically: the changes of ")
                    .append(r.changes.size()).append(" file").append(r.changes.size() == 1 ? "" : "s")
                    .append(" are shown for you to accept.");
            r.tests = true;
        } else if (fixable > 0) {
            m.append("\n\nAsk *improve ").append(target == null ? "the project" : target)
                    .append("* to apply the ").append(fixable).append(" automatic fix").append(fixable == 1 ? "" : "es").append('.');
        }
        if (improve && fixable == 0 && target != null) {
            return null; // nothing the rules can fix: the local model tries the request
        }
        return withMessage(r, m.toString());
    }

    private static Result withMessage(Result r, String message) {
        Result x = new Result(r.kind, message);
        x.changes.addAll(r.changes);
        x.notes.addAll(r.notes);
        x.migration = r.migration;
        x.tests = r.tests;
        return x;
    }

    // ---------------------------------------------------------------- versions

    private Result version() {
        Reviewer rv = new Reviewer(p);
        List<Reviewer.Finding> all = rv.reviewProject(2000);
        List<Reviewer.Finding> v = new ArrayList<>();
        for (Reviewer.Finding f : all) {
            if (f.rule.matches("controller-.*|dates-property|casts-method|string-action|removed-helper|php-version|"
                    + "auth-routes")) {
                v.add(f);
            }
        }
        StringBuilder m = new StringBuilder("**Laravel expert** - this project: ").append(p.describe()).append(".\n\n");
        if (p.major > 0) {
            m.append("PHP needed: ").append(LaravelProfile.phpFor(p.major)).append("+; composer.json allows ")
                    .append(p.phpConstraint.isEmpty() ? "(not set)" : p.phpConstraint).append(".\n\n");
        }
        if (p.major >= 11 && !p.slim) {
            m.append("It runs Laravel ").append(p.major).append(" with the Laravel 10 structure (app/Http/Kernel.php): "
                    + "that works; moving to bootstrap/app.php is optional.\n\n");
        }
        m.append(v.isEmpty() ? "No code that depends on an older Laravel version was found."
                : "Code that depends on the Laravel version:\n\n" + Reviewer.report(v, 40));
        String card = upgradeCard();
        if (!card.isEmpty()) {
            m.append("\n\n").append(card);
        }
        Result r = new Result("version", m.toString());
        if (v.stream().anyMatch(Reviewer.Finding::fixable)) {
            m.append("\n\nAsk *improve the project* to apply the automatic fixes.");
            return new Result("version", m.toString());
        }
        return r;
    }

    private String upgradeCard() {
        if (p.major <= 0) {
            return "";
        }
        for (Knowledge.Card c : knowledge.cards()) {
            if (c.title.equals("Upgrade Laravel " + p.major + " to " + (p.major + 1))) {
                return "**" + c.title + "**\n\n" + c.text;
            }
        }
        return "";
    }

    // ---------------------------------------------------------------- knowledge (RAG)

    /** The knowledge cards for a question, for the local model's prompt ("" when none fit). */
    public String cards(String question, int max, int maxChars) {
        return Knowledge.text(knowledge.find(question, max, maxChars));
    }

    /** An answer from the cards alone, for when no local model is installed; null when no card fits. */
    public Result knowledgeAnswer(String question) {
        List<Knowledge.Card> c = knowledge.find(question, 2, 4000);
        if (c.isEmpty()) {
            return null;
        }
        return new Result("knowledge", "**Laravel expert** (from the knowledge cards for " + (p.major > 0 ? "Laravel "
                + p.major : "Laravel") + "; no AI model answered):\n\n" + Knowledge.text(c).replace("\n## ", "\n### ")
                .replaceFirst("^## ", "### "));
    }
}
