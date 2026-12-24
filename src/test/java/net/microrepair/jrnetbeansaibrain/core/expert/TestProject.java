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

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** An invented small Laravel project in a temporary folder, for the 0.8.0 tests. */
public final class TestProject {

    final Path dir;

    public TestProject(Path dir) {
        this.dir = dir;
    }

    public TestProject file(String name, String text) throws Exception {
        Path p = dir.resolve(name);
        Files.createDirectories(p.getParent());
        Files.writeString(p, text, StandardCharsets.UTF_8);
        return this;
    }

    public String read(String name) throws Exception {
        return Files.readString(dir.resolve(name), StandardCharsets.UTF_8);
    }

    /** Laravel {@code major} with Tailwind, an @extends layout, a categories table and its model. */
    public TestProject laravel(int major) throws Exception {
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
        file("resources/views/welcome.blade.php", "<h1>Welcome</h1>\n");
        file("database/migrations/2024_01_01_000000_create_categories_table.php", "<?php\nSchema::create('categories', "
                + "function (Blueprint $table) {\n    $table->id();\n    $table->string('name');\n    $table->timestamps();\n});\n");
        file("app/Models/Category.php", "<?php\n\nnamespace App\\Models;\n\nuse Illuminate\\Database\\Eloquent\\Model;\n\n"
                + "class Category extends Model\n{\n    protected $fillable = ['name'];\n}\n");
        return this;
    }

    /** An invoices app: routes with groups, models, controllers, views, config, translations. */
    TestProject invoiceApp() throws Exception {
        file("routes/web.php", "<?php\n\nuse App\\Http\\Controllers\\InvoiceController;\n"
                + "use App\\Http\\Controllers\\ReportController;\nuse Illuminate\\Support\\Facades\\Route;\n\n"
                + "Route::get('/', function () {\n    return view('welcome');\n})->name('home');\n\n"
                + "// Route::get('/old', fn () => 1)->name('old.page');\n"
                + "Route::middleware('auth')->group(function () {\n"
                + "    Route::resource('invoices', InvoiceController::class)->except(['destroy']);\n"
                + "    Route::name('reports.')->prefix('reports')->group(function () {\n"
                + "        Route::get('/monthly', [ReportController::class, 'monthly'])->name('monthly');\n"
                + "        Route::post('/run', 'App\\Http\\Controllers\\ReportController@run')->name('run');\n"
                + "    });\n});\n"
                + "Route::get('/about', function () { $x = 1; return view('about'); })->name('about');\n");
        file("app/Models/Invoice.php", "<?php\n\nnamespace App\\Models;\n\nuse Illuminate\\Database\\Eloquent\\Model;\n"
                + "use Illuminate\\Database\\Eloquent\\Relations\\BelongsTo;\n\nclass Invoice extends Model\n{\n"
                + "    protected $fillable = [\n        'number',\n        'total',\n    ];\n\n"
                + "    public function customer(): BelongsTo\n    {\n        return $this->belongsTo(Customer::class);\n    }\n\n"
                + "    public function scopePaid($q)\n    {\n        return $q->where('paid', true);\n    }\n}\n");
        file("app/Models/Customer.php", "<?php\n\nnamespace App\\Models;\n\nuse Illuminate\\Database\\Eloquent\\Model;\n\n"
                + "class Customer extends Model\n{\n    use HasFactory;\n}\n");
        file("app/Services/Billing/TaxCalculator.php", "<?php\n\nnamespace App\\Services\\Billing;\n\n"
                + "final class TaxCalculator\n{\n}\n");
        file("app/Http/Controllers/InvoiceController.php", "<?php\n\nnamespace App\\Http\\Controllers;\n\n"
                + "use App\\Models\\Invoice;\n\nclass InvoiceController extends Controller\n{\n"
                + "    public function index()\n    {\n        $invoices = Invoice::with('custmer')->get();\n\n"
                + "        return view('invoices.index', compact('invoices'));\n    }\n\n"
                + "    public function show(Invoice $invoice)\n    {\n        $calc = new TaxCalculator();\n\n"
                + "        return redirect()->route('invoice.index');\n    }\n}\n");
        file("app/Http/Controllers/ReportController.php", "<?php\n\nnamespace App\\Http\\Controllers;\n\n"
                + "class ReportController extends Controller\n{\n    public function monthly()\n    {\n    }\n\n"
                + "    public function run()\n    {\n    }\n}\n");
        file("resources/views/invoices/index.blade.php", "@extends('layouts.app')\n@section('content')\n"
                + "<p>{{ $invoice->customer->name }}</p>\n<a href=\"{{ route('invoices.creat') }}\">New</a>\n"
                + "@include('invoices.partials.row')\n"
                + "<form method=\"POST\" action=\"{{ route('invoices.store') }}\">\n    <input name=\"number\">\n</form>\n"
                + "<form method=\"GET\" action=\"/search\">\n    <input name=\"q\">\n</form>\n"
                + "<form method=\"post\" action=\"/x\">\n    @csrf\n</form>\n@endsection\n");
        file("resources/views/invoices/partials/rows.blade.php", "<tr></tr>\n");
        file("resources/views/components/alert.blade.php", "<div>{{ $slot }}</div>\n");
        file("config/billing.php", "<?php\n\nreturn [\n    // the tax\n    'tax' => [\n        'rate' => 0.115,\n"
                + "        'name' => env('TAX_NAME', 'IVU'),\n    ],\n    'currency' => 'USD',\n];\n");
        file("lang/en/messages.php", "<?php\n\nreturn [\n    'welcome' => 'Welcome',\n    'errors' => [\n"
                + "        'missing' => 'Missing',\n    ],\n];\n");
        file("lang/es.json", "{\n    \"Save\": \"Guardar\",\n    \"Log in\": \"Entrar\"\n}\n");
        file("database/migrations/2024_02_01_000000_create_invoices_table.php", "<?php\nSchema::create('invoices', "
                + "function (Blueprint $table) {\n    $table->id();\n    $table->string('number');\n    $table->decimal('total');\n"
                + "    $table->foreignId('customer_id');\n    $table->timestamps();\n});\n");
        return this;
    }

    LaravelProfile profile() {
        return LaravelProfile.of(dir, null);
    }

    static Map<String, Change> byPath(List<Change> l) {
        return l.stream().collect(Collectors.toMap(c -> c.path, c -> c, (a, b) -> a, java.util.LinkedHashMap::new));
    }
}
