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

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.microrepair.jrnetbeansaibrain.core.Ide;
import net.microrepair.jrnetbeansaibrain.core.Json;
import net.microrepair.jrnetbeansaibrain.core.ProjectInfo;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Installs the form kit and the sample forms into a real Laravel project (a copy!), to test the PHP side
 * there: {@code mvn test -Dtest=LiveFormKitTest -Djrbrain.kitInto=<laravel folder> [-Djrbrain.theme=plain]}.
 */
class LiveFormKitTest {

    @TempDir
    Path dir;

    @Test
    void installIntoLaravel() throws Exception {
        String into = System.getProperty("jrbrain.kitInto", "");
        Assumptions.assumeTrue(!into.isEmpty(), "set -Djrbrain.kitInto=<copy of a Laravel project>");
        Path root = Path.of(into);
        ProjectInfo pi = ProjectInfo.detect(root, "");
        LaravelFormKit.Report r = LaravelFormKit.install(root, pi, System.getProperty("jrbrain.theme", ""), true, null,
                Ide.NONE);
        System.out.println("theme " + r.theme + "\nwritten " + r.written + "\nkept " + r.kept + "\nnotes " + r.notes);

        Map<String, Object> intake = FormSchema.draft(DocxExtractor.read(SampleForms.intakeDocx(dir)), "patient-intake", "");
        // what the AI adds: required basics and a condition
        FormsTest.find(intake, "First name").put("required", true);
        FormsTest.find(intake, "Patient signature").put("required", true);
        FormsTest.find(intake, "If yes, please explain").put("show_if", Json.obj("field",
                FormsTest.find(intake, "Do you have any allergies?").get("name"), "equals", "yes"));
        FormsTest.find(intake, "If yes, please explain").put("required", true);
        FormsTest.find(intake, "Medication").put("required", true);
        FormSchema.normalize(intake, new java.util.ArrayList<>());
        System.out.println("wrote " + LaravelFormKit.writeForm(root, intake, null, Ide.NONE));
        Map<String, Object> pdf = FormSchema.draft(PdfExtractor.read(SampleForms.fillablePdf(dir)), "new-patient", "");
        System.out.println("wrote " + LaravelFormKit.writeForm(root, pdf, null, Ide.NONE));
        Map<String, Object> printed = FormSchema.draft(PdfExtractor.read(SampleForms.printedPdf(dir)), "consent", "");
        System.out.println("wrote " + LaravelFormKit.writeForm(root, printed, null, Ide.NONE));
        assertTrue(LaravelFormKit.installed(root));
        List<String> names = new java.util.ArrayList<>();
        for (Map<String, Object> s : FormsTest.sections(intake)) {
            for (Map<String, Object> f : FormSchema.list(s)) {
                names.add(Json.str(f, "name", "-") + ":" + Json.str(f, "type", ""));
            }
        }
        System.out.println("intake fields " + names);
    }
}
