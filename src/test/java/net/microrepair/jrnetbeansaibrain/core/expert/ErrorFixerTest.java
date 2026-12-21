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

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 0.8.0: the project index (names used as strings) and the one-click error fixes. */
class ErrorFixerTest {

    @TempDir
    Path dir;
    TestProject tp;

    @BeforeEach
    void project() throws Exception {
        tp = new TestProject(dir).laravel(12).invoiceApp();
    }

    @Test
    void theIndexKnowsTheNames() {
        LaravelIndex x = LaravelIndex.of(tp.profile());
        assertTrue(x.routes.containsKey("home"), x.routes.keySet().toString());
        assertTrue(x.routes.containsKey("about"), x.routes.keySet().toString());
        assertFalse(x.routes.containsKey("old.page"), "a commented route is not a route");
        assertTrue(x.routes.containsKey("invoices.index"));
        assertTrue(x.routes.containsKey("invoices.edit"));
        assertFalse(x.routes.containsKey("invoices.destroy"), "->except(['destroy'])");
        assertTrue(x.routes.containsKey("reports.monthly"), x.routes.keySet().toString());
        assertTrue(x.routes.containsKey("reports.run"));
        assertEquals("ReportController@monthly", x.actionOf("reports.monthly"));
        assertEquals("ReportController@run", x.actionOf("reports.run"));
        assertEquals("InvoiceController@index", x.actionOf("invoices.index"));
        assertTrue(x.routes.get("reports.monthly").detail.startsWith("GET /monthly"), x.routes.get("reports.monthly").detail);
        assertEquals(15, x.routes.get("reports.monthly").line);
        assertTrue(x.views.containsKey("invoices.partials.rows"));
        assertTrue(x.views.containsKey("layouts.app"));
        assertTrue(x.components.containsKey("alert"));
        assertTrue(x.config.containsKey("billing.tax.rate"), x.config.keySet().toString());
        assertTrue(x.config.containsKey("billing.currency"));
        assertEquals(6, x.config.get("billing.tax.rate").line);
        assertTrue(x.lang.containsKey("messages.errors.missing"), x.lang.keySet().toString());
        assertTrue(x.lang.containsKey("Log in"));
        assertEquals(List.of("number", "total"), x.models.get("Invoice").fillable);
        assertTrue(x.models.get("Invoice").relations.containsKey("customer"));
        assertFalse(x.models.get("Invoice").relations.containsKey("scopePaid"));
        assertEquals("App\\Services\\Billing\\TaxCalculator", x.classNamed("TaxCalculator"));
        assertTrue(x.actions.containsKey("InvoiceController@show"));
        assertEquals(List.of("invoices.create"), LaravelIndex.closest("invoices.creat", x.routes.keySet(), 3));
    }

    @Test
    void massAssignment() throws Exception {
        ErrorFixer.Fix f = new ErrorFixer(tp.profile()).fix("Add [status] to fillable property to allow mass assignment "
                + "on [App\\Models\\Invoice].", List.of());
        assertEquals("fillable", f.kind);
        assertEquals(1, f.changes.size());
        assertTrue(f.changes.get(0).after.contains("        'total',\n        'status',\n    ];"), f.changes.get(0).after);
        // a model without $fillable gets one
        ErrorFixer.Fix g = new ErrorFixer(tp.profile()).fix("Add [name] to fillable property to allow mass assignment "
                + "on [App\\Models\\Customer].", List.of());
        String c = g.changes.get(0).after;
        assertTrue(c.contains("    use HasFactory;\n\n    /**"), c);
        assertTrue(c.contains("protected $fillable = [\n        'name',\n    ];\n}"), c);
    }

    @Test
    void routeAndViewNamesWithATypo() {
        ErrorFixer fx = new ErrorFixer(tp.profile());
        ErrorFixer.Fix r = fx.fix("Route [invoice.index] not defined.", List.of("app/Http/Controllers/InvoiceController.php:22"));
        assertEquals("route", r.kind);
        assertEquals(1, r.changes.size(), r.text.toString());
        assertTrue(r.changes.get(0).after.contains("redirect()->route('invoices.index')"));
        // a Blade error: the view file is in the frames
        ErrorFixer.Fix b = fx.fix("Route [invoices.creat] not defined. (View: resources/views/invoices/index.blade.php)",
                List.of("resources/views/invoices/index.blade.php"));
        assertTrue(b.changes.get(0).after.contains("route('invoices.create')"), b.text.toString());
        ErrorFixer.Fix v = fx.fix("View [invoices.partials.row] not found.", List.of("resources/views/invoices/index.blade.php:5"));
        assertEquals("view", v.kind);
        assertTrue(v.changes.get(0).after.contains("@include('invoices.partials.rows')"), v.text.toString());
        ErrorFixer.Fix none = fx.fix("Route [zzz.qqq] not defined.", List.of());
        assertTrue(none.changes.isEmpty());
        assertTrue(none.text.toString().contains("->name('zzz.qqq')"));
    }

    @Test
    void columnsAndTables() {
        ErrorFixer fx = new ErrorFixer(tp.profile()).at(LocalDateTime.of(2026, 12, 21, 10, 0));
        ErrorFixer.Fix typo = fx.fix("SQLSTATE[42S22]: Column not found: 1054 Unknown column 'totl' in 'field list' "
                + "(Connection: mysql, SQL: insert into `invoices` (`number`, `totl`) values (?, ?))", List.of());
        assertEquals("column", typo.kind);
        assertTrue(typo.text.toString().contains("`total`"), typo.text.toString());
        ErrorFixer.Fix add = fx.fix("SQLSTATE[42S22]: [Microsoft][ODBC Driver 18 for SQL Server][SQL Server]Invalid column "
                + "name 'due_date'. (Connection: sqlsrv, SQL: select * from [invoices] where [due_date] < ?)", List.of());
        assertEquals(1, add.changes.size(), add.text.toString());
        assertEquals("database/migrations/2026_12_21_100000_add_due_date_to_invoices_table.php", add.changes.get(0).path);
        assertTrue(add.changes.get(0).after.contains("$table->date('due_date')->nullable();"), add.changes.get(0).after);
        assertEquals(List.of("php artisan migrate"), add.commands);
        ErrorFixer.Fix sqlite = fx.fix("SQLSTATE[HY000]: General error: 1 table invoices has no column named notes", List.of());
        assertTrue(sqlite.changes.get(0).path.endsWith("_add_notes_to_invoices_table.php"));
        ErrorFixer.Fix migrate = fx.fix("SQLSTATE[42S02]: Base table or view not found: 1146 Table 'shop.invoices' doesn't "
                + "exist", List.of());
        assertEquals("table", migrate.kind);
        assertEquals(List.of("php artisan migrate"), migrate.commands);
        ErrorFixer.Fix nn = fx.fix("SQLSTATE[23000]: Integrity constraint violation: 19 NOT NULL constraint failed: "
                + "invoices.customer_id", List.of());
        assertEquals("null-column", nn.kind);
        assertTrue(nn.changes.get(0).after.contains("'customer_id',"), nn.text.toString());
    }

    @Test
    void classesRelationsAndMethods() {
        ErrorFixer fx = new ErrorFixer(tp.profile());
        ErrorFixer.Fix c = fx.fix("Class \"App\\Http\\Controllers\\TaxCalculator\" not found",
                List.of("app/Http/Controllers/InvoiceController.php:19"));
        assertEquals("class", c.kind);
        assertTrue(c.changes.get(0).after.contains("use App\\Services\\Billing\\TaxCalculator;"), c.text.toString());
        ErrorFixer.Fix r = fx.fix("Call to undefined relationship [custmer] on model [App\\Models\\Invoice].",
                List.of("app/Http/Controllers/InvoiceController.php:11"));
        assertEquals("relation", r.kind);
        assertTrue(r.changes.get(0).after.contains("Invoice::with('customer')"), r.text.toString());
        ErrorFixer.Fix m = fx.fix("Method App\\Http\\Controllers\\ReportController::montly does not exist.", List.of());
        assertTrue(m.text.toString().contains("`monthly`"), m.text.toString());
        ErrorFixer.Fix s = fx.fix("Call to undefined method App\\Models\\Invoice::payd()", List.of());
        assertTrue(s.text.toString().contains("`paid`"), s.text.toString());
    }

    @Test
    void viewsFormsAndCommands() {
        ErrorFixer fx = new ErrorFixer(tp.profile());
        ErrorFixer.Fix n = fx.fix("Attempt to read property \"name\" on null (View: resources/views/invoices/index.blade.php)",
                List.of("resources/views/invoices/index.blade.php:3"));
        assertEquals("null", n.kind);
        assertTrue(n.changes.get(0).after.contains("{{ $invoice->customer?->name }}"), n.changes.get(0).after);
        ErrorFixer.Fix csrf = fx.fix("Expected response status code [302] but received 419.", List.of());
        assertEquals("csrf", csrf.kind);
        assertEquals(1, csrf.changes.size());
        String fixed = csrf.changes.get(0).after;
        assertTrue(fixed.contains("<form method=\"POST\" action=\"{{ route('invoices.store') }}\">\n    @csrf\n    <input"), fixed);
        assertFalse(fixed.contains("<form method=\"GET\" action=\"/search\">\n    @csrf"), "GET forms need no token");
        assertEquals(1, fixed.split("@csrf", -1).length - 2, "the form that had @csrf keeps one");
        ErrorFixer.Fix key = fx.fix("No application encryption key has been specified.", List.of());
        assertEquals(List.of("php artisan key:generate"), key.commands);
        ErrorFixer.Fix vite = fx.fix("Vite manifest not found at: public/build/manifest.json", List.of());
        assertEquals(List.of("npm run build"), vite.commands);
        ErrorFixer.Fix var = fx.fix("Undefined variable $totals (View: C:\\app\\resources\\views\\invoices\\index.blade.php)",
                List.of());
        assertEquals("variable", var.kind);
        assertTrue(var.text.toString().contains("InvoiceController@index"), var.text.toString());
        assertNull(fx.fix("Something nobody knows happened.", List.of()));
        assertNotNull(fx.fix("Unable to locate a class or view for component [alrt].", List.of()));
    }
}
