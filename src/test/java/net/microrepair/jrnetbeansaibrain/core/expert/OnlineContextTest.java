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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.microrepair.jrnetbeansaibrain.core.AutoContext;
import net.microrepair.jrnetbeansaibrain.core.Gate;
import net.microrepair.jrnetbeansaibrain.core.Ide;
import net.microrepair.jrnetbeansaibrain.core.Json;
import net.microrepair.jrnetbeansaibrain.core.Tools;
import net.microrepair.jrnetbeansaibrain.core.Verifier;
import net.microrepair.jrnetbeansaibrain.core.Workspace;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 0.9.0: the context the IDE gives the online AI, the check after its changes, and the model choice. */
class OnlineContextTest {

    @TempDir
    Path dir;

    private Tools tools() throws Exception {
        return new Tools(new Workspace(dir), () -> null, () -> null, Ide.NONE,
                new Gate(Gate.Mode.AUTO_EDIT, c -> new Gate.Decision(true, false, "")));
    }

    @Test
    void contextHasTheModelsColumnsRoutesAndFilesOfTheRequest() throws Exception {
        TestProject p = new TestProject(dir).laravel(12).invoiceApp();
        p.file("storage/app/export.csv", "number,total\nA-1,10\n");
        Tools t = tools();
        LaravelIndex x = LaravelIndex.of(p.profile());
        Map<String, Integer> sent = new HashMap<>();
        AutoContext.Result r = AutoContext.build(t, x, "add a filter for paid invoices to the list, see storage/app/export.csv",
                "", sent, true, 30_000);
        assertTrue(r.models.contains("Invoice"), r.models.toString());
        assertTrue(r.models.contains("Customer"), "the related model too: " + r.models);
        assertTrue(r.text.contains("number string") && r.text.contains("customer_id"), r.text);
        assertTrue(r.text.contains("fillable: number, total") && r.text.contains("relations: customer"), r.text);
        assertTrue(r.text.contains("invoices.index -> InvoiceController@index"), r.text);
        assertTrue(r.files.contains("app/Models/Invoice.php") && r.files.contains("app/Http/Controllers/InvoiceController.php")
                && r.files.contains("resources/views/invoices/index.blade.php"), r.files.toString());
        assertFalse(r.text.contains("A-1,10"), "a data file never goes out with the privacy filter on");
        assertFalse(r.files.contains("storage/app/export.csv"));

        // the files shown count as read: edit_file works at once, without a read_file round trip
        String out = t.get("edit_file").run(Json.obj("path", "app/Http/Controllers/InvoiceController.php",
                "old_text", "Invoice::with('custmer')", "new_text", "Invoice::with('customer')"));
        assertTrue(out.startsWith("Edited") || out.contains("InvoiceController.php"), out);
        assertTrue(p.read("app/Http/Controllers/InvoiceController.php").contains("with('customer')"));

        // the next request of the chat does not send unchanged files again; the changed controller goes again
        AutoContext.Result again = AutoContext.build(t, x, "and sort the invoices by total", "", sent, true, 30_000);
        assertFalse(again.files.contains("app/Models/Invoice.php"), again.files.toString());
        assertTrue(again.files.contains("app/Http/Controllers/InvoiceController.php"), again.files.toString());
        assertTrue(again.text.contains("Already shown earlier in this chat") && again.text.contains("app/Models/Invoice.php"));

        // a small budget names the files instead of showing them
        AutoContext.Result small = AutoContext.build(tools(), x, "invoices", "", new HashMap<>(), true, 300);
        assertTrue(small.files.size() < r.files.size());
        assertTrue(small.text.contains("not shown"), small.text);

        // nothing that matches: no text at all
        assertTrue(AutoContext.build(tools(), x, "hello", "", new HashMap<>(), true, 30_000).models.isEmpty());
    }

    @Test
    void theCheckFindsNewWrongNamesAndSyntaxButNotOldProblems() throws Exception {
        TestProject p = new TestProject(dir).laravel(12).invoiceApp();
        String before = p.read("resources/views/invoices/index.blade.php"); // already has route('invoices.creat')
        p.file("resources/views/invoices/index.blade.php", before.replace("@endsection",
                "<a href=\"{{ route('invoices.shw', $invoice) }}\">Show</a>\n@include('invoices.partials.rows')\n@endsection"));
        Tools t = tools();
        LaravelIndex x = LaravelIndex.of(p.profile());
        Verifier.Report r = Verifier.check(t, List.of("resources/views/invoices/index.blade.php"),
                rel -> rel.equals("resources/views/invoices/index.blade.php") ? before : null, x);
        assertEquals(1, r.problems.size(), r.problems.toString());
        assertTrue(r.problems.get(0).contains("'invoices.shw'") && r.problems.get(0).contains("invoices.show"),
                r.problems.toString());
        assertTrue(r.checked.contains("route and view names"));
        String msg = Verifier.message(r, null, 1);
        assertTrue(msg.contains("invoices.shw") && msg.contains("Fix these problems"));

        // a PHP syntax error in a new file (php -l, when PHP is installed)
        p.file("app/Models/Broken.php", "<?php\nclass Broken {\n    public function x( {\n}\n");
        Verifier.Report b = Verifier.check(t, List.of("app/Models/Broken.php"), rel -> null, x);
        if (!b.problems.isEmpty()) {
            assertTrue(b.problems.get(0).startsWith("app/Models/Broken.php"), b.problems.toString());
        }
        // all good
        Verifier.Report ok = Verifier.check(t, List.of("app/Models/Invoice.php"), rel -> null, x);
        assertTrue(ok.ok(), ok.problems.toString());
        assertTrue(Verifier.passed(ok, null).startsWith("Checked: syntax of 1 file"));
    }
}
