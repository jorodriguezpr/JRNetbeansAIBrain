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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 0.4.0: privacy filter in the agent loop, undo of a message, Laravel facts, saved chats and notes. */
class FeaturesTest {

    @TempDir
    Path dir;

    /** A model that answers from a script; each step sees the messages exactly as they would be sent. */
    static final class ScriptClient extends ChatClient {
        final List<Function<List<Map<String, Object>>, Reply>> steps = new ArrayList<>();
        final List<List<Map<String, Object>>> seen = new ArrayList<>();
        final List<List<String>> chunks = new ArrayList<>();

        ScriptClient() {
            super("script", 30);
        }

        @Override
        public String endpoint() {
            return "script";
        }

        @Override
        protected Reply once(List<Map<String, Object>> messages, List<Map<String, Object>> tools, Stream stream) {
            seen.add(messages);
            int n = seen.size() - 1;
            Reply r = steps.get(n).apply(messages);
            if (n < chunks.size()) {
                for (String c : chunks.get(n)) {
                    stream.content(c);
                }
            }
            return r;
        }
    }

    static ChatClient.Reply call(String name, Object... args) {
        ChatClient.Reply r = new ChatClient.Reply();
        r.toolCalls.add(Json.obj("id", "c" + name + args.length, "function", Json.obj("name", name, "arguments",
                Json.obj(args))));
        return r;
    }

    static ChatClient.Reply text(String t) {
        ChatClient.Reply r = new ChatClient.Reply();
        r.content.append(t);
        return r;
    }

    static String sent(List<Map<String, Object>> messages) {
        return Json.write(messages);
    }

    Tools tools() throws IOException {
        Workspace ws = new Workspace(dir);
        Gate gate = new Gate(Gate.Mode.FULL_AUTO, c -> new Gate.Decision(true, false, ""));
        return new Tools(ws, () -> ProjectInfo.detect(ws.root(), ""), () -> null, Ide.NONE, gate);
    }

    @Test
    void privacyFilterScrubsWhatIsSentAndRestoresWhatComesBack() throws Exception {
        Files.createDirectories(dir.resolve("config"));
        Files.writeString(dir.resolve("config/clinic.php"),
                "<?php\nreturn [\n    'contact_email' => 'jane.doe@clinic-mail.org',\n    'name' => 'Clinic',\n];\n");
        Files.writeString(dir.resolve("patients.csv"), "name,dob\nJohn Smith,1980-02-03\n");
        ScriptClient c = new ScriptClient();
        String[] tokenSeen = {null};
        c.steps.add(m -> call("read_file", "path", "config/clinic.php"));
        c.steps.add(m -> {
            String s = sent(m);
            assertFalse(s.contains("jane.doe@clinic-mail.org"), "the real e-mail must not be sent");
            java.util.regex.Matcher t = java.util.regex.Pattern.compile("__EMAIL_\\d+__").matcher(s);
            assertTrue(t.find(), s);
            tokenSeen[0] = t.group();
            return call("edit_file", "path", "config/clinic.php", "old_text",
                    "    'contact_email' => '" + tokenSeen[0] + "',",
                    "new_text", "    'contact_email' => '" + tokenSeen[0] + "',\n    'reply_to' => '" + tokenSeen[0] + "',");
        });
        c.steps.add(m -> call("read_file", "path", "patients.csv"));
        c.steps.add(m -> {
            assertTrue(sent(m).contains("privacy filter"), "the data file is refused");
            assertFalse(sent(m).contains("John Smith"));
            return text("Done: reply_to is " + tokenSeen[0] + " now.");
        });
        c.chunks.add(List.of());
        c.chunks.add(List.of());
        c.chunks.add(List.of());
        c.chunks.add(List.of("Done: reply_to is __EMA", "IL_1", "__ now."));

        Agent a = new Agent(c, tools(), () -> "system", 10);
        a.setPrivacy(() -> true, List::of);
        StringBuilder shown = new StringBuilder();
        Agent.Stats st = a.send("Add a reply_to with the same address", new Agent.Listener() {
            @Override
            public void content(String t) {
                shown.append(t);
            }
        });
        String file = Files.readString(dir.resolve("config/clinic.php"));
        assertTrue(file.contains("'reply_to' => 'jane.doe@clinic-mail.org'"), file);
        assertEquals("Done: reply_to is jane.doe@clinic-mail.org now.", shown.toString());
        assertTrue(st.privacy.contains("e-mail"), st.privacy);
        // the history keeps the real values
        assertTrue(Json.write(a.history()).contains("jane.doe@clinic-mail.org"));
        assertNotNull(st.changes);
        assertEquals(List.of("config/clinic.php"), st.changes.paths());
    }

    @Test
    void privacyOffSendsTextAsItIs() throws Exception {
        Files.writeString(dir.resolve("a.php"), "<?php $m = 'jane.doe@clinic-mail.org';\n");
        ScriptClient c = new ScriptClient();
        c.steps.add(m -> call("read_file", "path", "a.php"));
        c.steps.add(m -> {
            assertTrue(sent(m).contains("jane.doe@clinic-mail.org"));
            return text("ok");
        });
        Agent a = new Agent(c, tools(), () -> "system", 10);
        Agent.Stats st = a.send("read it", new Agent.Listener() {
        });
        assertEquals("", st.privacy);
        assertNull(st.changes);
    }

    @Test
    void streamRestorerHoldsSplitPlaceholders() {
        PrivacyGuard.Vault v = new PrivacyGuard.Vault();
        PrivacyGuard.scrub("mail jane.doe@clinic-mail.org", v, List.of());
        Agent.StreamRestorer r = new Agent.StreamRestorer(v);
        StringBuilder b = new StringBuilder();
        for (String ch : new String[] {"to _", "_EMAIL", "_1_", "_ and snake_case_name done"}) {
            b.append(r.push(ch));
        }
        b.append(r.flush());
        assertEquals("to jane.doe@clinic-mail.org and snake_case_name done", b.toString());
    }

    @Test
    void undoPutsBackEveryChangeOfTheMessage() throws Exception {
        Tools t = tools();
        Files.writeString(dir.resolve("keep.php"), "<?php echo 1;\n");
        Files.writeString(dir.resolve("old.php"), "<?php echo 'old';\n");
        Files.writeString(dir.resolve("gone.php"), "<?php echo 'gone';\n");
        t.get("read_file").run(Json.obj("path", "keep.php"));
        t.journal().begin();
        t.get("write_file").run(Json.obj("path", "app/New/Thing.php", "content", "<?php class Thing {}\n"));
        t.get("edit_file").run(Json.obj("path", "keep.php", "old_text", "echo 1;", "new_text", "echo 2;"));
        t.get("move_file").run(Json.obj("from", "old.php", "to", "moved/old.php"));
        t.get("delete_file").run(Json.obj("path", "gone.php"));
        ChangeJournal.Turn turn = t.journal().end();
        assertNotNull(turn);
        assertTrue(turn.paths().containsAll(List.of("app/New/Thing.php", "keep.php", "old.php", "moved/old.php",
                "gone.php")), turn.paths().toString());
        ChangeJournal.UndoResult r = ChangeJournal.undo(turn, Ide.NONE);
        assertTrue(r.failed.isEmpty(), r.summary());
        assertEquals("<?php echo 1;\n", Files.readString(dir.resolve("keep.php")));
        assertTrue(Files.exists(dir.resolve("old.php")));
        assertFalse(Files.exists(dir.resolve("moved")), "created folder removed");
        assertEquals("<?php echo 'gone';\n", Files.readString(dir.resolve("gone.php")));
        assertFalse(Files.exists(dir.resolve("app")), "created file and folders removed");
        assertTrue(turn.undone);
    }

    @Test
    void undoSkipsFilesChangedAfterTheMessage() throws Exception {
        Tools t = tools();
        Files.writeString(dir.resolve("a.php"), "<?php echo 1;\n");
        t.get("read_file").run(Json.obj("path", "a.php"));
        t.journal().begin();
        t.get("edit_file").run(Json.obj("path", "a.php", "old_text", "echo 1;", "new_text", "echo 2;"));
        t.get("write_file").run(Json.obj("path", "b.php", "content", "<?php echo 'b';\n"));
        ChangeJournal.Turn turn = t.journal().end();
        Files.writeString(dir.resolve("a.php"), "<?php echo 3; // the developer\n");
        ChangeJournal.UndoResult r = ChangeJournal.undo(turn, Ide.NONE);
        assertEquals(List.of("a.php"), r.skipped);
        assertEquals("<?php echo 3; // the developer\n", Files.readString(dir.resolve("a.php")));
        assertFalse(Files.exists(dir.resolve("b.php")));
    }

    @Test
    void messageWithoutChangesHasNoTurn() throws IOException {
        Tools t = tools();
        t.journal().begin();
        assertNull(t.journal().end());
    }

    @Test
    void gitCheckpointBeforeTheFirstChangeLeavesTheFilesAlone() throws Exception {
        if (!Git.run(dir, List.of("--version"), 20).ok()) {
            return; // no git on this machine
        }
        Git.run(dir, List.of("init", "-q"), 30);
        Git.run(dir, List.of("config", "user.email", "test@invalid"), 30);
        Git.run(dir, List.of("config", "user.name", "Test"), 30);
        Files.writeString(dir.resolve("a.php"), "<?php echo 1;\n");
        Git.run(dir, List.of("add", "-A"), 30);
        assertTrue(Git.run(dir, List.of("commit", "-q", "-m", "first"), 30).ok());
        Files.writeString(dir.resolve("a.php"), "<?php echo 'mine';\n"); // uncommitted work of the developer

        Workspace ws = new Workspace(dir);
        Gate gate = new Gate(Gate.Mode.FULL_AUTO, c -> new Gate.Decision(true, false, ""));
        Tools t = new Tools(ws, () -> ProjectInfo.detect(ws.root(), ""), () -> null, Ide.NONE, gate);
        t.setJournal(new ChangeJournal(dir, () -> true));
        t.get("read_file").run(Json.obj("path", "a.php"));
        t.journal().begin();
        t.get("edit_file").run(Json.obj("path", "a.php", "old_text", "echo 'mine';", "new_text", "echo 'ai';"));
        ChangeJournal.Turn turn = t.journal().end();
        assertTrue(turn.checkpoint.startsWith("saved as git stash"), turn.checkpoint);
        String list = Git.run(dir, List.of("stash", "list"), 30).output;
        assertTrue(list.contains("AI Brain checkpoint"), list);
        assertEquals("<?php echo 'ai';\n", Files.readString(dir.resolve("a.php")));
        String saved = Git.run(dir, List.of("show", "stash@{0}:a.php"), 30).output;
        assertTrue(saved.contains("echo 'mine'"), saved);
    }

    @Test
    void laravelFactsFromMigrationsAndEnvNames() throws Exception {
        Path m = Files.createDirectories(dir.resolve("database/migrations"));
        Files.writeString(m.resolve("2024_01_01_000000_create_posts_table.php"), "<?php\nreturn new class {\n"
                + "public function up(): void {\n Schema::create('posts', function (Blueprint $table) {\n"
                + "  $table->id();\n  $table->string('title');\n  $table->text('body')->nullable();\n"
                + "  $table->timestamps();\n });\n}\npublic function down(): void { Schema::dropIfExists('posts'); }\n};\n");
        Files.writeString(m.resolve("2024_02_01_000000_add_slug_to_posts.php"), "<?php\nreturn new class {\n"
                + "public function up(): void {\n Schema::table('posts', function (Blueprint $table) {\n"
                + "  $table->string('slug')->unique();\n  $table->dropColumn('body');\n });\n}\n};\n");
        Files.writeString(dir.resolve(".env"), "APP_NAME=Demo\nDB_PASSWORD=very-secret-pw\n# comment\nMAIL_HOST=x\n");
        String f = LaravelFacts.facts(dir, true, true, "", 4000);
        assertTrue(f.contains("- posts: id, title string, created_at timestamp, updated_at timestamp, slug string"), f);
        assertTrue(f.contains("APP_NAME, DB_PASSWORD, MAIL_HOST"), f);
        assertFalse(f.contains("very-secret-pw"));
    }

    @Test
    void savedChatsAndProjectNotes() throws Exception {
        Path base = dir.resolve("userdir");
        Path project = Files.createDirectories(dir.resolve("shop"));
        ChatStore store = new ChatStore(base, project);
        assertTrue(store.list().isEmpty());
        List<Map<String, Object>> history = new ArrayList<>();
        history.add(Json.obj("role", "user", "content", "Add a categories table"));
        history.add(Json.obj("role", "assistant", "content", "Done", "tool_calls", List.of(Json.obj("id", "x",
                "function", Json.obj("name", "read_file", "arguments", Json.obj("path", "a.php"))))));
        store.save("20261211-1", ChatStore.title("Add a categories table"), "Ollama Cloud", 1,
                List.of(Json.obj("kind", "USER", "text", "Add a categories table")), history);
        List<ChatStore.Info> l = store.list();
        assertEquals(1, l.size());
        assertEquals("Add a categories table", l.get(0).title);
        Map<String, Object> doc = store.load(l.get(0).file);
        assertEquals(Json.write(history), Json.write(doc.get("history")));
        assertFalse(Files.exists(project.resolve("20261211-1.json")), "chats are not kept in the project");
        store.delete(l.get(0).file);
        assertTrue(store.list().isEmpty());

        assertEquals(List.of("Use Pest for tests", "Run npm run build after CSS changes"), ChatStore.rememberLines(
                "Done.\n\nREMEMBER: Use Pest for tests\n- **REMEMBER:** Run npm run build after CSS changes\n"));
        assertEquals("JRBRAIN.md", ChatStore.addNote(project, "", "Use Pest for tests"));
        ChatStore.addNote(project, "", "Use Pest for tests");
        String notes = Files.readString(project.resolve("JRBRAIN.md"), StandardCharsets.UTF_8);
        assertEquals(1, notes.split("Use Pest", -1).length - 1, notes);
        assertTrue(ProjectInfo.detect(project, "").memory.contains("Use Pest for tests"));
    }

    @Test
    void dataFilesAreHiddenOnlyWhenTheFilterIsOn() throws IOException {
        Files.writeString(dir.resolve("export.csv"), "a,b\n1,2\n");
        Tools t = tools();
        t.setHidden(p -> PrivacyGuard.isDataFile(t.ws.rel(p)));
        Workspace.ToolError e = org.junit.jupiter.api.Assertions.assertThrows(Workspace.ToolError.class,
                () -> t.get("read_file").run(Json.obj("path", "export.csv")));
        assertTrue(e.getMessage().contains("privacy filter"));
        t.setHidden(null);
        try {
            assertTrue(t.get("read_file").run(Json.obj("path", "export.csv")).contains("1,2"));
        } catch (Workspace.ToolError ex) {
            throw new AssertionError(ex);
        }
    }
}
