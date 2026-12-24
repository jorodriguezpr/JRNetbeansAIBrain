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

/** Bootstrap tabs whose header is apart from the panes, panes made of @include files, and kept wrappers (no AI). */
class BuilderTabsTest {

    @TempDir
    Path dir;

    /** An invented orders page: the tab header in the card's header, the panes in its body, each pane an include. */
    static final String PAGE = "@extends('layouts.app')\n\n@section('content')\n"
            + "<div class=\"container-fluid\">\n"
            + "  <div class=\"card shadow-sm border-0 orders-card\">\n"
            + "    <div class=\"card-header bg-white border-0\">\n"
            + "      <h4 class=\"fw-bold text-primary mb-3\"><i class=\"fa fa-box me-2\"></i> Order center</h4>\n"
            + "      <ul class=\"nav nav-pills fancy-tabs\" id=\"orderTabs\" role=\"tablist\">\n"
            + "        <li class=\"nav-item\">\n"
            + "          <a class=\"nav-link active\" id=\"open-tab\" data-bs-toggle=\"tab\" href=\"#openpane\">\n"
            + "            <i class=\"fa fa-inbox me-2\"></i>\n            Open orders\n          </a>\n"
            + "        </li>\n"
            + "        {{-- BEGIN header of tab \"Done\" (copy of \"Open orders\") --}}\n"
            + "        <li class=\"nav-item\">\n"
            + "          <a class=\"nav-link\" id=\"done-tab\" data-bs-toggle=\"tab\" href=\"#donepane\">Done</a>\n"
            + "        </li>\n"
            + "        {{-- END header of tab \"Done\" --}}\n"
            + "        <li class=\"nav-item\">\n"
            + "          <a class=\"nav-link\" id=\"notes-tab\" data-bs-toggle=\"tab\" href=\"#notespane\">Notes</a>\n"
            + "        </li>\n"
            + "      </ul>\n"
            + "    </div>\n"
            + "    <div class=\"card-body\">\n"
            + "      <div class=\"tab-content\">\n"
            + "        <div class=\"tab-pane fade show active\" id=\"openpane\">\n"
            + "          @include('orders.tabs.open')\n"
            + "        </div>\n"
            + "        {{-- BEGIN pane of tab \"Done\" (copy of \"Open orders\") --}}\n"
            + "        <div class=\"tab-pane fade\" id=\"donepane\">\n"
            + "          @include('orders.tabs.done', ['limit' => 50])\n"
            + "        </div>\n"
            + "        {{-- END pane of tab \"Done\" --}}\n"
            + "        <div class=\"tab-pane fade\" id=\"notespane\">\n"
            + "          <form method=\"POST\" action=\"{{ route('orders.note') }}\">\n"
            + "            @csrf\n"
            + "            <label for=\"note\">Note</label>\n"
            + "            <textarea id=\"note\" name=\"note\" rows=\"3\"></textarea>\n"
            + "            <button type=\"submit\" class=\"btn btn-primary\">Add</button>\n"
            + "          </form>\n"
            + "        </div>\n"
            + "      </div>\n"
            + "    </div>\n"
            + "  </div>\n"
            + "</div>\n"
            + "@endsection\n\n@push('scripts')\n<script>\n"
            + "function filterOrders() { $('#OrdersGrid').DataTable().ajax.reload(); }\n"
            + "$('#btn-filter').on('click', filterOrders);\n"
            + "$('#filter-form').on('submit', function (e) { e.preventDefault(); });\n"
            + "$(document).on(\"click\", \"#btn-export\", function () { exportOrders(); });\n"
            + "</script>\n@endpush\n";

    static final String OPEN_TAB = "<div class=\"filters\">\n"
            + "    {{\n        Aire::open()\n            ->route('orders.filter')\n            ->id('filter-form')\n    }}\n"
            + "        {{ Aire::select($stores, 'store', 'Store')->id('store') }}\n"
            + "        {{ Aire::select($statuses, 'status', 'Status') }}\n"
            + "        <button type=\"button\" class=\"btn btn-info\" id=\"btn-filter\">Filter</button>\n"
            + "        <button type=\"button\" class=\"btn btn-light\" id=\"btn-export\">Export</button>\n"
            + "    {{ Aire::close() }}\n"
            + "    <table id=\"OrdersGrid\" class=\"table\"><thead><tr><th>Number</th></tr></thead></table>\n"
            + "</div>\n";

    private LaravelProfile project() throws Exception {
        new TestProject(dir).laravel(11)
                .file("package.json", "{\"devDependencies\": {\"bootstrap\": \"^5.3\"}}")
                .file("resources/views/orders/center.blade.php", PAGE)
                .file("resources/views/orders/tabs/open.blade.php", OPEN_TAB);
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

    private static Map<String, Object> first(Map<String, Object> d, String type) {
        return Design.all(d).stream().filter(n -> Design.type(n).equals(type)).findFirst().orElse(null);
    }

    @Test
    void readsTabsApartFromTheirHeaderAndTheIncludes() throws Exception {
        LaravelProfile p = project();
        Map<String, Object> d = new BladeImporter(p).read("orders/center.blade.php").design;
        Map<String, Object> tabs = first(d, "tabs");
        assertNotNull(tabs, Json.write(d.get("items")));
        assertEquals("separate", tabs.get("nav"));
        assertEquals("<ul class=\"nav nav-pills fancy-tabs\" id=\"orderTabs\" role=\"tablist\">", tabs.get("nav_open"));
        assertEquals("tab-pane fade", tabs.get("pane_class"));
        List<String> titles = new ArrayList<>();
        Design.children(tabs).forEach(t -> titles.add(t.get("title") + "#" + t.get("pane_id") + "@" + t.get("link_id")));
        assertEquals(List.of("Open orders#openpane@open-tab", "Done#donepane@done-tab", "Notes#notespane@notes-tab"), titles);
        assertEquals("<i class=\"fa fa-inbox me-2\"></i>", Design.children(tabs).get(0).get("icon"));
        Map<String, Object> nav = first(d, "tabnav");
        assertEquals(tabs.get("id"), nav.get("for"), "the header stays in the card's header, for these tabs");
        Map<String, Object> inc = first(d, "include");
        assertEquals("orders.tabs.open", inc.get("view"));
        List<String> directives = new ArrayList<>();
        Design.all(d).stream().filter(n -> Design.type(n).equals("include")).forEach(n -> directives.add(
                String.valueOf(n.get("directive"))));
        assertEquals(List.of("@include('orders.tabs.open')", "@include('orders.tabs.done', ['limit' => 50])"), directives);
        assertEquals("note", Json.str(Design.fields(Design.children(tabs).get(2)).get(0), "name", ""), "a form in a pane");
        Map<String, Object> box = first(d, "box");
        assertEquals("card shadow-sm border-0 orders-card", Json.str(attrsOf(box), "class", ""), "the card keeps its classes");
        Map<String, Object> heading = first(d, "heading");
        assertEquals("<i class=\"fa fa-box me-2\"></i>", heading.get("icon"));
        assertEquals("Order center", heading.get("text"));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> attrsOf(Map<String, Object> n) {
        return (Map<String, Object>) n.get("attrs");
    }

    @Test
    void writesThePageBackWithItsTabsIncludesAndWrappers() throws Exception {
        LaravelProfile p = project();
        Map<String, Object> d = new BladeImporter(p).read("orders/center.blade.php").design;
        // a new tab added in the builder
        Map<String, Object> tabs = first(d, "tabs");
        @SuppressWarnings("unchecked")
        List<Object> kids = (List<Object>) tabs.get("children");
        kids.add(Json.obj("type", "tab", "title", "History", "children", new ArrayList<>(List.of(
                Json.obj("type", "include", "view", "orders.tabs.history")))));
        PageWriter.Result r = new PageWriter(p).build(d, "");
        assertFalse(r.blocked, r.message);
        String out = text(r, "resources/views/orders/center.blade.php");
        for (String want : List.of(
                "<div class=\"card shadow-sm border-0 orders-card\">",
                "<div class=\"card-header bg-white border-0\">",
                "<h4 class=\"fw-bold text-primary mb-3\"><i class=\"fa fa-box me-2\"></i> Order center</h4>",
                "<ul class=\"nav nav-pills fancy-tabs\" id=\"orderTabs\" role=\"tablist\">",
                "<a class=\"nav-link active\" id=\"open-tab\" data-bs-toggle=\"tab\" href=\"#openpane\">",
                "<i class=\"fa fa-inbox me-2\"></i>",
                "<a class=\"nav-link\" id=\"done-tab\" data-bs-toggle=\"tab\" href=\"#donepane\">Done</a>",
                "<div class=\"tab-content\">",
                "<div class=\"tab-pane fade show active\" id=\"openpane\">",
                "@include('orders.tabs.open')",
                "@include('orders.tabs.done', ['limit' => 50])",
                "<div class=\"tab-pane fade\" id=\"notespane\">",
                "History</a>",
                "@include('orders.tabs.history')")) {
            assertTrue(out.contains(want), "missing " + want + "\n" + out);
        }
        assertTrue(out.indexOf("id=\"orderTabs\"") < out.indexOf("<div class=\"card-body\">"), "the header stays above: " + out);
        assertEquals(1, out.split("<ul class=\"nav", -1).length - 1, "one tab header only: " + out);
        String marks = out.replaceAll("\\s+", " ");
        assertTrue(marks.contains("{{-- BEGIN header of tab \"Done\" (copy of \"Open orders\") --}} <li class=\"nav-item\"> "
                + "<a class=\"nav-link\" id=\"done-tab\""), "Duplicate a Tab marks stay: " + out);
        assertTrue(marks.contains("Done</a> </li> {{-- END header of tab \"Done\" --}}"), out);
        assertTrue(marks.contains("{{-- BEGIN pane of tab \"Done\" (copy of \"Open orders\") --}} <div class=\"tab-pane fade\" "
                + "id=\"donepane\">") && marks.contains("</div> {{-- END pane of tab \"Done\" --}}"), out);
        BuilderTest.assertBalanced(out, "tabs page");
    }

    @Test
    void theCanvasGetsTheIncludedFiles() throws Exception {
        LaravelProfile p = project();
        Map<String, Object> part = new BladeImporter(p).read("orders.tabs.open").design;
        Map<String, Object> form = Design.forms(part).get(0);
        assertEquals("->route('orders.filter')", form.get("aire_open"), "Aire::open() written on several lines");
        assertEquals("filter-form", Json.str(attrsOf(form), "id", ""));
        assertEquals("$stores", BuilderAssistant.find(part, "store").get("options_expr"));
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
        });
        Map<String, Object> d = new BladeImporter(p).read("orders/center.blade.php").design;
        Map<String, Object> pv = s.api("preview", Json.obj("design", d));
        @SuppressWarnings("unchecked")
        Map<String, Object> inc = (Map<String, Object>) pv.get("includes");
        @SuppressWarnings("unchecked")
        Map<String, Object> open = (Map<String, Object>) inc.get("orders.tabs.open");
        assertEquals(2, Json.num(open, "fields", 0), Json.write(open));
        assertTrue(Json.write(open.get("items")).contains("filter-form"));
        @SuppressWarnings("unchecked")
        Map<String, Object> done = (Map<String, Object>) inc.get("orders.tabs.done");
        assertEquals(true, done.get("missing"));
        String js = Json.write(pv.get("js"));
        assertNotNull(js);
    }

    private BuilderServer server() {
        return new BuilderServer(dir, new BuilderServer.Host() {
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
        });
    }

    /** What the builder page does for "Edit it here": the include gets the included file's parts and design. */
    @SuppressWarnings("unchecked")
    private Map<String, Object> openHere(LaravelProfile p, Map<String, Object> d, String view) {
        Map<String, Object> inc = Design.all(d).stream().filter(n -> Design.type(n).equals("include")
                && view.equals(n.get("view"))).findFirst().orElseThrow();
        Map<String, Object> part = new BladeImporter(p).read(view).design;
        inc.put("open", true);
        inc.put("children", part.remove("items"));
        inc.put("include_design", part);
        Design.normalize(d);
        return inc;
    }

    @Test
    void editsIncludedFilesInThePageAndWritesThemToo() throws Exception {
        LaravelProfile p = project();
        Map<String, Object> d = new BladeImporter(p).read("orders/center.blade.php").design;
        Map<String, Object> inc = openHere(p, d, "orders.tabs.open");
        // a change in the included file, made in the page
        Map<String, Object> store = Design.all(inc).stream().filter(n -> "store".equals(n.get("name"))).findFirst().orElseThrow();
        store.put("label", "Shop");
        assertTrue(Design.fields(d).stream().noneMatch(f -> "store".equals(f.get("name"))), "the page's own fields only");
        assertTrue(PageWriter.viewPaths(d).contains("resources/views/orders/tabs/open.blade.php"));
        PageWriter.Result r = new PageWriter(p).build(d, "");
        assertFalse(r.blocked, r.message);
        String partial = text(r, "resources/views/orders/tabs/open.blade.php");
        assertTrue(partial.contains("{{ Aire::select($stores, 'store', 'Shop')->id('store') }}"), partial);
        assertTrue(partial.contains("<div class=\"filters\">"), "its wrapper stays: " + partial);
        String page = text(r, "resources/views/orders/center.blade.php");
        assertTrue(page.contains("@include('orders.tabs.open')") && !page.contains("Aire::select"), "the page keeps the include");
        String saved = text(r, "resources/builder/orders-center.json");
        assertFalse(saved.contains("Shop"), "the included file has its own design: " + saved);
        assertTrue(text(r, "resources/builder/orders-tabs-open.json").contains("Shop"));
    }

    @Test
    void theJavaScriptOfIncludedButtonsIsFoundInThePage() throws Exception {
        LaravelProfile p = project();
        BuilderServer s = server();
        Map<String, Object> d = new BladeImporter(p).read("orders/center.blade.php").design;
        Map<String, Object> inc = openHere(p, d, "orders.tabs.open");
        Map<String, Object> pv = s.api("preview", Json.obj("design", d));
        String filterId = Json.str(Design.all(inc).stream().filter(n -> "Filter".equals(n.get("text"))).findFirst()
                .orElseThrow(), "id", "");
        String formId = Json.str(Design.forms(Json.obj("items", inc.get("children"))).get(0), "id", "");
        @SuppressWarnings("unchecked")
        Map<String, Object> links = (Map<String, Object>) ((Map<String, Object>) pv.get("js")).get("links");
        String btn = Json.write(links.get(filterId));
        assertTrue(btn.contains("filterOrders") && btn.contains("resources/views/orders/center.blade.php"), btn);
        int line = PAGE.substring(0, PAGE.indexOf("$('#btn-filter')")).split("\n", -1).length; // its line in the file
        assertTrue(btn.contains("\"line\":" + line) || btn.contains("\"line\": " + line), "the line in the file on disk: " + btn);
        assertTrue(Json.write(links.get(formId)).contains("submit"), Json.write(links.get(formId)));
        String exportId = Json.str(Design.all(inc).stream().filter(n -> "Export".equals(n.get("text"))).findFirst()
                .orElseThrow(), "id", "");
        assertTrue(Json.write(links.get(exportId)).contains("(inline function)") && Json.write(links.get(exportId))
                .contains("#btn-export"), "$(document).on(\"click\", \"#id\", ...): " + Json.write(links.get(exportId)));
        assertEquals(true, pv.get("handwritten"));

        // the included file alone: the JavaScript of the page that includes it
        Map<String, Object> alone = new BladeImporter(p).read("orders/tabs/open.blade.php").design;
        Map<String, Object> pv2 = s.api("preview", Json.obj("design", alone));
        String js2 = Json.write(pv2.get("js"));
        assertTrue(js2.contains("filterOrders") && js2.contains("\"parents\":[\"resources/views/orders/center.blade.php\"]")
                || js2.contains("\"parents\": [\"resources/views/orders/center.blade.php\"]"), js2);
    }
}
