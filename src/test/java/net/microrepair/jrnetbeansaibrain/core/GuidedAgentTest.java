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

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 0.6.0: the guided agent for Laravel tasks and its knowledge cards. */
class GuidedAgentTest {

    @TempDir
    Path dir;

    private void file(String name, String text) throws Exception {
        Path p = dir.resolve(name);
        Files.createDirectories(p.getParent());
        Files.writeString(p, text, StandardCharsets.UTF_8);
    }

    private Tools tools() throws Exception {
        return new Tools(new Workspace(dir), () -> null, () -> null, Ide.NONE, new Gate(Gate.Mode.ASK, null));
    }

    private static final String MODEL = "<?php\n\nnamespace App\\Models;\n\nclass Task extends Model\n{\n"
            + "    protected $fillable = ['title'];\n\n    protected function casts(): array\n    {\n"
            + "        return [\n            'done' => 'boolean',\n        ];\n    }\n}\n";

    private void project() throws Exception {
        file("composer.json", "{\"require\":{\"laravel/framework\":\"^12.0\"}}");
        file("app/Models/Task.php", MODEL);
        file("database/migrations/2026_01_01_000000_create_tasks_table.php", "<?php\nSchema::create('tasks', function "
                + "(Blueprint $table) {\n    $table->id();\n    $table->string('title');\n});\n");
        file("resources/views/tasks/index.blade.php", "@foreach ($tasks as $task)\n<x-tasks.card :task=\"$task\" />\n"
                + "@endforeach\n@include('tasks.partials.footer')\n");
        file("resources/views/components/tasks/card.blade.php", "<p>{{ $task->title }}</p>\n");
        file("resources/views/tasks/partials/footer.blade.php", "<footer></footer>\n");
        file(".env", "APP_KEY=secret\n");
    }

    /** A model that answers from a list. */
    static final class Script extends ChatClient {
        final List<String> answers = new ArrayList<>();
        final List<List<Map<String, Object>>> seen = new ArrayList<>();

        Script(String... a) {
            super("script", 30);
            answers.addAll(List.of(a));
        }

        @Override
        public String endpoint() {
            return "script";
        }

        @Override
        protected Reply once(List<Map<String, Object>> messages, List<Map<String, Object>> tools, Stream stream)
                throws java.io.IOException {
            if (answers.isEmpty()) {
                throw new ApiException(404, "model not found");
            }
            seen.add(messages);
            Reply r = new Reply();
            r.content.append(answers.get(seen.size() - 1));
            return r;
        }
    }

    @Test
    void planIsCheckedAgainstTheProject() throws Exception {
        project();
        GuidedAgent g = new GuidedAgent(new Script(), tools(), null, null, List.of(), false);
        List<String> problems = new ArrayList<>();
        // a PHP namespace without escaping, a new migration, a file that exists marked "create", a missing file
        GuidedAgent.Plan p = g.parsePlan("Here:\n```json\n{\"summary\":\"Add priority\",\"steps\":["
                + "{\"action\":\"create\",\"file\":\"database/migrations/new_add_priority_to_tasks.php\",\"what\":\"use "
                + "Illuminate\\Support\\Facades\\Schema; add the column\"},"
                + "{\"action\":\"create\",\"file\":\"./app/Models/Task.php\",\"what\":\"fillable\"},"
                + "{\"action\":\"edit\",\"file\":\"app/Models/Task.php\",\"what\":\"and casts\"},"
                + "{\"action\":\"edit\",\"file\":\"tests/Feature/PriorityTest.php\",\"what\":\"a test\"}]}\n```", problems);
        assertEquals(List.of(), problems);
        assertEquals(3, p.steps.size());
        assertTrue(p.steps.get(0).file.matches("database/migrations/\\d{4}_\\d{2}_\\d{2}_\\d{6}_add_priority_to_tasks\\.php"),
                p.steps.get(0).file);
        assertTrue(p.steps.get(0).what.contains("Illuminate\\Support"));
        assertEquals("edit", p.steps.get(1).action);
        assertEquals("fillable and casts", p.steps.get(1).what);
        assertEquals("create", p.steps.get(2).action);

        problems.clear();
        g.parsePlan("{\"steps\":[{\"action\":\"edit\",\"file\":\"database/migrations/2026_01_01_000000_create_tasks_table.php\","
                + "\"what\":\"x\"},{\"action\":\"edit\",\"file\":\"app/Http/Controllers/Nope.php\",\"what\":\"x\"},"
                + "{\"action\":\"edit\",\"file\":\".env\",\"what\":\"x\"},{\"action\":\"edit\",\"file\":\"../x.php\","
                + "\"what\":\"x\"}]}", problems);
        assertEquals(4, problems.size(), problems.toString());
        assertTrue(problems.get(0).contains("new migration"));
        assertTrue(problems.get(1).contains("does not exist"));

        problems.clear();
        GuidedAgent.Plan q = g.parsePlan("{\"summary\":\"\",\"steps\":[],\"question\":\"Which table?\"}", problems);
        assertEquals(List.of(), problems);
        assertEquals("Which table?", q.question);
        problems.clear();
        g.parsePlan("I would add a column.", problems);
        assertEquals(1, problems.size());
    }

    @Test
    void searchReplaceAndWholeFiles() {
        List<String> problems = new ArrayList<>();
        String after = GuidedAgent.replaced(MODEL, "<<<<<<< SEARCH\n    protected $fillable = ['title'];\n=======\n"
                + "    protected $fillable = ['title', 'priority'];\n>>>>>>> REPLACE", problems);
        assertEquals(MODEL.replace("['title']", "['title', 'priority']"), after);
        // other indentation in the answer: found by the trimmed lines, written with the file's indentation
        after = GuidedAgent.replaced(MODEL, "<<<<<<< SEARCH\n'done' => 'boolean',\n=======\n'done' => 'boolean',\n"
                + "'priority' => 'string',\n>>>>>>> REPLACE", problems);
        assertEquals(List.of(), problems);
        assertTrue(after.contains("            'done' => 'boolean',\n            'priority' => 'string',\n"), after);
        assertNull(GuidedAgent.replaced(MODEL, "<<<<<<< SEARCH\nnot there\n=======\nx\n>>>>>>> REPLACE", problems));
        assertEquals(1, problems.size());

        Path f = Path.of("app/Models/Task.php");
        problems.clear();
        assertNull(GuidedAgent.wholeFile("```php\nprotected $fillable = [];\n```", MODEL, false, f, problems));
        assertNull(GuidedAgent.wholeFile("```php\n<?php\nclass Task\n{\n    // ...\n}\n```", MODEL, false, f, problems));
        assertNull(GuidedAgent.wholeFile("No code.", MODEL, false, f, problems));
        assertEquals(3, problems.size());
        assertNotNull(GuidedAgent.wholeFile("File: app/Models/Task.php\n```php\n" + MODEL + "```", MODEL, false, f,
                problems));

        // "+" copied from a diff is removed from new lines; a "-" line is refused
        problems.clear();
        String marked = GuidedAgent.diffMarkers(MODEL, MODEL.replace("            'done' => 'boolean',\n",
                "            'done' => 'boolean',\n+             'priority' => 'string',\n"), problems);
        assertTrue(marked.contains("\n            'priority' => 'string',\n"), marked);
        assertNull(GuidedAgent.diffMarkers(MODEL, MODEL.replace("    protected $fillable", "-     protected $x = 1;\n"
                + "    protected $fillable"), problems));
        assertEquals(1, problems.size());

        var parts = GuidedAgent.perFile("File: app/A.php\n<<<<<<< SEARCH\na\n=======\nb\n>>>>>>> REPLACE\n"
                + "**File: `tests/T.php`**\n<<<<<<< SEARCH\nc\n=======\nd\n>>>>>>> REPLACE\nFile: vendor/x.php\nz",
                List.of("app/A.php", "tests/T.php"));
        assertEquals(List.of("app/A.php", "tests/T.php"), new ArrayList<>(parts.keySet()));
    }

    @Test
    void fileListShowsTheComponentsOfViewsAndNoSecrets() throws Exception {
        project();
        GuidedAgent g = new GuidedAgent(new Script(), tools(), null, null, List.of(), false);
        String list = g.fileList();
        assertTrue(list.contains("resources/views/tasks/index.blade.php  (uses: "
                + "resources/views/components/tasks/card.blade.php, resources/views/tasks/partials/footer.blade.php)"),
                list);
        assertTrue(list.contains("app/Models/Task.php"));
        assertFalse(list.contains(".env"));
    }

    @Test
    void wholeTaskWithAFixedAnswerAndUndo() throws Exception {
        project();
        Tools t = tools();
        Script s = new Script(
                "{\"summary\":\"Add priority\",\"steps\":[{\"action\":\"edit\",\"file\":\"app/Models/Task.php\","
                + "\"what\":\"add priority to fillable\"},{\"action\":\"edit\",\"file\":"
                + "\"resources/views/components/tasks/card.blade.php\",\"what\":\"show the priority\"}]}",
                // step 1: first a part of the file (refused), then the fixed answer
                "```php\nprotected $fillable = ['title', 'priority'];\n```",
                "File: app/Models/Task.php\n```php\n" + MODEL.replace("['title']", "['title', 'priority']") + "```",
                // step 2: a Blade error, then fixed
                "```blade\n<p>{{ $task->title }}</p>\n@if ($task->priority)\n<p>{{ $task->priority }}</p>\n```",
                "```blade\n<p>{{ $task->title }}</p>\n@if ($task->priority)\n<p>{{ $task->priority }}</p>\n@endif\n```");
        GuidedAgent g = new GuidedAgent(s, t, ProjectInfo.detect(dir, ""), null, List.of(), true);
        List<String> asked = new ArrayList<>();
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
                asked.add(c.title());
                return new Gate.Decision(true, false, "");
            }
        });
        assertEquals(List.of("Edit app/Models/Task.php", "Edit resources/views/components/tasks/card.blade.php"), asked);
        assertEquals(5, r.calls);
        assertEquals("done", r.plan.steps.get(0).state);
        assertEquals("done", r.plan.steps.get(1).state);
        assertTrue(Files.readString(dir.resolve("app/Models/Task.php")).contains("'priority'"));
        assertTrue(Files.readString(dir.resolve("resources/views/components/tasks/card.blade.php")).contains("@endif"));
        // the second step was told what the first changed, and the retry got the problem
        String step2 = String.valueOf(s.seen.get(3).get(1).get("content"));
        assertTrue(step2.contains("# Changes already made in this task") && step2.contains("'priority'"), step2);
        assertTrue(String.valueOf(s.seen.get(2).get(3).get("content")).startsWith("Problems:"));
        // .env never went to the model
        s.seen.forEach(m -> assertFalse(m.toString().contains("APP_KEY=secret")));
        ChangeJournal.undo(r.turn, Ide.NONE);
        assertEquals(MODEL, Files.readString(dir.resolve("app/Models/Task.php")));
    }

    @Test
    void theFallbackModelContinuesWhenTheFirstFails() throws Exception {
        project();
        Script first = new Script(); // does not answer
        Script second = new Script("{\"summary\":\"x\",\"steps\":[{\"action\":\"edit\",\"file\":"
                + "\"app/Models/Task.php\",\"what\":\"add priority to fillable\"}]}",
                "File: app/Models/Task.php\n```php\n" + MODEL.replace("['title']", "['title', 'priority']") + "```");
        GuidedAgent g = new GuidedAgent(first, tools(), null, null, List.of(), false);
        g.setFallback(second);
        List<String> notes = new ArrayList<>();
        GuidedAgent.Result r = g.run("add priority", new GuidedAgent.Listener() {
            @Override
            public void status(String text) {
            }

            @Override
            public void note(String text) {
                notes.add(text);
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
        assertEquals(List.of("app/Models/Task.php"), r.changed);
        assertEquals("script", r.model);
        assertEquals(1, notes.size());
        assertTrue(notes.get(0).contains("did not answer"), notes.get(0));
        assertTrue(Files.readString(dir.resolve("app/Models/Task.php")).contains("'priority'"));
    }

    @Test
    void knowledgeCardsAndProjectRules() throws Exception {
        file(".jrbrain/knowledge/ours.md", "## Our validation | tags: validation, request\nAlways use arrays of rules.\n");
        Knowledge k = Knowledge.load(dir);
        assertTrue(k.cards().size() > 15);
        List<Knowledge.Card> v = k.find("add a validation rule to the store request", 3, 8000);
        assertEquals("Our validation", v.get(0).title);
        assertTrue(v.stream().anyMatch(c -> c.title.equals("Form Request validation")));
        assertTrue(Knowledge.text(v).contains("(rule of this project)"));
        assertEquals("Add a column to an existing table",
                k.find("add a column to the tasks table with a migration", 1, 8000).get(0).title);
        // a fence with "## " inside a card does not start a new card
        assertEquals(1, Knowledge.parse("## A | tags: x\n```\n## not a card\n```\n", false).size());
    }

    @Test
    void defaultedColumnRuleUsesSometimes() throws Exception {
        file("database/migrations/2026_01_01_000000_create_tasks_table.php", "<?php\n"
                + "$table->string('title');\n$table->date('due_date')->nullable();\n");
        file("database/migrations/2026_12_17_000000_add_priority.php", "<?php\n"
                + "$table->string('priority', 10)->default('normal')->after('title');\n"
                + "$table->dropColumn('priority');\n");
        java.util.Set<String> cols = GuidedAgent.defaultedColumns(dir);
        assertEquals(java.util.Set.of("priority"), cols);

        String before = "<?php\nreturn [\n    'title' => ['required'],\n    'due_date' => ['nullable', 'date'],\n];\n";
        String after = "<?php\nreturn [\n    'title' => ['required'],\n    'due_date' => ['nullable', 'date'],\n"
                + "    'priority' => ['nullable', Rule::in(['low', 'normal', 'high'])],\n"
                + "    'other' => 'nullable|string',\n];\n";
        List<String> notes = new ArrayList<>();
        String fixed = GuidedAgent.defaultedRules(cols, before, after, notes, "app/Http/Requests/StoreTaskRequest.php");
        assertTrue(fixed.contains("'priority' => ['sometimes', Rule::in("), fixed);
        assertTrue(fixed.contains("'due_date' => ['nullable', 'date']"), "a nullable column keeps nullable");
        assertTrue(fixed.contains("'other' => 'nullable|string'"), "a column without a default is left alone");
        assertEquals(1, notes.size());
        // the pipe form
        assertTrue(GuidedAgent.defaultedRules(cols, "", "'priority' => 'nullable|in:low,normal,high',", notes, "x")
                .contains("'sometimes|in:low,normal,high'"));
        // a rule that was already in the file is not touched
        String same = "'priority' => ['nullable'],";
        assertEquals(same, GuidedAgent.defaultedRules(cols, same, same, notes, "x"));
    }
}
