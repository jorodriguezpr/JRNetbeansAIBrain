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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Duplicate a Tab, on a small made-up page: an orders tab (no prefix) and a refunds tab (prefix "refund"). */
class TabDuplicatorTest {

    @TempDir
    Path dir;

    private void file(String name, String text) throws Exception {
        Path p = dir.resolve(name);
        Files.createDirectories(p.getParent());
        Files.writeString(p, text, StandardCharsets.UTF_8);
    }

    private static final String PAGE = "@extends('layouts.app')\n@section('content')\n@php\n"
            + "  $orderStates = ['new', 'paid'];\n"
            + "  $refundReasons = ['broken', 'late'];\n"
            + "  $pageTitle = 'Shop';\n"
            + "@endphp\n"
            + "<h1>{{ $pageTitle }}</h1>\n"
            + "<ul class=\"nav nav-tabs\" id=\"shopTabs\" role=\"tablist\">\n"
            + "    <li class=\"nav-item\">\n"
            + "        <a class=\"nav-link active\" id=\"main-tab\" data-bs-toggle=\"tab\" href=\"#mainsearch\">\n"
            + "            <i class=\"fa fa-box\"></i> Orders\n"
            + "        </a>\n"
            + "    </li>\n"
            + "    <li class=\"nav-item\">\n"
            + "        <a class=\"nav-link\" id=\"refund-tab\" data-bs-toggle=\"tab\" href=\"#refundpane\">Refunds</a>\n"
            + "    </li>\n"
            + "</ul>\n"
            + "<div class=\"tab-content\">\n"
            + "    <div class=\"tab-pane fade show active\" id=\"mainsearch\">\n"
            + "        @include('shop.tabs.orders-tab')\n"
            + "    </div>\n"
            + "    <div class=\"tab-pane fade\" id=\"refundpane\">\n"
            + "        @include('shop.tabs.refunds-tab')\n"
            + "    </div>\n"
            + "</div>\n"
            + "@endsection\n"
            + "@push('scripts')\n"
            + "<script>\n"
            + "    $(document).ready(function () {\n"
            + "        // filter the orders\n"
            + "        $(document).on('click', '#btn-filter', function () {\n"
            + "            loadOrdersGrid(document.getElementById('StateFilter').value);\n"
            + "        });\n"
            + "\n"
            + "        $('#RefundReason').on('change', function () {\n"
            + "            loadRefundGrid();\n"
            + "        });\n"
            + "\n"
            + "        // every grid: a shared handler by class\n"
            + "        $(document).on('click', '.row-delete', function () { alert('x'); });\n"
            + "    });\n"
            + "\n"
            + "    const orderState = document.getElementById('StateFilter');\n"
            + "\n"
            + "    // the orders grid\n"
            + "    function loadOrdersGrid(state) {\n"
            + "        var url = '{{ route('orders.search') }}';\n"
            + "        $.post('/orders-export', { state: state });\n"
            + "        $('#ResultsGrid').DataTable({ ajax: { url: url } });\n"
            + "        // $('#RefundGrid') is not used here\n"
            + "    }\n"
            + "\n"
            + "    function loadRefundGrid() {\n"
            + "        $('#RefundGrid').DataTable({ ajax: { url: '{{ route('refund.search') }}' } });\n"
            + "        $.get('/shared-lookup');\n"
            + "    }\n"
            + "</script>\n"
            + "@endpush\n";

    private LaravelProfile project() throws Exception {
        file("artisan", "#!/usr/bin/env php\n");
        file("composer.json", "{\"require\": {\"php\": \"^8.2\", \"laravel/framework\": \"^12.0\"}}");
        file("resources/views/shop/page.blade.php", PAGE);
        file("resources/views/shop/tabs/orders-tab.blade.php", "<form id=\"frm-search\" action=\"{{ route('orders.save') }}\">\n"
                + "    <label for=\"StateFilter\">State</label>\n"
                + "    <select id=\"StateFilter\" name=\"state\">@foreach ($orderStates as $s)<option>{{ $s }}</option>@endforeach</select>\n"
                + "    <button id=\"btn-filter\" type=\"button\">Filter</button>\n"
                + "    <table id=\"ResultsGrid\" class=\"table\"><tr><th>State</th></tr></table>\n"
                + "</form>\n");
        file("resources/views/shop/tabs/refunds-tab.blade.php", "<div id=\"refund-box\">\n"
                + "    <select id=\"RefundReason\" name=\"reason\">@foreach ($refundReasons as $r)<option>{{ $r }}</option>@endforeach</select>\n"
                + "    <table id=\"RefundGrid\"></table>\n"
                + "    <button id=\"btnRefundExport\">Export</button>\n"
                + "</div>\n");
        file("resources/views/other.blade.php", "<a href=\"/shared-lookup\">lookup</a>\n");
        file("routes/web.php", "<?php\n\nuse App\\Http\\Controllers\\ShopController;\nuse Illuminate\\Support\\Facades\\Route;\n\n"
                + "Route::middleware('auth')->group(function () {\n"
                + "    Route::get('/orders-search', [ShopController::class, 'searchOrders'])->name('orders.search');\n"
                + "    Route::post('/orders-export', [ShopController::class, 'exportOrders'])->name('orders.export');\n"
                + "    Route::post('/orders-save', [ShopController::class, 'saveOrder'])->name('orders.save');\n"
                + "    Route::get('/refund-search', [ShopController::class, 'searchRefunds'])->name('refund.search');\n"
                + "    Route::get('/shared-lookup', [ShopController::class, 'lookup'])->name('lookup');\n"
                + "});\n");
        file("app/Http/Controllers/ShopController.php", "<?php\n\nnamespace App\\Http\\Controllers;\n\n"
                + "class ShopController extends Controller\n{\n"
                + "    // the orders grid\n    public function searchOrders()\n    {\n        return ['a' => '}'];\n    }\n\n"
                + "    public function exportOrders()\n    {\n        return route('orders.search');\n    }\n\n"
                + "    public function saveOrder()\n    {\n        return 1;\n    }\n\n"
                + "    public function searchRefunds()\n    {\n        return [];\n    }\n\n"
                + "    public function lookup()\n    {\n        return [];\n    }\n}\n");
        return LaravelProfile.of(dir, null);
    }

    private static Map<String, Change> byPath(List<Change> l) {
        return l.stream().collect(Collectors.toMap(c -> c.path, c -> c, (a, b) -> a, java.util.LinkedHashMap::new));
    }

    @Test
    void scriptsAreSplitIntoTheirStatements() {
        List<JsUnits.Unit> u = JsUnits.of(PAGE);
        List<String> first = u.stream().map(x -> x.toString()).collect(Collectors.toList());
        assertEquals(6, u.size(), first.toString());
        assertTrue(u.get(0).ready >= 0 && u.get(0).text.contains("// filter the orders"), "comments go with their statement");
        assertEquals("orderState", u.get(3).variable);
        assertEquals("loadOrdersGrid", u.get(4).declares);
        assertTrue(u.get(4).text.contains("not used here") && u.get(4).text.strip().endsWith("}"));
        assertFalse(JsUnits.ids(u.get(4).text).contains("RefundGrid"), "commented-out code uses nothing");
        assertTrue(JsUnits.ids(u.get(4).text).contains("ResultsGrid"));
    }

    @Test
    void findsTheTabsAndThePageOfATabFile() throws Exception {
        LaravelProfile p = project();
        TabDuplicator d = new TabDuplicator(p, "resources/views/shop/page.blade.php");
        List<TabDuplicator.Tab> tabs = d.tabs();
        assertEquals(2, tabs.size());
        assertEquals("Orders", tabs.get(0).label);
        assertEquals("mainsearch", tabs.get(0).paneId);
        assertEquals("shop.tabs.orders-tab", tabs.get(0).view);
        assertEquals("resources/views/shop/page.blade.php",
                TabDuplicator.pageFor(p, "resources/views/shop/tabs/refunds-tab.blade.php"), "from a tab's body file");
        assertEquals("", TabDuplicator.pageFor(p, "resources/views/other.blade.php"));
        assertTrue(TabDuplicator.asked("duplicate the orders tab"));
        assertTrue(TabDuplicator.asked("duplica la pestaña de pedidos"));
        assertFalse(TabDuplicator.asked("add a field to orders"));
    }

    @Test
    void copiesATabWithoutAPrefix() throws Exception {
        LaravelProfile p = project();
        TabDuplicator d = new TabDuplicator(p, "resources/views/shop/page.blade.php");
        TabDuplicator.Plan plan = d.plan(d.tabs().get(0), "Returns", "returns");
        assertEquals("", plan.sourceToken);
        assertEquals("returns-mainsearch", plan.newPaneId);
        assertEquals("ReturnsStateFilter", plan.ids.get("StateFilter"));
        assertEquals("returns-frm-search", plan.ids.get("frm-search"));
        assertEquals("loadOrdersGridReturns", plan.functions.get("loadOrdersGrid"));
        assertEquals("orderStateReturns", plan.jsVariables.get("orderState"));
        assertEquals("orderStatesReturns", plan.variables.get("orderStates"));
        assertFalse(plan.variables.containsKey("pageTitle"), "used outside the tab: shared");
        assertEquals(3, plan.units.size(), plan.units.toString());
        Map<String, TabDuplicator.Endpoint> ep = plan.endpoints.stream()
                .collect(Collectors.toMap(e -> e.name, e -> e));
        assertTrue(ep.get("orders.search").duplicate && ep.get("orders.export").duplicate && ep.get("orders.save").duplicate);
        assertFalse(ep.containsKey("lookup"), "only the refunds tab uses it");

        Map<String, Change> c = byPath(d.generate(plan));
        String body = c.get("resources/views/shop/tabs/returns-orders-tab.blade.php").after;
        assertTrue(body.contains("id=\"ReturnsStateFilter\"") && body.contains("for=\"ReturnsStateFilter\""));
        assertTrue(body.contains("name=\"state\""), "field names stay: the copied controller reads the same fields");
        assertTrue(body.contains("<th>State</th>"), "text is not renamed");
        assertTrue(body.contains("$orderStatesReturns") && body.contains("route('returns-orders.save')"));
        assertTrue(body.startsWith("{{-- BEGIN body of tab \"Returns\" (copy of \"Orders\") --}}"));

        String page = c.get("resources/views/shop/page.blade.php").after;
        assertTrue(page.contains("href=\"#returns-mainsearch\"") && page.contains("id=\"returns-main-tab\""));
        assertTrue(page.indexOf("href=\"#returns-mainsearch\"") < page.indexOf("href=\"#refundpane\""), "right after the source");
        assertTrue(page.contains("@include('shop.tabs.returns-orders-tab')"));
        assertTrue(page.contains("> Returns\n") || page.contains("Returns"), "the new label");
        String header = page.substring(page.indexOf("{{-- BEGIN header"), page.indexOf("{{-- END header"));
        assertFalse(header.contains("active"), "the copy is not the active tab");
        String pane = page.substring(page.indexOf("{{-- BEGIN pane"), page.indexOf("{{-- END pane"));
        assertFalse(pane.contains("show") || pane.contains(" active"), pane);
        assertTrue(page.contains("$orderStatesReturns = ['new', 'paid'];") && page.contains("// BEGIN variables of tab \"Returns\""));
        String js = page.substring(page.indexOf("// ===== BEGIN JavaScript"), page.lastIndexOf("// ===== END JavaScript"));
        assertTrue(js.contains("'#returns-btn-filter'") && js.contains("loadOrdersGridReturns(document.getElementById('ReturnsStateFilter')"));
        assertTrue(page.contains("const orderStateReturns = document.getElementById('ReturnsStateFilter');"), "a second const would stop the script");
        assertTrue(page.contains("function loadOrdersGridReturns(state)") && page.contains("route('returns-orders.search')"));
        assertTrue(page.contains("$.post('/returns-orders-export'"));
        assertTrue(page.contains("function loadOrdersGrid(state)") && page.contains("const orderState = document.getElementById('StateFilter');"),
                "the original stays");
        assertEquals(1, page.split("\\.row-delete").length - 1, "the shared handler is not copied");

        String routes = c.get("routes/web.php").after;
        assertTrue(routes.contains("Route::get('/returns-orders-search', [ShopController::class, 'searchOrdersReturns'])"
                + "->name('returns-orders.search');"), routes);
        assertTrue(routes.contains("// ===== BEGIN routes of tab \"Returns\"") && routes.contains("// ===== END routes"));
        assertTrue(routes.indexOf("BEGIN routes") < routes.indexOf("});"), "inside the same group");
        String ctrl = c.get("app/Http/Controllers/ShopController.php").after;
        assertTrue(ctrl.contains("public function searchOrdersReturns()") && ctrl.contains("public function exportOrdersReturns()"));
        assertTrue(ctrl.contains("return route('returns-orders.search');"), "the copied method uses the copied route");
        assertTrue(ctrl.contains("public function searchOrders()"), "the original stays");
        assertTrue(ctrl.contains("// ===== BEGIN methods of tab \"Returns\"") && ctrl.strip().endsWith("}"));
    }

    @Test
    void copiesATabWithItsOwnPrefix() throws Exception {
        LaravelProfile p = project();
        TabDuplicator d = new TabDuplicator(p, "resources/views/shop/page.blade.php");
        TabDuplicator.Plan plan = d.plan(d.tabs().get(1), "Exchanges", "exchange");
        assertEquals("refund", plan.sourceToken);
        assertEquals("exchangepane", plan.newPaneId);
        assertEquals("ExchangeReason", plan.ids.get("RefundReason"));
        assertEquals("btnExchangeExport", plan.ids.get("btnRefundExport"));
        assertEquals("loadExchangeGrid", plan.functions.get("loadRefundGrid"));
        TabDuplicator.Endpoint search = plan.endpoints.stream().filter(e -> e.name.equals("refund.search")).findFirst().orElse(null);
        assertNotNull(search);
        assertEquals("/exchange-search", search.newPath);
        assertEquals("exchange.search", search.newName);
        assertEquals("searchExchanges", search.newMethod);
        TabDuplicator.Endpoint lookup = plan.endpoints.stream().filter(e -> e.name.equals("lookup")).findFirst().orElse(null);
        assertNotNull(lookup);
        assertFalse(lookup.duplicate, "another view uses it: shared, not copied unless the developer ticks it");
        Map<String, Change> c = byPath(d.generate(plan));
        assertTrue(c.containsKey("resources/views/shop/tabs/exchanges-tab.blade.php"), c.keySet().toString());
        String page = c.get("resources/views/shop/page.blade.php").after;
        assertTrue(page.contains("$('#ExchangeReason').on('change'") && page.contains("loadExchangeGrid();"));
        assertTrue(page.contains("$.get('/shared-lookup');"), "the shared route stays as it is in the copy");
        assertFalse(c.get("routes/web.php").after.contains("shared-lookup', [ShopController::class, 'lookupExchange"));
    }
}
