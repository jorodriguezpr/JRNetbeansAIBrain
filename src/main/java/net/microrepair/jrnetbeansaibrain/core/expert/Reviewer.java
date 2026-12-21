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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A Laravel code reviewer that needs no AI: rules for security (SQL injection, mass assignment, CSRF, unescaped
 * output), performance (N+1 queries, queries in loops, all()), version changes (what Laravel 10 removed and what
 * the Laravel 11+ structure no longer has) and leftovers (dd(), env() outside config). Rules with a safe, exact fix
 * can change the file; the others explain what to do.
 */
public final class Reviewer {

    public enum Severity {
        ERROR, WARNING, INFO
    }

    /** One problem found. */
    public static final class Finding {
        public final String rule;
        public final Severity severity;
        public final String file;
        public final int line;
        public final String message;
        public final String advice;
        /** The whole file with this problem fixed, or null when there is no safe automatic fix. */
        final UnaryOperator<String> fix;

        Finding(String rule, Severity severity, String file, int line, String message, String advice,
                UnaryOperator<String> fix) {
            this.rule = rule;
            this.severity = severity;
            this.file = file;
            this.line = line;
            this.message = message;
            this.advice = advice;
            this.fix = fix;
        }

        public boolean fixable() {
            return fix != null;
        }

        @Override
        public String toString() {
            return severity + " " + rule + " " + file + ":" + line + " " + message;
        }
    }

    private final LaravelProfile p;
    private final String baseController;
    private final boolean baseHasRouting;
    private final Set<String> relations = new LinkedHashSet<>();
    private String controllersText;

    public Reviewer(LaravelProfile p) {
        this.p = p;
        this.baseController = p.read("app/Http/Controllers/Controller.php");
        this.baseHasRouting = baseController.contains("Illuminate\\Routing\\Controller");
    }

    // ---------------------------------------------------------------- what to review

    /** All the PHP and Blade files of the application (not vendor, not storage), at most {@code max}. */
    public List<String> files(int max) {
        List<String> out = new ArrayList<>();
        for (String dir : new String[] {"app", "routes", "resources/views", "database/migrations", "config", "bootstrap"}) {
            Path d = p.root.resolve(dir);
            if (!Files.isDirectory(d)) {
                continue;
            }
            try {
                Files.walkFileTree(d, new SimpleFileVisitor<>() {
                    @Override
                    public FileVisitResult visitFile(Path f, BasicFileAttributes a) {
                        String n = f.getFileName().toString();
                        if (n.endsWith(".php") && out.size() < max && !f.toString().contains("bootstrap" + java.io.File.separator
                                + "cache")) {
                            out.add(p.root.relativize(f).toString().replace('\\', '/'));
                        }
                        return out.size() < max ? FileVisitResult.CONTINUE : FileVisitResult.TERMINATE;
                    }
                });
            } catch (IOException ex) {
                // skip the folder
            }
        }
        out.sort(Comparator.naturalOrder());
        return out;
    }

    /** The findings of the whole project, the most serious first. */
    public List<Finding> reviewProject(int maxFiles) {
        List<Finding> out = new ArrayList<>();
        for (String f : files(maxFiles)) {
            out.addAll(review(f, p.read(f)));
        }
        out.addAll(projectRules());
        out.sort(Comparator.comparing((Finding x) -> x.severity).thenComparing(x -> x.file).thenComparingInt(x -> x.line));
        return out;
    }

    /** The findings of one file (relative path and its text). */
    public List<Finding> review(String rel, String text) {
        List<Finding> out = new ArrayList<>();
        String t = text.replace("\r\n", "\n");
        boolean blade = rel.endsWith(".blade.php");
        boolean config = rel.startsWith("config/");
        boolean app = rel.startsWith("app/") || rel.startsWith("routes/") || blade;
        boolean controller = rel.startsWith("app/Http/Controllers/");
        boolean model = rel.startsWith("app/Models/");
        boolean migration = rel.startsWith("database/migrations/");
        if (!config) {
            sqlInjection(rel, t, out);
        }
        if (app && !config) {
            envOutsideConfig(rel, t, out);
            debugLeftovers(rel, t, out, blade);
            oldHelpers(rel, t, out, blade);
        }
        if (blade) {
            unescaped(rel, t, out);
            csrf(rel, t, out);
            methodSpoofing(rel, t, out);
            nPlusOne(rel, t, out);
        } else if (!config) {
            massAssignment(rel, t, out);
            queriesInLoops(rel, t, out);
        }
        if (controller && !rel.endsWith("/Controller.php")) {
            controllerVersion(rel, t, out);
            allInIndex(rel, t, out);
            missingValidation(rel, t, out);
        }
        if (model) {
            modelRules(rel, t, out);
        }
        if (rel.startsWith("routes/")) {
            routeRules(rel, t, out);
        }
        if (migration) {
            migrationRules(rel, t, out);
        }
        return out;
    }

    // ---------------------------------------------------------------- helpers

    static int lineOf(String t, int index) {
        int n = 1;
        for (int i = 0; i < index && i < t.length(); i++) {
            if (t.charAt(i) == '\n') {
                n++;
            }
        }
        return n;
    }

    private static String lineText(String t, int index) {
        return t.substring(PhpEdit.lineStart(t, index), PhpEdit.lineEnd(t, index)).strip();
    }

    /** True when the index is in a // or # comment, or in a docblock. */
    private static boolean inComment(String t, int index) {
        String line = t.substring(PhpEdit.lineStart(t, index), index);
        if (line.contains("//") || line.strip().startsWith("#") || line.strip().startsWith("*")) {
            return true;
        }
        int open = t.lastIndexOf("/*", index);
        return open >= 0 && t.lastIndexOf("*/", index) < open;
    }

    private Finding f(String rule, Severity s, String rel, String t, int at, String message, String advice,
            UnaryOperator<String> fix) {
        return new Finding(rule, s, rel, lineOf(t, at), message, advice, fix);
    }

    // ---------------------------------------------------------------- security

    private static final Pattern RAW_SQL = Pattern.compile(
            "(?:DB::(?:select|statement|insert|update|delete|unprepared|raw)|->(?:whereRaw|orWhereRaw|selectRaw|"
            + "orderByRaw|havingRaw|groupByRaw)|DB::raw)\\(\\s*(?:\"[^\"\\n]*(?:\\$\\w|\\{\\$)|'[^'\\n]*'\\s*\\.\\s*\\$\\w)");

    private void sqlInjection(String rel, String t, List<Finding> out) {
        Matcher m = RAW_SQL.matcher(t);
        while (m.find()) {
            if (!inComment(t, m.start())) {
                out.add(f("sql-injection", Severity.ERROR, rel, t, m.start(),
                        "A variable is put into raw SQL: " + cut(lineText(t, m.start()), 120),
                        "Use bindings instead: ->whereRaw('price > ?', [$min]) or DB::select('... where id = ?', [$id]). "
                        + "Values joined into SQL text allow SQL injection.", null));
            }
        }
    }

    private static final Pattern MASS = Pattern.compile(
            "(?:::create|::forceCreate|->create|->update|->fill|->forceFill|::insert|->insert|::updateOrCreate|"
            + "::firstOrCreate)\\((?:[^;()]*,\\s*)?\\$request->all\\(\\)");

    private void massAssignment(String rel, String t, List<Finding> out) {
        Matcher m = MASS.matcher(t);
        while (m.find()) {
            if (inComment(t, m.start())) {
                continue;
            }
            // the method's $request: a Form Request has validated(); a plain Request does not
            int fn = t.lastIndexOf("function ", m.start());
            String sig = fn < 0 ? "" : t.substring(fn, Math.min(t.length(), t.indexOf(')', fn) + 1));
            Matcher rq = Pattern.compile("(\\w+)\\s+\\$request\\b").matcher(sig);
            boolean formRequest = rq.find() && !rq.group(1).equals("Request") && rq.group(1).endsWith("Request");
            int at = m.start();
            int callAt = t.indexOf("$request->all()", at);
            out.add(f("mass-assignment", Severity.WARNING, rel, t, at,
                    "Everything the browser sends is saved: " + cut(lineText(t, at), 120),
                    formRequest ? "Use $request->validated(): only the fields with a rule are saved."
                            : "Validate first and save only the validated fields: $data = $request->validate([...]); "
                            + "Model::create($data); or use a Form Request and $request->validated().",
                    formRequest ? x -> x.substring(0, callAt) + "$request->validated()" + x.substring(callAt + 15) : null));
        }
    }

    private static final Pattern RAW_BLADE = Pattern.compile("\\{!!\\s*(.*?)\\s*!!\\}");

    private void unescaped(String rel, String t, List<Finding> out) {
        Matcher m = RAW_BLADE.matcher(t);
        while (m.find()) {
            String in = m.group(1);
            if (!in.contains("$") || in.matches("(?s)(?:nl2br\\(\\s*e\\(|e\\(|csrf_field|method_field|\\$\\w+->links\\(|"
                    + "\\$\\w+->render\\(|json_encode|Js::from|__\\().*")) {
                continue;
            }
            out.add(f("unescaped-output", Severity.WARNING, rel, t, m.start(), "Output without escaping: "
                    + cut(m.group(), 100), "{!! !!} prints HTML as it is: if the value can come from a user this is "
                    + "cross-site scripting. Use {{ }} unless the HTML is yours and safe (for text with new lines: "
                    + "{!! nl2br(e($text)) !!}).", null));
        }
    }

    private static final Pattern FORM_POST = Pattern.compile("(?is)<form\\b[^>]*\\bmethod\\s*=\\s*[\"']?post[\"']?[^>]*>");

    private void csrf(String rel, String t, List<Finding> out) {
        Matcher m = FORM_POST.matcher(t);
        while (m.find()) {
            int end = t.indexOf("</form>", m.end());
            String body = t.substring(m.end(), end < 0 ? t.length() : end);
            if (!body.contains("@csrf") && !body.contains("csrf_field") && !body.contains("_token")
                    && !body.contains("csrf_token")) {
                String ind = PhpEdit.indentOf(t, m.start());
                int insertAt = m.end();
                out.add(f("csrf", Severity.ERROR, rel, t, m.start(), "A POST form without @csrf.",
                        "Laravel refuses the form with error 419 (Page Expired). Add @csrf inside the form.",
                        x -> x.substring(0, insertAt) + "\n" + ind + "    @csrf" + x.substring(insertAt)));
            }
        }
    }

    private Map<String, String> verbs;

    /** Route name -> verb, from Route::resource / apiResource and Route::put/patch/delete/post(...)->name('...'). */
    Map<String, String> routeVerbs() {
        if (verbs == null) {
            verbs = new LinkedHashMap<>();
            for (String f : files(400)) {
                if (!f.startsWith("routes/")) {
                    continue;
                }
                String t = p.read(f);
                Matcher r = Pattern.compile("Route::(?:resource|apiResource)\\(\\s*'([\\w./-]+)'").matcher(t);
                while (r.find()) {
                    String n = r.group(1).replace('/', '.');
                    verbs.putIfAbsent(n + ".update", "PUT");
                    verbs.putIfAbsent(n + ".destroy", "DELETE");
                }
                Matcher e = Pattern.compile("Route::(get|post|put|patch|delete)\\([^;]*?->name\\(\\s*'([\\w.-]+)'\\s*\\)")
                        .matcher(t);
                while (e.find()) {
                    verbs.put(e.group(2), e.group(1).toUpperCase(java.util.Locale.ROOT));
                }
            }
        }
        return verbs;
    }

    private void methodSpoofing(String rel, String t, List<Finding> out) {
        Matcher m = Pattern.compile("(?is)<form\\b[^>]*\\baction\\s*=\\s*\"[^\"]*route\\(\\s*'[\\w.-]+\\.(update|destroy)'"
                + "[^>]*>").matcher(t);
        while (m.find()) {
            if (!m.group().toLowerCase(java.util.Locale.ROOT).contains("post")) {
                continue;
            }
            Matcher nm = Pattern.compile("route\\(\\s*'([\\w.-]+)'").matcher(m.group());
            String verb0 = nm.find() ? routeVerbs().get(nm.group(1)) : null;
            if (verb0 == null || verb0.equals("POST")) {
                continue; // only routes known to need PUT, PATCH or DELETE (password.update, for one, is a POST)
            }
            int end = t.indexOf("</form>", m.end());
            String body = t.substring(m.end(), end < 0 ? t.length() : end);
            if (!body.contains("@method") && !body.contains("method_field") && !body.contains("_method")) {
                String verb = verb0;
                String ind = PhpEdit.indentOf(t, m.start());
                int insertAt = m.end();
                out.add(f("method-spoofing", Severity.ERROR, rel, t, m.start(), "The form posts to the " + m.group(1)
                        + " route without @method('" + verb + "').", "HTML forms only send GET and POST: "
                        + "add @method('" + verb + "') or the route answers 405 (Method Not Allowed).",
                        x -> x.substring(0, insertAt) + "\n" + ind + "    @method('" + verb + "')" + x.substring(insertAt)));
            }
        }
    }

    // ---------------------------------------------------------------- leftovers

    private void envOutsideConfig(String rel, String t, List<Finding> out) {
        Matcher m = Pattern.compile("(?<![\\w>:$])env\\(\\s*'(\\w+)'").matcher(t);
        while (m.find()) {
            if (!inComment(t, m.start())) {
                out.add(f("env-outside-config", Severity.WARNING, rel, t, m.start(), "env('" + m.group(1)
                        + "') outside the config files.", "After php artisan config:cache (on production) env() returns "
                        + "null outside config/. Put it in a config file ('key' => env('" + m.group(1) + "')) and read it "
                        + "with config('file.key').", null));
            }
        }
    }

    private void debugLeftovers(String rel, String t, List<Finding> out, boolean blade) {
        Pattern dbg = blade ? Pattern.compile("@(dd|dump)\\b|\\{\\{\\s*(dd|dump)\\(")
                : Pattern.compile("(?<![\\w>:$])(dd|dump|ray|var_dump|print_r|die)\\s*\\(");
        Matcher m = dbg.matcher(t);
        while (m.find()) {
            if (!inComment(t, m.start())) {
                out.add(f("debug-leftover", Severity.WARNING, rel, t, m.start(), "Debug output left in the code: "
                        + cut(lineText(t, m.start()), 100), "Remove it before it reaches users (dd() stops the request "
                        + "and shows internal data).", null));
            }
        }
    }

    private static final Map<String, String> OLD = new LinkedHashMap<>();

    static {
        String[][] h = {{"str_slug", "Str::slug"}, {"str_random", "Str::random"}, {"str_plural", "Str::plural"},
            {"str_singular", "Str::singular"}, {"studly_case", "Str::studly"}, {"camel_case", "Str::camel"},
            {"snake_case", "Str::snake"}, {"kebab_case", "Str::kebab"}, {"title_case", "Str::title"},
            {"str_limit", "Str::limit"}, {"str_after", "Str::after"}, {"str_before", "Str::before"},
            {"str_is", "Str::is"}, {"array_get", "Arr::get"}, {"array_has", "Arr::has"}, {"array_only", "Arr::only"},
            {"array_except", "Arr::except"}, {"array_pluck", "Arr::pluck"}, {"array_wrap", "Arr::wrap"},
            {"array_add", "Arr::add"}, {"array_set", "Arr::set"}, {"array_forget", "Arr::forget"},
            {"array_sort", "Arr::sort"}, {"array_where", "Arr::where"}, {"array_flatten", "Arr::flatten"},
            {"array_collapse", "Arr::collapse"}, {"array_divide", "Arr::divide"}, {"array_dot", "Arr::dot"},
            {"array_prepend", "Arr::prepend"}, {"array_pull", "Arr::pull"}, {"array_random", "Arr::random"}};
        for (String[] x : h) {
            OLD.put(x[0], x[1]);
        }
    }

    private void oldHelpers(String rel, String t, List<Finding> out, boolean blade) {
        Matcher m = Pattern.compile("(?<![\\w>:$\\\\])(" + String.join("|", OLD.keySet()) + ")\\s*\\(").matcher(t);
        while (m.find()) {
            if (inComment(t, m.start())) {
                continue;
            }
            String old = m.group(1);
            String now = OLD.get(old);
            String cls = now.startsWith("Str") ? "Illuminate\\Support\\Str" : "Illuminate\\Support\\Arr";
            int at = m.start(1);
            out.add(f("removed-helper", Severity.ERROR, rel, t, m.start(), old + "() was removed from Laravel (6.0).",
                    "Use " + now + "() instead.", x -> {
                        String y = x.substring(0, at) + (blade ? "\\" + cls + "::" + now.substring(5)
                                : now) + x.substring(at + old.length());
                        return blade ? y : CrudGenerator.withUse(y, cls);
                    }));
        }
    }

    // ---------------------------------------------------------------- performance

    /** Relation methods of the models: "category", "comments". */
    private Set<String> relations() {
        if (relations.isEmpty()) {
            for (String f : files(400)) {
                if (!f.startsWith("app/Models/")) {
                    continue;
                }
                Matcher m = Pattern.compile("function\\s+(\\w+)\\s*\\(\\s*\\)\\s*(?::\\s*\\??\\w+)?\\s*\\{\\s*return\\s+\\$this->"
                        + "(?:belongsTo|hasOne|hasMany|belongsToMany|morphTo|morphOne|morphMany|morphToMany|hasOneThrough|"
                        + "hasManyThrough)\\(").matcher(p.read(f));
                while (m.find()) {
                    relations.add(m.group(1));
                }
            }
            relations.add("\u0000"); // read once
        }
        return relations;
    }

    private String controllers() {
        if (controllersText == null) {
            StringBuilder b = new StringBuilder();
            for (String f : files(400)) {
                if (f.startsWith("app/") && !f.startsWith("app/Models/")) {
                    b.append(p.read(f)).append('\n');
                }
            }
            controllersText = b.toString();
        }
        return controllersText;
    }

    private void nPlusOne(String rel, String t, List<Finding> out) {
        Matcher loop = Pattern.compile("@foreach\\s*\\(\\s*\\$(\\w+)\\s+as\\s+(?:\\$\\w+\\s*=>\\s*)?\\$(\\w+)\\s*\\)").matcher(t);
        Set<String> said = new LinkedHashSet<>();
        while (loop.find()) {
            int end = t.indexOf("@endforeach", loop.end());
            String body = t.substring(loop.end(), end < 0 ? t.length() : end);
            Matcher use = Pattern.compile("\\$" + loop.group(2) + "->(\\w+)(?:\\?->|->|\\b\\s*\\)?\\s*->count\\(\\))")
                    .matcher(body);
            while (use.find()) {
                String rel2 = use.group(1);
                if (!relations().contains(rel2) || !said.add(rel2)) {
                    continue;
                }
                String c = controllers();
                boolean eager = Pattern.compile("(?:with|load|loadMissing|withCount)\\(\\s*\\[?[^;]*['\"](?:[\\w.]*\\.)?"
                        + rel2 + "(?:[.:'\"])").matcher(c).find() || c.contains("$with = [") && c.contains("'" + rel2 + "'");
                if (!eager) {
                    out.add(f("n-plus-one", Severity.WARNING, rel, t, loop.end() + use.start(), "$" + loop.group(2) + "->"
                            + rel2 + " inside @foreach($" + loop.group(1) + "): one query per row (N+1).",
                            "Load it with the list in the controller: ->with('" + rel2 + "') (or $" + loop.group(1)
                            + "->load('" + rel2 + "')). In development, Model::preventLazyLoading() in "
                            + "AppServiceProvider::boot() shows every such case as an error.", null));
                }
            }
        }
    }

    private void queriesInLoops(String rel, String t, List<Finding> out) {
        Matcher loop = Pattern.compile("\\b(?:foreach|for|while)\\s*\\(").matcher(t);
        Set<Integer> said = new LinkedHashSet<>();
        while (loop.find()) {
            int paren = loop.end() - 1;
            int pe = PhpEdit.closing(t, paren);
            if (pe < 0) {
                continue;
            }
            int brace = t.indexOf('{', pe);
            if (brace < 0 || !t.substring(pe + 1, brace).isBlank()) {
                continue;
            }
            int be = PhpEdit.closing(t, brace);
            if (be < 0) {
                continue;
            }
            Matcher q = Pattern.compile("\\b[A-Z]\\w+::(?:find|findOrFail|where|firstWhere|whereIn|query)\\(|DB::table\\(")
                    .matcher(t.substring(brace, be));
            if (q.find() && said.add(lineOf(t, brace + q.start())) && !inComment(t, brace + q.start())) {
                out.add(f("query-in-loop", Severity.WARNING, rel, t, brace + q.start(), "A database query inside a loop: "
                        + cut(lineText(t, brace + q.start()), 100), "Each turn of the loop runs a query. Load what the "
                        + "loop needs before it (whereIn('id', $ids)->get()->keyBy('id'), or with() on the relation).",
                        null));
            }
        }
    }

    private void allInIndex(String rel, String t, List<Finding> out) {
        Matcher m = Pattern.compile("function\\s+index\\s*\\(").matcher(t);
        if (!m.find()) {
            return;
        }
        int brace = t.indexOf('{', m.end());
        int end = brace < 0 ? -1 : PhpEdit.closing(t, brace);
        if (end < 0) {
            return;
        }
        Matcher all = Pattern.compile("\\b[A-Z]\\w+::all\\(\\)|->get\\(\\)\\s*;").matcher(t.substring(brace, end));
        if (all.find() && !t.substring(brace, end).contains("paginate")) {
            out.add(f("unbounded-list", Severity.INFO, rel, t, brace + all.start(), "index() loads every row.",
                    "With many rows the page gets slow and uses a lot of memory: use ->paginate(15) and "
                    + "{{ $items->links() }} in the view.", null));
        }
    }

    // ---------------------------------------------------------------- controllers and versions

    private void controllerVersion(String rel, String t, List<Finding> out) {
        boolean own = t.contains("extends BaseController") || t.contains("Illuminate\\Routing\\Controller");
        boolean slimBase = !baseController.isEmpty() && !baseHasRouting && !own && t.contains("extends Controller");
        Matcher mw = Pattern.compile("\\$this->middleware\\(").matcher(t);
        if (slimBase && mw.find() && !inComment(t, mw.start())) {
            out.add(f("controller-middleware", Severity.ERROR, rel, t, mw.start(), "$this->middleware() does not exist on "
                    + "the Laravel 11+ base controller.", "Implement Illuminate\\Routing\\Controllers\\HasMiddleware: "
                    + "public static function middleware(): array { return [new Middleware('auth', except: ['index'])]; } "
                    + "or put ->middleware('auth') on the routes.", null));
        }
        boolean authorizes = baseController.contains("AuthorizesRequests") || t.contains("AuthorizesRequests");
        Matcher au = Pattern.compile("\\$this->authorize\\(").matcher(t);
        if (!baseController.isEmpty() && !authorizes && au.find() && !inComment(t, au.start())) {
            out.add(f("controller-authorize", Severity.ERROR, rel, t, au.start(), "$this->authorize() needs the "
                    + "AuthorizesRequests trait, which the Laravel 11+ base controller no longer has.",
                    "Use Gate::authorize('update', $post) (the same check), or add the trait to the base controller.",
                    x -> CrudGenerator.withUse(x.replace("$this->authorize(", "Gate::authorize("),
                            "Illuminate\\Support\\Facades\\Gate")));
        }
        boolean validates = baseController.contains("ValidatesRequests") || t.contains("ValidatesRequests");
        Matcher va = Pattern.compile("\\$this->validate\\(\\s*\\$request\\s*,\\s*").matcher(t);
        if (!baseController.isEmpty() && !validates && va.find() && !inComment(t, va.start())) {
            out.add(f("controller-validate", Severity.ERROR, rel, t, va.start(), "$this->validate() needs the "
                    + "ValidatesRequests trait, which the Laravel 11+ base controller no longer has.",
                    "Use $request->validate([...]) (the same rules).",
                    x -> x.replaceAll("\\$this->validate\\(\\s*\\$request\\s*,\\s*", "\\$request->validate(")));
        }
    }

    private void missingValidation(String rel, String t, List<Finding> out) {
        Matcher m = Pattern.compile("function\\s+(store|update)\\s*\\(([^)]*)\\)").matcher(t);
        while (m.find()) {
            if (!m.group(2).matches("(?s).*\\bRequest\\s+\\$request.*")) {
                continue; // a Form Request validates
            }
            int brace = t.indexOf('{', m.end());
            int end = brace < 0 ? -1 : PhpEdit.closing(t, brace);
            if (end < 0) {
                continue;
            }
            String body = t.substring(brace, end);
            if (!body.contains("validate") && !body.contains("Validator::") && body.matches("(?s).*\\$request->(input|get|"
                    + "only|except|all|post|\\w+\\s*[,;)]).*") && body.matches("(?s).*(create|update|save|insert)\\(.*")) {
                out.add(f("no-validation", Severity.WARNING, rel, t, m.start(), m.group(1) + "() saves input without "
                        + "validating it.", "Validate first: $data = $request->validate(['title' => ['required', "
                        + "'string', 'max:255']]); or a Form Request (php artisan make:request Store...Request).", null));
            }
        }
    }

    // ---------------------------------------------------------------- models

    private void modelRules(String rel, String t, List<Finding> out) {
        Matcher dates = Pattern.compile("protected\\s+\\$dates\\s*=\\s*\\[").matcher(t);
        if (dates.find() && (p.major >= 10 || p.major == 0)) {
            int open = dates.end() - 1;
            int close = PhpEdit.closing(t, open);
            int stmtEnd = close < 0 ? -1 : t.indexOf(';', close);
            if (stmtEnd > 0) {
                List<String> names = new ArrayList<>();
                Matcher n = Pattern.compile("['\"](\\w+)['\"]").matcher(t.substring(open, close));
                while (n.find()) {
                    names.add(n.group(1));
                }
                int start = PhpEdit.lineStart(t, dates.start());
                int end = PhpEdit.lineEnd(t, stmtEnd);
                out.add(f("dates-property", Severity.ERROR, rel, t, dates.start(), "The $dates property was removed in "
                        + "Laravel 10: " + names + " are no longer dates.", "Cast them instead: 'published_at' => "
                        + "'datetime' in " + (p.modern() ? "casts()" : "$casts") + ".", x -> {
                            String head = x.substring(0, start);
                            String tail = x.substring(end);
                            if (head.endsWith("\n\n") && tail.startsWith("\n")) {
                                tail = tail.substring(1); // no double empty line where the property was
                            }
                            String y = head + tail;
                            for (String name : names) {
                                int arr = FieldAdder.castsArray(y);
                                String entry = "'" + name + "' => 'datetime',";
                                if (arr >= 0) {
                                    if (!PhpEdit.hasEntry(y, arr, name)) {
                                        y = PhpEdit.addEntry(y, arr, entry);
                                    }
                                } else {
                                    y = PhpEdit.addMember(y, p.modern() ? "    protected function casts(): array\n    {\n"
                                            + "        return [\n            " + entry + "\n        ];\n    }"
                                            : "    protected $casts = [\n        " + entry + "\n    ];");
                                }
                            }
                            return y;
                        }));
            }
        }
        Matcher casts = Pattern.compile("protected\\s+\\$casts\\s*=\\s*\\[").matcher(t);
        if (p.modern() && casts.find() && !t.contains("function casts(")) {
            int open = casts.end() - 1;
            int close = PhpEdit.closing(t, open);
            int stmtEnd = close < 0 ? -1 : t.indexOf(';', close);
            if (stmtEnd > 0) {
                int start = PhpEdit.lineStart(t, casts.start());
                // the docblock above it goes too
                int docEnd = t.lastIndexOf("*/", start);
                int prevCode = Math.max(t.lastIndexOf(';', start), t.lastIndexOf('{', start));
                if (docEnd > prevCode && docEnd >= 0) {
                    start = PhpEdit.lineStart(t, t.lastIndexOf("/**", docEnd));
                }
                String items = t.substring(open + 1, close);
                int s0 = start;
                int e0 = PhpEdit.lineEnd(t, stmtEnd);
                out.add(f("casts-method", Severity.INFO, rel, t, casts.start(), "Laravel 11+ declares casts in a casts() "
                        + "method.", "Both work; the method is the current style and can use enum and custom cast classes "
                        + "with arguments.", x -> {
                            StringBuilder b = new StringBuilder();
                            for (String l : items.strip().split("\n")) {
                                if (!l.isBlank()) {
                                    b.append("            ").append(l.strip()).append('\n');
                                }
                            }
                            String method = "    /**\n     * Get the attributes that should be cast.\n     *\n"
                                    + "     * @return array<string, string>\n     */\n    protected function casts(): array\n"
                                    + "    {\n        return [\n" + b + "        ];\n    }\n";
                            return x.substring(0, s0) + method + x.substring(e0);
                        }));
            }
        }
        Matcher g = Pattern.compile("protected\\s+\\$guarded\\s*=\\s*\\[\\s*\\]").matcher(t);
        if (g.find()) {
            out.add(f("guarded-empty", Severity.WARNING, rel, t, g.start(), "$guarded = [] makes every column mass "
                    + "assignable.", "List the columns in $fillable instead, so a request cannot set columns such as "
                    + "is_admin or user_id.", null));
        }
        if (t.contains("extends Model") && !t.contains("$fillable") && !t.contains("$guarded")
                && !t.contains("Unguarded")) {
            Matcher c = Pattern.compile("class\\s+\\w+").matcher(t);
            if (c.find()) {
                out.add(f("no-fillable", Severity.INFO, rel, t, c.start(), "The model has no $fillable.",
                        "Model::create([...]) and ->update([...]) need the columns in protected $fillable = [...].", null));
            }
        }
    }

    // ---------------------------------------------------------------- routes and migrations

    private static final Pattern STRING_ACTION = Pattern.compile(
            "Route::(get|post|put|patch|delete|any|match)\\(([^;]*?),\\s*'(\\w+)@(\\w+)'\\s*\\)");

    private void routeRules(String rel, String t, List<Finding> out) {
        Matcher m = STRING_ACTION.matcher(t);
        while (m.find()) {
            String cls = m.group(3);
            String method = m.group(4);
            String whole = m.group();
            int at = m.start();
            out.add(f("string-action", Severity.ERROR, rel, t, m.start(), "'" + cls + "@" + method + "' is the old route "
                    + "action style.", "Since Laravel 8 controllers are not prefixed with a namespace: use [" + cls
                    + "::class, '" + method + "'].", x -> {
                        int i = x.indexOf(whole, Math.max(0, at - 50));
                        if (i < 0) {
                            return x;
                        }
                        String fixed = whole.replace("'" + cls + "@" + method + "'", "[" + cls + "::class, '" + method + "']");
                        return CrudGenerator.withUse(x.substring(0, i) + fixed + x.substring(i + whole.length()),
                                "App\\Http\\Controllers\\" + cls);
                    }));
        }
        Matcher a = Pattern.compile("Auth::routes\\(").matcher(t);
        if (a.find() && !p.read("composer.json").contains("laravel/ui")) {
            out.add(f("auth-routes", Severity.ERROR, rel, t, a.start(), "Auth::routes() needs the laravel/ui package, "
                    + "which this project does not have.", "Install a starter kit (Breeze on Laravel 10/11, the new "
                    + "starter kits on 12+) or composer require laravel/ui.", null));
        }
        if (p.auth && rel.equals("routes/web.php")) {
            Matcher r = Pattern.compile("Route::resource\\(\\s*'([\\w.-]+)'[^;]*;").matcher(t);
            while (r.find()) {
                if (!r.group().contains("middleware") && !insideAuthGroup(t, r.start())) {
                    out.add(f("route-without-auth", Severity.INFO, rel, t, r.start(), "The " + r.group(1) + " pages are "
                            + "open to visitors who are not logged in.", "If they are for logged-in users: "
                            + "->middleware('auth') on the route, or move it into the Route::middleware('auth')->group().",
                            null));
                }
            }
        }
    }

    private static boolean insideAuthGroup(String t, int at) {
        Matcher g = Pattern.compile("middleware\\(\\s*\\[?[^)]*'auth[^)]*\\)\\s*->\\s*group\\(").matcher(t);
        while (g.find()) {
            int brace = t.indexOf('{', g.end());
            int end = brace < 0 ? -1 : PhpEdit.closing(t, brace);
            if (brace >= 0 && brace < at && end > at) {
                return true;
            }
        }
        return false;
    }

    private void migrationRules(String rel, String t, List<Finding> out) {
        Matcher m = Pattern.compile("\\$table->unsignedBigInteger\\(\\s*'(\\w+_id)'\\s*\\)").matcher(t);
        while (m.find()) {
            if (!t.contains("foreign('" + m.group(1) + "')")) {
                out.add(f("foreign-key", Severity.INFO, rel, t, m.start(), m.group(1) + " has no foreign key.",
                        "$table->foreignId('" + m.group(1) + "')->constrained() keeps the rows consistent (and "
                        + "->cascadeOnDelete() or ->nullOnDelete() says what happens on delete). Change it in a new "
                        + "migration if this one already ran.", null));
            }
        }
        if (t.contains("Schema::table(") && !t.contains("function down")) {
            out.add(f("no-down", Severity.INFO, rel, t, t.indexOf("Schema::table("), "The migration cannot be rolled "
                    + "back.", "Add down() that undoes up(), so php artisan migrate:rollback works.", null));
        }
    }

    // ---------------------------------------------------------------- the whole project

    /** Rules about the project, not one file. */
    public List<Finding> projectRules() {
        List<Finding> out = new ArrayList<>();
        int need = p.major > 0 ? Integer.parseInt(LaravelProfile.phpFor(p.major).replace(".", "")) : 0;
        Matcher c = Pattern.compile("(\\d+)\\.(\\d+)").matcher(p.phpConstraint);
        if (need > 0 && c.find()) {
            int has = Integer.parseInt(c.group(1)) * 10 + Integer.parseInt(c.group(2));
            if (has < need) {
                String composer = p.read("composer.json");
                int at = composer.indexOf("\"php\"");
                out.add(new Finding("php-version", Severity.WARNING, "composer.json", lineOf(composer, Math.max(0, at)),
                        "composer.json allows PHP " + p.phpConstraint + " but Laravel " + p.major + " needs PHP "
                        + LaravelProfile.phpFor(p.major) + " or newer.", "Set \"php\": \"^" + LaravelProfile.phpFor(p.major)
                        + "\" so composer and the servers agree.", null));
            }
        }
        String provider = p.read("app/Providers/AppServiceProvider.php");
        if (!provider.isEmpty() && !provider.contains("preventLazyLoading") && !provider.contains("shouldBeStrict")) {
            Matcher boot = Pattern.compile("function\\s+boot\\s*\\(\\s*\\)\\s*(?::\\s*void\\s*)?\\{").matcher(provider);
            if (boot.find()) {
                int at = boot.end();
                out.add(new Finding("prevent-lazy-loading", Severity.INFO, "app/Providers/AppServiceProvider.php",
                        lineOf(provider, at), "Lazy loading is not reported during development.",
                        "Model::preventLazyLoading(! app()->isProduction()) turns every N+1 query into an error while "
                        + "you develop, and does nothing on production.", x -> {
                            Matcher b = Pattern.compile("function\\s+boot\\s*\\(\\s*\\)\\s*(?::\\s*void\\s*)?\\{")
                                    .matcher(x);
                            if (!b.find()) {
                                return x;
                            }
                            String y = x.substring(0, b.end()).replaceFirst("$", "") + "\n        Model::preventLazyLoading(! "
                                    + "app()->isProduction());" + x.substring(b.end()).replaceFirst("^\\s*//\\s*\\n", "\n");
                            return CrudGenerator.withUse(y, "Illuminate\\Database\\Eloquent\\Model");
                        }));
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- fixes and text

    /**
     * The files changed by the automatic fixes of the findings: path -> {before, after}. A fix changes positions in
     * the file (a "use" line at the top), so the file is reviewed again after each fix and the next one is taken
     * from the new text.
     */
    public Map<String, String[]> fixes(List<Finding> findings) {
        Map<String, String[]> out = new LinkedHashMap<>();
        Map<String, Set<String>> rules = new LinkedHashMap<>();
        for (Finding x : findings) {
            if (x.fixable()) {
                rules.computeIfAbsent(x.file, k -> new LinkedHashSet<>()).add(x.rule);
            }
        }
        for (Map.Entry<String, Set<String>> e : rules.entrySet()) {
            String file = e.getKey();
            String before = p.read(file);
            String after = before;
            for (int round = 0; round < 60; round++) {
                List<Finding> now = new ArrayList<>(review(file, after));
                for (Finding x : projectRules()) {
                    if (x.file.equals(file) && round == 0) {
                        now.add(x);
                    }
                }
                Finding next = null;
                for (Finding x : now) {
                    if (x.fixable() && e.getValue().contains(x.rule) && (next == null || x.line > next.line)) {
                        next = x;
                    }
                }
                if (next == null) {
                    break;
                }
                String y = next.fix.apply(after);
                if (y == null || y.equals(after)) {
                    break;
                }
                after = y;
                if (next.rule.equals("prevent-lazy-loading")) {
                    e.getValue().remove("prevent-lazy-loading");
                }
            }
            if (!after.equals(before)) {
                out.put(file, new String[] {before, after});
            }
        }
        return out;
    }

    /** The findings as chat text (Markdown). */
    public static String report(List<Finding> findings, int max) {
        if (findings.isEmpty()) {
            return "No problems found by the Laravel rules.";
        }
        StringBuilder b = new StringBuilder();
        int n = 0;
        Severity cur = null;
        for (Finding x : findings) {
            if (n++ >= max) {
                b.append("\n... and ").append(findings.size() - max).append(" more.\n");
                break;
            }
            if (x.severity != cur) {
                cur = x.severity;
                b.append("\n**").append(cur == Severity.ERROR ? "Errors" : cur == Severity.WARNING ? "Warnings"
                        : "Suggestions").append("**\n\n");
            }
            b.append("- `").append(x.file).append(":").append(x.line).append("` ").append(x.message)
                    .append(x.fixable() ? " *(can be fixed automatically)*" : "").append("\n  ").append(x.advice).append('\n');
        }
        return b.toString().strip();
    }

    private static String cut(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }

    /** For tests: read a file of the project. */
    static String read(Path p) throws IOException {
        return Files.readString(p, StandardCharsets.UTF_8);
    }
}
