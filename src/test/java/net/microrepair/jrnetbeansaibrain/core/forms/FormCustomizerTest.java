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
package net.microrepair.jrnetbeansaibrain.core.forms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.microrepair.jrnetbeansaibrain.core.ChatClient;
import net.microrepair.jrnetbeansaibrain.core.Json;
import net.microrepair.jrnetbeansaibrain.core.PrivacyGuard;
import org.junit.jupiter.api.Test;

/** Changes to a form JSON: what is applied, what is refused, and that the rest stays as it was. */
class FormCustomizerTest {

    private static Map<String, Object> form() {
        return Json.parseObjectOrNull("{\"schema\":\"jrbrain-form/1\",\"id\":\"f\",\"title\":\"F\",\"mine\":\"kept\",\"sections\":["
                + "{\"id\":\"you\",\"title\":\"You\",\"fields\":["
                + "{\"name\":\"email\",\"label\":\"E-mail\",\"type\":\"email\",\"required\":false,\"width\":\"half\"},"
                + "{\"name\":\"smoke\",\"label\":\"Do you smoke?\",\"type\":\"radio\",\"options\":[{\"value\":\"yes\",\"label\":\"Yes\"},"
                + "{\"value\":\"no\",\"label\":\"No, never\"}],\"width\":\"full\"},"
                + "{\"name\":\"packs\",\"label\":\"Packs\",\"type\":\"number\",\"show_if\":{\"field\":\"smoke\",\"equals\":\"yes\"},\"width\":\"half\"},"
                + "{\"type\":\"paragraph\",\"text\":\"First text\"},{\"type\":\"paragraph\",\"text\":\"Second text\"}]},"
                + "{\"id\":\"end\",\"title\":\"End\",\"fields\":[{\"name\":\"meds\",\"label\":\"Medication\",\"type\":\"repeater\",\"fields\":["
                + "{\"name\":\"drug\",\"label\":\"Drug\",\"type\":\"text\"},{\"name\":\"dose\",\"label\":\"Dose\",\"type\":\"text\"}]},"
                + "{\"name\":\"signature\",\"label\":\"Signature\",\"type\":\"signature\",\"required\":true}]}]}");
    }

    private static FormCustomizer.Result apply(Map<String, Object> f, String ops, List<String> problems) {
        return FormCustomizer.apply(f, FormCustomizer.parse(ops), problems);
    }

    private static FormCustomizer.Result ok(Map<String, Object> f, String ops) {
        List<String> problems = new ArrayList<>();
        FormCustomizer.Result r = apply(f, ops, problems);
        assertEquals(List.of(), problems);
        assertFalse(r.changes.isEmpty());
        return r;
    }

    private static void refused(Map<String, Object> f, String ops, String why) {
        List<String> problems = new ArrayList<>();
        FormCustomizer.Result r = apply(f, ops, problems);
        assertEquals(1, problems.size(), problems.toString());
        assertTrue(problems.get(0).contains(why), problems.get(0));
        assertSame(f, r.form, "nothing was changed");
    }

    private static List<String> names(Map<String, Object> form, int section) {
        List<String> out = new ArrayList<>();
        FormSchema.list(FormsTest.sections(form).get(section)).forEach(f -> out.add(Json.str(f, "name", "#" + Json.str(f, "text", ""))));
        return out;
    }

    private static Map<String, Object> field(Map<String, Object> form, String name) {
        for (Map<String, Object> s : FormsTest.sections(form)) {
            for (Map<String, Object> f : FormSchema.list(s)) {
                if (name.equals(f.get("name"))) {
                    return f;
                }
            }
        }
        return null;
    }

    @Test
    void theRestOfTheFormStays() {
        Map<String, Object> f = form();
        String before = Json.write(f);
        FormCustomizer.Result r = ok(f, "[{\"op\":\"set\",\"field\":\"email\",\"required\":true,\"help\":\"For appointments\"}]");
        assertEquals(before, Json.write(f), "the original is not touched");
        assertEquals("kept", r.form.get("mine"));
        assertEquals(true, field(r.form, "email").get("required"));
        assertEquals("For appointments", field(r.form, "email").get("help"));
        assertEquals(names(f, 0), names(r.form, 0));
    }

    @Test
    void addMoveRemove() {
        FormCustomizer.Result r = ok(form(), "[{\"op\":\"add\",\"after\":\"email\",\"new\":{\"label\":\"E-mail\",\"type\":\"email\"}},"
                + "{\"op\":\"move\",\"field\":\"packs\",\"before\":\"email\"},{\"op\":\"remove\",\"field\":\"text:1\"},"
                + "{\"op\":\"set\",\"field\":\"text:2\",\"text\":\"New text\"},"
                + "{\"op\":\"add\",\"new\":{\"label\":\"Pharmacy\",\"type\":\"select\",\"options\":[\"Main Street\",\"Other\"]}},"
                + "{\"op\":\"add\",\"after\":\"meds.drug\",\"new\":{\"label\":\"Since\",\"type\":\"date\"}}]");
        assertEquals(List.of("packs", "email", "e_mail", "smoke", "#New text"), names(r.form, 0));
        assertEquals(List.of("meds", "pharmacy", "signature"), names(r.form, 1));
        assertEquals("main_street", ((Map<?, ?>) ((List<?>) field(r.form, "pharmacy").get("options")).get(0)).get("value"));
        List<String> cols = new ArrayList<>();
        FormSchema.list(field(r.form, "meds")).forEach(c -> cols.add(Json.str(c, "name", "")));
        assertEquals(List.of("drug", "since", "dose"), cols);
    }

    @Test
    void sectionWithItsFields() {
        FormCustomizer.Result r = ok(form(), "[{\"op\":\"add_section\",\"title\":\"Vehicle\",\"after\":\"you\",\"fields\":["
                + "{\"label\":\"Plate\",\"type\":\"text\",\"required\":true},{\"label\":\"Photo\",\"type\":\"file\",\"accept\":\"image/*\"}]}]");
        assertEquals(List.of("plate", "photo"), names(r.form, 1));
        assertEquals("image/*", field(r.form, "photo").get("accept"));
    }

    @Test
    void conditions() {
        FormCustomizer.Result r = ok(form(), "[{\"op\":\"set\",\"field\":\"email\",\"show_if\":{\"field\":\"smoke\",\"equals\":\"No, never\"}}]");
        assertEquals("no", ((Map<?, ?>) field(r.form, "email").get("show_if")).get("equals"), "the option's text becomes its value");
        refused(form(), "[{\"op\":\"set\",\"field\":\"email\",\"show_if\":{\"field\":\"smoke\",\"equals\":\"maybe\"}}]", "no option");
        refused(form(), "[{\"op\":\"set\",\"field\":\"smoke\",\"show_if\":{\"field\":\"packs\",\"filled\":true}}]", "wait for each other");
        r = ok(form(), "[{\"op\":\"remove\",\"field\":\"smoke\"}]");
        assertNull(field(r.form, "packs").get("show_if"));
        assertTrue(r.notes.toString().contains("always shown"));
        r = ok(form(), "[{\"op\":\"set\",\"field\":\"smoke\",\"name\":\"smoker\"}]");
        assertEquals("smoker", ((Map<?, ?>) field(r.form, "packs").get("show_if")).get("field"));
        r = ok(form(), "[{\"op\":\"set\",\"field\":\"packs\",\"show_if\":null}]");
        assertNull(field(r.form, "packs").get("show_if"));
    }

    @Test
    void optionsKeepTheirValues() {
        FormCustomizer.Result r = ok(form(), "[{\"op\":\"set\",\"field\":\"smoke\",\"options\":[\"yes\",\"no\",\"Sometimes\"]}]");
        assertEquals("[{\"value\":\"yes\",\"label\":\"Yes\"},{\"value\":\"no\",\"label\":\"No, never\"},"
                + "{\"value\":\"sometimes\",\"label\":\"Sometimes\"}]", Json.write(field(r.form, "smoke").get("options")));
    }

    @Test
    void wrongChangesAreRefusedAndTheGoodOnesStay() {
        refused(form(), "[{\"op\":\"set\",\"field\":\"fax\",\"required\":true}]", "no field \"fax\"");
        refused(form(), "[{\"op\":\"set\",\"field\":\"email\",\"type\":\"color\"}]", "no type");
        refused(form(), "[{\"op\":\"set\",\"field\":\"email\",\"type\":\"select\"}]", "needs \"options\"");
        refused(form(), "[{\"op\":\"set\",\"field\":\"email\",\"onclick\":\"x\"}]", "no property");
        refused(form(), "[{\"op\":\"set\",\"field\":\"email\",\"width\":\"300px\"}]", "width");
        refused(form(), "[{\"op\":\"set\",\"field\":\"email\",\"pattern\":\"[a\"}]", "regular expression");
        refused(form(), "[{\"op\":\"drop_table\"}]", "Unknown");
        refused(form(), "[{\"op\":\"place\",\"field\":\"email\",\"font\":12}]", "PDF page");
        List<String> problems = new ArrayList<>();
        FormCustomizer.Result r = apply(form(), "[{\"op\":\"set\",\"field\":\"email\",\"required\":true,\"width\":\"wide\"},"
                + "{\"op\":\"remove\",\"field\":\"text:1\"}]", problems);
        assertEquals(1, problems.size());
        assertEquals(false, field(r.form, "email").get("required"), "a refused change leaves nothing behind");
        assertEquals(1, r.changes.size());
        assertFalse(names(r.form, 0).contains("#First text"));
    }

    @Test
    void printedFieldsKeepTheirPlace() {
        Map<String, Object> f = form();
        field(f, "email").put("slot", "s1");
        field(f, "smoke").put("slot", "s2");
        f.put("layout", "document");
        f.put("document", Json.parseObjectOrNull("{\"type\":\"pages\",\"pages\":[],\"places\":{\"s1\":{\"page\":1,\"x\":10,\"y\":20,"
                + "\"w\":100,\"h\":14},\"s2:o0\":{\"page\":1,\"x\":1,\"y\":1,\"w\":8,\"h\":8}}}"));
        FormCustomizer.Result r = ok(f, "[{\"op\":\"place\",\"field\":\"email\",\"font\":12,\"bg\":\"#FFFFCC\",\"dx\":5.5,\"dw\":-20}]");
        String p = Json.write(((Map<?, ?>) ((Map<?, ?>) r.form.get("document")).get("places")).get("s1"));
        assertTrue(p.contains("\"font\":12") && p.contains("\"bg\":\"#ffffcc\"") && p.contains("\"x\":15.5") && p.contains("\"w\":80"), p);
        refused(f, "[{\"op\":\"set\",\"field\":\"smoke\",\"options\":[\"yes\",\"no\",\"x\"]}]", "printed");
        refused(f, "[{\"op\":\"set\",\"field\":\"email\",\"type\":\"file\"}]", "printed");
        refused(f, "[{\"op\":\"place\",\"field\":\"email\",\"dx\":-50}]", "outside");
        assertTrue(ok(f, "[{\"op\":\"add\",\"after\":\"email\",\"new\":{\"label\":\"Fax\",\"type\":\"tel\"}}]").notes.toString()
                .contains("under it"));
        assertFalse(DocumentLayout.isDocument(ok(f, "[{\"op\":\"form\",\"layout\":\"web\"}]").form));
    }

    @Test
    void answersInOtherShapes() {
        assertEquals(1, FormCustomizer.parse("Sure:\n```json\n[{\"op\":\"form\",\"title\":\"a [b]\"},]\n```\nDone.").size());
        assertEquals(1, FormCustomizer.parse("{\"op\":\"form\",\"title\":\"x\"}").size());
        assertEquals(2, FormCustomizer.parse("{\"op\":\"form\",\"title\":\"x\"}\n{\"op\":\"form\",\"title\":\"y\"}").size());
        assertEquals(0, FormCustomizer.parse("[]").size());
        assertNull(FormCustomizer.parse("I cannot do that."));
    }

    @Test
    void aMistakeGetsOneRetryAndPrivateValuesStayHere() throws Exception {
        List<String> sent = new ArrayList<>();
        ChatClient c = new ChatClient("m", 30) {
            @Override
            public String endpoint() {
                return "http://x";
            }

            @Override
            protected Reply once(List<Map<String, Object>> m, List<Map<String, Object>> t, Stream s) throws IOException {
                sent.add(Json.write(m));
                Reply r = new Reply();
                r.content.append(sent.size() == 1 ? "[{\"op\":\"set\",\"field\":\"mail\",\"required\":true}]"
                        : "[{\"op\":\"set\",\"field\":\"email\",\"help\":\"Write to __EMAIL_1__\"}]");
                return r;
            }
        };
        FormCustomizer.Result r = FormCustomizer.customize(c, form(), "Hint: write to ana@clinicaluz.com", new PrivacyGuard.Vault(),
                List.of(), 12000, s -> { });
        assertEquals(2, sent.size());
        assertTrue(sent.get(1).contains("no field"));
        assertFalse(sent.toString().contains("ana@clinicaluz.com"));
        assertEquals("Write to ana@clinicaluz.com", field(r.form, "email").get("help"));
    }

    @Test
    void aLongFormIsListedShort() {
        Map<String, Object> f = form();
        String all = FormCustomizer.list(f, "the dose", 100_000);
        String some = FormCustomizer.list(f, "the dose", all.length() - 1);
        assertTrue(some.length() < all.length() && some.contains("meds.dose | text") && some.contains("- email\n"), some);
    }
}
