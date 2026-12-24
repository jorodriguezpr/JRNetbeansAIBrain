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
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Writes a complete, working Laravel feature for one model without any AI: migration, model, factory, Form
 * Requests, controller, routes, Blade views (or a JSON API) and a feature test. The code follows the project's
 * Laravel version (casts() method from 11, $casts on 10), its CSS framework, its layout, the session key its
 * layout shows, and its test framework (PHPUnit or Pest).
 */
public final class CrudGenerator {

    private final LaravelProfile p;
    private final EntitySpec s;
    private final Ui ui;
    private final String flash;
    private final List<Change> changes = new ArrayList<>();
    /** Things the developer should know or do. */
    public final List<String> notes = new ArrayList<>();
    private LocalDateTime clock = LocalDateTime.now();

    public CrudGenerator(LaravelProfile p, EntitySpec s) {
        this.p = p;
        this.s = s;
        this.ui = Ui.of(p.css);
        this.flash = p.flashInLayout.isEmpty() ? "success" : p.flashInLayout;
    }

    /** For tests: a fixed time for the migration name. */
    public CrudGenerator at(LocalDateTime t) {
        this.clock = t;
        return this;
    }

    /** All the changes, in the order they should be shown. Existing files are never overwritten. */
    public List<Change> generate() {
        changes.clear();
        String m = s.model;
        migration();
        parents();
        model();
        factory();
        requests();
        if (s.api) {
            apiController();
            apiResource();
            apiRoutes();
        } else {
            controller();
            routes();
            views();
        }
        test();
        for (EntitySpec.Field f : s.fields) {
            if (f.type.equals("json")) {
                notes.add("'" + f.name + "' is JSON: it is cast to an array in the model but left out of the forms and "
                        + "validation; fill it in code or add a rule ('array') yourself.");
            }
        }
        if (p.exists("app/Models/" + m + ".php")) {
            notes.add("app/Models/" + m + ".php already exists and was not changed.");
        }
        return changes;
    }

    // ---------------------------------------------------------------- migration

    String migrationName() {
        return "database/migrations/" + clock.format(DateTimeFormatter.ofPattern("yyyy_MM_dd_HHmmss")) + "_create_"
                + s.table + "_table.php";
    }

    private void migration() {
        if (s.existing) {
            return; // the table is already in the database
        }
        if (p.tables.containsKey(s.table)) {
            notes.add("The table '" + s.table + "' already exists in the migrations, so no new migration was written.");
            return;
        }
        StringBuilder cols = new StringBuilder();
        for (EntitySpec.Field f : s.fields) {
            cols.append("            ").append(column(f)).append(";\n");
            if (f.isForeign() && !p.tables.containsKey(f.references)) {
                notes.add("'" + f.name + "' points to the table '" + f.references + "', which no migration creates yet: "
                        + "create it first (its migration must run before this one).");
            }
        }
        add(Change.create(migrationName(), "<?php\n\n"
                + "use Illuminate\\Database\\Migrations\\Migration;\n"
                + "use Illuminate\\Database\\Schema\\Blueprint;\n"
                + "use Illuminate\\Support\\Facades\\Schema;\n\n"
                + "return new class extends Migration\n{\n"
                + "    /**\n     * Run the migrations.\n     */\n"
                + "    public function up(): void\n    {\n"
                + "        Schema::create('" + s.table + "', function (Blueprint $table) {\n"
                + "            $table->id();\n" + cols
                + "            $table->timestamps();\n        });\n    }\n\n"
                + "    /**\n     * Reverse the migrations.\n     */\n"
                + "    public function down(): void\n    {\n"
                + "        Schema::dropIfExists('" + s.table + "');\n    }\n};\n", "The table " + s.table));
    }

    /** The Blueprint call of a column, without the ";". */
    static String column(EntitySpec.Field f) {
        String n = "'" + f.name + "'";
        if (f.isForeign()) {
            return "$table->foreignId(" + n + ")" + (f.nullable ? "->nullable()" : "") + "->constrained('"
                    + f.references + "')" + (f.nullable ? "->nullOnDelete()" : "->cascadeOnDelete()");
        }
        String c;
        switch (f.type) {
            case "text": c = "$table->text(" + n + ")"; break;
            case "integer": c = "$table->integer(" + n + ")"; break;
            case "bigInteger": c = "$table->bigInteger(" + n + ")"; break;
            case "decimal": c = "$table->decimal(" + n + ", 10, 2)"; break;
            case "float": c = "$table->float(" + n + ")"; break;
            case "boolean": c = "$table->boolean(" + n + ")"; break;
            case "date": c = "$table->date(" + n + ")"; break;
            case "datetime": c = "$table->dateTime(" + n + ")"; break;
            case "timestamp": c = "$table->timestamp(" + n + ")"; break;
            case "time": c = "$table->time(" + n + ")"; break;
            case "json": c = "$table->json(" + n + ")"; break;
            case "uuid": c = "$table->uuid(" + n + ")"; break;
            case "enum":
                int len = 20;
                for (String o : f.options) {
                    len = Math.max(len, o.length() + 10);
                }
                c = "$table->string(" + n + ", " + len + ")";
                break;
            default: c = "$table->string(" + n + ")";
        }
        if (f.nullable) {
            c += "->nullable()";
        }
        if (f.defaultValue != null) {
            c += "->default(" + phpValue(f, f.defaultValue) + ")";
        }
        if (f.unique || f.type.equals("uuid")) {
            c += "->unique()";
        }
        return c;
    }

    /** A default value as PHP: true, 0, 9.5 or 'text'. */
    static String phpValue(EntitySpec.Field f, String v) {
        switch (f.type) {
            case "boolean":
                return v.matches("(?i)true|1|yes|si|on|verdadero") ? "true" : "false";
            case "integer": case "bigInteger":
                return v.matches("-?\\d+") ? v : "0";
            case "decimal": case "float":
                return v.matches("-?\\d+(\\.\\d+)?") ? v : "0";
            default:
                return quote(v);
        }
    }

    static String quote(String v) {
        return "'" + v.replace("\\", "\\\\").replace("'", "\\'") + "'";
    }

    // ---------------------------------------------------------------- model

    private void model() {
        String m = s.model;
        String path = "app/Models/" + m + ".php";
        if (p.exists(path)) {
            return;
        }
        Set<String> uses = new TreeSet<>();
        uses.add("Illuminate\\Database\\Eloquent\\Factories\\HasFactory");
        uses.add("Illuminate\\Database\\Eloquent\\Model");
        if (p.modern()) {
            uses.add("Database\\Factories\\" + m + "Factory");
        }
        StringBuilder body = new StringBuilder();
        body.append(p.modern() ? "    /** @use HasFactory<" + m + "Factory> */\n" : "").append("    use HasFactory;\n\n");
        if (s.customTable()) {
            body.append("    protected $table = '").append(s.table).append("';\n\n");
        }
        if (s.existing) {
            body.append(existingTableProperties());
        }
        body.append("    /**\n     * The attributes that are mass assignable.\n     *\n     * @var list<string>\n     */\n")
                .append("    protected $fillable = [\n");
        for (EntitySpec.Field f : s.fields) {
            body.append("        '").append(f.name).append("',\n");
        }
        body.append("    ];\n");
        List<String> defaults = new ArrayList<>();
        for (EntitySpec.Field f : s.fields) {
            if (f.defaultValue != null) {
                defaults.add("        '" + f.name + "' => " + phpValue(f, f.defaultValue) + ",\n");
            }
        }
        if (!defaults.isEmpty()) {
            body.append("\n    /**\n     * Default values of a new model (the same as the table's defaults).\n     *\n")
                    .append("     * @var array<string, mixed>\n     */\n    protected $attributes = [\n");
            defaults.forEach(body::append);
            body.append("    ];\n");
        }
        List<String> casts = new ArrayList<>();
        for (EntitySpec.Field f : s.fields) {
            String c = cast(f);
            if (c != null) {
                casts.add("'" + f.name + "' => '" + c + "',");
            }
        }
        if (!casts.isEmpty()) {
            if (p.modern()) {
                body.append("\n    /**\n     * Get the attributes that should be cast.\n     *\n")
                        .append("     * @return array<string, string>\n     */\n")
                        .append("    protected function casts(): array\n    {\n        return [\n");
                casts.forEach(c -> body.append("            ").append(c).append('\n'));
                body.append("        ];\n    }\n");
            } else {
                body.append("\n    /**\n     * The attributes that should be cast.\n     *\n")
                        .append("     * @var array<string, string>\n     */\n    protected $casts = [\n");
                casts.forEach(c -> body.append("        ").append(c).append('\n'));
                body.append("    ];\n");
            }
        }
        for (EntitySpec.Field f : s.fields) {
            if (f.isForeign()) {
                uses.add("Illuminate\\Database\\Eloquent\\Relations\\BelongsTo");
                String rm = f.relatedModel();
                body.append("\n    /**\n     * The ").append(Inflector.label(f.name).toLowerCase(java.util.Locale.ROOT))
                        .append(" of this ").append(Inflector.label(Inflector.snake(m)).toLowerCase(java.util.Locale.ROOT))
                        .append(".\n     *\n     * @return BelongsTo<").append(rm).append(", $this>\n     */\n")
                        .append("    public function ").append(f.relationName()).append("(): BelongsTo\n    {\n")
                        .append("        return $this->belongsTo(").append(rm).append("::class")
                        .append(f.name.equals(Inflector.snake(f.relationName()) + "_id") && f.refColumn.equals("id") ? ""
                                : ", '" + f.name + "'" + (f.refColumn.equals("id") ? "" : ", '" + f.refColumn + "'"))
                        .append(");\n    }\n");
            }
            if (f.type.equals("uuid")) {
                uses.add("Illuminate\\Support\\Str");
                body.append("\n    protected static function booted(): void\n    {\n")
                        .append("        static::creating(function (").append(m).append(" $model) {\n")
                        .append("            $model->").append(f.name).append(" ??= (string) Str::uuid();\n")
                        .append("        });\n    }\n");
            }
        }
        if (s.softDeletes) {
            uses.add("Illuminate\\Database\\Eloquent\\SoftDeletes");
            body.replace(0, body.indexOf("use HasFactory;") + "use HasFactory;".length(), body.substring(0,
                    body.indexOf("use HasFactory;")) + "use HasFactory, SoftDeletes;");
        }
        StringBuilder out = new StringBuilder("<?php\n\nnamespace App\\Models;\n\n");
        uses.forEach(u -> out.append("use ").append(u).append(";\n"));
        out.append("\nclass ").append(m).append(" extends Model\n{\n").append(body).append("}\n");
        add(Change.create(path, out.toString(), "The model " + m));
    }

    /** The model properties of a table that does not follow Laravel's conventions. */
    private String existingTableProperties() {
        StringBuilder b = new StringBuilder();
        if (!s.connection.isEmpty()) {
            b.append("    protected $connection = '").append(s.connection).append("';\n\n");
        }
        if (!s.primaryKey.equals("id")) {
            b.append("    protected $primaryKey = '").append(s.primaryKey).append("';\n\n");
        }
        if (!s.incrementing) {
            b.append("    public $incrementing = false;\n\n");
        }
        if (s.keyType.equals("string")) {
            b.append("    protected $keyType = 'string';\n\n");
        }
        if (!s.timestamps) {
            b.append("    /**\n     * The table has no created_at / updated_at columns.\n     *\n     * @var bool\n     */\n")
                    .append("    public $timestamps = false;\n\n");
        }
        return b.toString();
    }

    static String cast(EntitySpec.Field f) {
        if (f.type.equals("decimal") && f.scale >= 0) {
            return "decimal:" + f.scale;
        }
        switch (f.type) {
            case "boolean": return "boolean";
            case "date": return "date";
            case "datetime": case "timestamp": return "datetime";
            case "decimal": return "decimal:2";
            case "float": return "float";
            case "integer": case "bigInteger": return "integer";
            case "json": return "array";
            default: return null;
        }
    }

    // ---------------------------------------------------------------- factory

    private void factory() {
        String m = s.model;
        String path = "database/factories/" + m + "Factory.php";
        if (p.exists(path)) {
            return;
        }
        Set<String> uses = new TreeSet<>();
        uses.add("Illuminate\\Database\\Eloquent\\Factories\\Factory");
        StringBuilder defs = new StringBuilder();
        for (EntitySpec.Field f : s.fields) {
            String v = fake(f, uses);
            if (v != null) {
                defs.append("            '").append(f.name).append("' => ").append(v).append(",\n");
            }
        }
        add(Change.create(path, "<?php\n\nnamespace Database\\Factories;\n\n" + useLines(uses) + "\n"
                + "/**\n * @extends Factory<\\App\\Models\\" + m + ">\n */\n"
                + "class " + m + "Factory extends Factory\n{\n"
                + "    /**\n     * Define the model's default state.\n     *\n     * @return array<string, mixed>\n     */\n"
                + "    public function definition(): array\n    {\n        return [\n" + defs
                + "        ];\n    }\n}\n", "Test data for " + m));
    }

    /** The faker expression for a field, or null to leave it to its default. */
    String fake(EntitySpec.Field f, Set<String> uses) {
        String n = f.name;
        String u = f.unique ? "fake()->unique()->" : "fake()->";
        if (f.isForeign()) {
            String rm = f.relatedModel();
            if (p.exists("database/factories/" + rm + "Factory.php") || rm.equals(s.model)
                    || generatesFactoryFor(rm)) {
                uses.add("App\\Models\\" + rm);
                return f.nullable && rm.equals(s.model) ? "null" : rm + "::factory()";
            }
            if (!f.nullable) {
                notes.add("The factory leaves '" + f.name + "' out because " + rm + " has no factory: give it one (or a "
                        + "value) before the tests run.");
            }
            return f.nullable ? "null" : null;
        }
        switch (f.type) {
            case "enum": return "fake()->randomElement([" + options(f) + "])";
            case "boolean": return "fake()->boolean()";
            case "integer": case "bigInteger":
                return n.matches(".*(year|ano).*") ? "fake()->numberBetween(2000, 2030)"
                        : n.matches(".*(age|edad).*") ? "fake()->numberBetween(18, 90)"
                        : u + "numberBetween(0, 100)";
            case "decimal": case "float": return u + "randomFloat(2, 1, 1000)";
            case "date": return "fake()->date()";
            case "datetime": case "timestamp": return "fake()->dateTime()";
            case "time": return "fake()->time('H:i')";
            case "json": return "[]";
            case "uuid": return "fake()->uuid()";
            case "email": return u + "safeEmail()";
            case "url": return u + "url()";
            case "text": return "fake()->paragraph()";
            default:
                if (n.matches("(?:.*_)?(?:first_name|nombre)")) {
                    return u + "firstName()";
                } else if (n.matches("(?:.*_)?(?:last_name|apellido|apellidos)")) {
                    return u + "lastName()";
                } else if (n.equals("name") && s.model.matches("User|Customer|Client|Cliente|Person|Employee|Empleado|"
                        + "Contact|Contacto|Author|Autor|Student|Estudiante|Patient|Paciente|Member|Miembro")) {
                    return u + "name()";
                } else if (n.matches("(?:.*_)?(?:phone|telefono|mobile|celular)")) {
                    return u + "phoneNumber()";
                } else if (n.matches("(?:.*_)?(?:city|ciudad)")) {
                    return u + "city()";
                } else if (n.matches("(?:.*_)?(?:country|pais)")) {
                    return u + "country()";
                } else if (n.matches("(?:.*_)?(?:zip|postal_code|zipcode|codigo_postal)")) {
                    return u + "postcode()";
                } else if (n.matches("(?:.*_)?(?:company|empresa)")) {
                    return u + "company()";
                } else if (n.matches("(?:.*_)?(?:sku|code|codigo|reference|referencia|serial(?:_number)?)")) {
                    return "fake()->unique()->bothify('??-#####')";
                } else if (n.matches("(?:.*_)?(?:slug)")) {
                    return u + "slug()";
                } else if (n.matches("(?:.*_)?(?:title|titulo|subject|asunto)")) {
                    return u + "sentence(4)";
                } else if (n.matches("(?:.*_)?(?:color)")) {
                    return u + "safeColorName()";
                }
                return u + "words(3, true)";
        }
    }

    private boolean generatesFactoryFor(String model) {
        for (Change c : changes) {
            if (c.path.equals("database/factories/" + model + "Factory.php")) {
                return true;
            }
        }
        return false;
    }

    static String options(EntitySpec.Field f) {
        List<String> q = new ArrayList<>();
        f.options.forEach(o -> q.add(quote(o)));
        return String.join(", ", q);
    }

    // ---------------------------------------------------------------- requests

    private void requests() {
        for (boolean update : new boolean[] {false, true}) {
            String cls = (update ? "Update" : "Store") + s.model + "Request";
            String path = "app/Http/Requests/" + cls + ".php";
            if (p.exists(path)) {
                notes.add(path + " already exists and was not changed.");
                continue;
            }
            boolean rule = false;
            StringBuilder rules = new StringBuilder();
            for (EntitySpec.Field f : s.fields) {
                List<String> r = rules(f, update);
                if (r.isEmpty()) {
                    continue;
                }
                rule |= String.join("", r).contains("Rule::");
                rules.append("            '").append(f.name).append("' => [").append(String.join(", ", r)).append("],\n");
            }
            add(Change.create(path, "<?php\n\nnamespace App\\Http\\Requests;\n\n"
                    + "use Illuminate\\Foundation\\Http\\FormRequest;\n" + (rule ? "use Illuminate\\Validation\\Rule;\n" : "")
                    + "\nclass " + cls + " extends FormRequest\n{\n"
                    + "    /**\n     * Determine if the user is authorized to make this request.\n     */\n"
                    + "    public function authorize(): bool\n    {\n        return true;\n    }\n\n"
                    + "    /**\n     * Get the validation rules that apply to the request.\n     *\n"
                    + "     * @return array<string, \\Illuminate\\Contracts\\Validation\\ValidationRule|array<mixed>|string>\n"
                    + "     */\n    public function rules(): array\n    {\n        return [\n" + rules
                    + "        ];\n    }\n}\n", (update ? "Validation when " + article(label()) + " " : "Validation when a new ")
                    + label() + (update ? " is changed" : " is saved")));
        }
    }

    /** The validation rules of a field, as PHP list items. */
    List<String> rules(EntitySpec.Field f, boolean update) {
        List<String> r = new ArrayList<>();
        if (f.type.equals("json") || f.type.equals("uuid")) {
            return r;
        }
        r.add(f.nullable ? "'nullable'" : f.defaultValue != null || f.type.equals("boolean") ? "'sometimes'"
                : "'required'");
        switch (f.type) {
            case "string": r.add("'string'"); r.add("'max:" + (f.length > 0 ? f.length : 255) + "'"); break;
            case "text": r.add("'string'"); r.add("'max:65535'"); break;
            case "email": r.add("'email'"); r.add("'max:" + (f.length > 0 ? f.length : 255) + "'"); break;
            case "url": r.add("'url'"); r.add("'max:" + (f.length > 0 ? f.length : 255) + "'"); break;
            case "integer": case "bigInteger":
                r.add("'integer'");
                if (f.name.matches("(?:.*_)?(?:quantity|qty|stock|count|cantidad|existencias?|minimum|minimo|age|edad)")) {
                    r.add("'min:0'");
                }
                break;
            case "decimal": case "float": r.add("'numeric'"); r.add("'min:0'"); break;
            case "boolean": r.add("'boolean'"); break;
            case "date": case "datetime": case "timestamp": r.add("'date'"); break;
            case "time": r.add("'date_format:H:i'"); break;
            case "enum": r.add("Rule::in([" + options(f) + "])"); break;
            case "foreign":
                if (!s.existing || f.length == 0) {
                    r.add("'integer'");
                }
                r.add("'exists:" + f.references + "," + f.refColumn + "'");
                break;
            default: break;
        }
        if (f.unique) {
            r.add(update ? "Rule::unique('" + s.table + "', '" + f.name + "')->ignore($this->route('"
                    + routeParameter() + "')" + (s.primaryKey.equals("id") ? "" : ", '" + s.primaryKey + "'") + ")"
                    : "'unique:" + s.table + "," + f.name + "'");
        }
        return r;
    }

    /** The route parameter of the resource: {product}, {order_item}. */
    String routeParameter() {
        return Inflector.snake(s.model);
    }

    // ---------------------------------------------------------------- controller and routes

    private List<EntitySpec.Field> foreign() {
        List<EntitySpec.Field> out = new ArrayList<>();
        for (EntitySpec.Field f : s.fields) {
            if (f.isForeign()) {
                out.add(f);
            }
        }
        return out;
    }

    private String with() {
        List<String> rel = new ArrayList<>();
        foreign().forEach(f -> rel.add("'" + f.relationName() + "'"));
        return rel.isEmpty() ? "" : rel.size() == 1 ? rel.get(0) : "[" + String.join(", ", rel) + "]";
    }

    /** The column used as the name of a row of another table. */
    String titleOf(String table) {
        Map<String, String> cols = p.tables.get(table);
        if (table.equals(s.table)) {
            EntitySpec.Field t = s.titleField();
            return t == null ? "id" : t.name;
        }
        if (cols == null) {
            return "name";
        }
        for (String n : new String[] {"name", "title", "nombre", "titulo", "label", "description", "descripcion", "code",
            "email"}) {
            for (String c : cols.keySet()) {
                if (c.equalsIgnoreCase(n)) {
                    return c;
                }
            }
        }
        for (Map.Entry<String, String> e : cols.entrySet()) {
            if (e.getValue().equals("string")) {
                return e.getKey();
            }
        }
        return "id";
    }

    /** latest() needs created_at; a table without it lists the newest key first. */
    private String newestFirst() {
        return s.timestamps ? "latest()" : "orderByDesc('" + s.primaryKey + "')";
    }

    private void controller() {
        String m = s.model;
        String v = s.variable();
        String vs = s.variables();
        String path = "app/Http/Controllers/" + m + "Controller.php";
        if (p.exists(path)) {
            notes.add(path + " already exists and was not changed.");
            return;
        }
        Set<String> uses = new TreeSet<>();
        uses.add("App\\Http\\Requests\\Store" + m + "Request");
        uses.add("App\\Http\\Requests\\Update" + m + "Request");
        uses.add("App\\Models\\" + m);
        uses.add("Illuminate\\Http\\RedirectResponse");
        uses.add("Illuminate\\View\\View");
        StringBuilder lists = new StringBuilder();
        for (EntitySpec.Field f : foreign()) {
            String rm = f.relatedModel();
            uses.add("App\\Models\\" + rm);
            String t = titleOf(f.references);
            lists.append("            '").append(Inflector.camel(Inflector.plural(f.relationName()))).append("' => ")
                    .append(rm).append("::query()->orderBy('").append(t).append("')->pluck('").append(t)
                    .append("', '").append(f.refColumn).append("'),\n");
        }
        String w = with();
        String r = s.routeName();
        String views = s.viewFolder();
        String label = Inflector.label(Inflector.snake(m));
        StringBuilder c = new StringBuilder("<?php\n\nnamespace App\\Http\\Controllers;\n\n").append(useLines(uses))
                .append("\nclass ").append(m).append("Controller extends Controller\n{\n");
        c.append("    /**\n     * Display a listing of the ").append(label.toLowerCase(java.util.Locale.ROOT))
                .append(" records.\n     */\n    public function index(): View\n    {\n")
                .append("        $").append(vs).append(" = ").append(m).append("::query()\n")
                .append(w.isEmpty() ? "" : "            ->with(" + w + ")\n")
                .append("            ->").append(newestFirst()).append("\n            ->paginate(15);\n\n")
                .append("        return view('").append(views).append(".index', compact('").append(vs).append("'));\n    }\n\n");
        c.append("    /**\n     * Show the form for creating a new record.\n     */\n    public function create(): View\n    {\n")
                .append("        return view('").append(views).append(".create', [\n")
                .append("            '").append(v).append("' => new ").append(m).append("(),\n").append(lists)
                .append("        ]);\n    }\n\n");
        c.append("    /**\n     * Store a newly created record.\n     */\n    public function store(Store").append(m)
                .append("Request $request): RedirectResponse\n    {\n        $").append(v).append(" = ").append(m)
                .append("::create($request->validated());\n\n        return redirect()->route('").append(r)
                .append(".show', $").append(v).append(")->with('").append(flash).append("', '").append(label)
                .append(" created.');\n    }\n\n");
        c.append("    /**\n     * Display the record.\n     */\n    public function show(").append(m).append(" $").append(v)
                .append("): View\n    {\n")
                .append(w.isEmpty() ? "" : "        $" + v + "->load(" + w + ");\n\n")
                .append("        return view('").append(views).append(".show', compact('").append(v).append("'));\n    }\n\n");
        c.append("    /**\n     * Show the form for editing the record.\n     */\n    public function edit(").append(m)
                .append(" $").append(v).append("): View\n    {\n        return view('").append(views).append(".edit', [\n")
                .append("            '").append(v).append("' => $").append(v).append(",\n").append(lists)
                .append("        ]);\n    }\n\n");
        c.append("    /**\n     * Update the record.\n     */\n    public function update(Update").append(m)
                .append("Request $request, ").append(m).append(" $").append(v).append("): RedirectResponse\n    {\n")
                .append("        $").append(v).append("->update($request->validated());\n\n")
                .append("        return redirect()->route('").append(r).append(".show', $").append(v)
                .append(")->with('").append(flash).append("', '").append(label).append(" updated.');\n    }\n\n");
        c.append("    /**\n     * Delete the record.\n     */\n    public function destroy(").append(m).append(" $").append(v)
                .append("): RedirectResponse\n    {\n        $").append(v).append("->delete();\n\n")
                .append("        return redirect()->route('").append(r).append(".index')->with('").append(flash)
                .append("', '").append(label).append(" deleted.');\n    }\n}\n");
        add(Change.create(path, c.toString(), "The pages' controller"));
    }

    /** "->parameters([...])" when Laravel's own singular of the URL would not match the variable. */
    private String parametersCall() {
        String r = s.routeName();
        String laravelGuess = Inflector.singular(r.replace('-', '_'));
        return laravelGuess.equals(routeParameter()) && (!s.customTable() || !s.routeBase.isEmpty()) ? ""
                : "->parameters(['" + r + "' => '" + routeParameter() + "'])";
    }

    private void routes() {
        String path = "routes/web.php";
        String before = p.read(path);
        String m = s.model;
        if (before.isEmpty()) {
            notes.add("routes/web.php was not found: add Route::resource('" + s.routeName() + "', " + m
                    + "Controller::class); yourself.");
            return;
        }
        if (before.contains(m + "Controller::class")) {
            notes.add("routes/web.php already uses " + m + "Controller; the routes were not added.");
            return;
        }
        String line = "Route::resource('" + s.routeName() + "', " + m + "Controller::class)" + parametersCall()
                + (p.auth ? "->middleware('auth')" : "") + ";\n";
        String after = withUse(before, "App\\Http\\Controllers\\" + m + "Controller");
        after = after.stripTrailing() + "\n\n" + line;
        add(Change.edit(path, before, after, "The routes of the " + s.table + " pages"));
    }

    /** The PHP file with a "use" line added after the last one (or after the namespace / opening tag). */
    public static String withUse(String php, String cls) {
        if (Pattern.compile("(?m)^use\\s+" + Pattern.quote(cls) + "\\s*;").matcher(php).find()) {
            return php;
        }
        Matcher m = Pattern.compile("(?m)^use\\s+[^;]+;[ \\t]*$").matcher(php);
        int end = -1;
        while (m.find()) {
            end = m.end();
        }
        if (end >= 0) {
            return php.substring(0, end) + "\nuse " + cls + ";" + php.substring(end);
        }
        Matcher ns = Pattern.compile("(?m)^namespace\\s+[^;]+;[ \\t]*$").matcher(php);
        if (ns.find()) {
            return php.substring(0, ns.end()) + "\n\nuse " + cls + ";" + php.substring(ns.end());
        }
        int open = php.indexOf("<?php");
        int at = open < 0 ? 0 : open + 5;
        return php.substring(0, at) + "\n\nuse " + cls + ";" + php.substring(at).replaceFirst("^\\n+", "\n\n");
    }

    // ---------------------------------------------------------------- views

    private void views() {
        String dir = "resources/views/" + s.viewFolder() + "/";
        if (p.layout.equals("none") && !p.exists("resources/views/layouts/app.blade.php")) {
            layoutFile();
        }
        view(dir + "index.blade.php", Inflector.label(s.tableLabel()), index());
        view(dir + "create.blade.php", "New " + label(), createOrEdit(false));
        view(dir + "edit.blade.php", "Edit " + label(), createOrEdit(true));
        view(dir + "show.blade.php", label(), show());
        view(dir + "_form.blade.php", null, form());
    }

    /** "a" or "an" before a word. */
    static String article(String word) {
        return word.matches("(?i)[aeio].*|u(?!ni|se|sa|su).*|hour.*|honest.*") ? "an" : "a";
    }

    private String label() {
        return Inflector.label(Inflector.snake(s.model)).toLowerCase(java.util.Locale.ROOT);
    }

    private String title(String t) {
        return t.isEmpty() ? t : Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    private void view(String path, String title, String body) {
        if (p.exists(path)) {
            notes.add(path + " already exists and was not changed.");
            return;
        }
        String text = title == null ? body : wrap(title(title), body);
        add(Change.create(path, text, title == null ? "The form fields (used by create and edit)"
                : "The page: " + title(title)));
    }

    /** The page inside the project's layout. */
    private String wrap(String title, String body) {
        return wrapPage(p, title, body);
    }

    /** A page body inside the project's layout (also used by the visual builder). */
    public static String wrapPage(LaravelProfile p, String title, String body) {
        String b = indent(body, p.layout.equals("x-app-layout") ? 12 : 4);
        switch (p.layout) {
            case "x-app-layout":
                return "<x-app-layout>\n    <x-slot name=\"header\">\n"
                        + "        <h2 class=\"font-semibold text-xl text-gray-800 leading-tight\">" + esc(title) + "</h2>\n"
                        + "    </x-slot>\n\n    <div class=\"py-12\">\n        <div class=\"max-w-7xl mx-auto sm:px-6 lg:px-8\">\n"
                        + b + "        </div>\n    </div>\n</x-app-layout>\n";
            case "x-layouts.app":
                return "<x-layouts.app :title=\"__('" + title.replace("'", "\\'") + "')\">\n" + b + "</x-layouts.app>\n";
            default:
                return "@extends('layouts.app')\n\n"
                        + (p.layoutHasTitle || p.layout.equals("none") ? "@section('title', '" + title.replace("'", "\\'")
                        + "')\n\n" : "")
                        + "@section('" + p.section + "')\n" + b + "@endsection\n";
        }
    }

    static String indent(String text, int n) {
        String pad = " ".repeat(n);
        StringBuilder b = new StringBuilder();
        for (String l : text.split("\n", -1)) {
            b.append(l.isBlank() ? "" : pad + l).append('\n');
        }
        return b.toString().replaceAll("\\n+$", "\n");
    }

    static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private void layoutFile() {
        add(layoutChange(p, notes));
    }

    /** A simple layout when the project has none (also used by the visual builder); notes get what to do. */
    public static Change layoutChange(LaravelProfile p, List<String> notes) {
        boolean vite = p.exists("vite.config.js") && p.exists("resources/css/app.css") && p.exists("resources/js/app.js");
        boolean bootstrap = p.css.equals("bootstrap");
        Change c = Change.create("resources/views/layouts/app.blade.php", "<!DOCTYPE html>\n"
                + "<html lang=\"{{ str_replace('_', '-', app()->getLocale()) }}\">\n<head>\n"
                + "    <meta charset=\"utf-8\">\n    <meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n"
                + "    <meta name=\"csrf-token\" content=\"{{ csrf_token() }}\">\n"
                + "    <title>@yield('title') - {{ config('app.name', 'Laravel') }}</title>\n"
                + (vite ? "    @vite(['resources/css/app.css', 'resources/js/app.js'])\n" : "")
                + "</head>\n<body" + (p.css.equals("tailwind") ? " class=\"min-h-screen bg-gray-50 text-gray-900 antialiased\""
                : "") + ">\n"
                + "    <main" + (p.css.equals("tailwind") ? " class=\"mx-auto max-w-5xl px-4 py-8\"" : bootstrap
                ? " class=\"container py-4\"" : "") + ">\n"
                + "        @yield('content')\n    </main>\n</body>\n</html>\n", "A simple layout for the new pages");
        if (vite) {
            notes.add("The new layout loads the CSS with @vite: run npm install and npm run dev (or npm run build) to see "
                    + "the styles.");
        }
        return c;
    }

    private String flashBlock() {
        if (!p.flashInLayout.isEmpty()) {
            return "";
        }
        return "@if (session('" + flash + "'))\n    <div" + Ui.cls(ui.alert) + ">{{ session('" + flash + "') }}</div>\n"
                + "@endif\n\n";
    }

    /** Columns shown in the list: up to 5, no long text or JSON. */
    private List<EntitySpec.Field> listed() {
        List<EntitySpec.Field> out = new ArrayList<>();
        for (EntitySpec.Field f : s.fields) {
            if (out.size() < 5 && !f.type.equals("text") && !f.type.equals("json") && !f.type.equals("uuid")) {
                out.add(f);
            }
        }
        if (out.isEmpty() && !s.fields.isEmpty()) {
            out.add(s.fields.get(0));
        }
        return out;
    }

    /** How a value is shown in a page. */
    String display(EntitySpec.Field f, String v) {
        String x = "$" + v + "->" + f.name;
        switch (f.type) {
            case "foreign": return "{{ $" + v + "->" + f.relationName() + "?->" + titleOf(f.references) + " }}";
            case "boolean": return "{{ " + x + " ? __('Yes') : __('No') }}";
            case "date": return "{{ " + x + "?->format('Y-m-d') }}";
            case "datetime": case "timestamp": return "{{ " + x + "?->format('Y-m-d H:i') }}";
            case "decimal": case "float": return "{{ " + x + " !== null ? number_format((float) " + x + ", 2) : '' }}";
            case "enum": return "{{ ucfirst((string) " + x + ") }}";
            case "text": return "{{ \\Illuminate\\Support\\Str::limit((string) " + x + ", 80) }}";
            case "json": return "{{ json_encode(" + x + ") }}";
            default: return "{{ " + x + " }}";
        }
    }

    private String index() {
        String v = s.variable();
        String vs = s.variables();
        String r = s.routeName();
        StringBuilder b = new StringBuilder();
        b.append("<div").append(Ui.cls(ui.page)).append(">\n");
        b.append("    <div").append(Ui.cls(ui.header)).append(">\n        <h1").append(Ui.cls(ui.h1)).append(">")
                .append(esc(Inflector.label(s.tableLabel()))).append("</h1>\n        <a href=\"{{ route('").append(r)
                .append(".create') }}\"").append(Ui.cls(ui.primary)).append(">New ").append(label()).append("</a>\n    </div>\n\n");
        b.append(indent(flashBlock(), 4));
        b.append("    @if ($").append(vs).append("->isEmpty())\n        <p").append(Ui.cls(ui.muted)).append(">No ")
                .append(Inflector.label(s.tableLabel()).toLowerCase(java.util.Locale.ROOT)).append(" yet.</p>\n    @else\n");
        b.append("        <div").append(Ui.cls(ui.tableWrap)).append(">\n            <table").append(Ui.cls(ui.table))
                .append(">\n                <thead>\n                    <tr>\n");
        for (EntitySpec.Field f : listed()) {
            b.append("                        <th").append(Ui.cls(ui.th)).append(">").append(esc(Inflector.label(f.name)))
                    .append("</th>\n");
        }
        b.append("                        <th").append(Ui.cls(ui.th)).append("><span class=\"sr-only\">Actions</span></th>\n")
                .append("                    </tr>\n                </thead>\n                <tbody>\n");
        b.append("                    @foreach ($").append(vs).append(" as $").append(v).append(")\n")
                .append("                        <tr>\n");
        boolean first = true;
        for (EntitySpec.Field f : listed()) {
            String shown = display(f, v);
            if (first) {
                shown = "<a href=\"{{ route('" + r + ".show', $" + v + ") }}\">" + shown + "</a>";
                first = false;
            }
            b.append("                            <td").append(Ui.cls(ui.td)).append(">").append(shown).append("</td>\n");
        }
        b.append("                            <td").append(Ui.cls(ui.actions)).append(">\n")
                .append("                                <a href=\"{{ route('").append(r).append(".edit', $").append(v)
                .append(") }}\"").append(Ui.cls(ui.link)).append(">Edit</a>\n")
                .append("                                <form method=\"POST\" action=\"{{ route('").append(r)
                .append(".destroy', $").append(v).append(") }}\" style=\"display: inline\" onsubmit=\"return confirm('Delete this ")
                .append(label()).append("?')\">\n")
                .append("                                    @csrf\n                                    @method('DELETE')\n")
                .append("                                    <button type=\"submit\"").append(Ui.cls(ui.danger))
                .append(">Delete</button>\n                                </form>\n                            </td>\n")
                .append("                        </tr>\n                    @endforeach\n                </tbody>\n")
                .append("            </table>\n        </div>\n\n");
        b.append("        <div").append(Ui.cls(ui.pagination.isEmpty() && !ui.page.isEmpty() ? "mt-4" : "")).append(">{{ $")
                .append(vs).append("->links(").append(ui.pagination).append(") }}</div>\n    @endif\n</div>");
        return b.toString();
    }

    private String createOrEdit(boolean edit) {
        String v = s.variable();
        String r = s.routeName();
        StringBuilder b = new StringBuilder();
        b.append("<div").append(Ui.cls(ui.page)).append(">\n");
        b.append("    <h1").append(Ui.cls(ui.h1)).append(">").append(edit ? "Edit " + label() : "New " + label())
                .append("</h1>\n\n");
        b.append("    <form method=\"POST\" action=\"{{ route('").append(r).append(edit ? ".update', $" + v + ")" : ".store')")
                .append(" }}\"").append(Ui.cls(ui.card)).append(">\n        @csrf\n")
                .append(edit ? "        @method('PUT')\n" : "").append("\n")
                .append("        @include('").append(s.viewFolder()).append("._form')\n\n");
        b.append("        <div").append(Ui.cls(ui.buttons)).append(">\n            <button type=\"submit\"")
                .append(Ui.cls(ui.primary)).append(">").append(edit ? "Save changes" : "Save").append("</button>\n")
                .append("            <a href=\"{{ route('").append(r).append(edit ? ".show', $" + v + ")" : ".index')")
                .append(" }}\"").append(Ui.cls(ui.secondary)).append(">Cancel</a>\n        </div>\n    </form>\n</div>");
        return b.toString();
    }

    private String show() {
        String v = s.variable();
        String r = s.routeName();
        StringBuilder b = new StringBuilder();
        b.append("<div").append(Ui.cls(ui.page)).append(">\n");
        b.append("    <div").append(Ui.cls(ui.header)).append(">\n        <h1").append(Ui.cls(ui.h1)).append(">");
        EntitySpec.Field t = s.titleField();
        b.append(t == null ? title(label()) : display(t, v)).append("</h1>\n        <div").append(Ui.cls(ui.buttons))
                .append(">\n            <a href=\"{{ route('").append(r).append(".edit', $").append(v).append(") }}\"")
                .append(Ui.cls(ui.primary)).append(">Edit</a>\n            <a href=\"{{ route('").append(r)
                .append(".index') }}\"").append(Ui.cls(ui.secondary)).append(">Back to the list</a>\n        </div>\n    </div>\n\n");
        b.append(indent(flashBlock(), 4));
        b.append("    <dl").append(Ui.cls(ui.card.isEmpty() ? ui.dl : ui.card + (ui.dl.isEmpty() ? "" : " " + ui.dl)))
                .append(">\n");
        for (EntitySpec.Field f : s.fields) {
            String shown = f.type.equals("text") ? "{!! nl2br(e($" + v + "->" + f.name + ")) !!}" : display(f, v);
            b.append("        <div>\n            <dt").append(Ui.cls(ui.dt)).append(">").append(esc(Inflector.label(f.name)))
                    .append("</dt>\n            <dd").append(Ui.cls(ui.dd)).append(">").append(shown).append("</dd>\n        </div>\n");
        }
        b.append("    </dl>\n</div>");
        return b.toString() + "\n";
    }

    private String form() {
        String v = s.variable();
        StringBuilder b = new StringBuilder();
        for (EntitySpec.Field f : s.fields) {
            if (f.type.equals("json") || f.type.equals("uuid")) {
                continue;
            }
            b.append(fieldMarkup(f, v)).append('\n');
        }
        return b.toString().stripTrailing() + "\n";
    }

    /** The label, input and error message of one field, in the project's CSS framework. */
    String fieldMarkup(EntitySpec.Field f, String v) {
        String n = f.name;
        String lab = esc(Inflector.label(n)) + (f.optional() || f.type.equals("boolean") ? "" : " *");
        String old = "old('" + n + "', $" + v + "->" + n + ")";
        StringBuilder b = new StringBuilder();
        String req = f.optional() ? "" : " required";
        if (f.type.equals("boolean")) {
            b.append("<div").append(Ui.cls(ui.checkRow)).append(">\n")
                    .append("    <input type=\"hidden\" name=\"").append(n).append("\" value=\"0\">\n")
                    .append("    <input type=\"checkbox\" id=\"").append(n).append("\" name=\"").append(n)
                    .append("\" value=\"1\"").append(ui.inputClass(ui.checkbox, n)).append(" @checked(").append(old)
                    .append(")>\n    <label for=\"").append(n).append("\"")
                    .append(Ui.cls(p.css.equals("bootstrap") ? "form-check-label" : ui.label)).append(">").append(lab)
                    .append("</label>\n");
        } else {
            b.append("<div").append(Ui.cls(ui.field)).append(">\n    <label for=\"").append(n).append("\"")
                    .append(Ui.cls(ui.label)).append(">").append(lab).append("</label>\n");
            switch (f.type) {
                case "text":
                    b.append("    <textarea id=\"").append(n).append("\" name=\"").append(n).append("\" rows=\"4\"")
                            .append(ui.inputClass(ui.textarea, n)).append(req).append(">{{ ").append(old)
                            .append(" }}</textarea>\n");
                    break;
                case "enum":
                    b.append("    <select id=\"").append(n).append("\" name=\"").append(n).append("\"")
                            .append(ui.inputClass(ui.select, n)).append(req).append(">\n");
                    if (f.optional() && f.defaultValue == null) {
                        b.append("        <option value=\"\"></option>\n");
                    }
                    b.append("        @foreach ([").append(options(f)).append("] as $option)\n")
                            .append("            <option value=\"{{ $option }}\" @selected(").append(old)
                            .append(" === $option)>{{ ucfirst($option) }}</option>\n        @endforeach\n    </select>\n");
                    break;
                case "foreign":
                    String list = Inflector.camel(Inflector.plural(f.relationName()));
                    b.append("    <select id=\"").append(n).append("\" name=\"").append(n).append("\"")
                            .append(ui.inputClass(ui.select, n)).append(req).append(">\n")
                            .append("        <option value=\"\">").append(f.optional() ? "" : "Choose ...").append("</option>\n")
                            .append("        @foreach ($").append(list).append(" as $id => $name)\n")
                            .append("            <option value=\"{{ $id }}\" @selected((string) ").append(old)
                            .append(" === (string) $id)>{{ $name }}</option>\n        @endforeach\n    </select>\n");
                    break;
                default:
                    String type;
                    String value = old;
                    String extra = "";
                    switch (f.type) {
                        case "email": type = "email"; break;
                        case "url": type = "url"; break;
                        case "integer": case "bigInteger": type = "number"; extra = " step=\"1\""; break;
                        case "decimal": case "float": type = "number"; extra = " step=\"0.01\""; break;
                        case "date": type = "date"; value = "old('" + n + "', $" + v + "->" + n + "?->format('Y-m-d'))"; break;
                        case "datetime": case "timestamp":
                            type = "datetime-local";
                            value = "old('" + n + "', $" + v + "->" + n + "?->format('Y-m-d\\TH:i'))";
                            break;
                        case "time": type = "time"; value = "old('" + n + "', $" + v + "->" + n + " ? substr($" + v
                                + "->" + n + ", 0, 5) : null)"; break;
                        default: type = "text"; extra = " maxlength=\"255\"";
                    }
                    b.append("    <input type=\"").append(type).append("\" id=\"").append(n).append("\" name=\"").append(n)
                            .append("\" value=\"{{ ").append(value).append(" }}\"").append(ui.inputClass(ui.input, n))
                            .append(extra).append(req).append(">\n");
            }
        }
        b.append("    @error('").append(n).append("')\n        <p").append(Ui.cls(ui.error))
                .append(">{{ $message }}</p>\n    @enderror\n</div>\n");
        return b.toString();
    }

    // ---------------------------------------------------------------- JSON API

    private void apiController() {
        String m = s.model;
        String v = s.variable();
        String path = "app/Http/Controllers/Api/" + m + "Controller.php";
        if (p.exists(path)) {
            notes.add(path + " already exists and was not changed.");
            return;
        }
        Set<String> uses = new TreeSet<>(List.of("App\\Http\\Controllers\\Controller",
                "App\\Http\\Requests\\Store" + m + "Request", "App\\Http\\Requests\\Update" + m + "Request",
                "App\\Http\\Resources\\" + m + "Resource", "App\\Models\\" + m,
                "Illuminate\\Http\\Resources\\Json\\AnonymousResourceCollection", "Illuminate\\Http\\Response"));
        String w = with();
        String c = "<?php\n\nnamespace App\\Http\\Controllers\\Api;\n\n" + useLines(uses) + "\n"
                + "class " + m + "Controller extends Controller\n{\n"
                + "    public function index(): AnonymousResourceCollection\n    {\n"
                + "        return " + m + "Resource::collection(\n            " + m + "::query()"
                + (w.isEmpty() ? "" : "->with(" + w + ")") + "->" + newestFirst() + "->paginate(15)\n        );\n    }\n\n"
                + "    public function store(Store" + m + "Request $request): " + m + "Resource\n    {\n"
                + "        return new " + m + "Resource(" + m + "::create($request->validated()));\n    }\n\n"
                + "    public function show(" + m + " $" + v + "): " + m + "Resource\n    {\n"
                + "        return new " + m + "Resource($" + v + (w.isEmpty() ? "" : "->load(" + w + ")") + ");\n    }\n\n"
                + "    public function update(Update" + m + "Request $request, " + m + " $" + v + "): " + m + "Resource\n    {\n"
                + "        $" + v + "->update($request->validated());\n\n"
                + "        return new " + m + "Resource($" + v + ");\n    }\n\n"
                + "    public function destroy(" + m + " $" + v + "): Response\n    {\n"
                + "        $" + v + "->delete();\n\n        return response()->noContent();\n    }\n}\n";
        add(Change.create(path, c, "The JSON API controller"));
    }

    private void apiResource() {
        String m = s.model;
        String path = "app/Http/Resources/" + m + "Resource.php";
        if (p.exists(path)) {
            return;
        }
        StringBuilder f = new StringBuilder("            '" + s.primaryKey + "' => $this->" + s.primaryKey + ",\n");
        for (EntitySpec.Field x : s.fields) {
            f.append("            '").append(x.name).append("' => $this->").append(x.name).append(",\n");
            if (x.isForeign()) {
                f.append("            '").append(Inflector.snake(x.relationName())).append("' => $this->whenLoaded('")
                        .append(x.relationName()).append("'),\n");
            }
        }
        f.append("            'created_at' => $this->created_at,\n            'updated_at' => $this->updated_at,\n");
        add(Change.create(path, "<?php\n\nnamespace App\\Http\\Resources;\n\nuse Illuminate\\Http\\Request;\n"
                + "use Illuminate\\Http\\Resources\\Json\\JsonResource;\n\n"
                + "/**\n * @mixin \\App\\Models\\" + m + "\n */\nclass " + m + "Resource extends JsonResource\n{\n"
                + "    /**\n     * Transform the resource into an array.\n     *\n     * @return array<string, mixed>\n     */\n"
                + "    public function toArray(Request $request): array\n    {\n        return [\n" + f
                + "        ];\n    }\n}\n", "The JSON shape of " + article(label()) + " " + label()));
    }

    private void apiRoutes() {
        String path = "routes/api.php";
        String m = s.model;
        String line = "Route::apiResource('" + s.routeName() + "', " + m + "Controller::class)" + parametersCall() + ";\n";
        if (!p.exists(path)) {
            notes.add(p.modern() ? "This project has no API routes yet: run `php artisan install:api` (it creates "
                    + "routes/api.php and installs Sanctum), then add: " + line.trim()
                    : "routes/api.php was not found: add " + line.trim());
            return;
        }
        String before = p.read(path);
        if (before.contains(m + "Controller::class")) {
            notes.add("routes/api.php already uses " + m + "Controller; the routes were not added.");
            return;
        }
        String after = withUse(before, "App\\Http\\Controllers\\Api\\" + m + "Controller").stripTrailing() + "\n\n" + line;
        add(Change.edit(path, before, after, "The API routes (/api/" + s.routeName() + ")"));
    }

    // ---------------------------------------------------------------- tests

    private boolean pestRefreshes() {
        String pest = p.read("tests/Pest.php");
        return Pattern.compile("(?m)^[^/\\n]*RefreshDatabase").matcher(pest).find();
    }

    private void test() {
        String m = s.model;
        String path = "tests/Feature/" + m + (s.api ? "Api" : "Crud") + "Test.php";
        if (s.api && !p.exists("routes/api.php")) {
            notes.add("No API tests were written: the routes do not exist until routes/api.php is there.");
            return;
        }
        if (s.existing) {
            notes.add("No tests were written: the table already exists in your database, and Laravel's usual tests "
                    + "rebuild the database from the migrations (RefreshDatabase), which would empty a real database. "
                    + "Use a separate test database first.");
            return;
        }
        if (p.exists(path)) {
            notes.add(path + " already exists and was not changed.");
            return;
        }
        String v = s.variable();
        String r = s.routeName();
        String tbl = s.table;
        EntitySpec.Field t = s.titleField();
        String key = t == null ? null : t.name;
        List<String> required = new ArrayList<>();
        for (EntitySpec.Field f : s.fields) {
            if (!f.optional() && !f.type.equals("json") && !f.type.equals("uuid")) {
                required.add("'" + f.name + "'");
            }
        }
        boolean auth = p.auth && p.userFactory && !s.api;
        String pre = s.api ? "Json" : "";
        String data = m + "::factory()->make()->getAttributes()";
        // the parts, the same for PHPUnit and Pest
        String[][] tests = {
            {"lists_" + Inflector.plural(Inflector.snake(m)), "$" + v + " = " + m + "::factory()->create();\n\n"
                + (s.api ? "$this->getJson(route('" + r + ".index'))\n    ->assertOk()\n    ->assertJsonPath('data.0.id', $"
                + v + "->id);" : "$this->get(route('" + r + ".index'))\n    ->assertOk()" + (key == null ? ";" : "\n    ->assertSee("
                + seeValue(t, v) + ");"))},
            {"opens_the_pages", s.api ? null : "$" + v + " = " + m + "::factory()->create();\n\n"
                + "$this->get(route('" + r + ".create'))->assertOk();\n"
                + "$this->get(route('" + r + ".show', $" + v + "))->assertOk();\n"
                + "$this->get(route('" + r + ".edit', $" + v + "))->assertOk();"},
            {"creates_a_" + Inflector.snake(m), "$data = " + data + ";\n\n"
                + "$response = $this->post" + pre + "(route('" + r + ".store'), $data);\n\n"
                + (s.api ? "$response->assertCreated();\n" : "$response->assertSessionHasNoErrors();\n$response->assertRedirect();\n")
                + "$this->assertDatabaseCount('" + tbl + "', 1);" + (key == null ? "" : "\n$this->assertDatabaseHas('" + tbl
                + "', ['" + key + "' => $data['" + key + "']]);")},
            {"validates_the_required_fields", required.isEmpty() ? null : "$this->post" + pre + "(route('" + r
                + ".store'), [])\n    ->" + (s.api ? "assertJsonValidationErrors" : "assertSessionHasErrors") + "(["
                + String.join(", ", required) + "]);"},
            {"updates_a_" + Inflector.snake(m), "$" + v + " = " + m + "::factory()->create();\n$data = " + data + ";\n\n"
                + "$this->put" + pre + "(route('" + r + ".update', $" + v + "), $data)\n"
                + (s.api ? "    ->assertOk();\n" : "    ->assertSessionHasNoErrors()\n    ->assertRedirect();\n")
                + (key == null ? "" : "\n$this->assertDatabaseHas('" + tbl + "', ['id' => $" + v + "->id, '" + key
                + "' => $data['" + key + "']]);")},
            {"deletes_a_" + Inflector.snake(m), "$" + v + " = " + m + "::factory()->create();\n\n"
                + "$this->delete" + pre + "(route('" + r + ".destroy', $" + v + "))\n"
                + (s.api ? "    ->assertNoContent();\n" : "    ->assertRedirect(route('" + r + ".index'));\n")
                + "\n$this->assertModelMissing($" + v + ");"},
        };
        StringBuilder b = new StringBuilder("<?php\n\n");
        if (p.pest) {
            b.append("use App\\Models\\").append(m).append(";\n");
            if (auth) {
                b.append("use App\\Models\\User;\n");
            }
            if (!pestRefreshes()) {
                b.append("use Illuminate\\Foundation\\Testing\\RefreshDatabase;\n\nuses(RefreshDatabase::class);\n");
            }
            b.append("\nbeforeEach(function () {\n").append(s.api ? "" : "    $this->withoutVite();\n")
                    .append(auth ? "    $this->actingAs(User::factory()->create());\n" : "").append("});\n");
            for (String[] x : tests) {
                if (x[1] != null) {
                    b.append("\nit('").append(x[0].replace('_', ' ')).append("', function () {\n")
                            .append(indent(x[1].replace("$this->", "$this->"), 4)).append("});\n");
                }
            }
        } else {
            b.append("namespace Tests\\Feature;\n\nuse App\\Models\\").append(m).append(";\n");
            if (auth) {
                b.append("use App\\Models\\User;\n");
            }
            b.append("use Illuminate\\Foundation\\Testing\\RefreshDatabase;\nuse Tests\\TestCase;\n\n")
                    .append("class ").append(m).append(s.api ? "Api" : "Crud").append("Test extends TestCase\n{\n")
                    .append("    use RefreshDatabase;\n");
            if (!s.api || auth) {
                b.append("\n    protected function setUp(): void\n    {\n        parent::setUp();\n\n")
                        .append(s.api ? "" : "        $this->withoutVite();\n")
                        .append(auth ? "        $this->actingAs(User::factory()->create());\n" : "").append("    }\n");
            }
            for (String[] x : tests) {
                if (x[1] != null) {
                    b.append("\n    public function test_").append(x[0]).append("(): void\n    {\n")
                            .append(indent(x[1], 8)).append("    }\n");
                }
            }
            b.append("}\n");
        }
        add(Change.create(path, b.toString(), "Feature tests of the new " + (s.api ? "API" : "pages")));
    }

    private String seeValue(EntitySpec.Field t, String v) {
        switch (t.type) {
            case "decimal": case "float": return "number_format((float) $" + v + "->" + t.name + ", 2)";
            case "date": return "$" + v + "->" + t.name + "->format('Y-m-d')";
            case "boolean": case "json": return "'" + Inflector.label(t.name) + "'";
            case "enum": return "ucfirst($" + v + "->" + t.name + ")";
            default: return "$" + v + "->" + t.name;
        }
    }

    // ---------------------------------------------------------------- the other side of the relations

    private void parents() {
        for (EntitySpec.Field f : foreign()) {
            String rm = f.relatedModel();
            if (rm.equals(s.model)) {
                continue;
            }
            String path = "app/Models/" + rm + ".php";
            String before = p.read(path);
            if (before.isEmpty()) {
                notes.add("The model " + rm + " was not found, so it has no " + s.variables() + "() relation yet.");
                continue;
            }
            String method = Inflector.camel(Inflector.plural(Inflector.snake(s.model)));
            if (before.contains("function " + method + "(")) {
                continue;
            }
            int end = before.lastIndexOf('}');
            if (end < 0) {
                continue;
            }
            String fk = f.name.equals(Inflector.snake(rm) + "_id") && f.refColumn.equals("id") ? ""
                    : ", '" + f.name + "'" + (f.refColumn.equals("id") ? "" : ", '" + f.refColumn + "'");
            String rel = "\n    /**\n     * The " + Inflector.label(s.tableLabel()).toLowerCase(java.util.Locale.ROOT) + " of this "
                    + Inflector.label(Inflector.snake(rm)).toLowerCase(java.util.Locale.ROOT) + ".\n     *\n"
                    + "     * @return HasMany<" + s.model + ", $this>\n     */\n"
                    + "    public function " + method + "(): HasMany\n    {\n        return $this->hasMany(" + s.model
                    + "::class" + fk + ");\n    }\n";
            String body = before.substring(0, end).stripTrailing();
            String after = withUse(body + "\n" + rel + "}\n", "Illuminate\\Database\\Eloquent\\Relations\\HasMany");
            add(Change.edit(path, before, after, "The " + method + "() relation on " + rm));
            if (!s.existing && !p.exists("database/factories/" + rm + "Factory.php") && p.tables.containsKey(f.references)) {
                parentFactory(rm, f.references);
            }
        }
    }

    /** A factory for an existing model that has none, from its table's columns, so the tests can make rows. */
    private void parentFactory(String rm, String table) {
        EntitySpec ps = new EntitySpec();
        ps.model = rm;
        ps.table = table;
        Set<String> uses = new TreeSet<>(List.of("Illuminate\\Database\\Eloquent\\Factories\\Factory"));
        StringBuilder defs = new StringBuilder();
        for (Map.Entry<String, String> c : p.tables.get(table).entrySet()) {
            String n = c.getKey();
            if (n.equals("id") || n.equals("created_at") || n.equals("updated_at") || n.equals("deleted_at")
                    || n.equals("remember_token")) {
                continue;
            }
            EntitySpec.Field f = new EntitySpec.Field();
            f.name = n;
            f.type = switch (c.getValue()) {
                case "foreignId", "unsignedBigInteger" -> "foreign";
                case "text", "longText", "mediumText" -> "text";
                case "integer", "unsignedInteger", "smallInteger", "tinyInteger" -> "integer";
                case "decimal", "float", "double" -> "decimal";
                case "boolean" -> "boolean";
                case "date" -> "date";
                case "dateTime", "timestamp" -> "datetime";
                case "json" -> "json";
                default -> "string";
            };
            if (f.isForeign()) {
                f.references = Inflector.plural(n.replaceFirst("_id$", ""));
                f.nullable = true;
            }
            String v = new CrudGenerator(p, ps).fake(f, uses);
            if (v != null) {
                defs.append("            '").append(n).append("' => ").append(v).append(",\n");
            }
        }
        add(Change.create("database/factories/" + rm + "Factory.php", "<?php\n\nnamespace Database\\Factories;\n\n"
                + useLines(uses) + "\n/**\n * @extends Factory<\\App\\Models\\" + rm + ">\n */\n"
                + "class " + rm + "Factory extends Factory\n{\n    /**\n     * @return array<string, mixed>\n     */\n"
                + "    public function definition(): array\n    {\n        return [\n" + defs + "        ];\n    }\n}\n",
                "Test data for " + rm + " (the tests need it)"));
        String model = p.read("app/Models/" + rm + ".php");
        if (!model.contains("HasFactory")) {
            notes.add("Add `use HasFactory;` to the " + rm + " model so " + rm + "::factory() works.");
        }
    }

    // ---------------------------------------------------------------- helpers

    private void add(Change c) {
        changes.add(c);
    }

    static String useLines(Set<String> uses) {
        StringBuilder b = new StringBuilder();
        new LinkedHashSet<>(uses).forEach(u -> b.append("use ").append(u).append(";\n"));
        return b.toString();
    }
}
