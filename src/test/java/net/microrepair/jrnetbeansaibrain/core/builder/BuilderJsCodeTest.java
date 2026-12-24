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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.microrepair.jrnetbeansaibrain.core.Json;
import net.microrepair.jrnetbeansaibrain.core.expert.Change;
import net.microrepair.jrnetbeansaibrain.core.expert.TestProject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The builder's JavaScript window: the code of a listener or function, and putting changed code back (no AI). */
class BuilderJsCodeTest {

    @TempDir
    Path dir;

    static final String JS = "<script>\n"
            + "    // the filters\n"
            + "    $(document).on(\"click\", \"#btn-export\", function () {\n"
            + "        const url = `/orders/export?store=${$('#store').val()}`; // a template with ${...}\n"
            + "        if (url.includes('}')) { console.log(\"} in a string\"); }\n"
            + "        window.location = url;\n"
            + "    });\n"
            + "\n"
            + "    function filterOrders(e) {\n"
            + "        /* reload the grid { */\n"
            + "        $('#OrdersGrid').DataTable().ajax.reload();\n"
            + "    }\n"
            + "    const clearForm = () => {\n"
            + "        $('#filter-form')[0].reset();\n"
            + "    };\n"
            + "    $('#btn-filter').on('click', filterOrders)\n"
            + "    document.getElementById('save').addEventListener('click', (e) => {\n"
            + "        e.preventDefault();\n"
            + "    })\n"
            + "</script>\n";

    @Test
    void findsTheWholeListenerAndFunction() {
        Map<String, Object> l = JsCode.at(JS, 3);
        assertEquals(3, l.get("startLine"));
        assertEquals(7, l.get("endLine"));
        String code = String.valueOf(l.get("code"));
        assertTrue(code.startsWith("$(document).on(\"click\", \"#btn-export\", function () {") && code.endsWith("});"), code);
        assertTrue(String.valueOf(l.get("before")).contains("// the filters"));
        assertEquals(9, JsCode.definition(JS, "filterOrders"));
        Map<String, Object> f = JsCode.at(JS, 9);
        assertEquals(12, f.get("endLine"), String.valueOf(f.get("code")));
        assertEquals(13, JsCode.definition(JS, "clearForm"));
        assertEquals(15, JsCode.at(JS, 13).get("endLine"));
        assertEquals(16, JsCode.at(JS, 16).get("endLine"), "no semicolon: ends with its line");
        assertEquals(19, JsCode.at(JS, 17).get("endLine"), "no semicolon after the block");
        assertEquals(0, JsCode.definition(JS, "nothere"));
    }

    @Test
    void putsTheCodeBackOnlyWhereItWas() {
        String crlf = JS.replace("\n", "\r\n");
        Map<String, Object> l = JsCode.at(crlf, 9);
        String code = String.valueOf(l.get("code")).replace("ajax.reload();", "ajax.reload(null, false);");
        String after = JsCode.replace(crlf, (int) l.get("start"), (int) l.get("end"), String.valueOf(l.get("original")), code);
        assertTrue(after.contains("ajax.reload(null, false);\r\n    }"), "the file's line endings stay: " + after);
        assertEquals(crlf.length() + "null, false".length(), after.length());
        // the file got a line above: the code is found again (it is there once)
        String moved = "// new line\r\n" + crlf;
        String again = JsCode.replace(moved, (int) l.get("start"), (int) l.get("end"), String.valueOf(l.get("original")), code);
        assertTrue(again.startsWith("// new line") && again.contains("ajax.reload(null, false);"));
        // the code itself changed in the file: nothing is written
        assertNull(JsCode.replace(crlf.replace("ajax.reload();", "ajax.load();"), (int) l.get("start"), (int) l.get("end"),
                String.valueOf(l.get("original")), code));
    }

    @Test
    void theServerShowsAndUpdatesTheCode() throws Exception {
        new TestProject(dir).laravel(11).file("resources/views/orders/center.blade.php", "@extends('layouts.app')\n"
                + "@section('content')\n<button id=\"btn-export\">Export</button>\n@endsection\n@push('scripts')\n" + JS
                + "@endpush\n");
        List<String> written = new ArrayList<>();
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
                written.add(message + " " + t.paths());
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
        String file = "resources/views/orders/center.blade.php";
        Map<String, Object> c = s.api("jscode", Json.obj("file", file, "line", 8));
        assertEquals(8, c.get("startLine"), Json.write(c));
        Map<String, Object> f = s.api("jscode", Json.obj("file", file, "function", "filterOrders"));
        assertEquals(14, f.get("startLine"), Json.write(f));
        String code = String.valueOf(c.get("code")).replace("window.location = url;", "window.open(url);");
        Map<String, Object> r = s.api("jssave", Json.obj("file", file, "start", c.get("start"), "end", c.get("end"),
                "original", c.get("original"), "code", code));
        assertTrue(String.valueOf(r.get("message")).startsWith("Updated the code"), Json.write(r));
        String now = Files.readString(dir.resolve(file));
        assertTrue(now.contains("window.open(url);") && !now.contains("window.location = url;"), now);
        assertEquals(1, written.size(), "Undo is offered: " + written);
        // the same save again: the code is not there any more
        Map<String, Object> again = s.api("jssave", Json.obj("file", file, "start", c.get("start"), "end", c.get("end"),
                "original", c.get("original"), "code", code));
        assertTrue(String.valueOf(again.get("error")).contains("changed since"), Json.write(again));
        assertTrue(String.valueOf(s.api("jscode", Json.obj("file", "../x.js", "line", 1)).get("error")).contains("not in the project"));
    }

    @Test
    void functionsAreListedAtTheirOwnLine() {
        JsLinks js = new JsLinks(dir);
        js.read("page.blade.php", 5, "\nfunction first() {}\n\nconst second = () => 1;\n");
        List<String> got = new ArrayList<>();
        js.functions().forEach(f -> got.add(f.get("name") + ":" + f.get("line")));
        assertEquals(List.of("first:6", "second:8"), got);
    }
}
