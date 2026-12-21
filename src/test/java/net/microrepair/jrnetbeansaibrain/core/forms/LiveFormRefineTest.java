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

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.microrepair.jrnetbeansaibrain.core.ChatClient;
import net.microrepair.jrnetbeansaibrain.core.Json;
import net.microrepair.jrnetbeansaibrain.core.OllamaClient;
import net.microrepair.jrnetbeansaibrain.core.PrivacyGuard;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The AI refinement with a real model: {@code mvn test -Dtest=LiveFormRefineTest -Djrbrain.keyfile=<json>}
 * (optional -Djrbrain.base, -Djrbrain.model, -Djrbrain.out=<folder to keep the JSON>).
 */
class LiveFormRefineTest {

    @TempDir
    Path dir;

    @Test
    void refineIntakeForm() throws Exception {
        String keyFile = System.getProperty("jrbrain.keyfile", "");
        Assumptions.assumeTrue(!keyFile.isEmpty(), "live test not requested");
        Map<String, Object> cred = Json.parseObjectOrNull(Files.readString(Path.of(keyFile), StandardCharsets.UTF_8));
        ChatClient client = new OllamaClient(System.getProperty("jrbrain.base", "https://ollama.com"),
                Json.str(cred, "apiKey", ""), System.getProperty("jrbrain.model", "glm-5.3-flash"), false, 0.2, 240);
        for (Path docPath : List.of(SampleForms.intakeDocx(dir), SampleForms.printedPdf(dir))) {
            DocModel doc = docPath.toString().endsWith(".pdf") ? PdfExtractor.read(docPath) : DocxExtractor.read(docPath);
            String id = FormSchema.slug(docPath.getFileName().toString().replaceAll("\\.\\w+$", ""), "-");
            Map<String, Object> draft = FormSchema.draft(doc, id, "");
            long t0 = System.currentTimeMillis();
            FormRefiner.Result r = FormRefiner.refine(client, doc, draft, new PrivacyGuard.Vault(), List.of(),
                    s -> { });
            System.out.println("== " + id + ": refined=" + r.refined + " in " + (System.currentTimeMillis() - t0) + " ms");
            System.out.println("   draft:   " + FormSchema.stats(draft));
            System.out.println("   refined: " + FormSchema.stats(r.form));
            System.out.println("   warnings: " + r.warnings);
            for (Map<String, Object> s : FormsTest.sections(r.form)) {
                System.out.println("   [" + s.get("title") + "]");
                for (Map<String, Object> f : FormSchema.list(s)) {
                    System.out.println("     " + Json.str(f, "name", "-") + " : " + Json.str(f, "type", "") + " \""
                            + Json.str(f, "label", Json.str(f, "text", "")) + "\"" + (Boolean.TRUE.equals(f.get("required"))
                            ? " required" : "") + (f.get("show_if") != null ? " show_if " + Json.write(f.get("show_if")) : "")
                            + (f.get("options") != null ? " " + ((List<?>) f.get("options")).size() + " options" : "")
                            + ("repeater".equals(f.get("type")) ? " cols " + FormSchema.list(f).size() : ""));
                }
            }
            String out = System.getProperty("jrbrain.out", "");
            if (!out.isEmpty()) {
                Files.createDirectories(Path.of(out));
                Files.writeString(Path.of(out, id + ".json"), FormSchema.pretty(r.form));
            }
            assertTrue(r.refined, "the AI answer should be usable: " + r.warnings);
            assertTrue(FormSchema.fieldCount(r.form) >= FormSchema.fieldCount(draft) * 0.8, "kept the questions");
        }
    }

    /**
     * "Same as the document": the AI improves names, labels and conditions but every field keeps its place.
     * {@code -Djrbrain.docforms=<file.pdf>;<file.docx>} (default: the samples/forms test forms).
     */
    @Test
    void refineKeepsTheDocumentPlaces() throws Exception {
        String keyFile = System.getProperty("jrbrain.keyfile", "");
        Assumptions.assumeTrue(!keyFile.isEmpty(), "live test not requested");
        Map<String, Object> cred = Json.parseObjectOrNull(Files.readString(Path.of(keyFile), StandardCharsets.UTF_8));
        ChatClient client = new OllamaClient(System.getProperty("jrbrain.base", "https://ollama.com"),
                Json.str(cred, "apiKey", ""), System.getProperty("jrbrain.model", "glm-5.3-flash"), false, 0.2, 240);
        String list = System.getProperty("jrbrain.docforms",
                "samples/forms/new-patient-registration.pdf;samples/forms/patient-intake.docx");
        for (String name : list.split(";")) {
            Path docPath = Path.of(name.trim());
            Assumptions.assumeTrue(Files.isRegularFile(docPath), "missing " + docPath);
            DocModel doc = docPath.toString().endsWith(".pdf") ? PdfExtractor.read(docPath) : DocxExtractor.read(docPath);
            String id = FormSchema.slug(docPath.getFileName().toString().replaceAll("\\.\\w+$", ""), "-");
            Map<String, Object> draft = FormSchema.draft(doc, id, "", true);
            DocumentLayout.attach(draft, doc);
            java.util.Set<String> slots = DocumentLayout.usedSlots(draft);
            long t0 = System.currentTimeMillis();
            FormRefiner.Result r = FormRefiner.refine(client, doc, draft, new PrivacyGuard.Vault(), List.of(), s -> { });
            System.out.println("== " + id + " (document): refined=" + r.refined + " in " + (System.currentTimeMillis() - t0)
                    + " ms\n   draft:   " + FormSchema.stats(draft) + "\n   refined: " + FormSchema.stats(r.form)
                    + "\n   warnings: " + r.warnings);
            for (Map<String, Object> s : FormsTest.sections(r.form)) {
                for (Map<String, Object> f : FormSchema.list(s)) {
                    if (f.get("slot") != null) {
                        System.out.println("     " + f.get("slot") + " " + Json.str(f, "name", "-") + " : "
                                + Json.str(f, "type", "") + " \"" + Json.str(f, "label", "") + "\""
                                + (Boolean.TRUE.equals(f.get("required")) ? " required" : "")
                                + (f.get("show_if") != null ? " show_if " + Json.write(f.get("show_if")) : ""));
                    }
                }
            }
            String out = System.getProperty("jrbrain.out", "");
            if (!out.isEmpty()) {
                Files.createDirectories(Path.of(out));
                Files.writeString(Path.of(out, id + "-document.json"), FormSchema.pretty(r.form));
            }
            assertTrue(r.refined, "the AI answer should be usable: " + r.warnings);
            assertTrue(DocumentLayout.isDocument(r.form), "still a document layout");
            assertTrue(DocumentLayout.usedSlots(r.form).equals(slots), "every field kept its place");
        }
    }
}
