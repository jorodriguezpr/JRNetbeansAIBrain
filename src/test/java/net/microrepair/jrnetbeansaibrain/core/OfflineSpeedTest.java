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
package net.microrepair.jrnetbeansaibrain.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 0.8.0: offline docs, the project index, affected tests and the inline completion's cleaning. */
class OfflineSpeedTest {

    @TempDir
    Path dir;

    private Path file(String rel, String text) throws Exception {
        Path p = dir.resolve(rel);
        Files.createDirectories(p.getParent());
        Files.writeString(p, text, StandardCharsets.UTF_8);
        return p;
    }

    static final Map<String, String> PAGES = Map.of(
            "validation", "# Validation\n\n- [Introduction](#introduction)\n- [Rules](#rules)\n\n<a name=\"introduction\"></a>\n"
                    + "## Introduction\n\nLaravel provides several different approaches to validate your application's "
                    + "incoming data.\n\n<a name=\"rule-unique\"></a>\n#### unique:_table_,_column_\n\nThe field under validation "
                    + "must not exist within the given database table. To ignore the current user's email use "
                    + "Rule::unique('users')->ignore($user->id).\n\n<a name=\"validating-files\"></a>\n### Validating Files\n\n"
                    + "Use the File rule builder to validate uploaded files such as a pdf, with mimes and max size.\n",
            "eloquent-relationships", "# Eloquent: Relationships\n\n<a name=\"eager-loading\"></a>\n## Eager Loading\n\n"
                    + "When accessing Eloquent relationships as properties, the related models are lazy loaded. Eager loading "
                    + "with with() avoids the N + 1 query problem.\n\n```php\n## not a heading inside code\n$books = "
                    + "Book::with('author')->get();\n```\n",
            "installation", "# Installation\n\n## Creating a Laravel Project\n\nBefore creating your first Laravel "
                    + "project, make sure that your local machine has PHP and Composer installed.\n");

    @Test
    void theDocsAreSearchedOffline() throws Exception {
        LaravelDocs d = LaravelDocs.of("12.x", PAGES);
        assertEquals(5, d.sections.size(), d.sections.stream().map(LaravelDocs.Section::title).toList().toString());
        LaravelDocs.Section top = d.search("ignore the current user's email in a unique rule", 3).get(0).section;
        assertEquals("Validation > unique:_table_,_column_", top.title());
        assertEquals("https://laravel.com/docs/12.x/validation#rule-unique", top.url("12.x"));
        assertEquals("Eager Loading", d.search("eager load to avoid n+1 queries", 1).get(0).section.heading);
        assertEquals("Validating Files", d.search("cómo validar un archivo pdf", 1).get(0).section.heading,
                "Spanish words find the English page");
        assertTrue(d.search("zzzz qqqq", 3).isEmpty());
        assertTrue(d.sections.stream().noneMatch(s -> s.heading.equals("not a heading inside code")));
        String prompt = d.promptText("eager loading", 2, 2000);
        assertTrue(prompt.startsWith("## Laravel 12.x docs: Eloquent: Relationships > Eager Loading"), prompt);
        // the folder layout of a download
        Path base = dir.resolve("base");
        Path f = LaravelDocs.folder(base, 12);
        for (Map.Entry<String, String> e : PAGES.entrySet()) {
            Files.createDirectories(f);
            Files.writeString(f.resolve(e.getKey() + ".md"), e.getValue());
        }
        assertTrue(LaravelDocs.installed(base, 12));
        assertFalse(LaravelDocs.installed(base, 11));
        assertEquals("13.x", LaravelDocs.branch(0));
        LaravelDocs.setBase(base);
        try {
            assertEquals(5, LaravelDocs.get(12).sections.size());
            assertNull(LaravelDocs.get(11));
        } finally {
            LaravelDocs.setBase(null);
        }
    }

    @Test
    void theProjectIndexFindsFilesAndRereadsOnlyChanges() throws Exception {
        Map<String, Path> files = new LinkedHashMap<>();
        files.put("app/Http/Controllers/InvoiceController.php", file("app/Http/Controllers/InvoiceController.php",
                "<?php class InvoiceController { public function store(StoreInvoiceRequest $r) { Invoice::create($r->validated()); } }"));
        files.put("app/Models/Customer.php", file("app/Models/Customer.php", "<?php class Customer extends Model { "
                + "public function invoices() { return $this->hasMany(Invoice::class); } }"));
        files.put("resources/views/reports/monthly.blade.php", file("resources/views/reports/monthly.blade.php",
                "<h1>Monthly sales report</h1> @foreach ($totals as $t) {{ $t->amount }} @endforeach"));
        ProjectIndex x = ProjectIndex.of(dir);
        assertEquals(3, x.refresh(files));
        assertEquals(0, x.refresh(files), "nothing changed: nothing read");
        assertEquals("app/Http/Controllers/InvoiceController.php", x.search("where are invoices stored?", 3).get(0));
        assertEquals("resources/views/reports/monthly.blade.php", x.search("the monthly report page", 3).get(0));
        Files.writeString(files.get("app/Models/Customer.php"), "<?php class Customer extends Model { public function "
                + "loyaltyPoints() {} }");
        Files.setLastModifiedTime(files.get("app/Models/Customer.php"), java.nio.file.attribute.FileTime.fromMillis(
                System.currentTimeMillis() + 5000));
        assertEquals(1, x.refresh(files));
        assertEquals("app/Models/Customer.php", x.search("loyalty points", 1).get(0), "names are split: loyaltyPoints");
        files.remove("resources/views/reports/monthly.blade.php");
        x.refresh(files);
        assertEquals(2, x.size());
    }

    @Test
    void onlyTheTestsThatUseTheChangedFiles() throws Exception {
        file("tests/Feature/InvoiceCrudTest.php", "<?php class InvoiceCrudTest { function test_x() { Invoice::factory(); "
                + "$this->get(route('invoices.index')); } }");
        file("tests/Feature/CustomerTest.php", "<?php class CustomerTest { function test_y() { Customer::factory(); } }");
        file("tests/Unit/MathTest.php", "<?php class MathTest {}");
        assertEquals(List.of("tests/Feature/InvoiceCrudTest.php"), TestRunner.affected(dir,
                List.of("app/Http/Controllers/InvoiceController.php", "app/Http/Requests/StoreInvoiceRequest.php")));
        assertEquals(List.of("tests/Feature/InvoiceCrudTest.php"), TestRunner.affected(dir,
                List.of("resources/views/invoices/index.blade.php")));
        assertEquals(List.of("tests/Feature/CustomerTest.php", "tests/Unit/MathTest.php"), TestRunner.affected(dir,
                List.of("app/Models/Customer.php", "tests/Unit/MathTest.php")));
        assertNull(TestRunner.affected(dir, List.of("app/Models/Customer.php", "routes/web.php")), "routes: all tests");
        assertNull(TestRunner.affected(dir, List.of("database/migrations/2026_01_01_000000_x.php")));
        assertTrue(TestRunner.affected(dir, List.of("app/Models/Supplier.php")).isEmpty());
    }

    @Test
    void theInlineCompletionIsCutToTheCursor() {
        // mid-line: the rest of the line, without what the line already has after the cursor
        assertEquals("'invoices.show', compact('invoice')", FimCompleter.clean("'invoices.show', compact('invoice'));\n"
                + "    }\n", "return view(", ");\n    }\n", true));
        assertEquals("'required', 'numeric'", FimCompleter.clean("'required', 'numeric'],\n", "'total' => [", "],\n", true));
        // start of a line: a few lines, stopping before the code after the cursor
        String body = FimCompleter.clean("        return $this->belongsTo(Customer::class);\n    }\n", "    {\n", "\n    }\n}\n", false);
        assertEquals("        return $this->belongsTo(Customer::class);", body);
        assertEquals("a\nb", FimCompleter.clean("a\nb\n\nc\n", "", "", false), "stops at an empty line");
        assertEquals("", FimCompleter.clean("<|fim_middle|>", "", "", true));
        assertEquals("x();", FimCompleter.clean("x();\ny();", "  ", "", true));
    }
}
