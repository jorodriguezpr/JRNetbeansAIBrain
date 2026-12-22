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
package net.microrepair.jrnetbeansaibrain.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 0.9.0: long files are changed with SEARCH/REPLACE blocks; the whole file only when the blocks fail twice. */
class SmallEditsTest {

    @TempDir
    Path dir;

    @Test
    void longFileUsesBlocksThenTheWholeFileAfterTwoFailures() throws Exception {
        StringBuilder methods = new StringBuilder();
        for (int k = 0; k < 110; k++) {
            methods.append("    public function helper").append(k).append("(): int\n    {\n        return ").append(k)
                    .append(";\n    }\n\n");
        }
        String model = "<?php\n\nnamespace App\\Models;\n\nclass Task extends Model\n{\n    protected $fillable = ['title'];\n\n"
                + methods + "}\n";
        assertTrue(model.length() > GuidedAgent.WHOLE_FILE_MAX && model.length() < 16_000, "length " + model.length());
        Files.createDirectories(dir.resolve("app/Models"));
        Files.writeString(dir.resolve("app/Models/Task.php"), model, StandardCharsets.UTF_8);
        Files.writeString(dir.resolve("composer.json"), "{\"require\":{\"laravel/framework\":\"^12.0\"}}");
        String fixed = model.replace("['title']", "['title', 'priority']");
        GuidedAgentTest.Script s = new GuidedAgentTest.Script(
                "{\"summary\":\"Add priority\",\"steps\":[{\"action\":\"edit\",\"file\":\"app/Models/Task.php\","
                + "\"what\":\"add priority to fillable\"}]}",
                "<<<<<<< SEARCH\n    protected $fillable = ['name'];\n=======\n    protected $fillable = ['name', 'priority'];\n"
                + ">>>>>>> REPLACE",
                "<<<<<<< SEARCH\n    protected $fillable = [\"title\"];\n=======\n    protected $fillable = ['title', 'priority'];\n"
                + ">>>>>>> REPLACE",
                "File: app/Models/Task.php\n```php\n" + fixed + "```");
        Tools t = new Tools(new Workspace(dir), () -> null, () -> null, Ide.NONE, new Gate(Gate.Mode.ASK, null));
        GuidedAgent g = new GuidedAgent(s, t, ProjectInfo.detect(dir, ""), null, List.of(), false);
        GuidedAgent.Result r = g.run("add a priority to tasks", new GuidedAgent.Listener() {
            @Override
            public void status(String text) {
            }

            @Override
            public void note(String text) {
            }

            @Override
            public boolean approvePlan(GuidedAgent.Plan plan) {
                plan.runTests = false;
                return true;
            }

            @Override
            public Gate.Decision ask(Gate.Change c) {
                return new Gate.Decision(true, false, "");
            }
        });
        assertEquals("done", r.plan.steps.get(0).state);
        assertEquals(fixed, Files.readString(dir.resolve("app/Models/Task.php")).replace("\r\n", "\n"));
        // the step asked for blocks first (a fraction of the output) ...
        assertTrue(String.valueOf(s.seen.get(1).get(0).get("content")).contains("<<<<<<< SEARCH"));
        // ... the first retry kept the format, the second asked for the complete file
        assertTrue(String.valueOf(s.seen.get(2).get(3).get("content")).contains("in the same format"));
        assertTrue(String.valueOf(s.seen.get(3).get(5).get("content")).contains("complete changed file"));
    }
}
