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

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
import net.microrepair.jrnetbeansaibrain.core.ChangeJournal;
import net.microrepair.jrnetbeansaibrain.core.CommandRunner;
import net.microrepair.jrnetbeansaibrain.core.Json;
import net.microrepair.jrnetbeansaibrain.core.ProjectInfo;
import net.microrepair.jrnetbeansaibrain.core.expert.Change;
import net.microrepair.jrnetbeansaibrain.core.expert.DbSchema;
import net.microrepair.jrnetbeansaibrain.core.expert.EntitySpec;
import net.microrepair.jrnetbeansaibrain.core.expert.Generators;
import net.microrepair.jrnetbeansaibrain.core.expert.LaravelExpert;
import net.microrepair.jrnetbeansaibrain.core.expert.LaravelProfile;
import net.microrepair.jrnetbeansaibrain.core.expert.TableImporter;

/**
 * The visual builder's page and its API, on 127.0.0.1 only, for one Laravel project. Every API call needs the
 * random token of the page's address (a page of another site cannot call it), and the Host header must be the
 * builder's own (no DNS rebinding). Building a page sends its files to the IDE's review; only the design file
 * (resources/builder) and, with "Live", the Blade view are written directly.
 */
public final class BuilderServer {

    /** What the server needs from the IDE. */
    public interface Host {
        /** The AI chosen in AI Brain (a provider, or the offline model) when the AI is on, else null. Asked again on every use. */
        LaravelExpert.Ai ai();

        /** 0.11.0: who answers when the AI helps (shown in the builder), for example "Ollama Cloud · model". */
        default String aiName() {
            return "the AI";
        }

        /** Show the files for review and apply (any thread). */
        void review(Path root, String message, List<String> notes, List<Change> changes);

        /** Files written already (live view): the IDE offers Undo (any thread). */
        void written(Path root, String message, ChangeJournal.Turn turn);

        /** The php command. */
        String php();

        /** Where the database structure is cached. */
        Path schemaCache();

        /** Show a project file in the editor at a line (any thread). */
        default void open(Path file, int line) {
        }

        /** The file's text as the editor has it when it is open there (unsaved changes too), else from disk. */
        default String readText(Path file) throws IOException {
            return Files.readString(file);
        }

        /** Put the text in the file's open editor (one undo, then saved); false when the file is not open. */
        default boolean replaceOpen(Path file, String text) {
            return false;
        }
    }

    private static final String RES = "/net/microrepair/jrnetbeansaibrain/builder/";
    private static final int MAX_BODY = 4 * 1024 * 1024;

    private final Path root;
    private final Host host;
    private final String token;
    private HttpServer server;
    private ExecutorService pool;
    private final ChangeJournal journal;
    private boolean liveTurn;
    private final Set<Path> liveSeen = new HashSet<>();
    private final List<String> liveViews = new ArrayList<>();

    public BuilderServer(Path root, Host host) {
        this.root = root;
        this.host = host;
        byte[] b = new byte[16];
        new SecureRandom().nextBytes(b);
        StringBuilder t = new StringBuilder();
        for (byte x : b) {
            t.append(String.format("%02x", x));
        }
        this.token = t.toString();
        this.journal = new ChangeJournal(root, () -> false);
        this.journal.numberFrom(9000);
    }

    public Path root() {
        return root;
    }

    public synchronized void start() throws IOException {
        if (server != null) {
            return;
        }
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        pool = Executors.newFixedThreadPool(3, r -> {
            Thread th = new Thread(r, "JRNetbeansAIBrain-builder");
            th.setDaemon(true);
            return th;
        });
        server.setExecutor(pool);
        server.createContext("/", this::handle);
        server.start();
    }

    public synchronized void stop() {
        finishLive();
        if (server != null) {
            server.stop(0);
            pool.shutdownNow();
            server = null;
        }
    }

    public synchronized boolean running() {
        return server != null;
    }

    public int port() {
        return server.getAddress().getPort();
    }

    /** The builder page's address (with the token); {@code open}: a design to open first. */
    public String url(String open) {
        return "http://127.0.0.1:" + port() + "/?t=" + token + (open == null || open.isEmpty() ? "" : "&open=" + open);
    }

    String token() {
        return token;
    }

    // ---------------------------------------------------------------- HTTP

    private void handle(HttpExchange ex) throws IOException {
        try {
            String host = ex.getRequestHeaders().getFirst("Host");
            int port = port();
            if (host == null || !(host.equals("127.0.0.1:" + port) || host.equals("localhost:" + port))) {
                send(ex, 403, "text/plain", "Wrong host");
                return;
            }
            String path = ex.getRequestURI().getPath();
            if (path.startsWith("/api/")) {
                if (!token.equals(ex.getRequestHeaders().getFirst("X-Builder-Token"))
                        || !"POST".equals(ex.getRequestMethod())) {
                    send(ex, 403, "text/plain", "Not allowed");
                    return;
                }
                Map<String, Object> in = Json.parseObjectOrNull(body(ex));
                if (in == null) {
                    send(ex, 400, "text/plain", "Send a JSON object");
                    return;
                }
                Map<String, Object> out;
                try {
                    out = api(path.substring(5), in);
                } catch (IOException | RuntimeException err) {
                    out = Json.obj("error", err.getMessage() == null ? err.toString() : err.getMessage());
                }
                send(ex, 200, "application/json; charset=utf-8", Json.write(out));
                return;
            }
            String query = ex.getRequestURI().getRawQuery();
            switch (path) {
                case "/":
                case "/index.html":
                    if (query == null || !query.contains("t=" + token)) {
                        send(ex, 403, "text/plain", "Open the Visual Builder from NetBeans: Tools > AI Brain > "
                                + "Visual Builder.");
                        return;
                    }
                    send(ex, 200, "text/html; charset=utf-8", resource("builder.html").replace("@@TOKEN@@", token));
                    return;
                case "/builder.js":
                    send(ex, 200, "text/javascript; charset=utf-8", resource("builder.js"));
                    return;
                case "/builder.css":
                    send(ex, 200, "text/css; charset=utf-8", resource("builder.css"));
                    return;
                default:
                    send(ex, 404, "text/plain", "Not found");
            }
        } finally {
            ex.close();
        }
    }

    private static String body(HttpExchange ex) throws IOException {
        try (InputStream in = ex.getRequestBody()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > MAX_BODY) {
                    throw new IOException("The request is too big.");
                }
            }
            return out.toString(StandardCharsets.UTF_8);
        }
    }

    private static void send(HttpExchange ex, int status, String type, String text) throws IOException {
        byte[] b = text.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", type);
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        ex.getResponseHeaders().set("Content-Security-Policy", "default-src 'self'; style-src 'self' 'unsafe-inline'; "
                + "img-src 'self' data:; frame-src http: https:; frame-ancestors 'none'");
        ex.sendResponseHeaders(status, b.length);
        try (OutputStream o = ex.getResponseBody()) {
            o.write(b);
        }
    }

    static String resource(String name) throws IOException {
        try (InputStream in = BuilderServer.class.getResourceAsStream(RES + name)) {
            if (in == null) {
                throw new IOException("Missing " + name);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    // ---------------------------------------------------------------- API

    private LaravelProfile profile() {
        DbSchema db = DbSchema.cached(root, "", host.schemaCache());
        LaravelProfile p = LaravelProfile.of(root, ProjectInfo.detect(root, ""));
        return db == null ? p : p.withDatabase(db);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> design(Map<String, Object> in) {
        Object d = in.get("design");
        if (!(d instanceof Map)) {
            throw new IllegalArgumentException("No design was sent.");
        }
        return (Map<String, Object>) d;
    }

    /** One API call (also used by the tests). */
    Map<String, Object> api(String call, Map<String, Object> in) throws IOException {
        LaravelProfile p = profile();
        String css = Json.str(in, "css", "");
        switch (call) {
            case "state":
                return state(p);
            case "new":
                return Json.obj("design", Design.blank(Json.str(in, "title", "New page")));
            case "open": {
                String name = Design.slug(Json.str(in, "name", ""), "-");
                Path f = root.resolve("resources/builder/" + name + ".json");
                Map<String, Object> d = Files.isRegularFile(f) ? Json.parseObjectOrNull(Files.readString(f)) : null;
                if (d == null) {
                    return Json.obj("error", "The design " + name + " was not found in resources/builder.");
                }
                List<String> w = Design.normalize(d);
                return Json.obj("design", d, "warnings", w);
            }
            case "preview":
                return preview(p, design(in), css);
            case "save": {
                Map<String, Object> d = design(in);
                List<String> w = Design.normalize(d);
                Path f = root.resolve(PageWriter.designPath(d));
                Files.createDirectories(f.getParent());
                Files.writeString(f, Json.write(d) + "\n");
                return Json.obj("design", d, "warnings", w, "message", "Saved " + PageWriter.designPath(d) + ".");
            }
            case "build": {
                finishLive();
                Map<String, Object> d = design(in);
                PageWriter.Result r = new PageWriter(p).build(d, css);
                if (r.blocked) {
                    return Json.obj("error", r.message);
                }
                List<String> notes = new ArrayList<>(r.warnings);
                notes.addAll(r.notes);
                notes.add("Open " + r.url + " in your app after applying (php artisan serve, or your web server).");
                if (r.changes.isEmpty()) {
                    return Json.obj("design", d, "message", "Nothing changed: the files are already like the design.");
                }
                host.review(root, r.message, notes, r.changes);
                return Json.obj("design", d, "message", r.changes.size() + " files are ready for review in NetBeans "
                        + "(the AI Brain window): accept each change or not.", "files", paths(r.changes));
            }
            case "live":
                return live(p, design(in), css, Json.bool(in, "on", true));
            case "describe": {
                BuilderAssistant.Answer a = new BuilderAssistant(p, host.ai()).describe(Json.str(in, "text", ""));
                return answer(a);
            }
            case "change": {
                BuilderAssistant.Answer a = new BuilderAssistant(p, host.ai()).change(design(in), Json.str(in, "text", ""));
                return answer(a);
            }
            case "table":
                return fromTable(p, Json.str(in, "table", ""), Json.bool(in, "read", false));
            case "import": {
                BladeImporter.Result r = new BladeImporter(p).read(Json.str(in, "view", ""));
                return Json.obj("design", r.design, "warnings", r.notes, "message", r.message);
            }
            case "openfile": {
                Path f = root.resolve(Json.str(in, "file", "")).normalize();
                if (!f.startsWith(root) || !Files.isRegularFile(f)) {
                    return Json.obj("error", "The file is not in the project.");
                }
                host.open(f, Math.max(0, Json.num(in, "line", 0)));
                return Json.obj("message", "Opened " + root.relativize(f).toString().replace('\\', '/') + " in NetBeans.");
            }
            case "jscode": {
                Path f = projectFile(Json.str(in, "file", ""));
                if (f == null) {
                    return Json.obj("error", "The file is not in the project.");
                }
                String text = host.readText(f);
                int line = Json.num(in, "line", 0);
                String fn = Json.str(in, "function", "");
                if (line <= 0 && !fn.isEmpty()) {
                    line = JsCode.definition(text, fn);
                }
                Map<String, Object> code = line > 0 ? JsCode.at(text, line) : null;
                if (code == null) {
                    return Json.obj("error", "The code was not found in " + Json.str(in, "file", "") + ".");
                }
                code.put("file", root.relativize(f).toString().replace('\\', '/'));
                return code;
            }
            case "partcode": {
                Map<String, Object> d = design(in);
                Design.normalize(d);
                PartCode pc = new PartCode(p, d, css);
                PartCode.Spot sp = pc.find(Json.str(in, "id", ""));
                if (sp == null) {
                    return Json.obj("error", "The part was not found: show the page again.");
                }
                return Json.obj("code", pc.code(sp), "what", PartCode.what(sp.node), "type", Design.type(sp.node));
            }
            case "partset": {
                Map<String, Object> d = design(in);
                Design.normalize(d);
                PartCode pc = new PartCode(p, d, css);
                PartCode.Spot sp = pc.find(Json.str(in, "id", ""));
                if (sp == null) {
                    return Json.obj("error", "The part was not found: show the page again.");
                }
                String msg;
                try {
                    msg = pc.apply(sp, Json.str(in, "code", ""));
                } catch (IllegalArgumentException e) {
                    return Json.obj("error", e.getMessage());
                }
                List<String> w = Design.normalize(d);
                return Json.obj("design", d, "message", msg, "warnings", w);
            }
            case "filecode": {
                String view = Json.str(in, "view", "").replace("::", "/");
                Path f = view.matches("[A-Za-z0-9_\\-./]+") && !view.contains("..")
                        ? projectFile("resources/views/" + view.replace('.', '/') + ".blade.php") : null;
                if (f == null || !Files.isRegularFile(f)) {
                    return Json.obj("error", "The included file was not found in resources/views.");
                }
                return Json.obj("file", root.relativize(f).toString().replace('\\', '/'), "text", host.readText(f));
            }
            case "jsevent": {
                Map<String, Object> part = in.get("part") instanceof Map ? (Map<String, Object>) in.get("part") : Json.obj();
                List<String> taken = new ArrayList<>();
                if (in.get("taken") instanceof List) {
                    for (Object o : (List<?>) in.get("taken")) {
                        taken.add(String.valueOf(o));
                    }
                }
                String event = Json.str(in, "event", "");
                String id = Json.str(in, "partId", "");
                String key = id.isEmpty() ? Json.str(part, "name", "") : id;
                String fn = JsEvents.functionName(key, event, taken);
                try {
                    return Json.obj("code", JsEvents.code(part, id, event, fn), "function", fn);
                } catch (IllegalArgumentException e) {
                    return Json.obj("error", e.getMessage());
                }
            }
            case "jsappend": {
                String rel0 = Json.str(in, "file", "");
                Path f = projectFile(rel0);
                if (f == null || !Files.isRegularFile(f) || !rel0.endsWith(".js")) {
                    return Json.obj("error", "The script file is not in the project.");
                }
                String code = Json.str(in, "code", "").replace("\r\n", "\n").strip();
                if (code.isEmpty()) {
                    return Json.obj("error", "No code to add.");
                }
                String text = host.readText(f);
                String after = text.replaceFirst("\\s*$", "") + (text.isBlank() ? "" : "\n\n") + code + "\n";
                String rel = root.relativize(f).toString().replace('\\', '/');
                if (!host.replaceOpen(f, after)) {
                    synchronized (this) {
                        journal.begin();
                        journal.file(f);
                        Files.writeString(f, after);
                        ChangeJournal.Turn t = journal.end();
                        if (t != null) {
                            host.written(root, "Visual Builder: a function added to " + rel + ".", t);
                        }
                    }
                    return Json.obj("message", "Added the function to the end of " + rel + " (Undo is in the AI Brain window).");
                }
                return Json.obj("message", "Added the function to the end of " + rel + " (it is open in NetBeans: Ctrl+Z there undoes it).");
            }
            case "jssave": {
                Path f = projectFile(Json.str(in, "file", ""));
                if (f == null) {
                    return Json.obj("error", "The file is not in the project.");
                }
                String text = host.readText(f);
                String after = JsCode.replace(text, Json.num(in, "start", -1), Json.num(in, "end", -1),
                        Json.str(in, "original", ""), Json.str(in, "code", ""));
                if (after == null) {
                    return Json.obj("error", "The file changed since the code was shown: close this window and show the "
                            + "code again.");
                }
                String rel = root.relativize(f).toString().replace('\\', '/');
                if (!host.replaceOpen(f, after)) {
                    synchronized (this) {
                        journal.begin();
                        journal.file(f);
                        Files.writeString(f, after);
                        ChangeJournal.Turn t = journal.end();
                        if (t != null) {
                            host.written(root, "Visual Builder: code changed in " + rel + ".", t);
                        }
                    }
                    return Json.obj("message", "Updated the code in " + rel + " (Undo is in the AI Brain window).");
                }
                return Json.obj("message", "Updated the code in " + rel + " (it is open in NetBeans: Ctrl+Z there undoes it).");
            }
            case "readdb":
                DbSchema.read(root, "", host.php(), host.schemaCache(), new CommandRunner(), 120);
                return state(profile());
            default:
                return Json.obj("error", "Unknown call " + call);
        }
    }

    private static Map<String, Object> answer(BuilderAssistant.Answer a) {
        Map<String, Object> m = Json.obj("message", a.message, "ai", a.usedAi, "warnings", a.warnings);
        if (a.design != null) {
            m.put("design", a.design);
        }
        return m;
    }

    private Map<String, Object> state(LaravelProfile p) throws IOException {
        List<String> designs = new ArrayList<>();
        Path dir = root.resolve("resources/builder");
        if (Files.isDirectory(dir)) {
            try (Stream<Path> s = Files.list(dir)) {
                s.map(x -> x.getFileName().toString()).filter(n -> n.endsWith(".json")).sorted()
                        .forEach(n -> designs.add(n.substring(0, n.length() - 5)));
            }
        }
        DbSchema db = p.database();
        List<String> tables = new ArrayList<>();
        if (db != null) {
            for (DbSchema.Table t : db.tables) {
                tables.add(t.qualified());
            }
        } else {
            tables.addAll(new TreeSet<>(p.tables.keySet()));
        }
        List<String> models = new ArrayList<>(new Generators(p).models());
        models.sort(null);
        List<String> views = new ArrayList<>();
        Path vdir = root.resolve("resources/views");
        if (Files.isDirectory(vdir)) {
            try (Stream<Path> s = Files.walk(vdir, 6)) {
                s.filter(x -> x.getFileName().toString().endsWith(".blade.php")).map(x -> vdir.relativize(x).toString()
                        .replace('\\', '/')).filter(x -> !x.startsWith("vendor/") && !x.startsWith("layouts/")
                        && !x.startsWith("components/layouts")).sorted().limit(500).forEach(views::add);
            }
        }
        return Json.obj("views", views, "project", root.getFileName().toString(), "css", p.css, "layout", p.layout, "laravel",
                p.version, "ai", host.ai() != null, "aiName", host.aiName(), "designs", designs, "models", models, "tables", tables,
                "tablesFromDatabase", db != null, "auth", p.auth,
                "livewire", LivewireWriter.installed(p) ? LivewireWriter.version(p) : 0,
                "aire", Aire.installed(p.read("composer.json")), "appUrl", appUrl());
    }

    private final Map<String, Object[]> includeCache = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String, Object[]> parentCache = new java.util.concurrent.ConcurrentHashMap<>();

    private static boolean handwritten(LaravelProfile p, Map<String, Object> d) {
        String source = Json.str(d, "source_view", "");
        return !source.isEmpty() && !p.read(source).isEmpty() && BladeWriter.madeBy(p.read(source)).isEmpty();
    }

    /**
     * The views that @include this view (their scripts often hold the JavaScript of the included buttons). Looked up
     * once a minute at most.
     */
    List<String> parents(String viewRel) {
        if (viewRel == null || !viewRel.startsWith("resources/views/") || !viewRel.endsWith(".blade.php")) {
            return List.of();
        }
        Object[] c = parentCache.get(viewRel);
        if (c != null && System.currentTimeMillis() - (long) c[0] < 60_000) {
            @SuppressWarnings("unchecked")
            List<String> cached = (List<String>) c[1];
            return cached;
        }
        String name = viewRel.substring("resources/views/".length(), viewRel.length() - ".blade.php".length()).replace('/', '.');
        java.util.regex.Pattern inc = java.util.regex.Pattern.compile("@include(?:If|When|Unless|First)?\\s*\\([^)]*['\"]"
                + java.util.regex.Pattern.quote(name) + "['\"]");
        List<String> out = new ArrayList<>();
        Path dir = root.resolve("resources/views");
        if (Files.isDirectory(dir)) {
            try (Stream<Path> s = Files.walk(dir, 8)) {
                s.filter(x -> x.getFileName().toString().endsWith(".blade.php")).limit(3000).forEach(x -> {
                    try {
                        if (Files.size(x) < 600_000 && inc.matcher(Files.readString(x)).find()) {
                            out.add(root.relativize(x).toString().replace('\\', '/'));
                        }
                    } catch (IOException | RuntimeException ex) {
                        // not readable: left out
                    }
                });
            } catch (IOException ex) {
                // none found
            }
        }
        parentCache.put(viewRel, new Object[] {System.currentTimeMillis(), out});
        return out;
    }

    /**
     * The parts of the files the page includes (@include('view')), for the canvas: view -> {file, title, items}
     * or {file, missing}. Includes inside includes too (3 levels, 40 files at most).
     */
    private void includes(LaravelProfile p, Map<String, Object> node, Map<String, Object> out, int depth) {
        if (depth > 3) {
            return;
        }
        for (Map<String, Object> n : Design.all(node)) {
            if (!Design.type(n).equals("include") || out.size() >= 40) {
                continue;
            }
            String view = Json.str(n, "view", "");
            if (view.isEmpty() || out.containsKey(view)) {
                continue;
            }
            String file = "resources/views/" + view.replace("::", "/").replace('.', '/') + ".blade.php";
            Path f = root.resolve(file).normalize();
            if (!f.startsWith(root) || !Files.isRegularFile(f)) {
                out.put(view, Json.obj("file", file, "missing", true));
                continue;
            }
            Map<String, Object> d;
            try {
                long time = Files.getLastModifiedTime(f).toMillis();
                Object[] c = includeCache.get(file);
                if (c != null && (long) c[0] == time) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> cached = (Map<String, Object>) c[1];
                    d = cached;
                } else {
                    d = new BladeImporter(p).read(file.substring("resources/views/".length())).design;
                    includeCache.put(file, new Object[] {time, d});
                }
            } catch (IOException | RuntimeException ex) {
                out.put(view, Json.obj("file", file, "missing", true, "error", String.valueOf(ex.getMessage())));
                continue;
            }
            out.put(view, Json.obj("file", file, "title", Json.str(d, "title", view), "items", d.get("items"),
                    "fields", Design.fields(d).size()));
            includes(p, d, out, depth + 1);
        }
    }

    /** A file of the project (no path outside it), or null. */
    private Path projectFile(String rel) {
        Path f = root.resolve(rel).normalize();
        return f.startsWith(root) && Files.isRegularFile(f) ? f : null;
    }

    /** APP_URL of the project's .env (or the address of php artisan serve). */
    private String appUrl() {
        try {
            Path env = root.resolve(".env");
            if (Files.isRegularFile(env)) {
                for (String l : Files.readAllLines(env)) {
                    if (l.startsWith("APP_URL=")) {
                        String v = l.substring(8).strip().replaceAll("^[\"']|[\"']$", "").replaceAll("/+$", "");
                        if (v.matches("https?://[^\\s]+")) {
                            return v;
                        }
                    }
                }
            }
        } catch (IOException ex) {
            // the default below
        }
        return "http://127.0.0.1:8000";
    }

    private Map<String, Object> preview(LaravelProfile p, Map<String, Object> d, String css) {
        List<String> w = Design.normalize(d);
        PageWriter pw = new PageWriter(p);
        String blocked = pw.viewBlocked(d);
        List<Object> files = new ArrayList<>();
        Map<String, PageWriter.Output> out = pw.files(d, css);
        for (Map.Entry<String, PageWriter.Output> e : out.entrySet()) {
            if (!e.getKey().startsWith("resources/builder/")) {
                files.add(Json.obj("path", e.getKey(), "text", e.getValue().text));
            }
        }
        String routeLines = PageWriter.onlyView(d) ? "" : pw.routeLines(d);
        if (!routeLines.isEmpty()) {
            files.add(Json.obj("path", "routes/web.php (the lines added)", "text", routeLines));
        }
        String view = PageWriter.viewPath(d);
        Map<String, Object> js = Json.obj();
        try {
            JsLinks links = new JsLinks(root);
            // the scripts as they are on disk (right line numbers), else as the builder writes them
            PageWriter.Output page = out.get(view);
            String disk = p.read(view);
            String now = page == null ? "" : page.text;
            // a page not built yet: its scripts have no file lines to show (they are marked as not built yet)
            links.scan(view, disk);
            // the files included here and opened for editing, and the pages that include this file
            for (Map<String, Object> inc : Design.openIncludes(d)) {
                String v = PageWriter.viewPath(inc);
                links.scan(v, p.read(v));
            }
            for (String parent : parents(view)) {
                links.scan(parent, p.read(parent));
            }
            if (!now.equals(disk)) {
                links.scanUnsaved(view, now);
            }
            js = Json.obj("links", links.links(d, view), "functions", links.functions(), "parents", parents(view),
                    "files", links.loaded());
        } catch (RuntimeException ex) {
            // the page still builds without the JavaScript links
        }
        boolean handwritten = handwritten(p, d);
        for (Map<String, Object> inc : Design.openIncludes(d)) {
            handwritten |= handwritten(p, inc);
        }
        Map<String, Object> inc = Json.obj();
        try {
            includes(p, d, inc, 0);
        } catch (RuntimeException ex) {
            // the page still builds without the included files
        }
        return Json.obj("includes", inc, "js", js, "handwritten", handwritten, "design", d, "warnings", w, "files", files, "view", view,
                "blocked", blocked,
                "css", new BladeWriter(p, css).css(), "live", liveTurn && liveViews.contains(PageWriter.viewPath(d)));
    }

    // ---------------------------------------------------------------- live view

    private synchronized Map<String, Object> live(LaravelProfile p, Map<String, Object> d, String css, boolean on)
            throws IOException {
        if (!on) {
            ChangeJournal.Turn t = finishLive();
            return Json.obj("message", t == null ? "Live writing is off." : "Live writing is off: the views' changes "
                    + "are in the AI Brain window, with Undo.");
        }
        Design.normalize(d);
        PageWriter pw = new PageWriter(p);
        String blocked = pw.viewBlocked(d);
        if (!blocked.isEmpty()) {
            return Json.obj("error", blocked);
        }
        List<String> views = PageWriter.viewPaths(d);
        if (liveTurn && !liveViews.equals(views)) {
            finishLive();
        }
        Map<String, PageWriter.Output> files = pw.files(d, css);
        List<String> written = new ArrayList<>();
        for (String rel : views) {
            Path f = root.resolve(rel).normalize();
            PageWriter.Output o = files.get(rel);
            if (!f.startsWith(root) || o == null) {
                continue;
            }
            if (Files.isRegularFile(f) && Files.readString(f).equals(o.text)) {
                continue;
            }
            if (!liveTurn) {
                journal.begin();
                liveTurn = true;
                liveSeen.clear();
                liveViews.clear();
                liveViews.addAll(views);
            }
            journal.mkdirs(f.getParent());
            if (liveSeen.add(f)) {
                journal.file(f);
            }
            Files.writeString(f, o.text);
            written.add(rel);
        }
        return written.isEmpty() ? Json.obj("written", String.join(", ", views), "same", true)
                : Json.obj("written", String.join(", ", written));
    }

    /** Ends the live writing; the IDE gets the files written, with Undo. */
    synchronized ChangeJournal.Turn finishLive() {
        if (!liveTurn) {
            return null;
        }
        liveTurn = false;
        ChangeJournal.Turn t = journal.end();
        if (t != null) {
            host.written(root, "Visual Builder: " + String.join(", ", liveViews) + " written live while you built.", t);
        }
        liveViews.clear();
        return t;
    }

    // ---------------------------------------------------------------- from a table

    private Map<String, Object> fromTable(LaravelProfile p, String table, boolean read) throws IOException {
        DbSchema db = p.database();
        if (db == null && read) {
            db = DbSchema.read(root, "", host.php(), host.schemaCache(), new CommandRunner(), 120);
            p = p.withDatabase(db);
        }
        if (db != null) {
            DbSchema.Table t = db.table(table);
            if (t == null) {
                return Json.obj("error", "The table " + table + " is not in the database.");
            }
            TableImporter imp = new TableImporter(p, db);
            EntitySpec s = imp.spec(t, "", false);
            Map<String, Object> d = Design.fromFields(net.microrepair.jrnetbeansaibrain.core.expert.Inflector.label(
                    s.table.replaceFirst("^.*\\.", "")), s.fields);
            boolean hasModel = p.exists("app/Models/" + s.model + ".php");
            d.put("model", s.model);
            d.put("save", hasModel ? "model" : "none");
            d.put("name", Design.slug(s.model, "-") + "-form");
            d.put("view", s.viewFolder() + ".form");
            List<String> w = Design.normalize(d);
            w.addAll(imp.notes);
            return Json.obj("design", d, "warnings", w, "message", "Made a form from the table " + t.qualified() + " ("
                    + Design.fields(d).size() + " fields, no AI)" + (hasModel ? "; it saves with the model " + s.model
                    + "." : "."));
        }
        // no database read yet: the columns of the migrations
        Map<String, String> cols = p.tables.get(table);
        if (cols == null) {
            return Json.obj("error", "The table " + table + " was not found in the migrations. Read the database to "
                    + "use its tables.");
        }
        List<EntitySpec.Field> fields = new ArrayList<>();
        for (Map.Entry<String, String> c : cols.entrySet()) {
            EntitySpec.Field f = new EntitySpec.Field();
            f.name = c.getKey();
            f.type = c.getValue();
            if (f.name.endsWith("_id")) {
                f.type = "foreign";
                f.references = net.microrepair.jrnetbeansaibrain.core.expert.Inflector.plural(f.name.substring(0,
                        f.name.length() - 3));
            }
            f.nullable = true;
            fields.add(f);
        }
        String model = net.microrepair.jrnetbeansaibrain.core.expert.Inflector.model(table);
        Map<String, Object> d = Design.fromFields(net.microrepair.jrnetbeansaibrain.core.expert.Inflector.label(table),
                fields);
        boolean hasModel = p.exists("app/Models/" + model + ".php");
        d.put("model", model);
        d.put("save", hasModel ? "model" : "none");
        d.put("name", Design.slug(model, "-") + "-form");
        d.put("view", table.replace('_', '-') + ".form");
        List<String> w = Design.normalize(d);
        return Json.obj("design", d, "warnings", w, "message", "Made a form from the migrations of " + table + " ("
                + Design.fields(d).size() + " fields, no AI). Check which fields are required.");
    }

    private static List<String> paths(List<Change> changes) {
        List<String> out = new ArrayList<>();
        for (Change c : changes) {
            out.add((c.create ? "new  " : "edit ") + c.path);
        }
        return out;
    }
}
