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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.microrepair.jrnetbeansaibrain.core.Json;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The "Same as the document" layout: places on PDF pages, slots in the Word copy, merging the AI's changes. */
class DocumentLayoutTest {

    @TempDir
    Path dir;

    @SuppressWarnings("unchecked")
    private static Map<String, Object> places(Map<String, Object> form) {
        return (Map<String, Object>) ((Map<String, Object>) form.get("document")).get("places");
    }

    @Test
    void fillablePdfFieldsHaveTheirBoxes() throws Exception {
        DocModel doc = PdfExtractor.read(SampleForms.fillablePdf(dir));
        Map<String, Object> form = FormSchema.draft(doc, "new-patient", "", true);
        DocumentLayout.attach(form, doc);
        assertTrue(DocumentLayout.isDocument(form));
        Map<String, Object> pl = places(form);
        Map<String, Object> name = FormsTest.find(form, "Full name");
        Map<String, Object> box = (Map<String, Object>) pl.get(Json.str(name, "slot", ""));
        assertNotNull(box, "the full name box has a place");
        assertEquals(130, ((Number) box.get("x")).intValue());
        assertEquals(792 - 675 - 18, Math.round(((Number) box.get("y")).floatValue()), "y from the top of the page");
        assertEquals(300, ((Number) box.get("w")).intValue());
        // a radio group: one place per option, where each button is
        String smoker = Json.str(FormsTest.find(form, "Smoker"), "slot", "");
        Map<String, Object> yes = (Map<String, Object>) pl.get(smoker + ":o0");
        Map<String, Object> no = (Map<String, Object>) pl.get(smoker + ":o1");
        assertEquals(115, ((Number) yes.get("x")).intValue());
        assertEquals(175, ((Number) no.get("x")).intValue());
        assertEquals("circle", yes.get("shape"));
        // every field has a slot, and every slot a place
        for (String s : DocumentLayout.usedSlots(form)) {
            assertTrue(pl.keySet().stream().anyMatch(k -> k.equals(s) || k.startsWith(s + ":")), "place for " + s);
        }
        List<Map<String, Object>> pages = (List<Map<String, Object>>) ((Map<String, Object>) form.get("document")).get("pages");
        assertEquals(1, pages.size());
        assertEquals(612, ((Number) pages.get(0).get("width")).intValue());
    }

    @Test
    void pageImagesAreWrittenWithoutTheBoxes() throws Exception {
        Path pdf = SampleForms.fillablePdf(dir);
        DocModel doc = PdfExtractor.read(pdf);
        Map<String, Object> form = FormSchema.draft(doc, "new-patient", "", true);
        DocumentLayout.attach(form, doc);
        Path root = dir.resolve("app");
        Files.createDirectories(root);
        List<String> written = DocumentLayout.writeAssets(root, form, doc, pdf, null, null);
        assertEquals(List.of("public/form-pages/new-patient/page-1.png"), written);
        assertTrue(Files.size(root.resolve(written.get(0))) > 1000);
    }

    @Test
    void printedPdfBlanksAndBoxesArePlaced() throws Exception {
        DocModel doc = PdfExtractor.read(SampleForms.printedPdf(dir));
        Map<String, Object> form = FormSchema.draft(doc, "consent", "", true);
        DocumentLayout.attach(form, doc);
        Map<String, Object> pl = places(form);
        Map<String, Object> name = (Map<String, Object>) pl.get(Json.str(FormsTest.find(form, "Name"), "slot", ""));
        assertNotNull(name, "the blank after Name: has a place");
        assertEquals("line", name.get("shape"));
        assertTrue(((Number) name.get("w")).floatValue() > 40, "as wide as the blank line");
        String contact = Json.str(FormsTest.find(form, "Preferred contact"), "slot", "");
        assertEquals("box", ((Map<String, Object>) pl.get(contact + ":o0")).get("shape"));
        assertTrue(((Number) ((Map<String, Object>) pl.get(contact + ":o1")).get("x")).floatValue()
                > ((Number) ((Map<String, Object>) pl.get(contact + ":o0")).get("x")).floatValue());
    }

    @Test
    void wordCopyHasASlotForEveryField() throws Exception {
        DocModel doc = DocxExtractor.read(SampleForms.intakeDocx(dir));
        Map<String, Object> form = FormSchema.draft(doc, "intake", "", true);
        DocumentLayout.attach(form, doc);
        assertEquals("html", ((Map<String, Object>) form.get("document")).get("type"));
        Set<String> inHtml = new java.util.HashSet<>();
        Matcher m = Pattern.compile("data-df-slot=\"([^\"]+)\"").matcher(doc.html);
        while (m.find()) {
            inHtml.add(m.group(1));
        }
        List<String> missing = new ArrayList<>();
        for (Map<String, Object> s : FormsTest.sections(form)) {
            for (Map<String, Object> f : FormSchema.list(s)) {
                String slot = Json.str(f, "slot", "");
                if (slot.isEmpty()) {
                    continue;
                }
                boolean found = inHtml.contains(slot) || inHtml.stream().anyMatch(k -> k.startsWith(slot + ":"));
                if (!found) {
                    missing.add(slot + " " + f.get("label"));
                }
            }
        }
        assertTrue(missing.isEmpty(), "slots missing from the HTML: " + missing);
        assertTrue(doc.html.contains("class=\"df-docx-page\""));
        assertTrue(doc.html.contains("<table class=\"df-doc-table\""));
        assertFalse(doc.html.contains("\u0001"), "no field markers left in the HTML");
    }

    @Test
    void mergeTakesTheAisWordsButKeepsThePlaces() throws Exception {
        DocModel doc = PdfExtractor.read(SampleForms.fillablePdf(dir));
        Map<String, Object> draft = FormSchema.draft(doc, "new-patient", "", true);
        DocumentLayout.attach(draft, doc);
        Map<String, Object> ai = Json.parseObjectOrNull(Json.write(draft));
        ai.remove("document");
        Map<String, Object> smoker = null;
        for (Map<String, Object> s : FormsTest.sections(ai)) {
            for (Map<String, Object> f : FormSchema.list(s)) {
                if ("Smoker".equals(f.get("label"))) {
                    smoker = f;
                }
            }
            FormSchema.list(s).removeIf(f -> "Reason for visit".equals(f.get("label"))); // the AI dropped one
            FormSchema.list(s).add(Json.obj("name", "invented", "label", "Invented", "type", "text")); // and added one
        }
        smoker.put("label", "Do you smoke?");
        smoker.put("name", "smokes");
        smoker.put("type", "checkboxes"); // compatible with radio: taken
        List<String> warnings = new ArrayList<>();
        Map<String, Object> merged = DocumentLayout.merge(draft, ai, warnings);
        assertEquals("checkboxes", FormsTest.type(merged, "Do you smoke?"));
        assertEquals("smokes", FormsTest.find(merged, "Do you smoke?").get("name"));
        assertNotNull(FormsTest.find(merged, "Reason for visit"), "a field the AI dropped is kept");
        assertTrue(DocumentLayout.usedSlots(merged).equals(DocumentLayout.usedSlots(draft)), "same places");
        assertTrue(warnings.stream().anyMatch(w -> w.contains("no place on the document")), warnings.toString());
        assertNotNull(merged.get("document"));
    }

    @Test
    void starInALabelMeansRequired() {
        Map<String, Object> form = Json.obj("id", "x", "title", "X", "sections", new ArrayList<>(List.of(Json.obj("title", "A",
                "fields", new ArrayList<>(List.of(Json.obj("label", "Phone *", "type", "tel")))))));
        FormSchema.normalize(form, new ArrayList<>());
        Map<String, Object> f = FormsTest.find(form, "Phone");
        assertEquals(Boolean.TRUE, f.get("required"));
        assertEquals("phone", f.get("name"));
    }
}
