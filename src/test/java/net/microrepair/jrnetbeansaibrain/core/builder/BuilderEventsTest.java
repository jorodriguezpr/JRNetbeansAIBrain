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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.microrepair.jrnetbeansaibrain.core.Json;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A new function for an event of a part, tied to it so the builder finds the link again (no AI). */
class BuilderEventsTest {

    @TempDir
    Path dir;

    private static Map<String, Object> page(Map<String, Object> part) {
        return Json.obj("items", new ArrayList<>(List.of(part)));
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> linksOf(Map<String, Object> part, String code) {
        JsLinks links = new JsLinks(dir);
        links.read("resources/views/orders/edit.blade.php", 10, code);
        Map<String, Object> all = links.links(page(part), "resources/views/orders/edit.blade.php");
        Object l = all.get(Json.str(part, "id", ""));
        return l == null ? List.of() : (List<Map<String, Object>>) l;
    }

    @Test
    void namesComeFromTheIdAndTheEvent() {
        assertEquals("saveButtonClick", JsEvents.functionName("save-button", "click", null));
        assertEquals("saveButtonClick2", JsEvents.functionName("save-button", "click", Set.of("saveButtonClick")));
        assertEquals("customerIdChange", JsEvents.functionName("customer_id", "change", List.of()));
        assertEquals("part2ndClick", JsEvents.functionName("2nd", "click", null));
        assertEquals("click", JsEvents.events("button").get(0));
        assertEquals("submit", JsEvents.events("form").get(0));
        assertEquals("input", JsEvents.events("text").get(0));
        assertEquals("change", JsEvents.events("select").get(0));
        assertTrue(JsEvents.events("hidden").isEmpty());
        assertTrue(JsEvents.events("heading").isEmpty());
    }

    @Test
    void aButtonFunctionIsLinkedByItsId() {
        Map<String, Object> btn = Json.obj("type", "button", "id", "b1", "label", "", "text", "Save", "attrs",
                Json.obj("id", "save-button"));
        String code = JsEvents.code(btn, "save-button", "click", "saveButtonClick");
        assertTrue(code.contains("function saveButtonClick(event) {"), code);
        assertTrue(code.contains("document.getElementById('save-button')"), code);
        assertTrue(code.contains("\u201cSave\u201d button (#save-button) is clicked"), code);
        List<Map<String, Object>> l = linksOf(btn, code);
        assertEquals(1, l.size(), String.valueOf(l));
        assertEquals("click", l.get(0).get("event"));
        assertEquals("saveButtonClick", l.get(0).get("handler"));
    }

    @Test
    void formsAndFieldsAreLinkedForTheChosenEvent() {
        Map<String, Object> form = Json.obj("type", "form", "id", "f1", "attrs", Json.obj("id", "order-form"));
        String fc = JsEvents.code(form, "order-form", "submit", "orderFormSubmit");
        assertTrue(fc.contains("new FormData(form)"), fc);
        assertEquals("submit", linksOf(form, fc).get(0).get("event"));
        Map<String, Object> qty = Json.obj("type", "number", "id", "f2", "name", "quantity", "label", "Quantity");
        String qc = JsEvents.code(qty, "quantity", "input", "quantityInput");
        assertTrue(qc.contains("const value = event.currentTarget.value;"), qc);
        assertEquals("quantityInput", linksOf(qty, qc).get(0).get("handler"));
        Map<String, Object> vip = Json.obj("type", "checkbox", "id", "f3", "name", "vip", "label", "VIP");
        String vc = JsEvents.code(vip, "vip", "change", "vipChange");
        assertTrue(vc.contains(".checked"), vc);
        String kc = JsEvents.code(qty, "quantity", "keydown", "quantityKeydown");
        assertTrue(kc.contains("event.key === 'Enter'"), kc);
        assertEquals("keydown", linksOf(qty, kc).get(0).get("event"));
    }

    @Test
    void radioButtonsAndCheckboxesAreLinkedByName() {
        Map<String, Object> size = Json.obj("type", "radio", "id", "r1", "name", "size", "label", "Size");
        String rc = JsEvents.code(size, "", "change", "sizeChange");
        assertTrue(rc.contains("document.querySelectorAll('[name=\"size\"]').forEach((el) => el.addEventListener('change', sizeChange));"), rc);
        assertEquals("sizeChange", linksOf(size, rc).get(0).get("handler"));
        Map<String, Object> tags = Json.obj("type", "checkboxes", "id", "r2", "name", "tags", "label", "Tags");
        String tc = JsEvents.code(tags, "", "change", "tagsChange");
        assertTrue(tc.contains("[name=\"tags[]\"]:checked"), tc);
        assertEquals("tagsChange", linksOf(tags, tc).get(0).get("handler"));
    }

    @Test
    void badInputIsRefused() {
        Map<String, Object> btn = Json.obj("type", "button", "id", "b1", "text", "Go");
        assertThrows(IllegalArgumentException.class, () -> JsEvents.code(btn, "", "click", "goClick"));
        assertThrows(IllegalArgumentException.class, () -> JsEvents.code(btn, "go", "click", "go-click"));
        assertThrows(IllegalArgumentException.class, () -> JsEvents.code(btn, "go", "", "goClick"));
        Map<String, Object> odd = Json.obj("type", "button", "id", "b2", "text", "End */ here");
        assertTrue(!JsEvents.code(odd, "end", "click", "endClick").contains("End */"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void codeNotBuiltYetIsShownAsSuch() {
        Map<String, Object> btn = Json.obj("type", "button", "id", "b1", "text", "Save", "attrs", Json.obj("id", "save-button"));
        String code = JsEvents.code(btn, "save-button", "click", "saveButtonClick");
        String view = "resources/views/orders/edit.blade.php";
        String disk = "<button id=\"save-button\">Save</button>\n";
        String now = disk + "<script>\n" + code + "</script>\n";
        JsLinks links = new JsLinks(dir).scan(view, disk).scanUnsaved(view, now);
        List<Map<String, Object>> l = (List<Map<String, Object>>) links.links(page(btn), view).get("b1");
        assertEquals(1, l.size(), String.valueOf(l));
        assertEquals(Boolean.TRUE, l.get(0).get("unsaved"));
        assertEquals(0, l.get(0).get("line"));
        assertTrue(links.functions().stream().anyMatch(f -> f.get("name").equals("saveButtonClick")
                && Boolean.TRUE.equals(f.get("unsaved"))));
        // once built, the same code is on disk: found once, with its line
        JsLinks built = new JsLinks(dir).scan(view, now).scanUnsaved(view, now);
        List<Map<String, Object>> b = (List<Map<String, Object>>) built.links(page(btn), view).get("b1");
        assertEquals(1, b.size(), String.valueOf(b));
        assertTrue(((Integer) b.get(0).get("line")) > 0);
        assertTrue(b.get(0).get("unsaved") == null);
    }
}
