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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The privacy filter with a real model: the model only sees placeholders, edits with them, and the file gets
 * the real values. Skipped unless asked: {@code mvn test -Dtest=LivePrivacyTest -Djrbrain.keyfile=<json>}
 * (optional -Djrbrain.base, -Djrbrain.model).
 */
class LivePrivacyTest {

    @TempDir
    Path dir;

    /** Passes requests to the real client and keeps what was sent. */
    static final class Spy extends ChatClient {
        final ChatClient real;
        final StringBuilder sent = new StringBuilder();

        Spy(ChatClient real) {
            super(real.model(), 180);
            this.real = real;
        }

        @Override
        public String endpoint() {
            return real.endpoint();
        }

        @Override
        protected Reply once(List<Map<String, Object>> messages, List<Map<String, Object>> tools, Stream stream)
                throws IOException {
            sent.append(Json.write(messages)).append('\n');
            return real.once(messages, tools, stream);
        }
    }

    @Test
    void modelWorksWithPlaceholdersAndFilesGetRealValues() throws Exception {
        String keyFile = System.getProperty("jrbrain.keyfile", "");
        Assumptions.assumeTrue(!keyFile.isEmpty(), "live test not requested");
        Map<String, Object> cred = Json.parseObjectOrNull(Files.readString(Path.of(keyFile), StandardCharsets.UTF_8));
        String base = System.getProperty("jrbrain.base", "https://ollama.com");
        String model = System.getProperty("jrbrain.model", "glm-5.3-flash");
        Spy client = new Spy(new OllamaClient(base, Json.str(cred, "apiKey", ""), model, true, 0.3, 180));

        Files.createDirectories(dir.resolve("config"));
        Files.writeString(dir.resolve("config/clinic.php"), "<?php\n\nreturn [\n"
                + "    'contact_email' => 'maria.lopez@sanjuan-clinic.net',\n"
                + "    'support_phone' => '787-555-0142',\n"
                + "    'api_token' => 'sk_" + "live_51HxQ2pR8vT3nW9mK4bZ7cY1',\n"
                + "    'demo_patient' => ['mrn' => 'MRN-00482913', 'date_of_birth' => '1961-07-14'],\n"
                + "];\n");
        Workspace ws = new Workspace(dir);
        ProjectInfo pi = ProjectInfo.detect(ws.root(), "");
        Gate gate = new Gate(Gate.Mode.FULL_AUTO, c -> new Gate.Decision(true, false, ""));
        Tools tools = new Tools(ws, () -> pi, () -> null, Ide.NONE, gate);
        Agent agent = new Agent(client, tools, () -> Prompt.system(ws.root(), pi, "Windows", gate.mode(),
                WorkMode.AGENT), 15);
        agent.setPrivacy(() -> true, List::of);
        StringBuilder answer = new StringBuilder();
        Agent.Stats st = agent.send("In config/clinic.php add a 'reply_to' key right after 'contact_email' with the "
                + "same e-mail address, and a 'fax' key with the same number as support_phone. Change nothing else.",
                new Agent.Listener() {
                    @Override
                    public void content(String t) {
                        answer.append(t);
                    }

                    @Override
                    public void toolStart(String name, String label) {
                        System.out.println("   tool: " + label);
                    }

                    @Override
                    public void toolEnd(String name, boolean ok, String result) {
                        if (!ok) {
                            System.out.println("     -> " + result);
                        }
                    }
                });
        String file = Files.readString(dir.resolve("config/clinic.php"));
        System.out.println("== privacy: " + st.privacy + " · " + st.toolCalls + " tools · " + st.millis + " ms");
        System.out.println("== file:\n" + file);
        System.out.println("== answer:\n" + answer);
        String sent = client.sent.toString();
        for (String secret : new String[] {"maria.lopez@sanjuan-clinic.net", "787-555-0142",
            "sk_" + "live_51HxQ2pR8vT3nW9mK4bZ7cY1", "MRN-00482913", "1961-07-14"}) {
            assertFalse(sent.contains(secret), "sent to the AI: " + secret);
        }
        assertTrue(file.contains("'reply_to' => 'maria.lopez@sanjuan-clinic.net'"), file);
        assertTrue(file.contains("'fax' => '787-555-0142'"), file);
        assertTrue(file.contains("sk_" + "live_51HxQ2pR8vT3nW9mK4bZ7cY1") && file.contains("MRN-00482913"), file);
        assertFalse(file.matches("(?s).*__[A-Z]+_\\d+__.*"), "no placeholder left in the file");
    }
}
