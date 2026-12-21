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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 0.8.0: Laravel names in the editor (completion, Ctrl+click, names that do not exist). */
class NameContextTest {

    @TempDir
    Path dir;
    TestProject tp;
    LaravelIndex x;

    @BeforeEach
    void project() throws Exception {
        tp = new TestProject(dir).laravel(12).invoiceApp();
        tp.file(".env", "APP_NAME=Shop\nAPP_KEY=\nDB_CONNECTION=sqlite\n# MAIL_HOST=x\n");
        x = LaravelIndex.of(tp.profile());
    }

    /** The context where the last "|" is, with that "|" taken out. */
    private static NameContext at(String code) {
        int i = code.lastIndexOf('|');
        return NameContext.at(code.substring(0, i) + code.substring(i + 1), i);
    }

    @Test
    void theContextOfTheCursor() {
        assertEquals("route:inv@13", at("<?php route('inv|');").toString());
        assertEquals("route", at("return redirect()->route(\"invoices.|").kind);
        assertEquals("view:invoices.@13", at("return view('invoices.|").toString());
        assertEquals("view", at("@include('invoices.partials.|").kind);
        assertEquals("view", at("@extends('lay|").kind);
        assertEquals("config", at("config('billing.t|").kind);
        assertEquals("lang", at("{{ __('messages.|') }}").kind);
        assertEquals("lang", at("@lang('Log |").kind);
        assertEquals("env", at("env('APP_|").kind);
        assertEquals("component", at("<x-al|").kind);
        NameContext w = at("Invoice::where('num|");
        assertEquals("column", w.kind);
        assertEquals("Invoice", w.owner);
        assertEquals("invoice", at("$invoice->orderBy('|").owner);
        assertEquals("", at("$request->input('|").owner);
        assertEquals("column", at("<input name=\"tot|").kind);
        assertEquals("column", at("value=\"{{ old('|").kind);
        assertNull(at("echo 'hello |';"));
        assertNull(at("$x = route_list('|"));
        String rules = "<?php\nclass StoreInvoiceRequest {\n    public function rules(): array\n    {\n        return [\n"
                + "            'number' => ['required', 'str|";
        NameContext r = at(rules);
        assertEquals("rule", r.kind);
        assertEquals("str", r.typed);
        assertEquals("rule", at(rules.replace("['required', 'str|", "'required|max:20|ema|")).kind);
    }

    @Test
    void theNamesThatFit() {
        Map<String, String> routes = at("route('invoices.|").names(x, dir);
        assertTrue(routes.keySet().containsAll(List.of("invoices.index", "invoices.create", "invoices.update")), routes.toString());
        assertTrue(routes.get("invoices.index").contains("InvoiceController@index"), routes.toString());
        Map<String, String> contains = at("route('month|").names(x, dir);
        assertEquals(List.of("reports.monthly"), List.copyOf(contains.keySet()), "a part of the name finds it too");
        assertTrue(at("view('invoices.|").names(x, dir).containsKey("invoices.partials.rows"));
        assertTrue(at("config('billing.|").names(x, dir).containsKey("billing.tax.name"));
        assertTrue(at("__('messages.|").names(x, dir).containsKey("messages.welcome"));
        assertTrue(at("<x-|").names(x, dir).containsKey("alert"));
        assertEquals(List.of("APP_NAME", "APP_KEY"), List.copyOf(at("env('APP|").names(x, dir).keySet()));
        Map<String, String> cols = at("Invoice::where('|").names(x, dir);
        assertEquals(List.of("id", "number", "total", "customer_id", "created_at", "updated_at"), List.copyOf(cols.keySet()));
        assertTrue(at("$request->input('cust|").names(x, dir).containsKey("customer_id"));
        String rules = "class R { function rules() { return [\n    'number' => 'required|uni|";
        assertTrue(at(rules).names(x, dir).containsKey("unique:"));
    }

    @Test
    void ctrlClickOpensTheDefinition() throws Exception {
        String code = tp.read("app/Http/Controllers/InvoiceController.php");
        int at = code.indexOf("invoices.index'") + 3;
        NameContext.Target t = NameContext.target(code, at, x);
        assertNotNull(t);
        assertEquals("view", t.kind);
        assertEquals("resources/views/invoices/index.blade.php", t.file);
        String blade = tp.read("resources/views/invoices/index.blade.php");
        String link = "<a href=\"{{ route('invoices.index') }}\">";
        NameContext.Target r = NameContext.target(link, link.indexOf("invoices.index") + 2, x);
        assertEquals("route", r.kind);
        assertEquals("app/Http/Controllers/InvoiceController.php", r.file, "a route opens its controller method");
        assertEquals(9, r.line);
        assertTrue(r.detail.contains("routes/web.php"), r.detail);
        NameContext.Target noMethod = NameContext.target(blade, blade.indexOf("invoices.store") + 2, x);
        assertEquals("routes/web.php", noMethod.file, "no store() method yet: the route's own line");
        NameContext.Target typo = NameContext.target(blade, blade.indexOf("invoices.creat") + 2, x);
        assertEquals("", typo.file, "a name that does not exist is found, without a file");
        String cfg = "$rate = config('billing.tax.rate');";
        NameContext.Target c = NameContext.target(cfg, cfg.indexOf("tax"), x);
        assertEquals("config/billing.php", c.file);
        assertEquals(6, c.line);
        assertNull(NameContext.target("$x = 'invoices.index';", 8, x), "a plain string is not a name");
    }

    @Test
    void namesThatDoNotExist() {
        List<NameContext.Unknown> u = NameContext.unknownNames(tp.profile(), x, 500);
        assertEquals(4, u.size(), u.stream().map(n -> n.file + ":" + n.line + " " + n.kind + " " + n.name).toList().toString());
        NameContext.Unknown create = u.stream().filter(n -> n.name.equals("invoices.creat")).findFirst().orElseThrow();
        assertEquals("resources/views/invoices/index.blade.php", create.file);
        assertEquals(4, create.line);
        assertEquals(List.of("invoices.create"), create.close);
        assertTrue(u.stream().anyMatch(n -> n.name.equals("invoice.index") && n.kind.equals("route")));
        assertTrue(u.stream().anyMatch(n -> n.name.equals("invoices.partials.row") && n.kind.equals("view")));
        assertTrue(u.stream().anyMatch(n -> n.name.equals("about") && n.file.equals("routes/web.php")),
                "the about page's view was never created");
    }
}
