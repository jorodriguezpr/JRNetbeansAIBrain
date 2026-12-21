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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 0.8.0: the chat requests reach the right expert (and the old ones still reach theirs). */
class ExpertRequestsTest {

    @TempDir
    Path dir;
    TestProject tp;

    @BeforeEach
    void project() throws Exception {
        tp = new TestProject(dir).laravel(12).invoiceApp();
    }

    private LaravelExpert.Result ask(String q) {
        return new LaravelExpert(dir, null, null).handle(q, "");
    }

    @Test
    void newRequests() throws Exception {
        assertEquals("relation", ask("/expert Invoice belongs to Category").kind);
        assertEquals("policy", ask("/expert policy for Invoice").kind);
        assertEquals("factory", ask("/expert factory and seeder for invoices").kind);
        assertEquals("tests", ask("/expert feature tests for InvoiceController").kind);
        assertEquals("list", ask("/expert search, filters, sorting and export for Invoice").kind);
        assertEquals("names", ask("/expert check the route and view names").kind);
        assertEquals("docs", ask("/docs eager loading").kind, "without the docs: a link to download them");
        assertTrue(ask("/docs eager loading").message.contains("jrbrain:docs"));
        LaravelExpert.Result pasted = ask("/expert Illuminate\\Database\\Eloquent\\MassAssignmentException: Add [status] to "
                + "fillable property to allow mass assignment on [App\\Models\\Invoice].");
        assertEquals("error", pasted.kind);
        assertEquals(1, pasted.changes.size());
        // the old requests keep their experts
        assertEquals("field", ask("/expert add a field permissions (text) to invoices").kind, "a field, not a policy");
        assertEquals("crud", ask("/expert create a crud for suppliers with name, phone").kind);
        assertEquals("review", ask("/expert review the project").kind);
    }

    @Test
    void theLastErrorOfTheLog() throws Exception {
        assertTrue(ask("/expert fix the last error").message.contains("storage/logs has no error"));
        tp.file("storage/logs/laravel.log", "[2026-12-21 10:00:00] local.ERROR: Route [invoice.index] not defined. "
                + "{\"exception\":\"[object] (Symfony\\\\Component\\\\Routing\\\\Exception\\\\RouteNotFoundException(code: 0): "
                + "Route [invoice.index] not defined. at " + dir.toString().replace("\\", "\\\\")
                + "\\\\vendor\\\\laravel\\\\framework\\\\src\\\\Illuminate\\\\Routing\\\\UrlGenerator.php:526)\n[stacktrace]\n"
                + "#0 " + dir.resolve("app/Http/Controllers/InvoiceController.php") + "(22): route('invoice.index')\n"
                + "#1 {main}\n\"}\n");
        LaravelExpert.Result r = ask("/expert arregla el último error");
        assertEquals("error", r.kind, r.message);
        assertTrue(r.message.contains("invoices.index"), r.message);
        assertEquals(List.of("app/Http/Controllers/InvoiceController.php"), r.changes.stream().map(c -> c.path).toList());
    }

    @Test
    void pagesForADatabaseTable() throws Exception {
        DbSchema db = DbSchema.parse(DbFirstTest.SCHEMA, 1);
        LaravelExpert.Result r = new LaravelExpert(dir, null, null).withDatabase(db).handle(
                "/expert pages from the table tblCustomers", "");
        assertEquals("crud", r.kind, r.message);
        assertTrue(r.message.contains("`tblCustomers`"), r.message);
        assertTrue(r.changes.stream().noneMatch(c -> c.path.startsWith("database/migrations/")));
    }
}
