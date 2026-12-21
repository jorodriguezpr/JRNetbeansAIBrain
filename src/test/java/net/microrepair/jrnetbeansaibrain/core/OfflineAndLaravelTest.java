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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 0.5.0: offline helper, small contexts, Laravel log, test runner. */
class OfflineAndLaravelTest {

    @TempDir
    Path dir;

    private void file(String name, String text) throws Exception {
        Path p = dir.resolve(name);
        Files.createDirectories(p.getParent());
        Files.writeString(p, text, StandardCharsets.UTF_8);
    }

    private Tools tools() throws Exception {
        Workspace ws = new Workspace(dir);
        return new Tools(ws, () -> null, () -> null, Ide.NONE, new Gate(Gate.Mode.ASK, null));
    }

    // ---------------------------------------------------------------- Laravel log

    @Test
    void lastErrorWithoutPrivateValues() throws Exception {
        String root = dir.toAbsolutePath().toString();
        String esc = root.replace("\\", "\\\\");
        file("storage/logs/laravel.log", "[2026-12-01 10:00:00] local.ERROR: old one {\"exception\":\"[object] (Old(code: 0): x at "
                + esc + "\\\\a.php:1)\n[stacktrace]\n#0 {main}\n\"} \n"
                + "[2026-12-16 11:22:33] local.ERROR: SQLSTATE[42S22]: Column not found: 1054 Unknown column 'titel' in 'field "
                + "list' (Connection: mysql, SQL: insert into `patients` (`titel`, `email`) values (John Doe (Jr), john@x.com)) "
                + "{\"userId\":77,\"exception\":\"[object] (Illuminate\\\\Database\\\\QueryException(code: 42S22): SQLSTATE "
                + "john@x.com at " + esc + "\\\\vendor\\\\laravel\\\\framework\\\\Connection.php:829)\n[stacktrace]\n"
                + "#0 " + root + "\\vendor\\laravel\\framework\\Connection.php(783): Illuminate\\Connection->run('insert', Array)\n"
                + "#1 " + root + "\\app\\Http\\Controllers\\PatientController.php(31): App\\Models\\Patient::create('John Doe')\n"
                + "#2 {main}\n\"} \n[2026-12-16 11:23:00] local.INFO: later info\n");
        LaravelLog.Entry e = LaravelLog.lastError(dir);
        assertNotNull(e);
        String d = e.describe();
        assertEquals("Illuminate\\Database\\QueryException", e.exception);
        assertEquals("app/Http/Controllers/PatientController.php:31  App\\Models\\Patient::create()", e.frames.get(0));
        assertTrue(d.contains("Unknown column 'titel'"), d);
        assertTrue(d.contains("`titel`, `email`"), d);
        for (String secret : new String[] {"John", "Jr", "john@x.com", "77", "old one", "later info", root}) {
            assertFalse(d.contains(secret), secret + " in\n" + d);
        }
    }

    @Test
    void sqlValuesAreTakenOut() {
        String q = LaravelLog.redact("SQLSTATE[HY000]: x (Connection: mysql, SQL: select * from `users` where `email` = "
                + "ana@x.com and `users`.`id` = `posts`.`user_id` and `name` like %Ana Maria% and `id` in (5, 9) order by "
                + "`id` limit 1)");
        assertFalse(q.contains("ana@x.com") || q.contains("Ana") || q.contains("5, 9"), q);
        assertTrue(q.contains("`users`.`id` = `posts`.`user_id`"), q);
        String u = LaravelLog.redact("x (SQL: update `users` set `name` = Ana, B, `phone` = 787-555-1234 where `id` = 9)");
        assertFalse(u.contains("Ana") || u.contains("787") || u.contains("= 9"), u);
        assertFalse(LaravelLog.redact("Duplicate entry 'ana@x.com' for key 'users_email_unique'").contains("ana@"));
    }

    @Test
    void noLogNoError() throws Exception {
        assertNull(LaravelLog.lastError(dir));
        file("storage/logs/laravel.log", "[2026-12-16 11:23:00] local.INFO: fine\n");
        assertNull(LaravelLog.lastError(dir));
    }

    // ---------------------------------------------------------------- tests

    @Test
    void databaseRisk() throws Exception {
        file("tests/Feature/ATest.php", "<?php\nuse Illuminate\\Foundation\\Testing\\RefreshDatabase;\nclass ATest {\n}\n");
        file(".env", "DB_DATABASE=shop\n");
        assertEquals("", TestRunner.databaseRisk(dir), "an import alone resets nothing");
        file("tests/Feature/BTest.php", "<?php\nclass BTest {\n    use RefreshDatabase;\n}\n");
        file("phpunit.xml", "<phpunit><php><!-- <env name=\"DB_DATABASE\" value=\":memory:\"/> --></php></phpunit>");
        assertTrue(TestRunner.databaseRisk(dir).contains("erase"), "commented out");
        file("phpunit.xml", "<phpunit><php><env name=\"DB_DATABASE\" value=\"shop\"/></php></phpunit>");
        assertTrue(TestRunner.databaseRisk(dir).contains("same"));
        file("phpunit.xml", "<phpunit><php><env name=\"DB_DATABASE\" value=\":memory:\"/></php></phpunit>");
        assertEquals("", TestRunner.databaseRisk(dir));
        file("bootstrap/cache/config.php", "<?php return [];");
        assertTrue(TestRunner.databaseRisk(dir).contains("config:clear"));
    }

    @Test
    void testCommands() {
        for (String c : new String[] {"php artisan test", "vendor\\bin\\phpunit --filter X", "vendor/bin/pest", "composer test",
            "php artisan config:clear && php artisan test"}) {
            assertTrue(TestRunner.isTestCommand(c), c);
        }
        for (String c : new String[] {"php artisan make:test X", "composer require pestphp/pest-plugin", "php -l a.php"}) {
            assertFalse(TestRunner.isTestCommand(c), c);
        }
    }

    @Test
    void junitReport() {
        TestRunner.Report r = TestRunner.parse("<?xml version=\"1.0\"?><testsuites><testsuite><testcase name=\"ok\" class=\"A\"/>"
                + "<testcase name=\"skip\" class=\"A\"><skipped/></testcase><testcase name=\"bad\" class=\"Tests\\A\" file=\""
                + dir.resolve("tests/A.php") + "\" line=\"12\"><failure type=\"E\">Failed asserting 1 is 2.</failure></testcase>"
                + "</testsuite></testsuites>", dir);
        assertEquals(3, r.tests);
        assertEquals(1, r.skipped);
        assertFalse(r.passed());
        assertEquals("tests/A.php:12", r.failures.get(0).file);
        assertTrue(r.describe(5000).contains("Tests\\A::bad"));
        assertFalse(TestRunner.parse("<broken", dir).passed());
    }

    // ---------------------------------------------------------------- offline helper

    private static final String CONTROLLER = "<?php\n\nnamespace App\\Http\\Controllers;\n\nclass PostController extends Controller\n"
            + "{\n    /** The list. */\n    public function index()\n    {\n        $s = '}';\n        return view('posts.index');\n"
            + "    }\n\n    /**\n     * Save a post.\n     */\n    #[Pure]\n    public function store(Request $request)\n    {\n"
            + "        // a } in a comment\n        $x = \"{$request->title}\";\n        return $x;\n    }\n\n"
            + "    // " + "x".repeat(3600) + "\n}\n";

    private OfflineHelper.Request ask(String q, boolean edit, String file, int line) {
        OfflineHelper.Request r = new OfflineHelper.Request();
        r.question = q;
        r.edit = edit;
        r.file = file;
        r.line = line;
        return r;
    }

    private static int lineOf(String text, String part) {
        return text.substring(0, text.indexOf(part)).split("\n", -1).length;
    }

    @Test
    void methodAtTheCursorIsReplaced() throws Exception {
        file("app/Http/Controllers/PostController.php", CONTROLLER.replace("\n", "\r\n"));
        Tools t = tools();
        OfflineHelper h = new OfflineHelper(t);
        OfflineHelper.Prepared p = h.prepare(ask("validate the title", true, "app/Http/Controllers/PostController.php",
                lineOf(CONTROLLER, "$x = ")));
        assertEquals("store", p.target.function);
        assertTrue(p.target.code().startsWith("    /**\n     * Save a post."));
        assertTrue(p.target.code().endsWith("return $x;\n    }\n"), p.target.code());
        // the model wraps the method in the class, without the docblock and with less indentation
        List<String> notes = new ArrayList<>();
        List<OfflineHelper.Proposal> l = h.proposals(p, "Done.\n\n```php\n<?php\n\nclass PostController extends Controller\n{\n"
                + "public function store(Request $request)\n{\n    $request->validate(['title' => 'required']);\n    return 1;\n}\n}\n"
                + "```\n", notes);
        assertEquals(1, l.size(), notes.toString());
        String want = CONTROLLER.replace("        // a } in a comment\n        $x = \"{$request->title}\";\n        return $x;\n",
                "        $request->validate(['title' => 'required']);\n        return 1;\n");
        assertEquals(want, l.get(0).after);

        t.journal().begin();
        assertEquals(List.of("app/Http/Controllers/PostController.php"),
                h.apply(l, c -> new Gate.Decision(true, true, "")));
        ChangeJournal.Turn turn = t.journal().end();
        Path f = dir.resolve("app/Http/Controllers/PostController.php");
        assertEquals(want.replace("\n", "\r\n"), Files.readString(f));
        ChangeJournal.undo(turn, Ide.NONE);
        assertEquals(CONTROLLER.replace("\n", "\r\n"), Files.readString(f));
    }

    @Test
    void rejectedOrStaleChangesAreNotWritten() throws Exception {
        file("a.php", "<?php\necho 1;\n");
        OfflineHelper h = new OfflineHelper(tools());
        OfflineHelper.Prepared p = h.prepare(ask("print 2", true, "a.php", 1));
        List<OfflineHelper.Proposal> l = h.proposals(p, "```php\n<?php\necho 2;\n```", new ArrayList<>());
        assertTrue(h.apply(l, c -> new Gate.Decision(false, false, "")).isEmpty());
        assertEquals("<?php\necho 1;\n", Files.readString(dir.resolve("a.php")));
        file("a.php", "<?php\necho 3;\n");
        assertThrows(java.io.IOException.class, () -> h.apply(l, c -> new Gate.Decision(true, false, "")));
        assertEquals("<?php\necho 3;\n", Files.readString(dir.resolve("a.php")));
    }

    @Test
    void unsafeAnswersAreOnlyShown() throws Exception {
        file("app/Models/Post.php", "<?php\n\nnamespace App\\Models;\n\nclass Post\n{\n    public $a;\n}\n");
        file("app/Models/Tag.php", "<?php\n\nnamespace App\\Models;\n\nclass Tag\n{\n}\n");
        OfflineHelper h = new OfflineHelper(tools());
        OfflineHelper.Prepared p = h.prepare(ask("add a field", true, "app/Models/Post.php", 1));
        assertTrue(p.target.wholeFile);
        for (String answer : new String[] {
            "```php\n<?php\nnamespace App\\Models;\nclass Post\n{\n    // ... existing code\n    public $b;\n}\n```", // left out
            "```php\npublic $b;\n```", // a part of the file
            "File: app/Models/Tag.php\n```php\n<?php\nclass Tag {}\n```", // another file that exists
            "File: ../../x.php\n```php\n<?php\n```", // outside the project
            "File: .env\n```\nA=1\n```", "File: vendor/x/y.php\n```php\n<?php\n```"}) {
            List<String> notes = new ArrayList<>();
            assertTrue(h.proposals(p, answer, notes).isEmpty(), answer);
            assertEquals(1, notes.size(), answer);
        }
        List<OfflineHelper.Proposal> l = h.proposals(p, "```php\n<?php\n\nnamespace Tests\\Unit;\n\nclass PostTest extends TestCase\n"
                + "{\n}\n```", new ArrayList<>());
        assertEquals(1, l.size());
        assertTrue(l.get(0).create);
        assertEquals("tests/Unit/PostTest.php", h.prepare(ask("x", false, "", 0)) == null ? "" : new Workspace(dir).rel(l.get(0).path));
    }

    @Test
    void namedFileIsChangedWithoutOpeningIt() throws Exception {
        file("app/Models/Post.php", "<?php\n\nnamespace App\\Models;\n\nclass Post\n{\n    protected $fillable = ['title'];\n}\n");
        OfflineHelper h = new OfflineHelper(tools());
        OfflineHelper.Prepared p = h.prepare(ask("add body to fillable in app/Models/Post.php", true, "", 0));
        assertTrue(p.messages.get(0).get("content").toString().contains("(complete)"));
        List<String> notes = new ArrayList<>();
        List<OfflineHelper.Proposal> l = h.proposals(p, "Done.\n\nFile: app/Models/Post.php\n```php\n<?php\n\n"
                + "namespace App\\Models;\n\nclass Post\n{\n    protected $fillable = ['title', 'body'];\n}\n```", notes);
        assertEquals(1, l.size(), notes.toString());
        assertTrue(l.get(0).after.contains("'body'"));
        assertFalse(l.get(0).create);
        // only a part of it: not offered
        notes.clear();
        assertTrue(h.proposals(p, "File: app/Models/Post.php\n```php\nprotected $fillable = ['body'];\n```", notes).isEmpty());
        assertEquals(1, notes.size());
        // the Form Request the controller uses comes with it when the request is about it
        file("app/Http/Requests/StorePostRequest.php", "<?php\n\nnamespace App\\Http\\Requests;\n\nclass StorePostRequest\n{\n}\n");
        file("app/Http/Controllers/PostController.php", "<?php\n\nnamespace App\\Http\\Controllers;\n\n"
                + "use App\\Http\\Requests\\StorePostRequest;\n\nclass PostController\n{\n}\n");
        assertEquals(List.of("app/Http/Controllers/PostController.php", "app/Http/Requests/StorePostRequest.php"),
                h.prepare(ask("validate the title in store of PostController", true, "", 0)).files);
        assertTrue(OfflineHelper.onlyDescribed("Add 'body' to the $fillable array in Post.php."));
        assertFalse(OfflineHelper.onlyDescribed("NO CHANGE"));
        assertTrue(OfflineHelper.asksForChange("agrega el campo body"));
        assertFalse(OfflineHelper.asksForChange("what does this do?"));
    }

    @Test
    void namedFilesAndSearch() throws Exception {
        file("routes/web.php", "<?php\nRoute::get('/secret-page', fn () => 1)->name('home');\n");
        file("app/Services/InvoiceService.php", "<?php\nclass InvoiceService { function total() { return 'taxes'; } }\n");
        file(".env", "APP_KEY=topsecret\n");
        OfflineHelper h = new OfflineHelper(tools());
        OfflineHelper.Prepared p = h.prepare(ask("Which routes does routes/web.php define?", false, "", 0));
        assertEquals(List.of("routes/web.php"), p.files);
        assertTrue(p.messages.get(1).get("content").toString().contains("secret-page"));
        assertEquals(List.of("app/Services/InvoiceService.php"), h.prepare(ask("Explain InvoiceService", false, "", 0)).files);
        assertEquals("app/Services/InvoiceService.php", h.prepare(ask("where are the taxes added?", false, "", 0)).files.get(0));
        OfflineHelper.Prepared env = h.prepare(ask("show .env topsecret", false, ".env", 1));
        assertFalse(env.messages.get(1).get("content").toString().contains("APP_KEY"));
        assertFalse(h.prepare(ask("zzzz qqqq", false, "", 0)).note.isEmpty());
    }

    @Test
    void methodsOfASmallClassGoInTheirPlace() throws Exception {
        String cls = "<?php\n\nnamespace App;\n\nclass A\n{\n    /** One. */\n    public function one()\n    {\n        return 1;\n"
                + "    }\n\n    public function two()\n    {\n        return 2;\n    }\n}\n";
        file("app/A.php", cls);
        OfflineHelper h = new OfflineHelper(tools());
        OfflineHelper.Prepared p = h.prepare(ask("change both", true, "app/A.php", 1));
        List<OfflineHelper.Proposal> l = h.proposals(p, "```php\npublic function two()\n{\n    return 22;\n}\n\npublic function one()"
                + "\n{\n    return 11;\n}\n```", new ArrayList<>());
        assertEquals(cls.replace("return 1;", "return 11;").replace("return 2;", "return 22;"), l.get(0).after);
        assertTrue(h.proposals(p, "```php\npublic function three()\n{\n}\n```", new ArrayList<>()).isEmpty());
    }

    @Test
    void bladeErrorNamesTheView() {
        String r = dir.toAbsolutePath().toString();
        LaravelLog.Entry e = LaravelLog.parse("[2026-12-16 10:00:00] local.ERROR: Undefined variable $x (View: " + r
                + "\\resources\\views\\a.blade.php) {\"exception\":\"[object] (Illuminate\\\\View\\\\ViewException(code: 0): y at "
                + r.replace("\\", "\\\\") + "\\\\storage\\\\framework\\\\views\\\\f86.php:43)\n", dir);
        assertEquals("resources/views/a.blade.php", e.frames.get(0).replace('\\', '/'));
    }

    @Test
    void tooMuchCodeToEditIsRefused() throws Exception {
        file("big.php", "<?php\n" + "$a = 1;\n".repeat(4000));
        OfflineHelper h = new OfflineHelper(tools());
        assertThrows(Workspace.ToolError.class, () -> h.prepare(ask("fix", true, "big.php", 5)));
        assertNotNull(h.prepare(ask("explain", false, "big.php", 500)).target);
    }

    @Test
    void longViewIsChangedWithSearchReplace() throws Exception {
        StringBuilder v = new StringBuilder("<form method=\"POST\">\n    @csrf\n");
        for (int k = 0; k < 40; k++) {
            v.append("    <div class=\"mb-3\">\n        <label for=\"f").append(k).append("\">Field ").append(k)
                    .append("</label>\n        <input id=\"f").append(k).append("\" name=\"f").append(k)
                    .append("\" value=\"{{ old('f").append(k).append("') }}\">\n    </div>\n");
        }
        v.append("    <button>Save</button>\n</form>\n");
        String view = v.toString();
        assertTrue(view.length() > 4000);
        file("resources/views/inventories/_form.blade.php", view);
        OfflineHelper h = new OfflineHelper(tools());
        OfflineHelper.Prepared p = h.prepare(ask("add a notes textarea before the button", true,
                "resources/views/inventories/_form.blade.php", 3));
        assertTrue(p.bigContext());
        assertTrue(p.messages.get(0).get("content").toString().contains("SEARCH"));
        assertTrue(p.messages.get(1).get("content").toString().contains("Field 39"), "the whole file is given");
        String answer = "Added the notes field.\n```blade\n<<<<<<< SEARCH\n    <button>Save</button>\n=======\n"
                + "    <textarea name=\"notes\">{{ old('notes') }}</textarea>\n    <button>Save</button>\n>>>>>>> REPLACE\n```";
        assertFalse(OfflineHelper.onlyDescribed(answer.replace("```blade\n", "").replace("\n```", "")));
        assertNull(OfflineHelper.searchProblem(p, answer));
        List<String> notes = new ArrayList<>();
        List<OfflineHelper.Proposal> l = h.proposals(p, answer, notes);
        assertEquals(1, l.size(), notes.toString());
        assertTrue(l.get(0).after.contains("<textarea name=\"notes\">"));
        assertEquals(view.length(), l.get(0).before.length());
        // a SEARCH line that is not in the file: the problem, and nothing is offered
        String wrong = "<<<<<<< SEARCH\n<button type=\"submit\">Guardar</button>\n=======\nx\n>>>>>>> REPLACE";
        assertNotNull(OfflineHelper.searchProblem(p, wrong));
        notes.clear();
        assertTrue(h.proposals(p, wrong, notes).isEmpty());
        assertEquals(1, notes.size());
        // the way the 7B writes them: <SEARCH> ... <REPLACE> ... up to the fence, without the file's indentation
        String own = "```\n<SEARCH>\n<div class=\"mb-3\">\n    <label for=\"f39\">Field 39</label>\n"
                + "    <input id=\"f39\" name=\"f39\" value=\"{{ old('f39') }}\">\n</div>\n\n<REPLACE>\n"
                + "<div class=\"mb-3\">\n    <label for=\"f39\">Field 39</label>\n"
                + "    <input id=\"f39\" name=\"f39\" value=\"{{ old('f39') }}\">\n</div>\n\n<div class=\"mb-3\">\n"
                + "    <select name=\"status\"></select>\n</div>\n```";
        assertFalse(OfflineHelper.onlyDescribed(own));
        assertNull(OfflineHelper.searchProblem(p, own));
        notes.clear();
        l = h.proposals(p, own, notes);
        assertEquals(1, l.size(), notes.toString());
        assertTrue(l.get(0).after.contains("    </div>\n\n    <div class=\"mb-3\">\n        <select name=\"status\"></select>\n"
                + "    </div>\n    <button>Save</button>"), l.get(0).after);
        assertEquals("no blocks", OfflineHelper.searchBlocks("no blocks"));
        // "SEARCH:" and "REPLACE:" each with its own fenced block
        String fenced = "SEARCH:\n```blade\n    <button>Save</button>\n```\n\nREPLACE:\n```blade\n    <hr>\n"
                + "    <button>Save</button>\n```\n";
        assertNull(OfflineHelper.searchProblem(p, fenced));
        notes.clear();
        assertTrue(h.proposals(p, fenced, notes).get(0).after.contains("    <hr>\n    <button>Save</button>"), notes.toString());
    }

    // ---------------------------------------------------------------- small context

    @Test
    void conversationIsFittedWithoutTouchingTheHistory() {
        List<Map<String, Object>> all = new ArrayList<>();
        all.add(Json.obj("role", "system", "content", "S".repeat(1000)));
        for (int k = 0; k < 6; k++) {
            all.add(Json.obj("role", "user", "content", "question " + k));
            all.add(Json.obj("role", "assistant", "content", "", "tool_calls", List.of(Json.obj("id", "c" + k))));
            all.add(Json.obj("role", "tool", "tool_call_id", "c" + k, "content", "x".repeat(20000)));
            all.add(Json.obj("role", "assistant", "content", "a".repeat(3000)));
        }
        all.add(Json.obj("role", "user", "content", "the last question"));
        all.add(Json.obj("role", "assistant", "content", "", "tool_calls", List.of(Json.obj("id", "z"))));
        all.add(Json.obj("role", "tool", "tool_call_id", "z", "content", "y".repeat(24000)));
        Map<String, Object> firstTool = all.get(3);
        List<Map<String, Object>> list = new ArrayList<>(all);
        assertTrue(Agent.fit(list, 12000));
        long size = list.stream().mapToLong(m -> Json.write(m).length()).sum();
        assertTrue(size < 13000, "size " + size);
        assertEquals("system", list.get(0).get("role"));
        assertEquals("user", list.get(1).get("role"));
        assertTrue(list.stream().anyMatch(m -> "the last question".equals(m.get("content"))));
        assertEquals(20000, firstTool.get("content").toString().length(), "the history is complete");
        assertFalse(Agent.fit(new ArrayList<>(all.subList(0, 3)), 12000));
    }

    @Test
    void contextIsSentOnlyToLocalModelsAndStopWorksWhileWaiting() throws Exception {
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.setExecutor(Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r);
            t.setDaemon(true);
            return t;
        }));
        List<String> bodies = new java.util.concurrent.CopyOnWriteArrayList<>();
        s.createContext("/api/tags", x -> {
            byte[] b = "{\"models\":[{\"name\":\"a:7b\"},{\"name\":\"b:cloud\"},{\"name\":\"c\",\"remote_host\":\"h\"},{\"name\":\"nomic-embed-text\"}]}"
                    .getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(200, b.length);
            x.getResponseBody().write(b);
            x.close();
        });
        s.createContext("/api/chat", x -> {
            String body = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            bodies.add(body);
            if (body.contains("WAIT")) {
                try {
                    Thread.sleep(8000);
                } catch (InterruptedException ex) {
                    // end
                }
            }
            byte[] b = "{\"message\":{\"content\":\"hi\"},\"done\":true}\n".getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(200, b.length);
            x.getResponseBody().write(b);
            x.close();
        });
        s.start();
        String base = "http://127.0.0.1:" + s.getAddress().getPort();
        List<Map<String, Object>> msg = List.of(Json.obj("role", "user", "content", "x"));
        try {
            OllamaClient local = new OllamaClient(base, "", "a:7b", false, 0.2, 30).localLimits(8192, 100, "5m");
            assertEquals(List.of("a:7b"), local.listLocalModels());
            assertTrue(local.installed());
            assertEquals(8192, local.contextTokens());
            local.chat(msg, null, new ChatClient.Stream() { });
            assertTrue(bodies.get(0).contains("\"num_ctx\":8192") && bodies.get(0).contains("\"keep_alive\":\"5m\""), bodies.get(0));
            OllamaClient cloud = new OllamaClient(base, "", "b:cloud", false, 0.2, 30).localLimits(8192, 100, "5m");
            assertFalse(cloud.installed());
            assertEquals(0, cloud.contextTokens());
            cloud.chat(msg, null, new ChatClient.Stream() { });
            assertFalse(bodies.get(1).contains("num_ctx"), bodies.get(1));

            long start = System.currentTimeMillis();
            Thread stop = new Thread(() -> {
                try {
                    Thread.sleep(700);
                } catch (InterruptedException ex) {
                    return;
                }
                local.cancel();
            });
            stop.start();
            assertThrows(ChatClient.CancelledException.class, () -> local.chat(
                    List.of(Json.obj("role", "user", "content", "WAIT")), null, new ChatClient.Stream() { }));
            assertTrue(System.currentTimeMillis() - start < 4000, "Stop must not wait for the first byte");
        } finally {
            s.stop(0);
        }
        assertFalse(ChatClient.reachable(base, 1000));
        OllamaClient gone = new OllamaClient(base, "", "a:7b", false, 0.2, 30);
        java.io.IOException ex = assertThrows(ChatClient.UnreachableException.class, gone::listModels);
        assertTrue(ChatClient.isOutage(ex));
        assertTrue(ChatClient.isOutage(new ChatClient.ApiException(429, "")));
        assertFalse(ChatClient.isOutage(new ChatClient.ApiException(401, "")));
        assertFalse(ChatClient.isOutage(new ChatClient.CancelledException()));
        java.io.IOException dns = assertThrows(ChatClient.UnreachableException.class,
                new OllamaClient("https://no-such-host.invalid", "", "a", false, 0.2, 30)::listModels);
        assertTrue(dns.getMessage().contains("no-such-host.invalid"));
    }
}
