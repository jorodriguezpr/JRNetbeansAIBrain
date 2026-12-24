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

/** Laravel Aire pages, the parts' own HTML attributes, and the JavaScript connected to them (no AI). */
class BuilderAireTest {

    @TempDir
    Path dir;

    static final String AIRE_PAGE = "@extends('layouts.app')\n\n@section('content')\n"
            + "    <div class=\"container\">\n"
            + "        <h1>Edit customer</h1>\n"
            + "        {{ Aire::open()->route('customers.update', $customer)->bind($customer)->id('customer-form') }}\n"
            + "            {{ Aire::input('name', 'Name')->required()->placeholder('Full name')->groupClass('mb-4') }}\n"
            + "            {{ Aire::email('email', __('Email'))->helpText('We never share it') }}\n"
            + "            {{ Aire::select(['active' => 'Active', 'inactive' => 'Inactive'], 'status', 'Status') }}\n"
            + "            {{ Aire::select($categories, 'category_id', 'Category') }}\n"
            + "            {{ Aire::textArea('notes', 'Notes')->rows(6) }}\n"
            + "            {{ Aire::checkbox('vip', 'VIP customer')->defaultChecked() }}\n"
            + "            {{ Aire::submit('Save')->id('save-btn')->setAttribute('onclick', 'confirmSave(event)') }}\n"
            + "            <button type=\"button\" class=\"btn btn-light\" id=\"preview-btn\" onclick=\"previewCustomer()\">Preview</button>\n"
            + "            <button type=\"button\" class=\"btn btn-link\" @click.prevent=\"open = true\">More</button>\n"
            + "        {{ Aire::close() }}\n"
            + "        <x-aire::form route=\"customers.notes\" :bind=\"$customer\">\n"
            + "            <x-aire::input name=\"subject\" label=\"Subject\" required help-text=\"Short\" />\n"
            + "            <x-aire::submit label=\"Add note\" />\n"
            + "        </x-aire::form>\n"
            + "        {{ Aire::summary()->verbose() }}\n"
            + "    </div>\n"
            + "@endsection\n\n@push('scripts')\n<script>\n"
            + "function confirmSave(e) { if (!confirm('Save?')) { e.preventDefault(); } }\n"
            + "function previewCustomer() {}\n"
            + "const checkEmail = () => {};\n"
            + "document.getElementById('customer-form').addEventListener('submit', function (e) {});\n"
            + "$('#email').on('change', checkEmail);\n"
            + "const statusBox = document.querySelector('select[name=\"status\"]');\n"
            + "statusBox.addEventListener('change', updateStatus);\n"
            + "document.addEventListener('click', (e) => { if (e.target.closest('.btn-light')) { previewCustomer(); } });\n"
            + "</script>\n@endpush\n";

    private LaravelProfile project() throws Exception {
        new TestProject(dir).laravel(11)
                .file("composer.json", "{\"require\": {\"php\": \"^8.2\", \"laravel/framework\": \"^11.0\", \"glhd/aire\": \"^2.10\"}}")
                .file("resources/views/customers/edit.blade.php", AIRE_PAGE);
        return LaravelProfile.of(dir, ProjectInfo.detect(dir, ""));
    }

    private static String text(PageWriter.Result r, String path) {
        for (Change c : r.changes) {
            if (c.path.equals(path)) {
                return c.after;
            }
        }
        throw new AssertionError(path + " not in " + r.changes.stream().map(c -> c.path).toList());
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> attrs(Map<String, Object> n) {
        return (Map<String, Object>) n.get("attrs");
    }

    @Test
    void parsesAireChains() {
        Aire.Chain c = Aire.parse("Aire::select(['a' => 'A, with comma', 'b' => __('B')], 'kind', 'Kind')->required()->x('(y)')");
        assertNotNull(c);
        assertEquals("select", c.factory);
        assertEquals(3, c.args.size());
        assertEquals(Map.of("a", "A, with comma", "b", "B"), Aire.array(c.args.get(0)));
        assertEquals(2, c.mods.size());
        assertEquals(null, Aire.parse("Form::text('x')"));
    }

    @Test
    void readsAnAirePageAndWritesItBackAsAire() throws Exception {
        LaravelProfile p = project();
        BladeImporter.Result r = new BladeImporter(p).read("customers/edit.blade.php");
        Map<String, Object> d = r.design;
        assertEquals("facade", d.get("aire"), r.message);
        List<Map<String, Object>> forms = Design.forms(d);
        assertEquals(2, forms.size());
        Map<String, Object> f1 = forms.get(0);
        assertEquals("facade", f1.get("aire"));
        assertEquals("->route('customers.update', $customer)->bind($customer)", f1.get("aire_open"));
        assertEquals("customer-form", attrs(f1).get("id"));
        List<String> got = new ArrayList<>();
        for (Map<String, Object> f : Design.fields(f1)) {
            got.add(Design.type(f) + ":" + Json.str(f, "name", ""));
        }
        assertEquals(List.of("text:name", "email:email", "select:status", "select:category_id", "notes:notes",
                "checkbox:vip"), got);
        Map<String, Object> name = BuilderAssistant.find(d, "name");
        assertEquals("Full name", name.get("placeholder"));
        assertEquals("->groupClass('mb-4')", name.get("aire_chain"));
        assertEquals("Email", BuilderAssistant.find(d, "email").get("label"));
        assertEquals("$categories", BuilderAssistant.find(d, "category_id").get("options_expr"));
        assertEquals("true", BuilderAssistant.find(d, "vip").get("default"));
        Map<String, Object> save = Design.all(d).stream().filter(n -> "Save".equals(n.get("text"))).findFirst().orElseThrow();
        assertEquals("confirmSave(event)", attrs(save).get("onclick"));
        Map<String, Object> preview = Design.all(d).stream().filter(n -> "Preview".equals(n.get("text"))).findFirst()
                .orElseThrow();
        assertEquals("previewCustomer()", attrs(preview).get("onclick"));
        assertEquals("preview-btn", attrs(preview).get("id"));
        Map<String, Object> more = Design.all(d).stream().filter(n -> "More".equals(n.get("text"))).findFirst().orElseThrow();
        assertEquals("open = true", attrs(more).get("@click.prevent"), "Alpine attributes are kept");
        Map<String, Object> f2 = forms.get(1);
        assertEquals("component", f2.get("aire"));
        assertEquals("route=\"customers.notes\" :bind=\"$customer\"", f2.get("aire_attrs"));

        // a new Aire field and a new HTML field in the first form
        @SuppressWarnings("unchecked")
        List<Object> kids = (List<Object>) f1.get("children");
        kids.add(0, Json.obj("type", "tel", "name", "phone", "label", "Phone", "aire", "facade", "required", true));
        kids.add(1, Json.obj("type", "text", "name", "nickname", "label", "Nickname"));

        PageWriter.Result b = new PageWriter(p).build(d, "");
        assertFalse(b.blocked, b.message);
        String out = text(b, "resources/views/customers/edit.blade.php");
        for (String want : List.of(
                "{{ Aire::open()->route('customers.update', $customer)->bind($customer)->id('customer-form') }}",
                "{{ Aire::input('name', 'Name')->required()->placeholder('Full name')->groupClass('mb-4') }}",
                "{{ Aire::email('email', 'Email')->helpText('We never share it') }}",
                "{{ Aire::select(['active' => 'Active', 'inactive' => 'Inactive'], 'status', 'Status') }}",
                "{{ Aire::select($categories, 'category_id', 'Category') }}",
                "{{ Aire::textArea('notes', 'Notes')->rows(6) }}",
                "{{ Aire::checkbox('vip', 'VIP customer')->defaultChecked() }}",
                "{{ Aire::submit('Save')->id('save-btn')->setAttribute('onclick', 'confirmSave(event)') }}",
                "{{ Aire::tel('phone', 'Phone')->required() }}",
                "id=\"preview-btn\" onclick=\"previewCustomer()\"",
                "@click.prevent=\"open = true\"",
                "{{ Aire::close() }}",
                "<x-aire::form route=\"customers.notes\" :bind=\"$customer\">",
                "<x-aire::input name=\"subject\" label=\"Subject\" required help-text=\"Short\" />",
                "<x-aire::submit label=\"Add note\" />",
                "{{ Aire::summary()->verbose() }}",
                "@push('scripts')", "document.getElementById('customer-form')")) {
            assertTrue(out.contains(want), "missing " + want + "\n" + out);
        }
        assertTrue(out.contains("name=\"nickname\"") && out.contains("<input type=\"text\" id=\"nickname\""), "a plain HTML field: " + out);
        int open = out.indexOf("Aire::open()");
        int close = out.indexOf("Aire::close()");
        assertFalse(out.substring(open, close).contains("@csrf"), "Aire adds the CSRF field itself");
        assertTrue(out.indexOf("<button type=\"button\" class=\"btn btn-light\"") > 0, "the page's own classes stay: " + out);
    }

    @Test
    void findsTheJavaScriptOfEachPart() throws Exception {
        LaravelProfile p = project();
        Map<String, Object> d = new BladeImporter(p).read("customers/edit.blade.php").design;
        String view = "resources/views/customers/edit.blade.php";
        JsLinks js = new JsLinks(dir).scan(view, AIRE_PAGE);
        Map<String, Object> links = js.links(d, view);
        List<String> fns = new ArrayList<>();
        js.functions().forEach(f -> fns.add(String.valueOf(f.get("name"))));
        assertTrue(fns.containsAll(List.of("confirmSave", "previewCustomer", "checkEmail")), fns.toString());
        assertTrue(describe(links, Design.forms(d).get(0)).contains("submit (inline function) #customer-form"),
                describe(links, Design.forms(d).get(0)));
        assertTrue(describe(links, BuilderAssistant.find(d, "email")).contains("change checkEmail #email"),
                describe(links, BuilderAssistant.find(d, "email")));
        assertTrue(describe(links, BuilderAssistant.find(d, "status")).contains("change updateStatus select[name=\"status\"]"),
                describe(links, BuilderAssistant.find(d, "status")));
        Map<String, Object> save = Design.all(d).stream().filter(n -> "Save".equals(n.get("text"))).findFirst().orElseThrow();
        assertTrue(describe(links, save).contains("click confirmSave(event) inline onclick"), describe(links, save));
        Map<String, Object> preview = Design.all(d).stream().filter(n -> "Preview".equals(n.get("text"))).findFirst()
                .orElseThrow();
        String pv = describe(links, preview);
        assertTrue(pv.contains("click previewCustomer() inline onclick") && pv.contains("click (delegated listener) .btn-light"), pv);
        assertFalse(links.containsKey(Json.str(BuilderAssistant.find(d, "notes"), "id", "")), "nothing is connected to notes");
    }

    @SuppressWarnings("unchecked")
    private static String describe(Map<String, Object> links, Map<String, Object> part) {
        Object l = links.get(Json.str(part, "id", ""));
        if (!(l instanceof List)) {
            return "";
        }
        StringBuilder b = new StringBuilder();
        for (Object o : (List<Object>) l) {
            Map<String, Object> m = (Map<String, Object>) o;
            b.append(m.get("event")).append(' ').append(m.get("handler")).append(' ').append(m.get("how")).append('\n');
        }
        return b.toString();
    }

    @Test
    void newPagesCanBeAire() throws Exception {
        LaravelProfile p = project();
        @SuppressWarnings("unchecked")
        Map<String, Object> d = (Map<String, Object>) Json.parse("{\"title\": \"Supplier\", \"name\": \"supplier\", \"aire\": "
                + "\"facade\", \"items\": [{\"type\": \"form\", \"aire\": \"facade\", \"children\": [{\"type\": \"text\", \"name\": "
                + "\"name\", \"required\": true, \"aire\": \"facade\"}, {\"type\": \"select\", \"name\": \"category_id\", \"aire\": "
                + "\"facade\", \"source\": {\"model\": \"Category\"}}, {\"type\": \"file\", \"name\": \"logo\", \"aire\": \"facade\"},"
                + "{\"type\": \"submit\", \"text\": \"Save\", \"aire\": \"facade\"}]}]}");
        PageWriter.Result r = new PageWriter(p).build(d, "");
        String blade = text(r, "resources/views/pages/supplier.blade.php");
        assertTrue(blade.contains("{{ Aire::open()->route('supplier.store')->encType('multipart/form-data') }}"), blade);
        assertTrue(blade.contains("{{ Aire::select($categoryOptions->all(), 'category_id', 'Category') }}"), blade);
        assertTrue(blade.contains("{{ Aire::file('logo', 'Logo') }}") && blade.contains("{{ Aire::submit('Save') }}"), blade);
        assertTrue(text(r, "app/Http/Controllers/SupplierController.php").contains("'categoryOptions' => Category::query()"));
    }

    @Test
    void openFileStaysInTheProject() throws Exception {
        project();
        List<String> opened = new ArrayList<>();
        BuilderServer s = new BuilderServer(dir, new BuilderServer.Host() {
            @Override
            public net.microrepair.jrnetbeansaibrain.core.expert.LaravelExpert.Ai ai() {
                return null;
            }

            @Override
            public void review(Path root, String message, List<String> notes, List<Change> changes) {
            }

            @Override
            public void written(Path root, String message, net.microrepair.jrnetbeansaibrain.core.ChangeJournal.Turn t) {
            }

            @Override
            public String php() {
                return "php";
            }

            @Override
            public Path schemaCache() {
                return dir.resolve("cache");
            }

            @Override
            public void open(Path file, int line) {
                opened.add(dir.relativize(file).toString().replace('\\', '/') + ":" + line);
            }
        });
        s.api("openfile", Json.obj("file", "resources/views/customers/edit.blade.php", "line", 12));
        assertEquals(List.of("resources/views/customers/edit.blade.php:12"), opened);
        assertTrue(String.valueOf(s.api("openfile", Json.obj("file", "../outside.txt", "line", 1)).get("error"))
                .contains("not in the project"));
        Map<String, Object> d = new BladeImporter(LaravelProfile.of(dir, ProjectInfo.detect(dir, ""))).read(
                "customers/edit.blade.php").design;
        Map<String, Object> pv = s.api("preview", Json.obj("design", d));
        assertEquals(true, pv.get("handwritten"));
        assertTrue(Json.write(pv.get("js")).contains("confirmSave"), Json.write(pv.get("js")));
        assertEquals(true, s.api("state", Json.obj()).get("aire"));
    }
}
