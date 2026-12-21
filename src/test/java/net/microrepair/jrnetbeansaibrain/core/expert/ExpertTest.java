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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.microrepair.jrnetbeansaibrain.core.Knowledge;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 0.7.0: the Laravel experts that work without an AI. */
class ExpertTest {

    @TempDir
    Path dir;

    private void file(String name, String text) throws Exception {
        Path p = dir.resolve(name);
        Files.createDirectories(p.getParent());
        Files.writeString(p, text, StandardCharsets.UTF_8);
    }

    /** A small Laravel project of the given major version, without vendor/. */
    private LaravelProfile project(int major) throws Exception {
        file("artisan", "#!/usr/bin/env php\n");
        file("composer.json", "{\"require\": {\"php\": \"^8." + (major <= 10 ? 1 : major <= 12 ? 2 : 3)
                + "\", \"laravel/framework\": \"^" + major + ".0\"}}");
        file("composer.lock", "{\"packages\": [{\"name\": \"laravel/framework\", \"version\": \"v" + major + ".5.0\"}]}");
        file("package.json", "{\"devDependencies\": {\"tailwindcss\": \"^4.0\", \"vite\": \"^6\"}}");
        if (major >= 11) {
            file("bootstrap/app.php", "<?php\nreturn Application::configure(basePath: dirname(__DIR__))\n"
                    + "    ->withRouting(web: __DIR__.'/../routes/web.php')->create();\n");
            file("app/Http/Controllers/Controller.php", "<?php\n\nnamespace App\\Http\\Controllers;\n\n"
                    + "abstract class Controller\n{\n    //\n}\n");
        } else {
            file("app/Http/Kernel.php", "<?php\n");
            file("app/Http/Controllers/Controller.php", "<?php\n\nnamespace App\\Http\\Controllers;\n\n"
                    + "use Illuminate\\Foundation\\Auth\\Access\\AuthorizesRequests;\n"
                    + "use Illuminate\\Foundation\\Validation\\ValidatesRequests;\n"
                    + "use Illuminate\\Routing\\Controller as BaseController;\n\n"
                    + "class Controller extends BaseController\n{\n    use AuthorizesRequests, ValidatesRequests;\n}\n");
        }
        file("routes/web.php", "<?php\n\nuse Illuminate\\Support\\Facades\\Route;\n\nRoute::get('/', function () {\n"
                + "    return view('welcome');\n});\n");
        file("resources/views/layouts/app.blade.php", "<html><body>@if (session('status')) {{ session('status') }} @endif"
                + "@yield('content')</body></html>\n");
        file("database/migrations/2024_01_01_000000_create_categories_table.php", "<?php\nSchema::create('categories', "
                + "function (Blueprint $table) {\n    $table->id();\n    $table->string('name');\n    $table->timestamps();\n});\n");
        file("app/Models/Category.php", "<?php\n\nnamespace App\\Models;\n\nuse Illuminate\\Database\\Eloquent\\Model;\n\n"
                + "class Category extends Model\n{\n    protected $fillable = ['name'];\n}\n");
        return LaravelProfile.of(dir, null);
    }

    private static Map<String, Change> byPath(List<Change> l) {
        return l.stream().collect(Collectors.toMap(c -> c.path, c -> c, (a, b) -> a, java.util.LinkedHashMap::new));
    }

    // ---------------------------------------------------------------- names and requests

    @Test
    void namesFollowLaravel() {
        assertEquals("categories", Inflector.plural("category"));
        assertEquals("statuses", Inflector.plural("status"));
        assertEquals("shelves", Inflector.plural("shelf"));
        assertEquals("people", Inflector.plural("person"));
        assertEquals("productos", Inflector.plural("producto"));
        assertEquals("products", Inflector.plural("products"));
        assertEquals("category", Inflector.singular("categories"));
        assertEquals("status", Inflector.singular("statuses"));
        assertEquals("cliente", Inflector.singular("clientes"));
        assertEquals("proveedor", Inflector.singular("proveedores"));
        assertEquals("OrderItem", Inflector.model("order_items"));
        assertEquals("SKU", Inflector.label("sku"));
        assertEquals("Category", Inflector.label("category_id"));
        assertEquals("an", CrudGenerator.article("order"));
        assertEquals("a", CrudGenerator.article("product"));
    }

    @Test
    void requestsAreReadInEnglishAndSpanish() throws Exception {
        LaravelProfile p = project(12);
        EntitySpec s = SpecParser.crud("Create a CRUD for products with name, sku unique, price, stock integer default 0, "
                + "active, category, status (draft, published; default draft), released_on date", p);
        assertEquals("Product", s.model);
        assertEquals("products", s.table);
        assertEquals("string", s.field("name").type);
        assertTrue(s.field("sku").unique);
        assertEquals("decimal", s.field("price").type);
        assertEquals("0", s.field("stock").defaultValue);
        assertEquals("boolean", s.field("active").type);
        // "category" with a categories table is a foreign key
        assertEquals("foreign", s.field("category_id").type);
        assertEquals("categories", s.field("category_id").references);
        assertEquals(List.of("draft", "published"), s.field("status").options);
        assertEquals("draft", s.field("status").defaultValue);
        assertEquals("date", s.field("released_on").type);

        EntitySpec es = SpecParser.crud("crea un crud de proveedores con nombre, correo unico, telefono, notas", p);
        assertEquals("Proveedor", es.model);
        assertEquals("proveedores", es.table);
        assertTrue(es.customTable(), "Laravel would look for 'proveedors'");
        assertEquals("email", es.field("correo").type);
        assertTrue(es.field("correo").unique);
        assertEquals("text", es.field("notas").type);
        assertTrue(es.field("notas").nullable);

        assertEquals("suppliers", SpecParser.crud("create a module to manage the suppliers of the shop", p).table);
        assertTrue(SpecParser.crud("make a JSON API for orders with number unique", p).api);
        assertEquals("string", SpecParser.crud("crud for orders with number unique", p).field("number").type);
        assertEquals("foreign", SpecParser.crud("crud for posts with title, author belongs to users", p)
                .field("author_id").type);
        assertNull(SpecParser.crud("create a crud", p));
    }

    // ---------------------------------------------------------------- CRUD generator

    @Test
    void crudFollowsTheVersionAndTheProject() throws Exception {
        LaravelProfile p = project(12);
        EntitySpec s = SpecParser.crud("crud for products with name, price decimal, active, category, "
                + "status (draft, published; default draft)", p);
        CrudGenerator g = new CrudGenerator(p, s).at(LocalDateTime.of(2026, 12, 20, 10, 0, 0));
        Map<String, Change> c = byPath(g.generate());
        assertTrue(c.containsKey("database/migrations/2026_12_20_100000_create_products_table.php"), c.keySet().toString());
        String migration = c.get("database/migrations/2026_12_20_100000_create_products_table.php").after;
        assertTrue(migration.contains("$table->foreignId('category_id')->constrained('categories')->cascadeOnDelete();"));
        assertTrue(migration.contains("$table->string('status', 20)->default('draft');"));
        assertTrue(migration.contains("$table->boolean('active')->default(true);"));
        String model = c.get("app/Models/Product.php").after;
        assertTrue(model.contains("protected function casts(): array"), "Laravel 11+ style");
        assertTrue(model.contains("/** @use HasFactory<ProductFactory> */"));
        assertTrue(model.contains("public function category(): BelongsTo"));
        assertTrue(model.contains("'status' => 'draft',"), "defaults of new models");
        String store = c.get("app/Http/Requests/StoreProductRequest.php").after;
        assertTrue(store.contains("'status' => ['sometimes', Rule::in(['draft', 'published'])],"));
        assertTrue(store.contains("'category_id' => ['required', 'integer', 'exists:categories,id'],"));
        String ctrl = c.get("app/Http/Controllers/ProductController.php").after;
        assertTrue(ctrl.contains("->with('category')"), "no N+1 in the list");
        assertTrue(ctrl.contains("->with('status', 'Product created.')"), "the layout's flash key");
        assertTrue(ctrl.contains("'categories' => Category::query()->orderBy('name')->pluck('name', 'id'),"));
        assertTrue(c.get("routes/web.php").after.contains("use App\\Http\\Controllers\\ProductController;"));
        assertTrue(c.get("routes/web.php").after.endsWith("Route::resource('products', ProductController::class);\n"));
        String form = c.get("resources/views/products/_form.blade.php").after;
        assertTrue(form.contains("<input type=\"hidden\" name=\"active\" value=\"0\">"), "unchecked boxes are sent too");
        assertTrue(form.contains("@foreach ($categories as $id => $name)"));
        assertTrue(c.get("resources/views/products/index.blade.php").after.startsWith("@extends('layouts.app')"));
        assertFalse(c.get("resources/views/products/index.blade.php").after.contains("session('status')"),
                "the layout already shows the flash message");
        assertTrue(c.get("app/Models/Category.php").after.contains("public function products(): HasMany"));
        assertTrue(c.containsKey("database/factories/CategoryFactory.php"), "the tests need the parent's factory");
        assertTrue(c.get("database/factories/ProductFactory.php").after.contains("'category_id' => Category::factory(),"));
        String test = c.get("tests/Feature/ProductCrudTest.php").after;
        assertTrue(test.contains("$this->withoutVite();") && test.contains("public function test_opens_the_pages(): void"));
    }

    @Test
    void laravel10GetsPropertiesAndSpanishNamesGetTheirTable() throws Exception {
        LaravelProfile p = project(10);
        Map<String, Change> c = byPath(new CrudGenerator(p, SpecParser.crud("crud de proveedores con nombre, activo",
                p)).generate());
        String model = c.get("app/Models/Proveedor.php").after;
        assertTrue(model.contains("protected $casts = ["), "Laravel 10 style");
        assertFalse(model.contains("@use HasFactory"));
        assertTrue(model.contains("protected $table = 'proveedores';"));
        assertTrue(c.get("routes/web.php").after.contains(
                "Route::resource('proveedores', ProveedorController::class)->parameters(['proveedores' => 'proveedor']);"));
    }

    // ---------------------------------------------------------------- new fields

    @Test
    void newFieldGoesEverywhereInTheProjectsStyle() throws Exception {
        LaravelProfile p0 = project(13);
        file("database/migrations/2024_01_02_000000_create_tasks_table.php", "<?php\nSchema::create('tasks', function "
                + "(Blueprint $table) {\n    $table->id();\n    $table->string('title');\n    $table->text('description')"
                + "->nullable();\n    $table->timestamps();\n});\n");
        file("app/Models/Task.php", "<?php\n\nnamespace App\\Models;\n\nuse Illuminate\\Database\\Eloquent\\Model;\n\n"
                + "class Task extends Model\n{\n    protected $fillable = ['title', 'description'];\n}\n");
        file("app/Http/Requests/StoreTaskRequest.php", "<?php\n\nnamespace App\\Http\\Requests;\n\n"
                + "use Illuminate\\Foundation\\Http\\FormRequest;\n\nclass StoreTaskRequest extends FormRequest\n{\n"
                + "    public function rules(): array\n    {\n        return [\n            'title' => ['required', "
                + "'string'],\n        ];\n    }\n}\n");
        file("resources/views/tasks/form.blade.php", "<form method=\"POST\" action=\"{{ route('tasks.store') }}\">\n"
                + "    @csrf\n    <div>\n        <label for=\"title\" class=\"lbl\">Title</label>\n        <input\n"
                + "            id=\"title\"\n            type=\"text\"\n            name=\"title\"\n"
                + "            value=\"{{ old('title', $task?->title) }}\"\n            class=\"inp\"\n"
                + "            placeholder=\"What?\"\n        >\n        @error('title')\n            <p>{{ $message }}</p>\n"
                + "        @enderror\n    </div>\n\n    <button type=\"submit\">Save</button>\n</form>\n");
        file("resources/views/tasks/index.blade.php", "@foreach ($tasks as $task)\n    <table>\n        <tr><th>Title</th>"
                + "</tr>\n    </table>\n@endforeach\n<table>\n    <thead>\n        <tr>\n            <th class=\"h\">Title</th>\n"
                + "            <th></th>\n        </tr>\n    </thead>\n    <tbody>\n        @foreach ($tasks as $task)\n"
                + "        <tr>\n            <td class=\"c\">{{ $task->title }}</td>\n            <td>edit</td>\n"
                + "        </tr>\n        @endforeach\n    </tbody>\n</table>\n");
        file("tests/Feature/TaskTest.php", "<?php\n$this->post(route('tasks.store'), [\n    'title' => 'A',\n]);\n"
                + "$this->post(route('tasks.store'), [])->assertSessionHasErrors('title');\n");
        LaravelProfile p = LaravelProfile.of(dir, null);
        assertEquals(13, p.major);
        EntitySpec s = FieldAdder.target("Add a priority field to tasks (low, normal, high; default normal). It must be "
                + "shown in the task list.", p);
        assertNotNull(s);
        assertEquals("Task", s.model);
        assertEquals(1, s.fields.size(), s.toString());
        EntitySpec s2 = FieldAdder.target("add a due_date date to tasks", p);
        FieldAdder a2 = new FieldAdder(p, s2).at(LocalDateTime.of(2026, 1, 1, 0, 0));
        Map<String, Change> c2 = byPath(a2.generate());
        assertTrue(c2.get("tests/Feature/TaskTest.php").after.contains("'due_date' => '2030-01-15',"),
                "a required field is added to the data the tests send");
        assertTrue(c2.get("tests/Feature/TaskTest.php").after.contains("[])->assertSessionHasErrors"),
                "the empty array of the validation test stays empty");
        assertTrue(a2.notes.stream().anyMatch(n -> n.contains("nullable in the table")));

        Map<String, Change> c = byPath(new FieldAdder(p, s).at(LocalDateTime.of(2026, 1, 1, 0, 0)).generate());
        assertTrue(c.get("database/migrations/2026_01_01_000000_add_priority_to_tasks_table.php").after
                .contains("$table->string('priority', 20)->default('normal');"));
        String model = c.get("app/Models/Task.php").after;
        assertTrue(model.contains("protected $fillable = ['title', 'description', 'priority'];"));
        String rules = c.get("app/Http/Requests/StoreTaskRequest.php").after;
        assertTrue(rules.contains("'priority' => ['sometimes', Rule::in(['low', 'normal', 'high'])],"), rules);
        assertTrue(rules.contains("use Illuminate\\Validation\\Rule;"));
        String form = c.get("resources/views/tasks/form.blade.php").after;
        assertTrue(form.contains("<label for=\"priority\" class=\"lbl\">Priority</label>"), form);
        assertTrue(form.contains("<select id=\"priority\" name=\"priority\" class=\"inp\">"), "the classes of the copy");
        assertTrue(form.contains("@selected(old('priority', $task?->priority ?? 'normal') === $option)"));
        assertFalse(form.substring(form.indexOf("for=\"priority\"")).contains("What?"),
                "the other field's placeholder is not copied");
        assertTrue(form.indexOf("name=\"priority\"") < form.indexOf("<button"), "before the buttons");
        String index = c.get("resources/views/tasks/index.blade.php").after;
        assertTrue(index.contains("<th class=\"h\">Priority</th>"), index);
        assertTrue(index.contains("<td class=\"c\">{{ ucfirst((string) $task->priority) }}</td>"));
    }

    @Test
    void richFormsSharedRulesAndUrlTests() throws Exception {
        project(13);
        file("database/migrations/2024_01_02_000000_create_inventories_table.php", "<?php\nSchema::create('inventories', "
                + "function (Blueprint $table) {\n    $table->id();\n    $table->string('name');\n    $table->integer('quantity')"
                + ";\n    $table->decimal('price', 10, 2);\n    $table->timestamps();\n});\n");
        file("app/Models/Inventory.php", "<?php\n\nnamespace App\\Models;\n\nclass Inventory extends Model\n{\n"
                + "    protected $fillable = ['name', 'quantity', 'price'];\n}\n");
        file("app/Http/Controllers/InventoryController.php", "<?php\n\nnamespace App\\Http\\Controllers;\n\n"
                + "class InventoryController extends Controller\n{\n    public function store(Request $request)\n    {\n"
                + "        Inventory::create($request->validate($this->rules()));\n    }\n\n"
                + "    private function rules(?Inventory $inventory = null): array\n    {\n        return [\n"
                + "            'name' => ['required', 'string'],\n            'price' => ['required', 'numeric'],\n        ];\n"
                + "    }\n}\n");
        file("resources/views/inventories/_form.blade.php", "<section>\n    <div class=\"grid\">\n        <div>\n"
                + "            <label for=\"name\" class=\"l\">\n                Item Name <span class=\"r\">*</span>\n"
                + "            </label>\n            <input type=\"text\" id=\"name\" name=\"name\" value=\"{{ old('name', "
                + "$editMode ? $item->name : '') }}\">\n            <p class=\"help\">\n                A clear name.\n"
                + "            </p>\n            @error('name')\n                <p class=\"e\">{{ $message }}</p>\n"
                + "            @enderror\n        </div>\n\n        <div>\n            <label for=\"price\" class=\"l\">\n"
                + "                Unit Price (USD) <span class=\"r\">*</span>\n            </label>\n"
                + "            <input type=\"number\" id=\"price\" name=\"price\" step=\"0.01\" value=\"{{ old('price', "
                + "$editMode ? $item->price : '0.00') }}\">\n            @error('price')\n"
                + "                <p class=\"e\">{{ $message }}</p>\n            @enderror\n        </div>\n    </div>\n"
                + "</section>\n");
        file("resources/views/inventories/index.blade.php", "<form method=\"GET\"><select name=\"name\"></select></form>\n"
                + "@foreach ($categories as $category) {{ $category }} @endforeach\n<table>\n<thead><tr>\n"
                + "@foreach ([\n    'name' => 'Name',\n    'price' => 'Price',\n] as $key => $label)\n"
                + "    <th class=\"h\">{{ $label }}</th>\n@endforeach\n</tr></thead>\n<tbody>\n"
                + "@forelse ($items as $item)\n<tr>\n    <td class=\"c\">{{ $item->name }}</td>\n"
                + "    <td class=\"c\">${{ number_format($item->price, 2) }}</td>\n</tr>\n@empty\n"
                + "<tr><td colspan=\"2\">None</td></tr>\n@endforelse\n</tbody>\n</table>\n");
        file("tests/Feature/InventoryTest.php", "<?php\n    public function test_store(): void\n    {\n"
                + "        $payload = [\n            'name' => 'A',\n            'price' => 1,\n        ];\n"
                + "        $this->post('/inventories', $payload);\n        $this->put(\"/inventories/{$i->id}\", [\n"
                + "            'name' => 'B',\n        ]);\n        $this->post('/inventories', [])->assertSessionHasErrors();\n"
                + "    }\n");
        LaravelProfile p = LaravelProfile.of(dir, null);
        EntitySpec s = FieldAdder.target("add a field cost decimal to inventories", p);
        Map<String, Change> c = byPath(new FieldAdder(p, s).at(LocalDateTime.of(2026, 1, 1, 0, 0)).generate());
        assertTrue(c.get("app/Http/Controllers/InventoryController.php").after
                .contains("'cost' => ['required', 'numeric', 'min:0'],"), "the controller's shared rules()");
        String form = c.get("resources/views/inventories/_form.blade.php").after;
        String copy = form.substring(form.indexOf("for=\"cost\""));
        assertTrue(form.indexOf("name=\"price\"") < form.indexOf("name=\"cost\""), "after the field it was copied from");
        assertTrue(copy.contains("name=\"cost\"") && !form.contains("cost=\""), "the attribute name stays 'name'");
        assertTrue(copy.contains("Cost <span class=\"r\">*</span>"), copy);
        assertFalse(copy.contains("Unit Price") || copy.contains("A clear name"));
        assertTrue(copy.contains("$editMode ? $item->cost : '0.00'"));
        assertEquals(1, copy.split("step=").length - 1, "one step attribute");
        String index = c.get("resources/views/inventories/index.blade.php").after;
        assertTrue(index.contains("'cost' => 'Cost',"), "the header array");
        assertTrue(index.contains("<td class=\"c\">{{ $item->cost !== null"), index);
        assertTrue(index.contains("colspan=\"3\""));
        assertFalse(index.contains("<select name=\"cost\""), "the GET filter form is not the record form");
        String tests = c.get("tests/Feature/InventoryTest.php").after;
        assertEquals(2, tests.split("'cost' => 9.99,").length - 1, "the $payload array and the PUT to the URL");
        assertTrue(tests.contains("'/inventories', [])"));
        assertTrue(new LaravelExpert(dir, null, null).handle("add a field age to products", "").message
                .contains("`inventories` (Inventory)"), "a table that does not exist: the tables are listed");
    }

    // ---------------------------------------------------------------- review

    @Test
    void reviewerFindsAndFixes() throws Exception {
        LaravelProfile p = project(11);
        file("app/Models/Order.php", "<?php\n\nnamespace App\\Models;\n\nuse Illuminate\\Database\\Eloquent\\Model;\n\n"
                + "class Order extends Model\n{\n    protected $guarded = [];\n\n    protected $dates = ['paid_at'];\n\n"
                + "    public function customer()\n    {\n        return $this->belongsTo(Customer::class);\n    }\n}\n");
        file("app/Http/Controllers/OrderController.php", "<?php\n\nnamespace App\\Http\\Controllers;\n\n"
                + "use App\\Http\\Requests\\StoreOrderRequest;\nuse App\\Models\\Order;\nuse Illuminate\\Http\\Request;\n\n"
                + "class OrderController extends Controller\n{\n    public function index(Request $request)\n    {\n"
                + "        $rows = DB::select(\"select * from orders where status = '$request->status'\");\n"
                + "        $slug = str_slug($request->name);\n        return view('orders.index', ['orders' => Order::all()]);\n"
                + "    }\n\n    public function store(StoreOrderRequest $request)\n    {\n"
                + "        Order::create($request->all());\n    }\n\n    public function update(Request $request, Order $o)\n"
                + "    {\n        $this->authorize('update', $o);\n        $this->validate($request, ['total' => 'required']);\n"
                + "    }\n}\n");
        file("resources/views/orders/index.blade.php", "@foreach ($orders as $order)\n    {{ $order->customer->name }}\n"
                + "    {!! $order->notes !!} {!! nl2br(e($order->notes)) !!}\n"
                + "    <form method=\"POST\" action=\"/x\"><button>Go</button></form>\n@endforeach\n");
        file("routes/web.php", "<?php\n\nuse Illuminate\\Support\\Facades\\Route;\n\n"
                + "Route::get('/orders', 'OrderController@index');\nRoute::post('/a', [A::class, 'b'])->name('admin.update');\n");
        file("resources/views/admin.blade.php", "<form method=\"POST\" action=\"{{ route('admin.update') }}\">@csrf</form>\n");
        Reviewer r = new Reviewer(p);
        List<Reviewer.Finding> f = r.reviewProject(500);
        List<String> rules = new ArrayList<>();
        f.forEach(x -> rules.add(x.rule));
        for (String want : new String[] {"sql-injection", "removed-helper", "mass-assignment", "controller-authorize",
            "controller-validate", "dates-property", "guarded-empty", "unescaped-output", "n-plus-one", "csrf",
            "string-action", "unbounded-list"}) {
            assertTrue(rules.contains(want), want + " in " + rules);
        }
        assertEquals(1, rules.stream().filter("unescaped-output"::equals).count(), "nl2br(e()) is safe");
        assertFalse(rules.contains("method-spoofing"), "admin.update is a POST route");
        Map<String, String[]> fixes = r.fixes(f);
        String ctrl = fixes.get("app/Http/Controllers/OrderController.php")[1];
        assertTrue(ctrl.contains("Str::slug($request->name)") && ctrl.contains("use Illuminate\\Support\\Str;"));
        assertTrue(ctrl.contains("Order::create($request->validated());"));
        assertTrue(ctrl.contains("Gate::authorize('update', $o);") && ctrl.contains("$request->validate(['total'"));
        assertTrue(ctrl.contains("DB::select(\"select * from orders"), "no automatic fix for SQL: a person decides");
        String model = fixes.get("app/Models/Order.php")[1];
        assertFalse(model.contains("$dates"));
        assertTrue(model.contains("protected function casts(): array") && model.contains("'paid_at' => 'datetime',"));
        assertTrue(fixes.get("routes/web.php")[1].contains("Route::get('/orders', [OrderController::class, 'index']);"));
        assertTrue(fixes.get("resources/views/orders/index.blade.php")[1].contains("@csrf"));
        assertTrue(Reviewer.report(List.of(), 5).startsWith("No problems"));
    }

    // ---------------------------------------------------------------- the router and the knowledge

    @Test
    void expertRoutesRequests() throws Exception {
        project(12);
        LaravelExpert ex = new LaravelExpert(dir, null, null);
        assertEquals("crud", ex.handle("crud for products with name, price decimal", "").kind);
        assertEquals("crud", ex.handle("crea una tabla de clientes con nombre y correo", "").kind);
        assertEquals("version", ex.handle("can I upgrade to a newer laravel?", "").kind);
        assertEquals("review", ex.handle("review the project", "").kind);
        assertEquals("review", ex.handle("revisa el proyecto", "").kind);
        assertNull(ex.handle("in store() check if the user is admin before saving", ""), "a coding request");
        assertNull(ex.handle("how do I send an email?", ""));
        LaravelExpert.Result empty = ex.handle("create a crud for invoices", "");
        assertTrue(empty.changes.stream().anyMatch(c -> c.path.endsWith("_create_invoices_table.php")
                && c.after.contains("$table->string('name');")), "no fields and no AI: a name column");
        assertTrue(empty.message.contains("named no fields"));
        // with the local model: it gives the fields as JSON
        LaravelExpert withAi = new LaravelExpert(dir, null, m -> "Sure:\n{\"entity\":\"Invoice\",\"api\":true,\"fields\":["
                + "{\"name\":\"number\",\"type\":\"string\",\"unique\":true},{\"name\":\"total\",\"type\":\"decimal\"},"
                + "{\"name\":\"status\",\"type\":\"enum\",\"options\":[\"draft\",\"paid\"],\"default\":\"draft\"}]}");
        LaravelExpert.Result r = withAi.handle("create a module for invoices", "");
        assertTrue(r.usedAi);
        assertTrue(r.message.contains("| number |") && r.message.contains("| total |"));
        assertFalse(r.message.contains("JSON API"), "the request asked for pages; the model's \"api\" is not used");
        assertEquals("crud", new LaravelExpert(dir, null, null).handle("/expert crud for tags with name", "").kind);
    }

    @Test
    void knowledgeCardsFollowTheVersion() throws Exception {
        project(10);
        Knowledge k10 = Knowledge.load(dir);
        assertEquals(10, k10.major());
        List<String> t10 = k10.find("where do I register a middleware alias kernel", 3, 9000).stream().map(c -> c.title)
                .collect(Collectors.toList());
        assertTrue(t10.contains("Laravel 10 project structure"), t10.toString());
        assertFalse(t10.contains("Laravel 11+ project structure"));
        Knowledge k12 = Knowledge.load(dir).forVersion(12);
        List<String> t12 = k12.find("where do I register a middleware alias bootstrap", 3, 9000).stream()
                .map(c -> c.title).collect(Collectors.toList());
        assertTrue(t12.contains("Laravel 11+ project structure"), t12.toString());
        assertFalse(t12.contains("Laravel 10 project structure"));
        assertFalse(Knowledge.text(k12.find("upgrade laravel12 composer", 3, 9000)).contains("Upgrade Laravel 11 to 12"),
                "the 11 to 12 guide is for Laravel 11 projects only");
        assertTrue(Knowledge.load(dir).forVersion(11).find("upgrade laravel12 composer", 1, 9000).get(0).title
                .equals("Upgrade Laravel 11 to 12"));
        assertTrue(new LaravelExpert(dir, null, null).knowledgeAnswer("how do queues and jobs work?").message
                .contains("Queues and jobs"));
    }
}
