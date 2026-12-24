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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import net.microrepair.jrnetbeansaibrain.core.Json;
import net.microrepair.jrnetbeansaibrain.core.ProjectInfo;
import net.microrepair.jrnetbeansaibrain.core.expert.Change;
import net.microrepair.jrnetbeansaibrain.core.expert.LaravelProfile;
import net.microrepair.jrnetbeansaibrain.core.expert.TestProject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 0.6.0: the visual builder's design, Blade, files and words (no AI unless a fake one is given). */
class BuilderTest {

    @TempDir
    Path dir;

    private LaravelProfile profile(boolean bootstrap) throws Exception {
        TestProject t = new TestProject(dir).laravel(11);
        if (bootstrap) {
            t.file("package.json", "{\"devDependencies\": {\"bootstrap\": \"^5.3\", \"vite\": \"^6\"}}");
        }
        return LaravelProfile.of(dir, ProjectInfo.detect(dir, ""));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> design(String json) {
        return (Map<String, Object>) Json.parse(json);
    }

    private static final String SAMPLE = "{\"title\": \"Customer intake\", \"items\": [{\"type\": \"form\", \"children\": ["
            + "{\"type\": \"row\", \"children\": [{\"type\": \"col\", \"span\": 6, \"children\": ["
            + "{\"type\": \"text\", \"label\": \"First name\", \"required\": true, \"maxlength\": 50}]},"
            + "{\"type\": \"col\", \"span\": 6, \"children\": [{\"type\": \"email\", \"label\": \"Email\"}]}]},"
            + "{\"type\": \"select\", \"label\": \"Status\", \"options\": [\"Active\", {\"value\": \"off\", \"label\": \"Inactive\"}]},"
            + "{\"type\": \"select\", \"name\": \"category_id\", \"label\": \"Category\", \"source\": {\"model\": \"Category\"}},"
            + "{\"type\": \"checkboxes\", \"label\": \"Interests\", \"options\": [\"Sports\", \"Music\"]},"
            + "{\"type\": \"checkbox\", \"label\": \"I agree\", \"required\": true},"
            + "{\"type\": \"notes\", \"label\": \"Notes\"},"
            + "{\"type\": \"file\", \"label\": \"Photo\", \"accept\": \"image/*\"},"
            + "{\"type\": \"submit\", \"text\": \"Send\"}]},"
            + "{\"type\": \"table\", \"title\": \"Latest\", \"model\": \"Category\", \"columns\": [\"name\"]}]}";

    @Test
    void normalizeFixesTheStructure() {
        Map<String, Object> d = design("{\"items\": [{\"type\": \"col\", \"children\": [{\"type\": \"text\"}]},"
                + "{\"type\": \"row\", \"children\": [{\"type\": \"email\", \"label\": \"Mail\"}]},"
                + "{\"type\": \"form\", \"children\": [{\"type\": \"form\", \"children\": [{\"type\": \"text\"}]}]},"
                + "{\"type\": \"marquee\"}, {\"type\": \"tab\", \"title\": \"Lost\"}]}");
        List<String> w = Design.normalize(d);
        List<Map<String, Object>> items = Design.children(d);
        assertEquals("row", Design.type(items.get(0)), "a column outside a row gets a row");
        Map<String, Object> wrapped = Design.children(items.get(1)).get(0);
        assertEquals("col", Design.type(wrapped), "a field directly in a row gets a column");
        assertEquals("email", Design.type(Design.children(wrapped).get(0)));
        assertEquals("card", Design.type(Design.children(items.get(2)).get(0)), "no form inside a form");
        assertEquals("card", Design.type(items.get(3)), "a tab outside tabs becomes a card");
        assertTrue(w.stream().anyMatch(x -> x.contains("marquee")));
        List<String> names = new ArrayList<>();
        Design.fields(d).forEach(f -> names.add(Json.str(f, "name", "")));
        assertEquals(List.of("field", "mail", "field"), names, "names from the labels, unique within each form");
        assertEquals("new-page", Json.str(d, "name", ""));
        assertEquals("pages.new-page", Json.str(d, "view", ""));
        assertEquals("NewPageController", Json.str(d, "controller", ""));
        for (Map<String, Object> n : Design.all(d)) {
            assertFalse(Json.str(n, "id", "").isEmpty());
        }
    }

    @Test
    void bladeForTailwindAndBootstrap() throws Exception {
        LaravelProfile p = profile(false);
        Map<String, Object> d = design(SAMPLE);
        Design.normalize(d);
        BladeWriter bw = new BladeWriter(p);
        String blade = bw.page(d);
        assertEquals("customer-intake", BladeWriter.madeBy(blade));
        assertTrue(blade.contains("@extends('layouts.app')"), blade);
        assertTrue(blade.contains("action=\"{{ route('customer-intake.store') }}\" enctype=\"multipart/form-data\""), blade);
        assertTrue(blade.contains("@csrf"));
        assertTrue(blade.contains("md:grid-cols-12") && blade.contains("md:col-span-6"), blade);
        assertTrue(blade.contains("value=\"{{ old('first_name') }}\""), blade);
        assertTrue(blade.contains("required maxlength=\"50\""), blade);
        assertTrue(blade.contains("@foreach ($categoryOptions as $value => $text)"), blade);
        assertTrue(blade.contains("@selected(old('status') == 'active')"), blade);
        assertTrue(blade.contains("name=\"interests[]\" value=\"sports\""), blade);
        assertTrue(blade.contains("<input type=\"hidden\" name=\"i_agree\" value=\"0\">"), blade);
        assertTrue(blade.contains("@forelse ($categoryRows as $row)") && blade.contains("{{ $categoryRows->links() }}"));
        assertEquals("Category::query()->orderBy('name')->pluck('name', 'id')", bw.data().get("categoryOptions")[0]);
        assertFalse(blade.contains("@if (session("), "the layout shows the message already");

        LaravelProfile b = profile(true);
        String bs = new BladeWriter(b).page(d);
        assertTrue(bs.contains("class=\"row\"") && bs.contains("col-md-6") && bs.contains("form-select"), bs);
        assertTrue(bs.contains("btn btn-primary"));
    }

    @Test
    void textIsEscapedForBlade() throws Exception {
        LaravelProfile p = profile(false);
        Map<String, Object> d = design("{\"items\": [{\"type\": \"paragraph\", \"text\": \"Use {{ x }} and @if <b>\"},"
                + "{\"type\": \"heading\", \"text\": \"Write to a@b.com\"}]}");
        Design.normalize(d);
        String blade = new BladeWriter(p).body(d);
        assertTrue(blade.contains("Use @{{ x }} and @@if &lt;b&gt;"), blade);
        assertTrue(blade.contains("Write to a@b.com"), blade);
    }

    @Test
    void buildMakesTheFilesForReview() throws Exception {
        LaravelProfile p = profile(false);
        Map<String, Object> d = design(SAMPLE);
        PageWriter.Result r = new PageWriter(p).build(d, "");
        assertFalse(r.blocked, r.message);
        List<String> paths = new ArrayList<>();
        r.changes.forEach(c -> paths.add(c.path));
        assertTrue(paths.contains("resources/builder/customer-intake.json"), paths.toString());
        assertTrue(paths.contains("resources/views/pages/customer-intake.blade.php"), paths.toString());
        assertTrue(paths.contains("app/Http/Controllers/CustomerIntakeController.php"), paths.toString());
        assertTrue(paths.contains("routes/web.php"), paths.toString());
        String ctl = text(r, "app/Http/Controllers/CustomerIntakeController.php");
        assertTrue(ctl.contains("'first_name' => ['required', 'string', 'max:50'],"), ctl);
        assertTrue(ctl.contains("'status' => ['nullable', Rule::in(['active', 'off'])],"), ctl);
        assertTrue(ctl.contains("'category_id' => ['nullable', 'exists:categories,id'],"), ctl);
        assertTrue(ctl.contains("'interests' => ['nullable', 'array'],") && ctl.contains("'interests.*' => [Rule::in("), ctl);
        assertTrue(ctl.contains("'i_agree' => ['accepted', 'boolean'],"), ctl);
        assertTrue(ctl.contains("use Illuminate\\Validation\\Rule;") && ctl.contains("use App\\Models\\Category;"), ctl);
        assertTrue(ctl.contains("'categoryOptions' => Category::query()"), ctl);
        assertTrue(ctl.contains("$request->file('photo')->store('uploads', 'public')"), ctl);
        assertTrue(ctl.contains("// Save $data here"), "save = none: the developer adds the saving");
        assertTrue(ctl.contains("->with('status', 'Saved.');"), "the message key the layout shows");
        String routes = text(r, "routes/web.php");
        assertTrue(routes.contains("Route::get('/pages/customer-intake', [CustomerIntakeController::class, 'show'])"
                + "->name('customer-intake');"), routes);
        assertTrue(routes.contains("->name('customer-intake.store');"), routes);
        assertTrue(routes.contains("use App\\Http\\Controllers\\CustomerIntakeController;"), routes);

        // built again after applying: the routes block is replaced, not added twice
        new TestProject(dir).file("routes/web.php", routes).file("app/Http/Controllers/CustomerIntakeController.php", ctl)
                .file("resources/views/pages/customer-intake.blade.php", text(r,
                        "resources/views/pages/customer-intake.blade.php"));
        Map<String, Object> d2 = design(SAMPLE);
        d2.put("route", "/intake");
        PageWriter.Result r2 = new PageWriter(LaravelProfile.of(dir, ProjectInfo.detect(dir, ""))).build(d2, "");
        assertFalse(r2.blocked, r2.message);
        String routes2 = text(r2, "routes/web.php");
        assertEquals(1, routes2.split("// Visual Builder: customer-intake", -1).length - 1, routes2);
        assertTrue(routes2.contains("Route::get('/intake'") && !routes2.contains("'/pages/customer-intake'"), routes2);
    }

    @Test
    void handWrittenFilesAreNeverReplaced() throws Exception {
        LaravelProfile p = profile(false);
        new TestProject(dir).file("resources/views/pages/customer-intake.blade.php", "<h1>Mine</h1>\n");
        PageWriter.Result r = new PageWriter(LaravelProfile.of(dir, ProjectInfo.detect(dir, ""))).build(design(SAMPLE), "");
        assertTrue(r.blocked);
        assertTrue(r.message.contains("not made with the Visual Builder"), r.message);
        assertNotNull(p);
    }

    @Test
    void saveInANewTableMakesMigrationAndModel() throws Exception {
        LaravelProfile p = profile(false);
        Map<String, Object> d = design(SAMPLE);
        d.put("save", "new");
        d.put("model", "Customer");
        PageWriter.Result r = new PageWriter(p).at(LocalDateTime.of(2026, 12, 22, 10, 0)).build(d, "");
        String mig = text(r, "database/migrations/2026_12_22_100000_create_customers_table.php");
        assertTrue(mig.contains("$table->string('first_name');"), mig);
        assertTrue(mig.contains("$table->foreignId('category_id')"), mig);
        assertTrue(mig.contains("$table->json('interests')"), mig);
        assertTrue(mig.contains("$table->boolean('i_agree')"), mig);
        String model = text(r, "app/Models/Customer.php");
        assertTrue(model.contains("'interests' => 'array'"), model);
        String ctl = text(r, "app/Http/Controllers/CustomerIntakeController.php");
        assertTrue(ctl.contains("Customer::create($data);") && ctl.contains("use App\\Models\\Customer;"), ctl);
        assertTrue(r.notes.stream().anyMatch(n -> n.contains("php artisan migrate")));
    }

    @Test
    void wordsByRulesWithoutAi() throws Exception {
        LaravelProfile p = profile(false);
        BuilderAssistant a = new BuilderAssistant(p, null);
        BuilderAssistant.Answer made = a.describe("a customer registration form with name, email, phone, birth date, notes");
        assertNotNull(made.design, made.message);
        assertFalse(made.usedAi);
        List<String> types = new ArrayList<>();
        Design.fields(made.design).forEach(f -> types.add(Design.type(f) + ":" + Json.str(f, "name", "")));
        assertEquals(List.of("text:name", "email:email", "tel:phone", "date:birth_date", "notes:notes"), types);
        assertEquals("Customer", Json.str(made.design, "model", ""));

        BuilderAssistant.Answer c = a.change(made.design, "add city, zip code; remove phone; make email required; "
                + "rename name to Full name");
        assertNotNull(c.design, c.message);
        List<String> names = new ArrayList<>();
        Design.fields(c.design).forEach(f -> names.add(Json.str(f, "name", "")));
        assertEquals(List.of("name", "email", "birth_date", "notes", "city", "zip_code"), names);
        assertTrue(Json.bool(BuilderAssistant.find(c.design, "email"), "required", false));
        assertEquals("Full name", Json.str(BuilderAssistant.find(c.design, "name"), "label", ""));
        assertEquals("submit", Design.type(Design.children(Design.forms(c.design).get(0))
                .get(Design.children(Design.forms(c.design).get(0)).size() - 1)), "new fields go before the button");

        BuilderAssistant.Answer cols = a.change(c.design, "three columns");
        assertNotNull(cols.design, cols.message);
        long rows = Design.children(Design.forms(cols.design).get(0)).stream().filter(n -> Design.type(n).equals("row"))
                .count();
        assertTrue(rows >= 1, cols.message);

        BuilderAssistant.Answer none = a.change(c.design, "put the address in a second tab with a map");
        assertNull(none.design);
        assertTrue(none.message.contains("The AI is off"), none.message);
    }

    @Test
    void theAiOnlyWhenTheRulesCannot() throws Exception {
        LaravelProfile p = profile(false);
        AtomicInteger asked = new AtomicInteger();
        BuilderAssistant a = new BuilderAssistant(p, msgs -> {
            asked.incrementAndGet();
            return "Here it is:\n```json\n{\"title\": \"Address\", \"items\": [{\"type\": \"tabs\", \"children\": ["
                    + "{\"type\": \"tab\", \"title\": \"Main\", \"children\": [{\"type\": \"text\", \"label\": \"Street\"}]}]},"
                    + "{\"type\": \"blink\"}]}\n```";
        });
        BuilderAssistant.Answer rule = a.describe("a supplier form with name, email");
        assertFalse(rule.usedAi);
        assertEquals(0, asked.get(), "a list of fields needs no AI");
        BuilderAssistant.Answer ai = a.change(rule.design, "put everything in tabs");
        assertTrue(ai.usedAi);
        assertEquals(1, asked.get());
        assertNotNull(ai.design);
        assertEquals(rule.design.get("name"), ai.design.get("name"), "the page keeps its name");
        assertTrue(ai.warnings.stream().anyMatch(w -> w.contains("blink")), "unknown parts are left out");
    }

    @Test
    void serverNeedsTheToken() throws Exception {
        profile(false);
        List<List<Change>> reviewed = new ArrayList<>();
        BuilderServer s = new BuilderServer(dir, new BuilderServer.Host() {
            @Override
            public net.microrepair.jrnetbeansaibrain.core.expert.LaravelExpert.Ai ai() {
                return null;
            }

            @Override
            public void review(Path root, String message, List<String> notes, List<Change> changes) {
                reviewed.add(changes);
            }

            @Override
            public void written(Path root, String message, net.microrepair.jrnetbeansaibrain.core.ChangeJournal.Turn t) {
            }

            @Override
            public String php() {
                return "php";
            }

            @Override
            public Path schemaCache() {
                return dir.resolve("cache");
            }
        });
        s.start();
        try {
            String base = "http://127.0.0.1:" + s.port();
            assertEquals(403, status(base + "/", null, null));
            assertEquals(200, status(s.url(""), null, null));
            assertEquals(403, status(base + "/api/state", "{}", "wrong"));
            assertEquals(200, status(base + "/api/state", "{}", s.token()));
            Map<String, Object> st = s.api("state", Json.obj());
            assertEquals(List.of("Category"), st.get("models"));
            Map<String, Object> pv = s.api("preview", Json.obj("design", design(SAMPLE)));
            assertTrue(Json.write(pv.get("files")).contains("@csrf"), Json.write(pv));
            s.api("build", Json.obj("design", design(SAMPLE)));
            assertEquals(1, reviewed.size());
            Map<String, Object> live = s.api("live", Json.obj("design", design(SAMPLE), "on", true));
            assertEquals("resources/views/pages/customer-intake.blade.php", live.get("written"));
            assertTrue(java.nio.file.Files.isRegularFile(dir.resolve("resources/views/pages/customer-intake.blade.php")));
            assertNotNull(s.finishLive(), "the live view can be undone");
        } finally {
            s.stop();
        }
    }

    @Test
    void everyPartInEveryCssIsBalanced() throws Exception {
        LaravelProfile p = profile(false);
        StringBuilder parts = new StringBuilder();
        for (String t : Design.FIELDS) {
            parts.append("{\"type\": \"").append(t).append("\", \"label\": \"").append(t).append(" field\", "
                    + "\"required\": true, \"options\": [\"One\", \"Two\"], \"help\": \"Help\"},");
        }
        parts.append("{\"type\": \"select\", \"name\": \"category_id\", \"source\": {\"model\": \"Category\"}},");
        parts.append("{\"type\": \"radio\", \"name\": \"kind_id\", \"source\": {\"model\": \"Category\"}},");
        parts.append("{\"type\": \"card\", \"title\": \"Card\", \"children\": [{\"type\": \"text\", \"label\": \"In card\"}]},");
        parts.append("{\"type\": \"tabs\", \"children\": [{\"type\": \"tab\", \"title\": \"A\", \"children\": ["
                + "{\"type\": \"row\", \"children\": [{\"type\": \"col\", \"span\": 4, \"children\": [{\"type\": \"text\"}]}]}]},"
                + "{\"type\": \"tab\", \"title\": \"B\", \"children\": [{\"type\": \"alert\", \"text\": \"Hi\"}]}]},");
        parts.append("{\"type\": \"heading\", \"text\": \"H\"}, {\"type\": \"paragraph\", \"text\": \"P\"},"
                + "{\"type\": \"divider\"}, {\"type\": \"submit\"}, {\"type\": \"button\", \"text\": \"Back\", \"route\": \"home\"},"
                + "{\"type\": \"button\", \"text\": \"Clear\", \"action\": \"reset\"}");
        String json = "{\"title\": \"All\", \"items\": [{\"type\": \"form\", \"children\": [" + parts + "]},"
                + "{\"type\": \"form\", \"children\": [{\"type\": \"email\", \"name\": \"subscribe\"}, {\"type\": \"submit\"}]},"
                + "{\"type\": \"table\", \"model\": \"Category\", \"columns\": [\"name\"]},"
                + "{\"type\": \"table\", \"columns\": [\"a\", \"b\"], \"rows\": [[\"1\", \"2\"]]}]}";
        org.junit.jupiter.api.Assertions.assertThrows(AssertionError.class, () -> assertBalanced("<div>@if ($x)</div>\n"
                + "@endif\n", "check"));
        org.junit.jupiter.api.Assertions.assertThrows(AssertionError.class, () -> assertBalanced("<form><div></form>", "check"));
        assertBalanced("@forelse ($a as $b)\n<tr><td>1</td></tr>\n@empty\n<tr></tr>\n@endforelse\n", "check");
        for (String css : new String[] {"tailwind", "bootstrap", "plain"}) {
            Map<String, Object> d = design(json);
            List<String> w = Design.normalize(d);
            String blade = new BladeWriter(p, css).page(d);
            assertBalanced(blade, css);
            assertTrue(blade.contains("route('all.store2')"), "the second form has its own handler");
            PageWriter.Result r = new PageWriter(p).build(design(json), css);
            String ctl = text(r, "app/Http/Controllers/AllController.php");
            assertTrue(ctl.contains("public function store2(Request $request)"), ctl);
            assertTrue(w.isEmpty() || w.stream().noneMatch(x -> x.contains("not known")), w.toString());
        }
    }

    /** Every Blade block and HTML element that opens also closes, in order. */
    static void assertBalanced(String blade, String css) {
        java.util.Deque<String> stack = new java.util.ArrayDeque<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?<!@)@(if|foreach|forelse|empty|error|section|"
                + "endif|endforeach|endforelse|enderror|endsection)\\b(?!\\()|(?<!@)@(if|foreach|forelse|error|section)\\s*\\("
                + "|</?(div|form|label|select|option|textarea|table|thead|tbody|tr|th|td|button|a|ul|li|h[1-6]|p|script)\\b[^>]*>")
                .matcher(blade.replaceAll("\\{\\{--.*?--\\}\\}", "").replaceAll("@section\\('title', '[^']*'\\)", ""));
        while (m.find()) {
            String tok = m.group();
            String open = m.group(2) != null ? m.group(2) : m.group(1);
            if (open != null && !open.startsWith("end") && !open.equals("empty")) {
                if (open.equals("section") && tok.contains(",")) {
                    continue;
                }
                stack.push("@" + open);
            } else if (open != null && open.equals("empty")) {
                assertEquals("@forelse", stack.peek(), css + ": @empty outside @forelse");
            } else if (open != null) {
                String want = "@" + open.substring(3);
                assertEquals(want, stack.poll(), css + ": " + tok + " closes the wrong block");
            } else if (tok.startsWith("</")) {
                String tag = m.group(3);
                assertEquals("<" + tag, stack.poll(), css + ": " + tok + " closes the wrong element");
            } else {
                stack.push("<" + m.group(3));
            }
        }
        assertTrue(stack.isEmpty(), css + ": not closed " + stack);
    }

    private static int status(String url, String body, String token) throws Exception {
        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        if (body != null) {
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            if (token != null) {
                c.setRequestProperty("X-Builder-Token", token);
            }
            c.getOutputStream().write(body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        int code = c.getResponseCode();
        c.disconnect();
        return code;
    }

    private static String text(PageWriter.Result r, String path) {
        for (Change c : r.changes) {
            if (c.path.equals(path)) {
                return c.after;
            }
        }
        throw new AssertionError(path + " not in " + r.changes.stream().map(c -> c.path).toList());
    }
}
