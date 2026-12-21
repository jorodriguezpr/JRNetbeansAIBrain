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
import net.microrepair.jrnetbeansaibrain.core.ChangeJournal;
import net.microrepair.jrnetbeansaibrain.core.Ide;
import net.microrepair.jrnetbeansaibrain.core.Json;
import net.microrepair.jrnetbeansaibrain.core.ProjectInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Form from PDF/DOCX: reading the documents, the draft schema, checks, and the Laravel kit files. */
class FormsTest {

    @TempDir
    Path dir;

    static Map<String, Object> find(Map<String, Object> form, String label) {
        for (Map<String, Object> s : sections(form)) {
            for (Map<String, Object> f : FormSchema.list(s)) {
                if (label.equalsIgnoreCase(Json.str(f, "label", ""))) {
                    return f;
                }
                for (Map<String, Object> sub : FormSchema.list(f)) {
                    if (label.equalsIgnoreCase(Json.str(sub, "label", ""))) {
                        return sub;
                    }
                }
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> sections(Map<String, Object> form) {
        return (List<Map<String, Object>>) form.get("sections");
    }

    static String type(Map<String, Object> form, String label) {
        Map<String, Object> f = find(form, label);
        assertNotNull(f, "no field \"" + label + "\" in\n" + FormSchema.pretty(form));
        return Json.str(f, "type", "");
    }

    @Test
    void docxIntakeForm() throws Exception {
        DocModel doc = DocxExtractor.read(SampleForms.intakeDocx(dir));
        System.out.println(doc.outline(20000));
        Map<String, Object> form = FormSchema.draft(doc, "patient-intake", "");
        System.out.println(FormSchema.pretty(form));
        assertEquals("Patient Intake Form", form.get("title"));
        assertEquals("Please complete all sections before your appointment.", form.get("description"));
        assertEquals(List.of("Patient Information", "Medical history", "Emergency Contact"),
                sections(form).stream().map(s -> s.get("title").toString().equals("MEDICAL HISTORY") ? "Medical history"
                        : s.get("title").toString()).toList());
        assertEquals("text", type(form, "First name"));
        assertEquals("text", type(form, "Last name"));
        assertEquals("date", type(form, "Date of birth"));
        assertEquals("tel", type(form, "Phone"));
        assertEquals("email", type(form, "Email"));
        assertEquals("radio", type(form, "Sex"));
        assertEquals("checkboxes", type(form, "Marital status")); // 5 options, no hint: the AI decides
        assertEquals("text", type(form, "Marital status - Other (specify)"));
        assertEquals("text", type(form, "Insurance member ID"));
        assertEquals(20, Json.num(find(form, "Insurance member ID"), "maxlength", 0));
        assertEquals("select", type(form, "Preferred language"));
        assertEquals(2, ((List<?>) find(form, "Preferred language").get("options")).size());
        assertEquals("date", type(form, "Date of last visit"));
        assertEquals("radio", type(form, "Do you have any allergies?"));
        assertEquals("textarea", type(form, "If yes, please explain"));
        assertEquals("checkboxes", type(form, "Conditions (check all that apply)"));
        assertEquals("repeater", type(form, "Current medications"));
        assertEquals(3, FormSchema.list(find(form, "Current medications")).size());
        assertEquals("text", type(form, "Contact name"));
        assertEquals("text", type(form, "Relationship"));
        assertEquals("tel", type(form, "Contact phone"));
        assertEquals("checkbox", type(form, "I have read the privacy notice"));
        assertEquals("signature", type(form, "Patient signature"));
        assertEquals("date", type(form, "Date"));
        List<String> warnings = new ArrayList<>();
        assertTrue(FormSchema.normalize(form, warnings).isEmpty());
        assertTrue(warnings.isEmpty(), warnings.toString());
        // unique snake_case names
        assertEquals("first_name", find(form, "First name").get("name"));
        assertEquals("date", find(form, "Date").get("name"));
    }

    @Test
    void fillablePdf() throws Exception {
        DocModel doc = PdfExtractor.read(SampleForms.fillablePdf(dir));
        System.out.println(doc.outline(20000));
        Map<String, Object> form = FormSchema.draft(doc, "new-patient", "");
        System.out.println(FormSchema.pretty(form));
        assertEquals("New Patient Registration", form.get("title"));
        assertEquals("text", type(form, "Full name"));
        assertEquals("date", type(form, "Date of birth"));
        assertEquals("tel", type(form, "Phone"));
        assertEquals("select", type(form, "Insurance"));
        assertEquals("radio", type(form, "Smoker"));
        assertEquals("select", type(form, "Marital status"));
        assertEquals("checkbox", type(form, "I consent to treatment"));
        assertEquals("textarea", type(form, "Reason for visit"));
        assertEquals(Boolean.TRUE, find(form, "Reason for visit").get("required"));
        assertTrue(doc.warnings.isEmpty(), doc.warnings.toString());
    }

    @Test
    void printedPdf() throws Exception {
        DocModel doc = PdfExtractor.read(SampleForms.printedPdf(dir));
        System.out.println(doc.outline(20000));
        Map<String, Object> form = FormSchema.draft(doc, "consent", "");
        System.out.println(FormSchema.pretty(form));
        assertEquals("Consent for Telehealth Services", form.get("title"));
        assertEquals("text", type(form, "Name"));
        assertEquals("date", type(form, "Date of birth"));
        assertEquals("email", type(form, "Email"));
        assertEquals("radio", type(form, "Preferred contact"));
        assertEquals("checkbox", type(form, "I agree to receive care by video."));
        assertEquals("signature", type(form, "Signature"));
        assertFalse(doc.warnings.isEmpty(), "warns that the PDF is not fillable");
    }

    @Test
    void normalizeFixesWhatTheAiGetsWrong() {
        Map<String, Object> form = Json.parseObjectOrNull("{\"title\":\"Café Intake\",\"sections\":[{\"title\":\"A\","
                + "\"fields\":[{\"label\":\"First Name\",\"type\":\"string\"},{\"label\":\"First name\",\"type\":\"text\"},"
                + "{\"label\":\"Color\",\"type\":\"dropdown\",\"options\":[\"Red\",\"Blue\",\"Red\"]},"
                + "{\"label\":\"Why\",\"type\":\"textarea\",\"show_if\":{\"field\":\"nope\",\"equals\":\"x\"}},"
                + "{\"label\":\"Meds\",\"type\":\"table\",\"fields\":[{\"label\":\"Drug\"}]},"
                + "{\"label\":\"Empty\",\"type\":\"radio\"},{\"type\":\"label\",\"label\":\"Read this\"},"
                + "{\"label\":\"Weird\",\"type\":\"hologram\"}]}]}");
        List<String> w = new ArrayList<>();
        assertTrue(FormSchema.normalize(form, w).isEmpty());
        assertEquals("cafe-intake", form.get("id"));
        List<Map<String, Object>> f = FormSchema.list(sections(form).get(0));
        assertEquals("first_name", f.get(0).get("name"));
        assertEquals("text", f.get(0).get("type"));
        assertEquals("first_name_2", f.get(1).get("name"));
        assertEquals("select", f.get(2).get("type"));
        assertEquals(2, ((List<?>) f.get(2).get("options")).size());
        assertNull(f.get(3).get("show_if"));
        assertEquals("repeater", f.get(4).get("type"));
        assertEquals("text", f.get(5).get("type"));
        assertEquals("paragraph", f.get(6).get("type"));
        assertEquals("Read this", f.get(6).get("text"));
        assertEquals("text", f.get(7).get("type"));
        assertEquals(3, w.size(), w.toString());
        assertFalse(FormSchema.normalize(Json.parseObjectOrNull("{\"sections\":[]}"), w).isEmpty());
    }

    static void assertNull(Object o) {
        assertTrue(o == null, String.valueOf(o));
    }

    @Test
    void refinerParsesFencedJsonAndKeepsDraftOnBadAnswers() {
        assertNotNull(FormRefiner.parseJson("Here it is:\n```json\n{\"sections\":[]}\n```"));
        assertTrue(FormRefiner.parseJson("no json here") == null);
    }

    @Test
    void kitWritesRuntimeOnceAndFormJson() throws Exception {
        Path root = Files.createDirectories(dir.resolve("app1"));
        Files.createDirectories(root.resolve("routes"));
        Files.writeString(root.resolve("routes/web.php"), "<?php\n\nuse Illuminate\\Support\\Facades\\Route;\n");
        Files.writeString(root.resolve("composer.json"), "{\"require\":{\"laravel/framework\":\"^11.0\"}}");
        Files.createDirectories(root.resolve("database/migrations"));
        ProjectInfo pi = ProjectInfo.detect(root, "");
        ChangeJournal j = new ChangeJournal(root, () -> false);
        j.begin();
        LaravelFormKit.Report r = LaravelFormKit.install(root, pi, "", false, j, Ide.NONE);
        Map<String, Object> form = FormSchema.draft(DocxExtractor.read(SampleForms.intakeDocx(dir)), "patient-intake", "");
        String rel = LaravelFormKit.writeForm(root, form, j, Ide.NONE);
        ChangeJournal.Turn t = j.end();
        assertEquals("plain", r.theme);
        assertTrue(LaravelFormKit.installed(root));
        assertEquals(LaravelFormKit.KIT, LaravelFormKit.installedVersion(root));
        String web = Files.readString(root.resolve("routes/web.php"));
        assertTrue(web.contains("require __DIR__.'/dynamic-forms.php';"), web);
        String config = Files.readString(root.resolve("config/dynamic-forms.php"));
        assertTrue(config.contains("'theme' => 'plain'") && config.contains("'admin_local_only' => true"), config);
        assertTrue(Files.readString(root.resolve(rel)).contains("\"schema\": \"jrbrain-form/1\""));
        // a second install changes nothing; the routes line is not added twice
        LaravelFormKit.Report again = LaravelFormKit.install(root, pi, "", false, null, Ide.NONE);
        assertTrue(again.written.isEmpty(), again.written.toString());
        // undo removes everything it wrote and puts web.php back
        ChangeJournal.undo(t, Ide.NONE);
        assertFalse(Files.exists(root.resolve("config/dynamic-forms.php")));
        assertFalse(Files.exists(root.resolve("app")));
        assertEquals("<?php\n\nuse Illuminate\\Support\\Facades\\Route;\n", Files.readString(root.resolve("routes/web.php")));
    }
}
