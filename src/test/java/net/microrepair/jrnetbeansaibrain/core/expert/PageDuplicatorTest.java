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

/** Duplicate a Page / Form, on a small made-up project: a visit request form with its own part and a shared part. */
class PageDuplicatorTest {

    @TempDir
    Path dir;

    private void file(String name, String text) throws Exception {
        Path p = dir.resolve(name);
        Files.createDirectories(p.getParent());
        Files.writeString(p, text, StandardCharsets.UTF_8);
    }

    private LaravelProfile project() throws Exception {
        file("artisan", "#!/usr/bin/env php\n");
        file("composer.json", "{\"require\": {\"php\": \"^8.2\", \"laravel/framework\": \"^11.0\"}}");
        file("resources/views/visits/request_form.blade.php", "@extends('layouts.app')\n"
                + "@section('title', 'Visit request')\n@section('content')\n"
                + "@include('partials.site-header')\n"
                + "<form id=\"visitForm\" method=\"POST\" action=\"{{ route('visits.store') }}\">\n@csrf\n"
                + "    @include('visits.parts.visitor-fields')\n"
                + "    <button id=\"btnSendVisit\" type=\"submit\">Send</button>\n"
                + "    <div id=\"map-box\"></div>\n"
                + "</form>\n@endsection\n"
                + "@push('scripts')\n<script>\n"
                + "    $(document).on('click', '#btnSendVisit', function () { $.post('/visits-check', { v: $('#VisitorName').val() }); });\n"
                + "    function showMap() { document.getElementById('map-box').innerHTML = ''; }\n"
                + "</script>\n@endpush\n");
        file("resources/views/visits/parts/visitor-fields.blade.php", "<label for=\"VisitorName\">Name</label>\n"
                + "<input id=\"VisitorName\" name=\"visitor_name\">\n"
                + "<select id=\"visit-type\" name=\"type\"></select>\n");
        file("resources/views/partials/site-header.blade.php", "<header id=\"siteHeader\">Site</header>\n");
        file("resources/views/home.blade.php", "@include('partials.site-header')\n<a href=\"/visits-check\">check</a>\n");
        file("public/js/maps.js", "document.getElementById('map-box').style.height = '200px';\n");
        file("routes/web.php", "<?php\n\nuse App\\Http\\Controllers\\VisitController;\nuse Illuminate\\Support\\Facades\\Route;\n\n"
                + "Route::middleware('auth')->group(function () {\n"
                + "    Route::get('/visits/request', [VisitController::class, 'create'])->name('visits.create');\n"
                + "    Route::post('/visits', [VisitController::class, 'store'])->name('visits.store');\n"
                + "    Route::post('/visits-check', [VisitController::class, 'check'])->name('visits.check');\n"
                + "});\n");
        file("app/Http/Controllers/VisitController.php", "<?php\n\nnamespace App\\Http\\Controllers;\n\n"
                + "class VisitController extends Controller\n{\n"
                + "    public function create()\n    {\n        return view('visits.request_form', ['next' => route('visits.store')]);\n    }\n\n"
                + "    public function store()\n    {\n        return redirect()->route('visits.create');\n    }\n\n"
                + "    public function check()\n    {\n        return [];\n    }\n}\n");
        return LaravelProfile.of(dir, null);
    }

    private static Map<String, Change> byPath(List<Change> l) {
        return l.stream().collect(Collectors.toMap(c -> c.path, c -> c, (a, b) -> a, java.util.LinkedHashMap::new));
    }

    @Test
    void asksAndViews() {
        assertTrue(PageDuplicator.asked("duplicate this form"));
        assertTrue(PageDuplicator.asked("duplica este formulario"));
        assertTrue(PageDuplicator.asked("copy the page"));
        assertFalse(PageDuplicator.asked("add a field to the form"));
        assertEquals("visits.request_form", PageDuplicator.viewOf("resources/views/visits/request_form.blade.php"));
        assertEquals("", PageDuplicator.viewOf("app/Models/Visit.php"));
    }

    @Test
    void copiesTheWholePage() throws Exception {
        LaravelProfile p = project();
        PageDuplicator d = new PageDuplicator(p);
        PageDuplicator.Plan plan = d.plan("resources/views/visits/request_form.blade.php", "Delivery request", "delivery");
        assertEquals("visits.delivery_request_form", plan.newView);
        Map<String, PageDuplicator.Partial> parts = plan.partials.stream().collect(Collectors.toMap(x -> x.view, x -> x));
        assertTrue(parts.get("visits.parts.visitor-fields").copy, "only this page uses it");
        assertFalse(parts.get("partials.site-header").copy, "the home page uses it too: shared");
        assertEquals("visits.parts.delivery-visitor-fields", parts.get("visits.parts.visitor-fields").newView);
        assertEquals("DeliveryVisitorName", plan.names.ids.get("VisitorName"));
        assertEquals("deliveryVisitForm", plan.names.ids.get("visitForm"));
        assertTrue(plan.keptIds.contains("map-box"), "a .js file of the project uses it");
        assertFalse(plan.names.ids.containsKey("siteHeader"), "the shared part keeps its ids");
        Map<String, TabDuplicator.Endpoint> ep = plan.endpoints.stream().collect(Collectors.toMap(e -> e.name, e -> e));
        TabDuplicator.Endpoint opens = ep.get("visits.create");
        assertNotNull(opens);
        assertTrue(plan.opens.contains(opens) && opens.duplicate, "the route that opens the page is copied");
        assertTrue(ep.get("visits.store").duplicate);
        assertFalse(ep.get("visits.check").duplicate, "the home page uses it: shared");

        Map<String, Change> c = byPath(d.generate(plan));
        String page = c.get("resources/views/visits/delivery_request_form.blade.php").after;
        assertTrue(page.startsWith("{{-- BEGIN page of page \"Delivery request\" (copy of visits.request_form) --}}"));
        assertTrue(page.contains("@section('title', 'Delivery request')"));
        assertTrue(page.contains("@include('visits.parts.delivery-visitor-fields')"));
        assertTrue(page.contains("@include('partials.site-header')"), "the shared part stays");
        assertTrue(page.contains("id=\"deliveryVisitForm\"") && page.contains("route('delivery-visits.store')"));
        assertTrue(page.contains("'#deliveryBtnSendVisit'") && page.contains("$('#DeliveryVisitorName')"));
        assertTrue(page.contains("$.post('/visits-check'"), "the shared route stays");
        assertTrue(page.contains("getElementById('map-box')"), "kept for the .js file");
        String part = c.get("resources/views/visits/parts/delivery-visitor-fields.blade.php").after;
        assertTrue(part.contains("for=\"DeliveryVisitorName\"") && part.contains("name=\"visitor_name\""));
        assertTrue(part.contains("id=\"delivery-visit-type\""));
        assertFalse(c.containsKey("resources/views/partials/delivery-site-header.blade.php"));

        String routes = c.get("routes/web.php").after;
        assertTrue(routes.contains("Route::get('/delivery-visits/request', [VisitController::class, 'createDelivery'])"
                + "->name('delivery-visits.create');"), routes);
        assertTrue(routes.contains("Route::post('/delivery-visits', [VisitController::class, 'storeDelivery'])"
                + "->name('delivery-visits.store');"));
        assertTrue(routes.contains("// ===== BEGIN routes of page \"Delivery request\""));
        String ctrl = c.get("app/Http/Controllers/VisitController.php").after;
        assertTrue(ctrl.contains("public function createDelivery()")
                && ctrl.contains("return view('visits.delivery_request_form', ['next' => route('delivery-visits.store')]);"),
                "opens the new page");
        assertTrue(ctrl.contains("public function create()") && ctrl.contains("return view('visits.request_form'"),
                "the original stays");
        assertTrue(ctrl.contains("// ===== BEGIN methods of page") && ctrl.strip().endsWith("}"));
    }
}
