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
import static org.junit.jupiter.api.Assertions.assertNotNull;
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

/** 0.6.0 phase 2: modules, modals, line items, reading hand-written pages (no AI). */
class BuilderModuleTest {

    @TempDir
    Path dir;

    private LaravelProfile profile() throws Exception {
        new TestProject(dir).laravel(11);
        return LaravelProfile.of(dir, ProjectInfo.detect(dir, ""));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> design(String json) {
        return (Map<String, Object>) Json.parse(json);
    }

    private static final String INVOICES = "{\"kind\": \"module\", \"title\": \"Invoices\", \"name\": \"invoices\", "
            + "\"view\": \"invoices\", \"route\": \"/billing/invoices\", \"controller\": \"InvoiceController\", "
            + "\"save\": \"new\", \"model\": \"Invoice\", \"items\": [{\"type\": \"form\", \"children\": ["
            + "{\"type\": \"text\", \"name\": \"number\", \"required\": true},"
            + "{\"type\": \"date\", \"name\": \"issued_on\", \"required\": true},"
            + "{\"type\": \"select\", \"name\": \"category_id\", \"label\": \"Category\", \"source\": {\"model\": \"Category\"}},"
            + "{\"type\": \"select\", \"name\": \"status\", \"options\": [\"Draft\", \"Paid\"]},"
            + "{\"type\": \"toggle\", \"name\": \"sent\"},"
            + "{\"type\": \"file\", \"name\": \"scan\", \"required\": true},"
            + "{\"type\": \"repeater\", \"name\": \"lines\", \"model\": \"InvoiceLine\", \"children\": ["
            + "{\"type\": \"text\", \"name\": \"description\", \"required\": true},"
            + "{\"type\": \"number\", \"name\": \"quantity\", \"required\": true},"
            + "{\"type\": \"number\", \"name\": \"price\", \"step\": \"0.01\"}]},"
            + "{\"type\": \"notes\", \"name\": \"notes\"},"
            + "{\"type\": \"submit\", \"text\": \"Save\"}]}]}";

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
    void moduleMakesListCreateEditShowAndResourceRoutes() throws Exception {
        LaravelProfile p = profile();
        PageWriter.Result r = new PageWriter(p).at(LocalDateTime.of(2026, 12, 22, 10, 0)).build(design(INVOICES), "");
        assertFalse(r.blocked, r.message);
        List<String> paths = paths(r);
        for (String v : List.of("index", "create", "edit", "show")) {
            assertTrue(paths.contains("resources/views/invoices/" + v + ".blade.php"), paths.toString());
        }
        String index = text(r, "resources/views/invoices/index.blade.php");
        assertTrue(index.contains("@forelse ($records as $record)") && index.contains("{{ $records->links() }}"), index);
        assertTrue(index.contains("name=\"q\" value=\"{{ request('q') }}\""), "search box: " + index);
        assertTrue(index.contains("<select name=\"status\"") && index.contains("@selected(request('status') === 'draft')"), index);
        assertTrue(index.contains("{{ ['draft' => 'Draft', 'paid' => 'Paid'][$record->status] ?? $record->status }}"), index);
        assertTrue(index.contains("{{ $record->category?->name ?? $record->category_id }}"), index);
        assertTrue(index.contains("route('invoices.destroy', $record)") && index.contains("@method('DELETE')"), index);
        String edit = text(r, "resources/views/invoices/edit.blade.php");
        assertTrue(edit.contains("action=\"{{ route('invoices.update', $record) }}\"") && edit.contains("@method('PUT')"), edit);
        assertTrue(edit.contains("value=\"{{ old('number', $record->number ?? '') }}\""), edit);
        assertTrue(edit.contains("collect($record->lines)->toArray()"), edit);
        String create = text(r, "resources/views/invoices/create.blade.php");
        assertTrue(create.contains("route('invoices.store')") && create.contains("data-jr-template"), create);
        String show = text(r, "resources/views/invoices/show.blade.php");
        assertTrue(show.contains("@foreach (collect($record->lines) as $line)"), show);
        for (String v : List.of("index", "create", "edit", "show")) {
            BuilderTest.assertBalanced(text(r, "resources/views/invoices/" + v + ".blade.php"), v);
        }
        String ctl = text(r, "app/Http/Controllers/InvoiceController.php");
        for (String m : List.of("index(Request $request): View", "create(): View", "store(Request $request)",
                "show(Invoice $record)", "edit(Invoice $record)", "update(Request $request, Invoice $record)",
                "destroy(Invoice $record)")) {
            assertTrue(ctl.contains("public function " + m), m + "\n" + ctl);
        }
        assertTrue(ctl.contains("$q->where('number', 'like', '%' . $search . '%');"), ctl);
        assertTrue(ctl.contains("$query->where('status', $request->query('status'));"), ctl);
        assertTrue(ctl.contains("'lines.*.description' => ['required', 'string', 'max:255'],"), ctl);
        assertTrue(ctl.contains("$record->invoiceLines()->createMany($lines);"), ctl);
        assertTrue(ctl.contains("$record->invoiceLines()->delete();"), "update replaces the lines");
        int upd = ctl.indexOf("public function update");
        assertTrue(ctl.indexOf("'scan' => ['nullable', 'file'", upd) > 0, "a new file is optional when changing");
        assertTrue(ctl.indexOf("unset($data['scan']);", upd) > 0, "no new file keeps the old one");
        assertTrue(ctl.contains("'categoryOptions' => Category::query()"), ctl);
        String routes = text(r, "routes/web.php");
        assertTrue(routes.contains("Route::resource('billing/invoices', InvoiceController::class)->names('invoices')"
                + "->parameters(['invoices' => 'record']);"), routes);
        // tables: invoices, then invoice_lines with the key, and the relation on the new model
        String model = text(r, "app/Models/Invoice.php");
        assertTrue(model.contains("public function invoiceLines(): HasMany"), model);
        assertTrue(model.contains("use Illuminate\\Database\\Eloquent\\Relations\\HasMany;"), model);
        String lineMig = text(r, "database/migrations/2026_12_22_100001_create_invoice_lines_table.php");
        assertTrue(lineMig.contains("$table->foreignId('invoice_id')") && lineMig.contains("$table->decimal('price'"), lineMig);
        String mig = text(r, "database/migrations/2026_12_22_100000_create_invoices_table.php");
        assertFalse(mig.contains("'lines'"), "lines with a line model are not a column: " + mig);
        assertNotNull(text(r, "app/Models/InvoiceLine.php"));
    }

    @Test
    void moduleNeedsAModel() throws Exception {
        LaravelProfile p = profile();
        Map<String, Object> d = design(INVOICES);
        d.put("save", "none");
        PageWriter.Result r = new PageWriter(p).build(d, "");
        assertTrue(r.blocked);
        assertTrue(r.message.contains("needs a model"), r.message);
    }

    @Test
    void linesWithoutAModelAreAJsonColumn() throws Exception {
        LaravelProfile p = profile();
        Map<String, Object> d = design(INVOICES);
        d.put("kind", "page");
        d.put("view", "invoices.quick");
        String json = Json.write(d).replace("\"model\": \"InvoiceLine\", ", "").replace("\"model\":\"InvoiceLine\",", "");
        PageWriter.Result r = new PageWriter(p).at(LocalDateTime.of(2026, 12, 22, 10, 0)).build(design(json), "bootstrap");
        String mig = text(r, "database/migrations/2026_12_22_100000_create_invoices_table.php");
        assertTrue(mig.contains("$table->json('lines')"), mig);
        assertTrue(text(r, "app/Models/Invoice.php").contains("'lines' => 'array'"));
        String blade = text(r, "resources/views/invoices/quick.blade.php");
        assertTrue(blade.contains("name=\"lines[{{ $i }}][quantity]\"") && blade.contains("name=\"lines[__INDEX__][quantity]\""),
                blade);
        assertTrue(blade.contains("@error(\"lines.$i.description\")"), blade);
        BuilderTest.assertBalanced(blade, "bootstrap");
    }

    @Test
    void modalIsAComponent() throws Exception {
        LaravelProfile p = profile();
        Map<String, Object> d = design("{\"kind\": \"modal\", \"title\": \"Quick contact\", \"name\": \"quick-contact\", "
                + "\"trigger\": \"Contact us\", \"items\": [{\"type\": \"form\", \"children\": ["
                + "{\"type\": \"email\", \"name\": \"email\", \"required\": true},"
                + "{\"type\": \"select\", \"name\": \"category_id\", \"source\": {\"model\": \"Category\"}},"
                + "{\"type\": \"submit\", \"text\": \"Send\"}]}]}");
        PageWriter.Result r = new PageWriter(p).build(d, "");
        assertFalse(r.blocked, r.message);
        String c = text(r, "resources/views/components/quick-contact.blade.php");
        assertTrue(c.contains("@props(['trigger' => 'Contact us'])"), c);
        assertTrue(c.contains("<dialog id=\"jr-modal-quick-contact\""), c);
        assertTrue(c.contains("$categoryOptions = \\App\\Models\\Category::query()"), c);
        assertTrue(c.contains("route('quick-contact.store')"), c);
        assertTrue(c.contains("@if ($errors->hasAny(['email', 'category_id']))"), "reopens after errors: " + c);
        BuilderTest.assertBalanced(c, "modal");
        String ctl = text(r, "app/Http/Controllers/QuickContactController.php");
        assertTrue(ctl.contains("return back()->with("), ctl);
        assertFalse(ctl.contains("function show("), ctl);
        assertTrue(text(r, "routes/web.php").contains("Route::post('/pages/quick-contact', [QuickContactController::class, "
                + "'store'])->name('quick-contact.store');"));
        assertTrue(r.notes.stream().anyMatch(n -> n.contains("<x-quick-contact />")), r.notes.toString());
    }

    static final String HAND = "@extends('layouts.app')\n\n@section('title', 'Edit customer')\n\n@section('content')\n"
            + "    <div class=\"container\">\n"
            + "        <h1>Edit customer</h1>\n"
            + "        <form method=\"POST\" action=\"{{ route('customers.update', $customer) }}\">\n"
            + "            @csrf\n            @method('PUT')\n"
            + "            <div class=\"row\">\n"
            + "                <div class=\"col-md-8\">\n"
            + "                    <label for=\"name\" class=\"form-label\">{{ __('Name') }} *</label>\n"
            + "                    <input type=\"text\" id=\"name\" name=\"name\" class=\"form-control @error('name') is-invalid @enderror\" "
            + "value=\"{{ old('name', $customer->name) }}\" required maxlength=\"80\">\n"
            + "                    @error('name')<div class=\"invalid-feedback\">{{ $message }}</div>@enderror\n"
            + "                </div>\n"
            + "                <div class=\"col-md-4\">\n"
            + "                    <label for=\"category_id\">Category</label>\n"
            + "                    <select id=\"category_id\" name=\"category_id\" class=\"form-select\">\n"
            + "                        <option value=\"\">Pick one</option>\n"
            + "                        @foreach ($categories as $category)\n"
            + "                            <option value=\"{{ $category->id }}\" @selected(old('category_id', $customer->category_id) == $category->id)>{{ $category->name }}</option>\n"
            + "                        @endforeach\n"
            + "                    </select>\n"
            + "                </div>\n"
            + "            </div>\n"
            + "            <p>Plan</p>\n"
            + "            <div class=\"form-check\"><input type=\"radio\" id=\"p1\" name=\"plan\" value=\"basic\" class=\"form-check-input\">"
            + "<label for=\"p1\">Basic</label></div>\n"
            + "            <div class=\"form-check\"><input type=\"radio\" id=\"p2\" name=\"plan\" value=\"pro\"><label for=\"p2\">Pro</label></div>\n"
            + "            <input type=\"hidden\" name=\"active\" value=\"0\">\n"
            + "            <div class=\"form-check form-switch\"><input type=\"checkbox\" id=\"active\" name=\"active\" value=\"1\" "
            + "@checked(old('active', $customer->active))><label for=\"active\">Active</label></div>\n"
            + "            <textarea name=\"notes\" rows=\"6\">{{ old('notes', $customer->notes) }}</textarea>\n"
            + "            <small class=\"form-text\">Only for the office.</small>\n"
            + "            @if ($customer->vip)\n                <span class=\"badge\">VIP</span>\n            @endif\n"
            + "            <table class=\"table\"><tr><th>Order</th></tr>@foreach ($customer->orders as $o)<tr><td>{{ $o->id }}</td></tr>@endforeach</table>\n"
            + "            <button type=\"submit\" class=\"btn btn-primary\">Save</button>\n"
            + "            <a href=\"{{ route('customers.index') }}\" class=\"btn btn-secondary\">Cancel</a>\n"
            + "        </form>\n"
            + "    </div>\n"
            + "@endsection\n\n@push('scripts')\n    <script src=\"/js/customers.js\"></script>\n@endpush\n";

    @Test
    void readsAHandWrittenPageAndKeepsWhatItCannotRead() throws Exception {
        new TestProject(dir).laravel(11).file("resources/views/customers/edit.blade.php", HAND);
        LaravelProfile p = LaravelProfile.of(dir, ProjectInfo.detect(dir, ""));
        BladeImporter.Result r = new BladeImporter(p).read("customers/edit.blade.php");
        Map<String, Object> d = r.design;
        assertNotNull(d, r.message);
        assertEquals("Edit customer", d.get("title"));
        assertEquals(true, d.get("only_view"));
        Map<String, Object> form = Design.forms(d).get(0);
        assertEquals("{{ route('customers.update', $customer) }}", form.get("action"));
        assertEquals("PUT", form.get("method"));
        List<String> got = new ArrayList<>();
        for (Map<String, Object> f : Design.fields(d)) {
            got.add(Design.type(f) + ":" + Json.str(f, "name", ""));
        }
        assertEquals(List.of("text:name", "select:category_id", "radio:plan", "toggle:active", "notes:notes"), got);
        Map<String, Object> name = BuilderAssistant.find(d, "name");
        assertEquals("Name", name.get("label"));
        assertEquals("old('name', $customer->name)", name.get("value_expr"));
        assertEquals(80, Json.num(name, "maxlength", 0));
        Map<String, Object> cat = BuilderAssistant.find(d, "category_id");
        assertEquals("Category", Json.str(Design.source(cat), "model", ""));
        assertEquals("Pick one", cat.get("placeholder"));
        Map<String, Object> plan = BuilderAssistant.find(d, "plan");
        assertEquals(2, Design.options(plan).size());
        assertEquals("Plan", plan.get("label"), "the text before the radio buttons is their label");
        assertEquals("old('active', $customer->active)", BuilderAssistant.find(d, "active").get("checked_expr"));
        assertEquals("Only for the office.", BuilderAssistant.find(d, "notes").get("help"));
        assertTrue(Design.all(d).stream().anyMatch(n -> Design.type(n).equals("row")), "the row of columns is read");
        List<String> html = new ArrayList<>();
        Design.all(d).stream().filter(n -> Design.type(n).equals("html")).forEach(n -> html.add(Json.str(n, "html", "")));
        assertTrue(html.stream().anyMatch(h -> h.contains("@if ($customer->vip)")), html.toString());
        assertTrue(html.stream().anyMatch(h -> h.contains("@foreach ($customer->orders as $o)")), html.toString());

        // built again: the same file, the layout and @push kept, the record values kept
        PageWriter.Result b = new PageWriter(p).build(d, "");
        assertFalse(b.blocked, b.message);
        List<String> paths = paths(b);
        assertEquals(List.of("resources/builder/customers-edit.json", "resources/views/customers/edit.blade.php"), paths,
                "only the view (and the design)");
        String out = text(b, "resources/views/customers/edit.blade.php");
        assertEquals("customers-edit", BladeWriter.madeBy(out));
        assertTrue(out.contains("@extends('layouts.app')") && out.contains("@section('title', 'Edit customer')"), out);
        assertTrue(out.contains("@push('scripts')") && out.contains("/js/customers.js"), out);
        assertTrue(out.contains("action=\"{{ route('customers.update', $customer) }}\"") && out.contains("@method('PUT')"), out);
        assertTrue(out.contains("value=\"{{ old('name', $customer->name) }}\""), out);
        assertTrue(out.contains("@checked(old('active', $customer->active))"), out);
        assertTrue(out.contains("{{ old('notes', $customer->notes) }}</textarea>"), out);
        assertTrue(out.contains("@if ($customer->vip)") && out.contains("@foreach ($customer->orders as $o)"), out);
        assertTrue(out.contains("    <div class=\"container\">\n"), "the wrapper stays: " + out);
        assertTrue(out.contains("@foreach ($categories as $category)") && out.contains("{{ $category->name }}"),
                "the page's own variables stay: " + out);
        assertTrue(out.contains("class=\"form-control"), "the page's own CSS (Bootstrap): " + out);
        assertEquals(1, out.split("@error\\('name'\\)\\n", -1).length - 1, "no second @error block: " + out);
        assertTrue(b.notes.stream().anyMatch(n -> n.contains("check the diff")), b.notes.toString());
        BuilderTest.assertBalanced(out.replaceAll("(?s)@push.*@endpush", ""), "import");

        // after applying, the file is the builder's: reading it again opens the design
        new TestProject(dir).file("resources/views/customers/edit.blade.php", out).file("resources/builder/customers-edit.json",
                text(b, "resources/builder/customers-edit.json"));
        BladeImporter.Result again = new BladeImporter(LaravelProfile.of(dir, ProjectInfo.detect(dir, ""))).read(
                "customers.edit");
        assertTrue(again.message.contains("opened its design"), again.message);
    }

    @Test
    void wordsMakeAModuleWithLineItems() throws Exception {
        LaravelProfile p = profile();
        BuilderAssistant.Answer a = new BuilderAssistant(p, null).describe("an invoices module with number, issued date, "
                + "status (draft, paid), lines (product, quantity integer, price decimal)");
        assertNotNull(a.design, a.message);
        assertFalse(a.usedAi);
        assertEquals("module", a.design.get("kind"));
        assertEquals("Invoice", a.design.get("model"));
        assertEquals("new", a.design.get("save"));
        Map<String, Object> lines = BuilderAssistant.find(a.design, "lines");
        assertNotNull(lines, Json.write(a.design));
        assertEquals("repeater", Design.type(lines));
        assertEquals("InvoiceLine", lines.get("model"));
        assertEquals(3, Design.children(lines).size());
        Map<String, Object> status = BuilderAssistant.find(a.design, "status");
        assertEquals(2, Design.options(status).size(), "status (draft, paid) stays a list of options");
        PageWriter.Result r = new PageWriter(p).build(a.design, "");
        assertFalse(r.blocked, r.message);
        assertTrue(paths(r).contains("resources/views/invoices/index.blade.php"), paths(r).toString());

        BuilderAssistant.Answer m = new BuilderAssistant(p, null).describe("a modal to add a supplier with name, email");
        assertEquals("modal", m.design.get("kind"));
        assertTrue(Json.str(m.design, "view", "").startsWith("components."), Json.write(m.design));
    }

    @Test
    void namesAreUniquePerForm() {
        Map<String, Object> d = design("{\"items\": [{\"type\": \"form\", \"children\": [{\"type\": \"email\", \"name\": \"email\"}]},"
                + "{\"type\": \"form\", \"children\": [{\"type\": \"email\", \"name\": \"email\"}, {\"type\": \"text\", "
                + "\"name\": \"email\"}]}]}");
        Design.normalize(d);
        List<String> names = new ArrayList<>();
        Design.fields(d).forEach(f -> names.add(Json.str(f, "name", "")));
        assertEquals(List.of("email", "email", "email_2"), names);
    }

    @Test
    void aiNeverSeesOrChangesTheFrameOfAReadPage() throws Exception {
        new TestProject(dir).laravel(11).file("resources/views/customers/edit.blade.php", HAND);
        LaravelProfile p = LaravelProfile.of(dir, ProjectInfo.detect(dir, ""));
        Map<String, Object> d = new BladeImporter(p).read("customers/edit.blade.php").design;
        List<String> asked = new ArrayList<>();
        BuilderAssistant a = new BuilderAssistant(p, msgs -> {
            asked.add(String.valueOf(msgs.get(0).get("content")));
            return "```json\n{\"title\": \"Edit customer\", \"frame\": {\"before\": \"evil\"}, \"items\": [{\"type\": "
                    + "\"form\", \"children\": [{\"type\": \"text\", \"name\": \"name\"}, {\"type\": \"submit\"}]}]}\n```";
        });
        BuilderAssistant.Answer r = a.change(d, "put the name and the category in two tabs");
        assertTrue(r.usedAi);
        assertFalse(asked.get(0).contains("@push('scripts')"), "the frame is not sent");
        assertEquals(d.get("frame"), r.design.get("frame"), "the frame stays");
        assertEquals(true, r.design.get("only_view"));
    }
}
