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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.microrepair.jrnetbeansaibrain.core.Json;
import net.microrepair.jrnetbeansaibrain.core.ProjectInfo;
import net.microrepair.jrnetbeansaibrain.core.expert.LaravelProfile;
import net.microrepair.jrnetbeansaibrain.core.expert.TestProject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The code window for any part: its code as written, and changed code read back into the design (no AI). */
class BuilderPartCodeTest {

    @TempDir
    Path dir;

    private LaravelProfile project() throws Exception {
        new TestProject(dir).laravel(11)
                .file("package.json", "{\"devDependencies\": {\"bootstrap\": \"^5.3\"}}")
                .file("resources/views/orders/center.blade.php", BuilderTabsTest.PAGE)
                .file("resources/views/orders/tabs/open.blade.php", BuilderTabsTest.OPEN_TAB);
        return LaravelProfile.of(dir, ProjectInfo.detect(dir, ""));
    }

    private static Map<String, Object> design() {
        Map<String, Object> d = Json.parseObjectOrNull("{\"title\": \"Pets\", \"items\": [{\"type\": \"form\", \"children\": ["
                + "{\"type\": \"heading\", \"text\": \"Your pet\", \"level\": 3},"
                + "{\"type\": \"text\", \"label\": \"Pet name\", \"name\": \"pet_name\", \"rules\": \"min:2\"},"
                + "{\"type\": \"submit\", \"text\": \"Save\"}]}]}");
        Design.normalize(d);
        return d;
    }

    private static Map<String, Object> first(Map<String, Object> d, String type) {
        return Design.all(d).stream().filter(n -> Design.type(n).equals(type)).findFirst().orElse(null);
    }

    @Test
    void aFieldKeepsWhatItsCodeDoesNotShow() throws Exception {
        LaravelProfile p = project();
        Map<String, Object> d = design();
        Map<String, Object> f = first(d, "text");
        String id = Json.str(f, "id", "");
        PartCode pc = new PartCode(p, d, "bootstrap");
        String code = pc.code(pc.find(id));
        assertTrue(code.contains("name=\"pet_name\""), code);
        String changed = code.replace("Pet name", "Name of the pet").replace("type=\"text\"", "type=\"email\"");
        pc.apply(pc.find(id), changed);
        Design.normalize(d);
        Map<String, Object> now = first(d, "email");
        assertNotNull(now, Json.write(d.get("items")));
        assertEquals(id, now.get("id"), "the same part");
        assertEquals("Name of the pet", now.get("label"));
        assertEquals("pet_name", now.get("name"));
        assertEquals("min:2", now.get("rules"), "rules are not in the code: kept");
    }

    @Test
    void aHeadingCanBecomeMoreParts() throws Exception {
        LaravelProfile p = project();
        Map<String, Object> d = design();
        String id = Json.str(first(d, "heading"), "id", "");
        PartCode pc = new PartCode(p, d, "bootstrap");
        String code = pc.code(pc.find(id));
        assertTrue(code.contains("Your pet</h3>"), code);
        pc.apply(pc.find(id), code.replace("Your pet", "About the pet") + "<p class=\"text-muted\">Tell us more.</p>\n");
        Design.normalize(d);
        assertEquals("About the pet", first(d, "heading").get("text"));
        assertEquals(id, first(d, "heading").get("id"));
        List<Map<String, Object>> kids = Design.children(first(d, "form"));
        assertEquals(4, kids.size(), Json.write(kids));
    }

    @Test
    void aFieldThatIsNoLongerAFieldIsRefused() throws Exception {
        LaravelProfile p = project();
        Map<String, Object> d = design();
        String id = Json.str(first(d, "text"), "id", "");
        PartCode pc = new PartCode(p, d, "bootstrap");
        assertThrows(IllegalArgumentException.class, () -> pc.apply(pc.find(id), "<p>No field here</p>\n"));
        assertNotNull(first(d, "text"), "nothing changed");
    }

    @Test
    void tabHeadersAreChangedAndStayLinked() throws Exception {
        LaravelProfile p = project();
        Map<String, Object> d = new BladeImporter(p).read("orders/center.blade.php").design;
        Map<String, Object> tabs = first(d, "tabs");
        String tabsId = Json.str(tabs, "id", "");
        Map<String, Object> nav = first(d, "tabnav");
        PartCode pc = new PartCode(p, d, "");
        String code = pc.code(pc.find(Json.str(nav, "id", "")));
        assertTrue(code.contains(">Done</a>"), code);
        pc.apply(pc.find(Json.str(nav, "id", "")), code.replace(">Done</a>", ">Finished</a>"));
        Design.normalize(d);
        Map<String, Object> now = first(d, "tabs");
        assertEquals(tabsId, now.get("id"));
        assertEquals("separate", now.get("nav"));
        assertEquals("Finished", Design.children(now).get(1).get("title"));
        assertEquals(tabsId, first(d, "tabnav").get("for"));
        assertEquals("@include('orders.tabs.done', ['limit' => 50])", Design.all(now).stream()
                .filter(n -> Design.type(n).equals("include")).skip(1).findFirst().orElseThrow().get("directive"));
    }

    @Test
    void whatIsInsideATabIsChanged() throws Exception {
        LaravelProfile p = project();
        Map<String, Object> d = new BladeImporter(p).read("orders/center.blade.php").design;
        Map<String, Object> tabs = first(d, "tabs");
        Map<String, Object> pane = Design.children(tabs).get(2);
        PartCode pc = new PartCode(p, d, "");
        String code = pc.code(pc.find(Json.str(pane, "id", "")));
        assertTrue(code.contains("name=\"note\""), code);
        pc.apply(pc.find(Json.str(pane, "id", "")), code.replace(">Add<", ">Add note<"));
        Design.normalize(d);
        assertTrue(Json.write(Design.children(first(d, "tabs")).get(2)).contains("Add note"), Json.write(pane));
        assertEquals("note", Json.str(Design.fields(Design.children(first(d, "tabs")).get(2)).get(0), "name", ""));
    }
}
