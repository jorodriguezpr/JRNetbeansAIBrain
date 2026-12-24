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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import net.microrepair.jrnetbeansaibrain.core.ChangeJournal;
import net.microrepair.jrnetbeansaibrain.core.Json;
import net.microrepair.jrnetbeansaibrain.core.expert.Change;
import net.microrepair.jrnetbeansaibrain.core.expert.LaravelExpert;
import net.microrepair.jrnetbeansaibrain.core.expert.TestProject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * 0.11.0: the Visual Builder over HTTP, as the browser page uses it, with the AI the host gives (in the plugin: the
 * provider chosen in AI Brain, or the offline model). The page is told who answers; words the rules cannot handle go
 * to that AI; with no AI the rules still work and say the AI is off; Build hands the files to the host for review.
 */
class BuilderServerAiTest {

    @TempDir
    Path dir;

    /** A host like the plugin's, with a scripted AI. */
    private static final class FakeHost implements BuilderServer.Host {
        LaravelExpert.Ai ai;
        String name = "the AI is off";
        final List<List<Map<String, Object>>> asked = new ArrayList<>();
        final AtomicReference<List<Change>> reviewed = new AtomicReference<>();

        @Override
        public LaravelExpert.Ai ai() {
            return ai;
        }

        @Override
        public String aiName() {
            return name;
        }

        @Override
        public void review(Path root, String message, List<String> notes, List<Change> changes) {
            reviewed.set(changes);
        }

        @Override
        public void written(Path root, String message, ChangeJournal.Turn turn) {
        }

        @Override
        public String php() {
            return "php";
        }

        @Override
        public Path schemaCache() {
            return null;
        }
    }

    private static Map<String, Object> post(BuilderServer s, String api, Map<String, Object> body) throws Exception {
        HttpResponse<String> r = HttpClient.newHttpClient().send(HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + s.port() + "/api/" + api))
                .header("X-Builder-Token", s.token()).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(Json.write(body))).build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, r.statusCode(), r.body());
        Map<String, Object> m = Json.parseObjectOrNull(r.body());
        assertNotNull(m, r.body());
        return m;
    }

    @Test
    @SuppressWarnings("unchecked")
    void theChosenAiAnswersWhatTheRulesCannotAndThePageKnowsWhoItIs() throws Exception {
        new TestProject(dir).laravel(12);
        FakeHost host = new FakeHost();
        BuilderServer s = new BuilderServer(dir, host);
        s.start();
        try {
            // the page, its script and its style come from this plugin's resources
            for (String[] f : new String[][] {{"/?t=" + s.token(), "builder.js"}, {"/builder.js", "function"},
                {"/builder.css", "{"}}) {
                HttpResponse<String> r = HttpClient.newHttpClient().send(HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + s.port() + f[0])).GET().build(),
                        HttpResponse.BodyHandlers.ofString());
                assertEquals(200, r.statusCode(), f[0] + ": " + r.body());
                assertTrue(r.body().contains(f[1]), f[0]);
                assertFalse(r.body().contains("Pilot"), f[0] + " still names the other plugin");
            }

            // AI off: the page says so, the rules still make a page from a list of fields
            Map<String, Object> state = post(s, "state", Json.obj());
            assertEquals(false, state.get("ai"));
            assertEquals("the AI is off", state.get("aiName"));
            Map<String, Object> made = post(s, "describe", Json.obj("text", "a customer form with name, email, phone"));
            Map<String, Object> design = (Map<String, Object>) made.get("design");
            assertNotNull(design, String.valueOf(made));
            assertEquals(false, made.get("ai"));
            Map<String, Object> refused = post(s, "change", Json.obj("design", design,
                    "text", "put the address in a second tab with a map"));
            assertTrue(String.valueOf(refused.get("message")).contains("The AI is off"), String.valueOf(refused));
            assertTrue(host.asked.isEmpty());

            // AI on (as when a provider is chosen): its name reaches the page and it gets what the rules cannot do
            host.name = "Ollama Cloud \u00b7 test-model";
            host.ai = msgs -> {
                host.asked.add(msgs);
                Map<String, Object> d = Json.parseObjectOrNull(Json.write(design));
                d.put("title", "Customer with address");
                return "Here is the page:\n```json\n" + Json.write(d) + "\n```";
            };
            state = post(s, "state", Json.obj());
            assertEquals(true, state.get("ai"));
            assertEquals("Ollama Cloud \u00b7 test-model", state.get("aiName"));
            Map<String, Object> changed = post(s, "change", Json.obj("design", design,
                    "text", "put the address in a second tab with a map"));
            assertEquals(1, host.asked.size(), "the AI is asked once");
            String sent = String.valueOf(host.asked.get(0).get(0).get("content"));
            assertTrue(sent.contains("second tab with a map"), sent);
            assertEquals(true, changed.get("ai"), String.valueOf(changed));
            assertTrue(String.valueOf(changed.get("message")).startsWith("The AI changed the page"),
                    String.valueOf(changed));
            assertNotNull(changed.get("design"));

            // a list of fields still needs no AI, even when it is on
            Map<String, Object> rules = post(s, "describe", Json.obj("text", "a supplier form with name, email"));
            assertEquals(false, rules.get("ai"));
            assertEquals(1, host.asked.size());

            // Build hands the files to the host (the AI Brain window offers them one by one)
            Map<String, Object> built = post(s, "build", Json.obj("design", design));
            assertFalse(built.containsKey("error"), String.valueOf(built));
            List<Change> files = host.reviewed.get();
            assertNotNull(files, String.valueOf(built));
            assertTrue(files.stream().anyMatch(c -> c.path.endsWith(".blade.php")), String.valueOf(built));
            assertTrue(files.stream().anyMatch(c -> c.path.startsWith("app/Http/Controllers/")), String.valueOf(built));
        } finally {
            s.stop();
        }
    }
}
