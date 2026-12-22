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

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import net.microrepair.jrnetbeansaibrain.core.expert.LaravelIndex;
import net.microrepair.jrnetbeansaibrain.core.expert.LaravelProfile;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

/**
 * The same read-only question with and without the IDE's context, against the real provider; prints steps, tool
 * calls, tokens and time. Skipped unless asked:
 * {@code mvn test -Dtest=LiveContextTest -Djrbrain.keyfile=<json with apiKey> -Djrbrain.project=<Laravel folder>}
 * (optional -Djrbrain.model=..., -Djrbrain.question=...).
 */
class LiveContextTest {

    @Test
    void contextSavesSteps() throws Exception {
        String keyFile = System.getProperty("jrbrain.keyfile", "");
        String project = System.getProperty("jrbrain.project", "");
        Assumptions.assumeTrue(!keyFile.isEmpty() && !project.isEmpty(), "live test not requested");
        String key = Json.str(Json.parseObjectOrNull(Files.readString(Path.of(keyFile), StandardCharsets.UTF_8)), "apiKey", "");
        String model = System.getProperty("jrbrain.model", "glm-5.3-flash");
        String q = System.getProperty("jrbrain.question", "How is a task validated when it is saved, and which columns "
                + "does the tasks table have? Name the files.");
        for (boolean withContext : new boolean[] {false, true}) {
            ChatClient client = new OllamaClient("https://ollama.com", key, model, false, 0.3, 180);
            Workspace ws = new Workspace(Path.of(project));
            ProjectInfo pi = ProjectInfo.detect(ws.root(), "");
            Gate gate = new Gate(Gate.Mode.READ_ONLY, c -> new Gate.Decision(false, false, "read only"));
            Tools tools = new Tools(ws, () -> pi, () -> null, Ide.NONE, gate);
            Agent agent = new Agent(client, tools, () -> Prompt.system(ws.root(), pi, "Windows", gate.mode(), WorkMode.CHAT), 25);
            String msg = q;
            long c0 = System.currentTimeMillis();
            AutoContext.Result ctx = null;
            if (withContext) {
                LaravelIndex x = LaravelIndex.of(LaravelProfile.of(ws.root(), pi));
                ctx = AutoContext.build(tools, x, q, "", new HashMap<>(), true, 30_000);
                msg = q + "\n\n" + ctx.text;
            }
            long ctxMs = System.currentTimeMillis() - c0;
            StringBuilder answer = new StringBuilder();
            Agent.Stats st = agent.send(msg, new Agent.Listener() {
                @Override
                public void content(String t) {
                    answer.append(t);
                }

                @Override
                public void toolStart(String name, String label) {
                    System.out.println("   tool: " + label);
                }
            });
            System.out.printf("== %s: %d steps, %d tool calls, %d in / %d out tokens, %.1f s%s%n",
                    withContext ? "WITH context" : "WITHOUT context", st.steps, st.toolCalls, st.promptTokens,
                    st.outputTokens, st.millis / 1000.0, ctx == null ? "" : " (context " + ctx.summary() + ", " + ctxMs
                    + " ms: " + ctx.files + ")");
            System.out.println(answer.toString().strip().replaceAll("\\s+", " ").substring(0, Math.min(600,
                    answer.toString().strip().replaceAll("\\s+", " ").length())));
        }
        Map<String, Object> unused = Map.of();
    }

    /** Agent mode on a copy (app, routes, resources, database only): edits from the context, then the IDE's check. */
    @Test
    void agentEditsFromTheContextAndPassesTheCheck(@org.junit.jupiter.api.io.TempDir Path copy) throws Exception {
        String keyFile = System.getProperty("jrbrain.keyfile", "");
        String project = System.getProperty("jrbrain.project", "");
        Assumptions.assumeTrue(!keyFile.isEmpty() && !project.isEmpty() && Boolean.getBoolean("jrbrain.edit"),
                "live edit test not requested");
        String key = Json.str(Json.parseObjectOrNull(Files.readString(Path.of(keyFile), StandardCharsets.UTF_8)), "apiKey", "");
        String model = System.getProperty("jrbrain.model", "glm-5.3-flash");
        Path src = Path.of(project);
        for (String d : new String[] {"app", "routes", "resources/views", "database/migrations", "composer.json",
            "composer.lock", "artisan"}) {
            Path from = src.resolve(d);
            if (Files.isDirectory(from)) {
                try (java.util.stream.Stream<Path> s = Files.walk(from)) {
                    for (Path f : (Iterable<Path>) s::iterator) {
                        Path to = copy.resolve(src.relativize(f).toString());
                        if (Files.isDirectory(f)) {
                            Files.createDirectories(to);
                        } else {
                            Files.createDirectories(to.getParent());
                            Files.copy(f, to);
                        }
                    }
                }
            } else if (Files.exists(from)) {
                Files.copy(from, copy.resolve(d));
            }
        }
        String q = System.getProperty("jrbrain.question", "Add a nullable notes text field to tasks: a new migration, "
                + "the model, both form requests, and the create and edit forms. Do not run commands.");
        ChatClient client = new OllamaClient("https://ollama.com", key, model, false, 0.3, 180);
        Workspace ws = new Workspace(copy);
        ProjectInfo pi = ProjectInfo.detect(ws.root(), "");
        Gate gate = new Gate(Gate.Mode.AUTO_EDIT, c -> new Gate.Decision(!c.title().startsWith("Run"), false, "no commands"));
        Tools tools = new Tools(ws, () -> pi, () -> null, Ide.NONE, gate);
        tools.setJournal(new ChangeJournal(ws.root(), () -> false));
        Agent agent = new Agent(client, tools, () -> Prompt.system(ws.root(), pi, "Windows", gate.mode(), WorkMode.AGENT), 30);
        LaravelIndex x = LaravelIndex.of(LaravelProfile.of(ws.root(), pi));
        AutoContext.Result ctx = AutoContext.build(tools, x, q, "", new HashMap<>(), true, 30_000);
        int[] reads = {0};
        Agent.Stats st = agent.send(q + "\n\n" + ctx.text, new Agent.Listener() {
            @Override
            public void toolStart(String name, String label) {
                if (name.equals("read_file")) {
                    reads[0]++;
                }
                System.out.println("   tool: " + label);
            }

            @Override
            public void toolEnd(String name, boolean ok, String result) {
                if (!ok) {
                    System.out.println("     -> " + result.substring(0, Math.min(200, result.length())));
                }
            }
        });
        System.out.printf("== agent %s: %d steps, %d tool calls (%d read_file), %d in / %d out tokens, %.1f s; changed %s%n",
                model, st.steps, st.toolCalls, reads[0], st.promptTokens, st.outputTokens, st.millis / 1000.0,
                st.changes.paths());
        ChangeJournal.Turn t = st.changes;
        Verifier.Report r = Verifier.check(tools, t.paths(), rel -> t.created(rel) ? null : t.before(rel),
                LaravelIndex.of(LaravelProfile.of(ws.root(), pi)));
        System.out.println("== check: " + (r.ok() ? Verifier.passed(r, null) : String.join(" | ", r.problems)));
    }
}
