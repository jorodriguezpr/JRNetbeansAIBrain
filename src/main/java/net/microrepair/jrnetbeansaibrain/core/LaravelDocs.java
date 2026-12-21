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

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * The official Laravel documentation (github.com/laravel/docs, MIT license) of one version, downloaded once and
 * searched offline: the answers of the local model and of the experts can quote the right page for the project's
 * version (10.x to 13.x), and the developer can search it in the Laravel Docs window. Each page is cut at its
 * "##" and "###" headings; a search scores the sections with BM25.
 */
public final class LaravelDocs {

    /** One section of a page. */
    public static final class Section {
        /** The page file without .md ("validation"). */
        public final String page;
        public final String pageTitle;
        public final String heading;
        /** The anchor on laravel.com ("available-validation-rules"), "" for the page's top. */
        public final String anchor;
        public final String text;
        final Map<String, Integer> terms = new HashMap<>();
        int length;

        Section(String page, String pageTitle, String heading, String anchor, String text) {
            this.page = page;
            this.pageTitle = pageTitle;
            this.heading = heading;
            this.anchor = anchor;
            this.text = text;
        }

        public String title() {
            return heading.isEmpty() || heading.equals(pageTitle) ? pageTitle : pageTitle + " > " + heading;
        }

        /** The address of the section on laravel.com. */
        public String url(String branch) {
            return "https://laravel.com/docs/" + branch + "/" + page + (anchor.isEmpty() ? "" : "#" + anchor);
        }
    }

    /** A section and its score. */
    public static final class Hit {
        public final Section section;
        public final double score;

        Hit(Section section, double score) {
            this.section = section;
            this.score = score;
        }
    }

    public final String branch;
    public final Path folder;
    public final List<Section> sections = new ArrayList<>();
    private final Map<String, Integer> df = new HashMap<>();
    private double avgLength;

    private LaravelDocs(String branch, Path folder) {
        this.branch = branch;
        this.folder = folder;
    }

    // ---------------------------------------------------------------- where

    private static volatile Path base;
    private static final Map<Path, LaravelDocs> LOADED = new ConcurrentHashMap<>();

    /** The folder that holds the downloaded documentation (set once by the plugin). */
    public static void setBase(Path dir) {
        base = dir;
    }

    public static Path base() {
        return base;
    }

    /** "12.x" for Laravel 12; the newest supported version when unknown. */
    public static String branch(int major) {
        return (major >= 10 ? major : 13) + ".x";
    }

    public static Path folder(Path baseDir, int major) {
        return baseDir.resolve("docs").resolve(branch(major));
    }

    public static boolean installed(Path baseDir, int major) {
        return baseDir != null && Files.isRegularFile(folder(baseDir, major).resolve("installation.md"));
    }

    /** The documentation of a version when it was downloaded (read once, then kept), or null. */
    public static LaravelDocs get(int major) {
        Path b = base;
        if (b == null || !installed(b, major)) {
            return null;
        }
        return LOADED.computeIfAbsent(folder(b, major), f -> load(branch(major), f));
    }

    // ---------------------------------------------------------------- download

    /**
     * Downloads the documentation of Laravel {@code major} from GitHub (about 2 MB) and keeps only its Markdown pages.
     */
    public static Path install(Path baseDir, int major, Consumer<String> status) throws IOException {
        String br = branch(major);
        Path target = folder(baseDir, major);
        Path tmp = Files.createTempDirectory("jrbrain-docs-");
        try {
            status.accept("Downloading the Laravel " + br + " documentation ...");
            HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
                    .connectTimeout(Duration.ofSeconds(20)).build();
            HttpRequest req = HttpRequest.newBuilder(URI.create("https://codeload.github.com/laravel/docs/zip/refs/heads/" + br))
                    .timeout(Duration.ofMinutes(5)).header("User-Agent", "JRNetbeansAIBrain").build();
            HttpResponse<InputStream> res;
            try {
                res = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IOException("Download stopped");
            }
            if (res.statusCode() != 200) {
                throw new IOException("GitHub answered " + res.statusCode() + " for the Laravel " + br + " documentation");
            }
            int pages = 0;
            try (ZipInputStream zip = new ZipInputStream(res.body())) {
                ZipEntry e;
                while ((e = zip.getNextEntry()) != null) {
                    String n = e.getName();
                    // only "docs-12.x/<page>.md" at the top: no folders, no other files, no path tricks
                    Matcher m = Pattern.compile("^[^/]+/([a-z0-9][a-z0-9-]*\\.md)$").matcher(n);
                    if (!e.isDirectory() && m.matches() && !m.group(1).equals("readme.md")) {
                        Files.copy(zip, tmp.resolve(m.group(1)), StandardCopyOption.REPLACE_EXISTING);
                        pages++;
                    }
                }
            }
            if (pages < 20 || !Files.isRegularFile(tmp.resolve("installation.md"))) {
                throw new IOException("The download did not have the documentation pages (" + pages + " found)");
            }
            Files.writeString(tmp.resolve("SOURCE.txt"), "https://github.com/laravel/docs/tree/" + br + "\nMIT license, "
                    + "Copyright (c) Taylor Otwell\nDownloaded " + LocalDate.now() + "\n", StandardCharsets.UTF_8);
            Files.createDirectories(target.getParent());
            deleteTree(target);
            Files.move(tmp, target);
            LOADED.remove(target);
            status.accept("Laravel " + br + " documentation: " + pages + " pages.");
            return target;
        } finally {
            deleteTree(tmp);
        }
    }

    private static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        try (var s = Files.walk(dir)) {
            for (Path p : (Iterable<Path>) s.sorted(Comparator.reverseOrder())::iterator) {
                Files.deleteIfExists(p);
            }
        }
    }

    // ---------------------------------------------------------------- reading and searching

    private static final Pattern ANCHOR = Pattern.compile("<a name=\"([\\w-]+)\"></a>\\s*$");

    /** Reads a folder of Markdown pages. */
    public static LaravelDocs load(String branch, Path folder) {
        LaravelDocs d = new LaravelDocs(branch, folder);
        List<Path> files = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(folder, "*.md")) {
            ds.forEach(files::add);
        } catch (IOException ex) {
            return d;
        }
        files.sort(Comparator.naturalOrder());
        for (Path f : files) {
            try {
                d.addPage(f.getFileName().toString().replaceFirst("\\.md$", ""), Files.readString(f, StandardCharsets.UTF_8));
            } catch (IOException | RuntimeException ex) {
                // unreadable page
            }
        }
        d.finish();
        return d;
    }

    /** For tests: documentation made of the given pages (name -> Markdown). */
    static LaravelDocs of(String branch, Map<String, String> pages) {
        LaravelDocs d = new LaravelDocs(branch, null);
        pages.forEach(d::addPage);
        d.finish();
        return d;
    }

    private void addPage(String page, String md) {
        String[] lines = md.replace("\r\n", "\n").split("\n");
        String pageTitle = page;
        String heading = "";
        String anchor = "";
        String pendingAnchor = "";
        StringBuilder body = new StringBuilder();
        boolean fence = false;
        for (String l : lines) {
            if (l.startsWith("```")) {
                fence = !fence;
            }
            Matcher a = ANCHOR.matcher(l);
            if (!fence && a.find() && l.strip().startsWith("<a name=")) {
                pendingAnchor = a.group(1);
                continue;
            }
            if (!fence && l.startsWith("# ")) {
                pageTitle = l.substring(2).strip();
                continue;
            }
            if (!fence && (l.startsWith("## ") || l.startsWith("### ") || l.startsWith("#### "))) {
                add(page, pageTitle, heading, anchor, body);
                heading = l.replaceFirst("^#+\\s*", "").strip();
                anchor = pendingAnchor;
                pendingAnchor = "";
                body.setLength(0);
                continue;
            }
            if (!fence && l.strip().startsWith("- [") && heading.isEmpty()) {
                continue; // the page's table of contents
            }
            body.append(l).append('\n');
        }
        add(page, pageTitle, heading, anchor, body);
    }

    private void add(String page, String pageTitle, String heading, String anchor, StringBuilder body) {
        String t = body.toString().strip();
        if (t.length() < 40) {
            return;
        }
        Section s = new Section(page, pageTitle, heading, anchor, t.length() > 6000 ? t.substring(0, 6000) + "\n..." : t);
        List<String> words = terms(pageTitle + " " + heading + " " + heading + " " + t);
        for (String w : words) {
            s.terms.merge(w, 1, Integer::sum);
        }
        // the page and heading words count more
        for (String w : terms(pageTitle + " " + heading)) {
            s.terms.merge(w, 3, Integer::sum);
        }
        s.length = words.size();
        sections.add(s);
    }

    private void finish() {
        long total = 0;
        for (Section s : sections) {
            for (String w : s.terms.keySet()) {
                df.merge(w, 1, Integer::sum);
            }
            total += s.length;
        }
        avgLength = sections.isEmpty() ? 1 : (double) total / sections.size();
    }

    private static final Set<String> STOP = new HashSet<>(List.of("the", "a", "an", "and", "or", "of", "to", "in", "is",
            "it", "for", "on", "with", "as", "be", "by", "this", "that", "you", "your", "are", "can", "will", "how", "what",
            "do", "i", "my", "we", "from", "at", "if", "use", "using", "laravel", "php", "should", "would", "when", "which",
            "el", "la", "los", "las", "de", "del", "en", "un", "una", "y", "o", "que", "como", "para", "por", "con", "es",
            "se", "mi", "su", "lo", "al", "hacer", "puedo", "quiero"));

    static List<String> terms(String text) {
        List<String> out = new ArrayList<>();
        Matcher m = Pattern.compile("[A-Za-z][A-Za-z0-9_]{1,40}").matcher(text);
        while (m.find()) {
            String w = m.group().toLowerCase(Locale.ROOT);
            if (STOP.contains(w)) {
                continue;
            }
            out.add(stem(w));
            if (w.contains("_")) {
                for (String part : w.split("_")) {
                    if (part.length() > 2 && !STOP.contains(part)) {
                        out.add(stem(part));
                    }
                }
            }
        }
        return out;
    }

    /** A light English stemmer: "routes" / "routing" -> "rout", "invoices" / "invoice" -> "invoic". */
    static String stem(String w) {
        if (w.length() <= 4) {
            return w;
        }
        String s = w;
        if (s.endsWith("ies") && s.length() > 5) {
            s = s.substring(0, s.length() - 3) + "y";
        } else if (s.endsWith("ations") || s.endsWith("ation")) {
            s = s.substring(0, s.length() - (s.endsWith("s") ? 6 : 5));
        } else if (s.endsWith("ings") && s.length() > 7) {
            s = s.substring(0, s.length() - 4);
        } else if (s.endsWith("ing") && s.length() > 6) {
            s = s.substring(0, s.length() - 3);
        } else if (s.matches(".*(ses|xes|zes|ches|shes)")) {
            s = s.substring(0, s.length() - 2);
        } else if (s.endsWith("s") && !s.endsWith("ss")) {
            s = s.substring(0, s.length() - 1);
        } else if (s.endsWith("ed") && s.length() > 5) {
            s = s.substring(0, s.length() - 2);
        }
        if (s.endsWith("e") && s.length() > 4) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    /** Spanish words of a question and the English words the documentation uses. */
    private static final Map<String, String> ES = Map.ofEntries(Map.entry("validar", "validate validation"),
            Map.entry("validacion", "validation"), Map.entry("validación", "validation"), Map.entry("archivo", "file"),
            Map.entry("archivos", "files"), Map.entry("subir", "upload store file"), Map.entry("correo", "email mail"),
            Map.entry("unico", "unique"), Map.entry("único", "unique"), Map.entry("paginar", "paginate pagination"),
            Map.entry("paginacion", "pagination"), Map.entry("relacion", "relationship"), Map.entry("relación", "relationship"),
            Map.entry("relaciones", "relationships"), Map.entry("eliminar", "delete"), Map.entry("borrar", "delete"),
            Map.entry("ruta", "route"), Map.entry("rutas", "routes routing"), Map.entry("vista", "view"),
            Map.entry("vistas", "views blade"), Map.entry("modelo", "model eloquent"), Map.entry("tabla", "table"),
            Map.entry("columna", "column"), Map.entry("migracion", "migration"), Map.entry("migración", "migration"),
            Map.entry("prueba", "test testing"), Map.entry("pruebas", "tests testing"), Map.entry("cola", "queue"),
            Map.entry("colas", "queues"), Map.entry("trabajo", "job"), Map.entry("sesion", "session"),
            Map.entry("sesión", "session"), Map.entry("autenticacion", "authentication"), Map.entry("login", "authentication"),
            Map.entry("autenticación", "authentication"), Map.entry("permiso", "authorization policy gate"),
            Map.entry("permisos", "authorization policies gates"), Map.entry("imagen", "image file"),
            Map.entry("programar", "schedule scheduling"), Map.entry("tarea", "task schedule"), Map.entry("enviar", "send"),
            Map.entry("notificacion", "notification"), Map.entry("notificación", "notification"), Map.entry("cache", "cache"),
            Map.entry("consulta", "query"), Map.entry("consultas", "queries query builder"), Map.entry("fecha", "date"),
            Map.entry("formulario", "form request validation"), Map.entry("campo", "field attribute"),
            Map.entry("usuario", "user"), Map.entry("contraseña", "password"), Map.entry("idioma", "localization"),
            Map.entry("traduccion", "localization translation"), Map.entry("evento", "event"), Map.entry("eventos", "events"),
            Map.entry("comando", "command artisan"), Map.entry("registro", "log logging"), Map.entry("error", "error exception"),
            Map.entry("errores", "errors exceptions"), Map.entry("borrado", "soft delete"), Map.entry("suave", "soft"));

    /** The best sections for a question, best first. */
    public List<Hit> search(String query, int max) {
        StringBuilder more = new StringBuilder(query);
        for (String w : query.toLowerCase(Locale.ROOT).split("[^\\p{L}0-9_]+")) {
            String en = ES.get(w);
            if (en != null) {
                more.append(' ').append(en);
            }
        }
        List<String> q = terms(more.toString());
        List<Hit> hits = new ArrayList<>();
        int n = sections.size();
        for (Section s : sections) {
            double score = 0;
            Set<String> seen = new HashSet<>();
            for (String w : q) {
                if (!seen.add(w)) {
                    continue;
                }
                Integer tf = s.terms.get(w);
                if (tf == null) {
                    continue;
                }
                int d = df.getOrDefault(w, 1);
                double idf = Math.log(1 + (n - d + 0.5) / (d + 0.5));
                score += idf * (tf * 2.2) / (tf + 1.2 * (0.25 + 0.75 * s.length / avgLength));
            }
            if (score > 0) {
                hits.add(new Hit(s, score));
            }
        }
        hits.sort((a, b) -> Double.compare(b.score, a.score));
        return hits.size() > max ? new ArrayList<>(hits.subList(0, max)) : hits;
    }

    /** The best sections as prompt text, at most {@code maxChars}. */
    public String promptText(String query, int max, int maxChars) {
        StringBuilder b = new StringBuilder();
        for (Hit h : search(query, max)) {
            String t = "## Laravel " + branch + " docs: " + h.section.title() + "\n" + h.section.text + "\n\n";
            if (b.length() + t.length() > maxChars) {
                int room = maxChars - b.length();
                if (room > 600) {
                    b.append(t, 0, room - 5).append("...\n\n");
                }
                break;
            }
            b.append(t);
        }
        return b.toString();
    }
}
