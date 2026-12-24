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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.microrepair.jrnetbeansaibrain.core.Json;
import net.microrepair.jrnetbeansaibrain.core.ProjectInfo;
import net.microrepair.jrnetbeansaibrain.core.expert.Change;
import net.microrepair.jrnetbeansaibrain.core.expert.LaravelProfile;
import net.microrepair.jrnetbeansaibrain.core.expert.TestProject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 0.6.0 phase 3: Livewire output and the JSON API (no AI). */
class BuilderStackTest {

    @TempDir
    Path dir;

    private LaravelProfile profile(String livewire) throws Exception {
        TestProject t = new TestProject(dir).laravel(11);
        if (livewire != null) {
            t.file("composer.json", "{\"require\": {\"php\": \"^8.2\", \"laravel/framework\": \"^11.0\", \"livewire/livewire\": \""
                    + livewire + "\"}}");
            t.file("composer.lock", "{\"packages\": [{\"name\": \"laravel/framework\", \"version\": \"v11.5.0\"}, "
                    + "{\"name\": \"livewire/livewire\", \"version\": \"v" + livewire.replaceAll("[^0-9.]", "") + ".2\"}]}");
        }
        t.file("routes/api.php", "<?php\n\nuse Illuminate\\Support\\Facades\\Route;\n");
        return LaravelProfile.of(dir, ProjectInfo.detect(dir, ""));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> design(String json) {
        return (Map<String, Object>) Json.parse(json);
    }

    private static Map<String, Object> invoices(String change) throws Exception {
        java.lang.reflect.Field f = BuilderModuleTest.class.getDeclaredField("INVOICES");
        f.setAccessible(true);
        Map<String, Object> d = design((String) f.get(null));
        d.putAll(design(change));
        return d;
    }

    private static String text(PageWriter.Result r, String path) {
        for (Change c : r.changes) {
            if (c.path.equals(path)) {
                return c.after;
            }
        }
        throw new AssertionError(path + " not in " + r.changes.stream().map(c -> c.path).toList());
    }

    private static List<String> paths(PageWriter.Result r) {
        List<String> out = new ArrayList<>();
        r.changes.forEach(c -> out.add(c.path));
        return out;
    }

    @Test
    void livewirePage() throws Exception {
        LaravelProfile p = profile("^3.5");
        Map<String, Object> d = design("{\"title\": \"Contact\", \"name\": \"contact\", \"stack\": \"livewire\", \"save\": "
                + "\"none\", \"items\": [{\"type\": \"form\", \"children\": [{\"type\": \"text\", \"name\": \"name\", "
                + "\"required\": true}, {\"type\": \"email\", \"name\": \"email\"}, {\"type\": \"file\", \"name\": \"photo\"},"
                + "{\"type\": \"checkbox\", \"name\": \"agree\", \"required\": true},"
                + "{\"type\": \"select\", \"name\": \"category_id\", \"source\": {\"model\": \"Category\"}},"
                + "{\"type\": \"repeater\", \"name\": \"lines\", \"children\": [{\"type\": \"text\", \"name\": \"item\"}]},"
                + "{\"type\": \"submit\", \"text\": \"Send\"}]}]}");
        PageWriter.Result r = new PageWriter(p).build(d, "");
        assertFalse(r.blocked, r.message);
        assertEquals(List.of("resources/builder/contact.json", "resources/views/livewire/contact.blade.php",
                "app/Livewire/Contact.php", "resources/views/pages/contact.blade.php", "routes/web.php"), paths(r));
        String view = text(r, "resources/views/livewire/contact.blade.php");
        assertTrue(view.contains("<form wire:submit=\"save\""), view);
        assertTrue(view.contains("wire:model=\"form.name\"") && view.contains("@error('form.name')"), view);
        assertTrue(view.contains("wire:model=\"photoUpload\"") && view.contains("wire:loading wire:target=\"photoUpload\""), view);
        assertTrue(view.contains("@foreach ($form['lines'] ?? [] as $i => $line)") && view.contains("wire:click=\"addLine('lines')\""), view);
        assertFalse(view.contains("@csrf") || view.contains("old("), "Livewire needs no CSRF field or old(): " + view);
        BuilderTest.assertBalanced(view, "livewire page");
        String cls = text(r, "app/Livewire/Contact.php");
        assertTrue(cls.contains("namespace App\\Livewire;") && cls.contains("class Contact extends Component"), cls);
        assertTrue(cls.contains("use WithFileUploads;") && cls.contains("public $photoUpload = null;"), cls);
        assertTrue(cls.contains("'form.name' => ['required', 'string', 'max:255'],"), cls);
        assertTrue(cls.contains("'photoUpload' => ['nullable', 'file', 'max:10240'],"), cls);
        assertTrue(cls.contains("'form.lines.*.item' => ['nullable', 'string', 'max:255'],"), cls);
        assertTrue(cls.contains("'form.agree' => ['accepted', 'boolean'],"), cls);
        assertTrue(cls.contains("'lines' => [['item' => '']],"), "one empty line to start: " + cls);
        assertTrue(cls.contains("public function removeLine(string $field, int $index): void"), cls);
        assertTrue(cls.contains("'categoryOptions' => Category::query()"), cls);
        assertTrue(text(r, "resources/views/pages/contact.blade.php").contains("<livewire:contact />"));
        assertTrue(text(r, "routes/web.php").contains("Route::view('/pages/contact', 'pages.contact')->name('contact');"));
        assertTrue(r.message.contains("Livewire 3"), r.message);
    }

    @Test
    void livewireModuleListsSearchesSortsAndEditsInADialog() throws Exception {
        LaravelProfile p = profile("^3.5");
        PageWriter.Result r = new PageWriter(p).at(LocalDateTime.of(2026, 12, 22, 10, 0)).build(invoices(
                "{\"stack\": \"livewire\"}"), "bootstrap");
        assertFalse(r.blocked, r.message);
        List<String> paths = paths(r);
        assertTrue(paths.contains("app/Livewire/Invoices.php") && paths.contains("resources/views/invoices/index.blade.php"),
                paths.toString());
        assertFalse(paths.contains("app/Http/Controllers/InvoiceController.php"), "no controller with Livewire");
        String view = text(r, "resources/views/livewire/invoices.blade.php");
        assertTrue(view.contains("wire:model.live.debounce.300ms=\"search\""), view);
        assertTrue(view.contains("wire:model.live=\"filters.status\""), view);
        assertTrue(view.contains("wire:click=\"sortBy('number')\""), view);
        assertTrue(view.contains("wire:click=\"edit('{{ $record->getKey() }}')\""), view);
        assertTrue(view.contains("wire:confirm=\"Delete this record?\""), view);
        assertTrue(view.contains("@if ($showForm)") && view.contains("class=\"modal d-block\""), view);
        BuilderTest.assertBalanced(view, "livewire module");
        String cls = text(r, "app/Livewire/Invoices.php");
        assertTrue(cls.contains("use WithFileUploads, WithPagination;"), cls);
        assertTrue(cls.contains("protected $paginationTheme = 'bootstrap';"), cls);
        assertTrue(cls.contains("if ($this->editingId !== null) {\n            return ["), "rules for changing: " + cls);
        assertTrue(cls.contains("$record->invoiceLines()->createMany($lines);"), cls);
        assertTrue(cls.contains("$this->form['issued_on'] = $record->issued_on ? \\Illuminate\\Support\\Carbon::parse("), cls);
        assertTrue(cls.contains("'records' => $query->paginate(15),"), cls);
        assertTrue(cls.contains("$data = $this->clean($valid['form'] ?? []);") && cls.contains("$value === '' ? null : $value"),
                "empty texts are saved as null: " + cls);
        assertTrue(cls.contains("$sort = in_array($this->sortField, ['number', 'issued_on', 'category_id', 'status', 'sent'], true)"),
                "only list columns can sort: " + cls);
        assertTrue(text(r, "routes/web.php").contains("Route::view('/billing/invoices', 'invoices.index')->name('invoices');"));
    }

    @Test
    void livewireModalAndVersionTwo() throws Exception {
        LaravelProfile p = profile("^2.12");
        assertEquals(2, LivewireWriter.version(p));
        Map<String, Object> d = design("{\"kind\": \"modal\", \"stack\": \"livewire\", \"title\": \"Quick note\", \"name\": "
                + "\"quick-note\", \"items\": [{\"type\": \"form\", \"children\": [{\"type\": \"notes\", \"name\": \"note\"},"
                + "{\"type\": \"submit\"}]}]}");
        PageWriter.Result r = new PageWriter(p).build(d, "");
        assertFalse(r.blocked, r.message);
        String view = text(r, "resources/views/livewire/quick-note.blade.php");
        assertTrue(view.contains("wire:click=\"$set('open', true)\"") && view.contains("@if ($open)"), view);
        assertTrue(view.contains("wire:submit.prevent=\"save\"") && view.contains("wire:model.defer=\"form.note\""), view);
        String cls = text(r, "app/Http/Livewire/QuickNote.php");
        assertTrue(cls.contains("namespace App\\Http\\Livewire;") && cls.contains("$this->open = false;"), cls);
        assertFalse(paths(r).contains("routes/web.php"), "a modal needs no route");
        assertTrue(r.notes.stream().anyMatch(n -> n.contains("@livewireScripts")), r.notes.toString());
        assertTrue(r.notes.stream().anyMatch(n -> n.contains("<livewire:quick-note />")), r.notes.toString());
    }

    @Test
    void jsonApiWithOpenApi() throws Exception {
        LaravelProfile p = profile(null);
        PageWriter.Result r = new PageWriter(p).at(LocalDateTime.of(2026, 12, 22, 10, 0)).build(invoices(
                "{\"kind\": \"api\"}"), "");
        assertFalse(r.blocked, r.message);
        List<String> paths = paths(r);
        assertTrue(paths.contains("app/Http/Controllers/Api/InvoiceController.php"), paths.toString());
        assertTrue(paths.contains("app/Http/Resources/InvoiceResource.php"), paths.toString());
        assertTrue(paths.contains("routes/api.php") && !paths.contains("routes/web.php"), paths.toString());
        assertTrue(paths.contains("database/migrations/2026_12_22_100000_create_invoices_table.php"), paths.toString());
        assertFalse(paths.stream().anyMatch(x -> x.startsWith("resources/views/")), "no pages: " + paths);
        assertTrue(text(r, "routes/api.php").contains("Route::apiResource('invoices', InvoiceController::class)"));
        String y = text(r, "docs/openapi/invoices.yaml");
        assertTrue(y.contains("openapi: 3.0.3") && y.contains("  /api/invoices:") && y.contains("  /api/invoices/{id}:"), y);
        assertTrue(y.contains("    InvoiceInput:") && y.contains("        - number\n"), y);
        assertTrue(y.contains("        status:\n          type: string\n          enum:\n            - draft\n"), y);
        assertTrue(y.contains("        sent:\n          type: boolean"), y);
        assertTrue(r.message.contains("/api/invoices"), r.message);
        assertTrue(r.notes.stream().anyMatch(n -> n.contains("line items")), r.notes.toString());
    }

    @Test
    void moduleWithAnApiToo() throws Exception {
        LaravelProfile p = profile(null);
        PageWriter.Result r = new PageWriter(p).at(LocalDateTime.of(2026, 12, 22, 10, 0)).build(invoices(
                "{\"api\": true}"), "");
        List<String> paths = paths(r);
        assertTrue(paths.contains("app/Http/Controllers/InvoiceController.php"), paths.toString());
        assertTrue(paths.contains("app/Http/Controllers/Api/InvoiceController.php"), paths.toString());
        assertTrue(paths.contains("resources/views/invoices/index.blade.php"), paths.toString());
        assertTrue(paths.contains("docs/openapi/invoices.yaml") && paths.contains("routes/api.php"), paths.toString());
        assertEquals(1, paths.stream().filter(x -> x.equals("app/Models/Invoice.php")).count(), paths.toString());
    }

    @Test
    void wordsChooseLivewireAndTheApi() throws Exception {
        LaravelProfile p = profile("^3.5");
        BuilderAssistant a = new BuilderAssistant(p, null);
        BuilderAssistant.Answer api = a.describe("a products api with name, price decimal, active boolean");
        assertEquals("api", api.design.get("kind"), api.message);
        assertEquals("Product", api.design.get("model"));
        BuilderAssistant.Answer lw = a.describe("a livewire module for suppliers with name, email, phone and a json api");
        assertEquals("module", lw.design.get("kind"), lw.message);
        assertEquals("livewire", lw.design.get("stack"));
        assertEquals(true, lw.design.get("api"));
        assertEquals("Supplier", lw.design.get("model"));
        assertFalse(a.describe("a livewire contact form with name, email").design.containsKey("api"));
    }
}
