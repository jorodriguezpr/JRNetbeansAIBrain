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
package net.microrepair.jrnetbeansaibrain.core.forms;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.microrepair.jrnetbeansaibrain.core.ChangeJournal;
import net.microrepair.jrnetbeansaibrain.core.Ide;
import net.microrepair.jrnetbeansaibrain.core.ProjectInfo;

/**
 * Writes the dynamic forms runtime into a Laravel project (once; "update" replaces the generated files but
 * never config/dynamic-forms.php), and the form JSON files. Every change goes through a
 * {@link ChangeJournal}, so it can be undone with one click.
 */
public final class LaravelFormKit {

    /** Version of the runtime files (written in their first comment). */
    public static final int KIT = 2;
    private static final String RES = "/net/microrepair/jrnetbeansaibrain/formkit/";
    private static final Pattern KIT_MARK = Pattern.compile("form kit (\\d+)");

    private LaravelFormKit() {
    }

    /** What the installation did. */
    public static final class Report {
        public final List<String> written = new ArrayList<>();
        public final List<String> kept = new ArrayList<>();
        public final List<String> notes = new ArrayList<>();
        public String theme = "";
    }

    /** Template -> project path. */
    static Map<String, String> files() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("FormDefinition.php", "app/Support/DynamicForms/FormDefinition.php");
        m.put("FormRepository.php", "app/Support/DynamicForms/FormRepository.php");
        m.put("DynamicFormController.php", "app/Http/Controllers/DynamicFormController.php");
        m.put("FormSubmission.php", "app/Models/FormSubmission.php");
        m.put("routes.php", "routes/dynamic-forms.php");
        m.put("layout.blade.php", "resources/views/dynamic-forms/layout.blade.php");
        m.put("assets.blade.php", "resources/views/dynamic-forms/assets.blade.php");
        m.put("show.blade.php", "resources/views/dynamic-forms/show.blade.php");
        m.put("document.blade.php", "resources/views/dynamic-forms/document.blade.php");
        m.put("doc-field.blade.php", "resources/views/dynamic-forms/doc-field.blade.php");
        m.put("field.blade.php", "resources/views/dynamic-forms/field.blade.php");
        m.put("repeater.blade.php", "resources/views/dynamic-forms/repeater.blade.php");
        m.put("repeater-row.blade.php", "resources/views/dynamic-forms/repeater-row.blade.php");
        m.put("index.blade.php", "resources/views/dynamic-forms/index.blade.php");
        m.put("thanks.blade.php", "resources/views/dynamic-forms/thanks.blade.php");
        m.put("submissions.blade.php", "resources/views/dynamic-forms/submissions.blade.php");
        m.put("submission.blade.php", "resources/views/dynamic-forms/submission.blade.php");
        m.put("dynamic-form.js", "public/vendor/dynamic-forms/dynamic-form.js");
        m.put("dynamic-form.css", "public/vendor/dynamic-forms/dynamic-form.css");
        m.put("README.md", "resources/forms/README.md");
        return m;
    }

    /** True when the runtime is in the project. */
    public static boolean installed(Path root) {
        return Files.isRegularFile(root.resolve("app/Support/DynamicForms/FormDefinition.php"))
                && Files.isRegularFile(root.resolve("routes/dynamic-forms.php"));
    }

    /** The kit version of the installed runtime (0 = none). */
    public static int installedVersion(Path root) {
        try {
            Matcher m = KIT_MARK.matcher(Files.readString(root.resolve("app/Support/DynamicForms/FormDefinition.php")));
            return m.find() ? Integer.parseInt(m.group(1)) : 0;
        } catch (IOException | RuntimeException ex) {
            return 0;
        }
    }

    /** tailwind / bootstrap / plain, from the project's packages. */
    public static String detectTheme(ProjectInfo pi) {
        for (String f : pi.features) {
            String l = f.toLowerCase(Locale.ROOT);
            if (l.startsWith("tailwind")) {
                return "tailwind";
            }
        }
        for (String f : pi.features) {
            if (f.toLowerCase(Locale.ROOT).startsWith("bootstrap")) {
                return "bootstrap";
            }
        }
        return "plain";
    }

    /** A login exists (Breeze, Jetstream, Fortify, laravel/ui, or a login route). */
    static boolean hasAuth(Path root) {
        try {
            if (Files.isRegularFile(root.resolve("routes/auth.php"))) {
                return true;
            }
            String composer = Files.isRegularFile(root.resolve("composer.json"))
                    ? Files.readString(root.resolve("composer.json")) : "";
            if (composer.matches("(?s).*\"laravel/(breeze|jetstream|fortify|ui)\".*")) {
                return true;
            }
            String web = Files.isRegularFile(root.resolve("routes/web.php")) ? Files.readString(root.resolve("routes/web.php"))
                    : "";
            return web.contains("Auth::routes") || web.matches("(?s).*['\"]login['\"].*");
        } catch (IOException ex) {
            return false;
        }
    }

    static List<String> viteEntries(Path root) {
        List<String> out = new ArrayList<>();
        if (!Files.isRegularFile(root.resolve("vite.config.js")) && !Files.isRegularFile(root.resolve("vite.config.ts"))
                && !Files.isRegularFile(root.resolve("vite.config.mjs"))) {
            return out;
        }
        for (String e : new String[] {"resources/css/app.css", "resources/sass/app.scss", "resources/js/app.js",
            "resources/js/app.ts"}) {
            if (Files.isRegularFile(root.resolve(e))) {
                out.add(e);
            }
        }
        return out;
    }

    static String template(String name) throws IOException {
        try (InputStream in = LaravelFormKit.class.getResourceAsStream(RES + name + ".tpl")) {
            if (in == null) {
                throw new IOException("The form kit file " + name + " is missing from the plugin.");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("@@KIT@@", String.valueOf(KIT));
        }
    }

    private static String phpList(List<String> l) {
        if (l.isEmpty()) {
            return "[]";
        }
        List<String> q = new ArrayList<>();
        for (String s : l) {
            q.add("'" + s.replace("\\", "\\\\").replace("'", "\\'") + "'");
        }
        return "[" + String.join(", ", q) + "]";
    }

    /**
     * Install the runtime. Missing files are written; with {@code update}, generated files of an older or
     * the same kit are replaced too (files without the kit mark are the developer's and are kept).
     *
     * @param theme tailwind / bootstrap / plain, or "" to detect
     */
    public static Report install(Path root, ProjectInfo pi, String theme, boolean update, ChangeJournal journal, Ide ide)
            throws IOException {
        Report r = new Report();
        String th = theme == null || theme.isBlank() ? detectTheme(pi) : theme;
        r.theme = th;
        for (Map.Entry<String, String> e : files().entrySet()) {
            Path target = root.resolve(e.getValue());
            String text = template(e.getKey());
            if (Files.exists(target)) {
                String old = Files.readString(target, StandardCharsets.UTF_8);
                if (old.equals(text)) {
                    continue;
                }
                Matcher m = KIT_MARK.matcher(old);
                boolean ours = m.find() && Integer.parseInt(m.group(1)) <= KIT;
                if (!update || !ours) {
                    r.kept.add(e.getValue());
                    continue;
                }
            }
            write(root, target, text, journal, ide);
            r.written.add(e.getValue());
        }

        // config: written once, never replaced
        Path config = root.resolve("config/dynamic-forms.php");
        boolean auth = hasAuth(root);
        if (!Files.exists(config)) {
            List<String> vite = viteEntries(root);
            List<String> sheets = new ArrayList<>();
            if ("bootstrap".equals(th) && pi.features.stream().noneMatch(f -> f.toLowerCase(Locale.ROOT).startsWith("bootstrap"))) {
                sheets.add("https://cdn.jsdelivr.net/npm/bootstrap@5.3.3/dist/css/bootstrap.min.css");
            }
            String text = template("config.php").replace("@@THEME@@", th).replace("@@VITE@@", phpList(vite))
                    .replace("@@STYLESHEETS@@", phpList(sheets))
                    .replace("@@ADMIN_MIDDLEWARE@@", auth ? "['auth']" : "[]")
                    .replace("@@ADMIN_LOCAL_ONLY@@", auth ? "false" : "true");
            write(root, config, text, journal, ide);
            r.written.add("config/dynamic-forms.php");
            if (!auth) {
                r.notes.add("The project has no login yet, so the submission pages only open when APP_ENV=local. Add a "
                        + "login and set admin_middleware in config/dynamic-forms.php before going live.");
            }
        } else {
            r.kept.add("config/dynamic-forms.php");
        }

        // tailwind: the classes must be in a file Tailwind scans (views)
        if ("tailwind".equals(th)) {
            Path safelist = root.resolve("resources/views/dynamic-forms/tailwind-classes.blade.php");
            String text = tailwindSafelist();
            if (!Files.exists(safelist) || update && !Files.readString(safelist).equals(text)) {
                write(root, safelist, text, journal, ide);
                r.written.add("resources/views/dynamic-forms/tailwind-classes.blade.php");
            }
            r.notes.add("Tailwind: run npm run build (or npm run dev) once so the form classes are in your CSS.");
        }

        // migration: once
        Path migrations = root.resolve("database/migrations");
        boolean hasMigration = false;
        if (Files.isDirectory(migrations)) {
            try (Stream<Path> s = Files.list(migrations)) {
                hasMigration = s.anyMatch(p -> p.getFileName().toString().endsWith("_create_form_submissions_table.php"));
            }
        }
        if (!hasMigration) {
            String name = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy_MM_dd_HHmmss"))
                    + "_create_form_submissions_table.php";
            write(root, migrations.resolve(name), template("migration.php"), journal, ide);
            r.written.add("database/migrations/" + name);
            r.notes.add("Run php artisan migrate to create the form_submissions table.");
        }

        // routes/web.php loads routes/dynamic-forms.php
        Path web = root.resolve("routes/web.php");
        if (Files.isRegularFile(web)) {
            String t = Files.readString(web, StandardCharsets.UTF_8);
            if (!t.contains("dynamic-forms.php")) {
                String nl = t.contains("\r\n") ? "\r\n" : "\n";
                String add = (t.endsWith("\n") ? "" : nl) + nl + "// Dynamic forms (resources/forms/*.json) - JR NetBeans AI Brain"
                        + nl + "require __DIR__.'/dynamic-forms.php';" + nl;
                write(root, web, t + add, journal, ide);
                r.written.add("routes/web.php (one line added)");
            }
        } else {
            r.notes.add("routes/web.php was not found: load routes/dynamic-forms.php from your routes yourself.");
        }
        return r;
    }

    private static String tailwindSafelist() throws IOException {
        String config = template("config.php");
        int a = config.indexOf("'tailwind' => [");
        int z = config.indexOf("'bootstrap' => [");
        StringBuilder classes = new StringBuilder();
        if (a >= 0 && z > a) {
            Matcher m = Pattern.compile("=> '([^']*)'").matcher(config.substring(a, z));
            while (m.find()) {
                classes.append(m.group(1)).append('\n');
            }
        }
        return "{{-- Generated by JR NetBeans AI Brain (form kit " + KIT + "). Not a page: it lists the Tailwind classes of "
                + "config/dynamic-forms.php so that Tailwind builds them. If you change the classes in the config, add "
                + "them here too.\n" + classes + "--}}\n";
    }

    /** Write resources/forms/&lt;id&gt;.json. Returns the project-relative path. */
    public static String writeForm(Path root, Map<String, Object> form, ChangeJournal journal, Ide ide) throws IOException {
        String id = String.valueOf(form.get("id"));
        String rel = "resources/forms/" + id + ".json";
        write(root, root.resolve(rel), FormSchema.pretty(form), journal, ide);
        return rel;
    }

    /** Write a text file of the project through the journal (and the editor when it is open). */
    public static void writeText(Path root, Path target, String text, ChangeJournal journal, Ide ide) throws IOException {
        write(root, target, text, journal, ide);
    }

    /** Write a binary or generated file (page images, the HTML copy of a document) through the journal. */
    static void writeBytes(Path root, Path target, byte[] data, ChangeJournal journal, Ide ide) throws IOException {
        Path norm = target.normalize();
        if (!norm.startsWith(root.normalize())) {
            throw new IOException("Refusing to write outside the project: " + target);
        }
        if (journal != null) {
            journal.mkdirs(norm.getParent());
            journal.file(norm);
        } else {
            Files.createDirectories(norm.getParent());
        }
        Files.write(norm, data);
        (ide == null ? Ide.NONE : ide).refresh(norm.getParent());
    }

    private static void write(Path root, Path target, String text, ChangeJournal journal, Ide ide) throws IOException {
        Path norm = target.normalize();
        if (!norm.startsWith(root.normalize())) {
            throw new IOException("Refusing to write outside the project: " + target);
        }
        if (journal != null) {
            journal.mkdirs(norm.getParent());
            journal.file(norm);
        } else {
            Files.createDirectories(norm.getParent());
        }
        Ide id = ide == null ? Ide.NONE : ide;
        if (!Files.exists(norm) || !id.replaceOpenText(norm, text)) {
            Files.writeString(norm, text, StandardCharsets.UTF_8);
        }
        id.refresh(norm.getParent());
    }
}
