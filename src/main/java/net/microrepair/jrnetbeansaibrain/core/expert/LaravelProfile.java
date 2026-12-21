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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.microrepair.jrnetbeansaibrain.core.LaravelFacts;
import net.microrepair.jrnetbeansaibrain.core.ProjectInfo;

/**
 * What the Laravel experts need to know about a project, read from its files: the major version (10 to 13), the
 * structure (Laravel 10 kernels or the Laravel 11+ bootstrap/app.php), the test framework, the CSS framework, the
 * layout the views use and the session key of the flash message. Generated code follows the project, not a
 * template of its own.
 */
public final class LaravelProfile {

    public final Path root;
    /** 10, 11, 12, 13 ...; 0 when unknown. */
    public final int major;
    public final String version;
    /** bootstrap/app.php with ->withRouting(...): the Laravel 11+ structure. */
    public final boolean slim;
    public final boolean pest;
    /** "tailwind", "bootstrap" or "plain". */
    public final String css;
    /** "extends" (@extends('layouts.app')), "x-app-layout", "x-layouts.app" or "none". */
    public final String layout;
    /** The @yield section of the layout ("content"). */
    public final String section;
    public final boolean layoutHasTitle;
    /** The session key the layout shows ("success", "status"); "" when the layout shows none. */
    public final String flashInLayout;
    /** Breeze or another starter kit with routes/auth.php: generated routes use the auth middleware. */
    public final boolean auth;
    public final boolean apiRoutes;
    public final boolean userFactory;
    /** The base controller has AuthorizesRequests (Laravel 10, or added by hand). */
    public final boolean controllerAuthorizes;
    public final String phpConstraint;
    public final Map<String, Map<String, String>> tables;

    private LaravelProfile(Path root, String version) {
        this.root = root;
        this.version = version == null ? "" : version;
        this.major = majorOf(this.version);
        String bootstrap = read("bootstrap/app.php");
        this.slim = bootstrap.contains("withRouting(");
        String composer = read("composer.json");
        this.pest = Files.isRegularFile(root.resolve("tests/Pest.php")) || composer.contains("\"pestphp/pest\"");
        String pkg = read("package.json");
        this.css = pkg.contains("\"tailwindcss\"") || pkg.contains("@tailwindcss/") ? "tailwind"
                : pkg.contains("\"bootstrap\"") || composer.contains("laravel/ui") && pkg.contains("bootstrap")
                ? "bootstrap" : "plain";
        String layoutFile = read("resources/views/layouts/app.blade.php");
        String componentLayout = read("resources/views/components/layouts/app.blade.php");
        if (!layoutFile.isEmpty() && layoutFile.contains("@yield")) {
            this.layout = "extends";
        } else if (!layoutFile.isEmpty() && layoutFile.contains("$slot")
                && (Files.isRegularFile(root.resolve("app/View/Components/AppLayout.php")))) {
            this.layout = "x-app-layout";
        } else if (!componentLayout.isEmpty()) {
            this.layout = "x-layouts.app";
        } else {
            this.layout = "none";
        }
        String lay = layout.equals("x-layouts.app") ? componentLayout : layoutFile;
        Matcher y = Pattern.compile("@yield\\(\\s*'(\\w+)'\\s*\\)").matcher(lay);
        String sec = "content";
        while (y.find()) {
            if (!y.group(1).equals("title")) {
                sec = y.group(1);
                break;
            }
        }
        this.section = sec;
        this.layoutHasTitle = lay.contains("@yield('title'");
        Matcher f = Pattern.compile("session\\(\\s*'(\\w+)'\\s*\\)").matcher(lay + read(
                "resources/views/layouts/navigation.blade.php"));
        this.flashInLayout = f.find() ? f.group(1) : "";
        this.auth = Files.isRegularFile(root.resolve("routes/auth.php"));
        this.apiRoutes = Files.isRegularFile(root.resolve("routes/api.php"));
        this.userFactory = Files.isRegularFile(root.resolve("database/factories/UserFactory.php"));
        String base = read("app/Http/Controllers/Controller.php");
        this.controllerAuthorizes = base.contains("AuthorizesRequests");
        Matcher php = Pattern.compile("\"php\"\\s*:\\s*\"([^\"]+)\"").matcher(composer);
        this.phpConstraint = php.find() ? php.group(1) : "";
        this.tables = LaravelFacts.tables(root);
    }

    public static LaravelProfile of(Path root, ProjectInfo info) {
        String v = info == null ? "" : info.frameworkVersion;
        if (v == null || v.isEmpty()) {
            v = ProjectInfo.detect(root, "").frameworkVersion;
        }
        return new LaravelProfile(root, v);
    }

    /**
     * Adds the tables of the real database that no migration creates (a database made outside Laravel), so the
     * experts know their columns too. Returns this profile.
     */
    public LaravelProfile withDatabase(DbSchema db) {
        if (db != null) {
            for (Map.Entry<String, Map<String, String>> e : db.asLaravelTables().entrySet()) {
                tables.putIfAbsent(e.getKey(), e.getValue());
            }
            database = db;
        }
        return this;
    }

    private DbSchema database;

    /** The real database's structure when it was read (generate from a table), or null. */
    public DbSchema database() {
        return database;
    }

    public static int majorOf(String version) {
        Matcher m = Pattern.compile("(\\d+)").matcher(version == null ? "" : version);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    /** Laravel 11 and later: the casts() method, bootstrap/app.php, no HTTP kernel. */
    public boolean modern() {
        return major >= 11 || major == 0 && slim;
    }

    /** The PHP version a Laravel major needs ("8.1" for 10). */
    public static String phpFor(int major) {
        return major <= 10 ? "8.1" : major <= 12 ? "8.2" : "8.3";
    }

    public String read(String rel) {
        Path p = root.resolve(rel);
        try {
            return Files.isRegularFile(p) ? Files.readString(p, StandardCharsets.UTF_8).replace("\r\n", "\n") : "";
        } catch (IOException | RuntimeException ex) {
            return "";
        }
    }

    public boolean exists(String rel) {
        return Files.exists(root.resolve(rel));
    }

    /** "Laravel 13.43.0 (Laravel 11+ structure, PHPUnit, Tailwind, @extends layout)". */
    public String describe() {
        return "Laravel " + (version.isEmpty() ? "(version unknown)" : version) + " · "
                + (slim ? "bootstrap/app.php structure (11+)" : "app/Http/Kernel.php structure (10)") + " · "
                + (pest ? "Pest" : "PHPUnit") + " · " + css + " · layout: " + layout
                + (auth ? " · auth (routes/auth.php)" : "");
    }
}
