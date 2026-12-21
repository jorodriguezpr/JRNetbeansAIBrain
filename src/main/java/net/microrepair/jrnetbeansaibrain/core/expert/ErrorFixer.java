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

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One-click fixes for the errors every Laravel developer meets: it reads the error (the last one of the log, or the
 * text of a failed test), recognises it, and gives the fix as changes to accept, without an AI: a column missing
 * from $fillable, a route or view name with a typo, an unknown column or table, a missing "use" line, a relation
 * that does not exist, a form without @csrf, a value read from null, and a few that need a command (migrate,
 * key:generate, npm run build). Errors it does not know return null and go to the AI.
 */
public final class ErrorFixer {

    /** What the fixer found and proposes. */
    public static final class Fix {
        /** fillable, route, view, column, table, class, relation, method, csrf, null, null-column, command, variable. */
        public final String kind;
        /** The answer for the chat (Markdown). */
        public final StringBuilder text = new StringBuilder();
        public final List<Change> changes = new ArrayList<>();
        /** Commands to offer: "php artisan migrate", "php artisan key:generate", "npm run build". */
        public final List<String> commands = new ArrayList<>();

        Fix(String kind, String first) {
            this.kind = kind;
            text.append(first);
        }

        Fix line(String s) {
            text.append("\n\n").append(s);
            return this;
        }
    }

    private final LaravelProfile p;
    private final LaravelIndex idx;
    private LocalDateTime clock = LocalDateTime.now();

    public ErrorFixer(LaravelProfile p) {
        this.p = p;
        this.idx = LaravelIndex.of(p);
    }

    /** For tests: a fixed time for migration names. */
    ErrorFixer at(LocalDateTime t) {
        this.clock = t;
        return this;
    }

    private static Pattern re(String s) {
        return Pattern.compile(s, Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    }

    private static final Pattern FILLABLE = re("Add \\[(\\w+)\\] to fillable property to allow mass assignment on "
            + "\\[([\\w\\\\]+)\\]");
    private static final Pattern ROUTE = re("Route \\[([\\w.-]+)\\] not defined");
    private static final Pattern VIEW = re("View \\[([\\w.:-]+)\\] not found");
    private static final Pattern COMPONENT = re("Unable to locate a class or view for component \\[([\\w.:-]+)\\]");
    private static final Pattern[] COLUMN = {
        re("Unknown column '(?:[\\w]+\\.)?(\\w+)' in '"),
        re("Invalid column name '(\\w+)'"),
        re("column \"?(\\w+)\"? of relation \"(\\w+)\" does not exist"),
        re("column \"?(?:\\w+\\.)?(\\w+)\"? does not exist"),
        re("table (\\w+) has no column named (\\w+)"),
        re("no such column: (?:\\w+\\.)?(\\w+)"),
    };
    private static final Pattern[] TABLE = {
        re("Base table or view not found: 1146 Table '(?:\\w+\\.)?(\\w+)' doesn't exist"),
        re("Invalid object name '(?:\\w+\\.)?(\\w+)'"),
        re("relation \"(?:\\w+\\.)?(\\w+)\" does not exist"),
        re("no such table: (?:\\w+\\.)?(\\w+)"),
    };
    private static final Pattern[] NOT_NULL = {
        re("Column '(\\w+)' cannot be null"),
        re("NOT NULL constraint failed: (\\w+)\\.(\\w+)"),
        re("Cannot insert the value NULL into column '(\\w+)', table '[\\w.]*?(\\w+)'"),
        re("null value in column \"(\\w+)\" of relation \"(\\w+)\""),
        re("Field '(\\w+)' doesn't have a default value"),
    };
    private static final Pattern SQL_TABLE = re("(?:insert into|update|from|into)\\s+[`\"\\[]?(?:\\w+[`\"\\]]?\\.[`\"\\[]?)?"
            + "(\\w+)[`\"\\]]?");
    private static final Pattern CLASS = re("Class \"([\\w\\\\]+)\" not found|Class '([\\w\\\\]+)' not found|"
            + "Target class \\[([\\w\\\\]+)\\] does not exist");
    private static final Pattern RELATION = re("Call to undefined relationship \\[(\\w+)\\] on model \\[([\\w\\\\]+)\\]");
    private static final Pattern METHOD = re("Call to undefined method ([\\w\\\\]+)::(\\w+)\\(\\)");
    private static final Pattern CONTROLLER_METHOD = re("Method ([\\w\\\\]+)::(\\w+) does not exist");
    private static final Pattern NULL_PROPERTY = re("Attempt to read property \"(\\w+)\" on null");
    private static final Pattern UNDEFINED_VAR = re("Undefined variable \\$(\\w+)");
    private static final Pattern CSRF = re("CSRF token mismatch|TokenMismatchException|status code \\[\\d+\\] but "
            + "received 419|\\b419\\b.*Page Expired|Page Expired");
    private static final Pattern NO_KEY = re("No application encryption key has been specified|MissingAppKeyException");
    private static final Pattern VITE = re("Vite manifest not found|Unable to locate file in Vite manifest");

    /**
     * The fix of an error, or null when the error is not one the fixer knows.
     *
     * @param message the exception message (or a failed test's text)
     * @param frames "file:line  call" lines, the project's own files first (LaravelLog's frames)
     */
    public Fix fix(String message, List<String> frames) {
        String m = message == null ? "" : message;
        List<String> fr = frames == null ? List.of() : frames;
        Matcher x;
        if ((x = FILLABLE.matcher(m)).find()) {
            return fillable(x.group(1), x.group(2));
        }
        if ((x = ROUTE.matcher(m)).find()) {
            return wrongName("route", x.group(1), idx.routes.keySet(), fr,
                    "(?:route|to_route|redirect\\(\\)->route|URL::route)\\(\\s*", "Route");
        }
        if ((x = VIEW.matcher(m)).find()) {
            return wrongName("view", x.group(1), idx.views.keySet(), fr,
                    "(?:view|View::make|@include|@includeIf|@includeWhen\\([^,]+,|@extends|@each|@component)\\(\\s*", "View");
        }
        if ((x = COMPONENT.matcher(m)).find()) {
            return wrongName("component", x.group(1), idx.components.keySet(), fr, "<x-", "Component");
        }
        for (Pattern pt : NOT_NULL) {
            if ((x = pt.matcher(m)).find()) {
                String col = pt.pattern().startsWith("NOT NULL") ? x.group(2) : x.group(1);
                String table = x.groupCount() >= 2 && !pt.pattern().startsWith("NOT NULL") ? x.group(2) : x.groupCount() >= 2
                        ? x.group(1) : sqlTable(m);
                return notNull(col, table);
            }
        }
        for (Pattern pt : COLUMN) {
            if ((x = pt.matcher(m)).find()) {
                boolean sqlite = pt.pattern().startsWith("table ");
                String col = sqlite ? x.group(2) : x.group(1);
                String table = sqlite ? x.group(1) : x.groupCount() >= 2 && x.group(2) != null ? x.group(2) : sqlTable(m);
                return unknownColumn(col, table, fr);
            }
        }
        for (Pattern pt : TABLE) {
            if ((x = pt.matcher(m)).find()) {
                return unknownTable(x.group(1));
            }
        }
        if ((x = RELATION.matcher(m)).find()) {
            return relation(x.group(1), x.group(2), fr);
        }
        if ((x = CLASS.matcher(m)).find()) {
            String cls = x.group(1) != null ? x.group(1) : x.group(2) != null ? x.group(2) : x.group(3);
            return missingClass(cls, fr);
        }
        if ((x = CONTROLLER_METHOD.matcher(m)).find()) {
            return method(x.group(1), x.group(2), fr);
        }
        if ((x = METHOD.matcher(m)).find()) {
            return method(x.group(1), x.group(2), fr);
        }
        if ((x = NULL_PROPERTY.matcher(m)).find()) {
            return nullProperty(x.group(1), fr);
        }
        if ((x = UNDEFINED_VAR.matcher(m)).find() && m.contains("View:")) {
            return undefinedVariable(x.group(1), m);
        }
        if (CSRF.matcher(m).find()) {
            return csrf(fr);
        }
        if (NO_KEY.matcher(m).find()) {
            Fix f = new Fix("command", "**Error fix** - the application has no encryption key (APP_KEY in .env is empty).");
            f.commands.add("php artisan key:generate");
            return f.line("Run `php artisan key:generate`: it writes a new APP_KEY into .env. Do it once per copy of "
                    + "the project (never share the key).");
        }
        if (VITE.matcher(m).find()) {
            Fix f = new Fix("command", "**Error fix** - the pages ask Vite for the CSS/JS files, and they are not built.");
            f.commands.add("npm run build");
            return f.line("Run `npm install` once, then `npm run build` (or keep `npm run dev` running while you work).");
        }
        return null;
    }

    // ---------------------------------------------------------------- mass assignment

    private Fix fillable(String column, String modelClass) {
        String name = modelClass.replaceFirst("^.*\\\\", "");
        LaravelIndex.Model mo = idx.models.get(name);
        Fix f = new Fix("fillable", "**Error fix** - `" + column + "` was saved with create()/update(), but the model "
                + name + " does not allow it (mass assignment).");
        if (mo == null) {
            return f.line("The model file was not found; add '" + column + "' to its $fillable list.");
        }
        String before = p.read(mo.file);
        String after = PhpEdit.addToArrayProperty(before, "fillable", column);
        if (after == null) {
            if (before.contains("$guarded")) {
                return f.line(name + " uses $guarded: remove '" + column + "' from it (or use $fillable).");
            }
            after = PhpEdit.addProperty(before, "    /**\n     * The attributes that are mass assignable.\n     *\n"
                    + "     * @var list<string>\n     */\n    protected $fillable = [\n        '" + column + "',\n    ];\n");
            f.line("The model has no $fillable list yet; it gets one with '" + column + "'. Add the other columns your "
                    + "forms save to the same list.");
        } else {
            f.line("The fix adds '" + column + "' to the $fillable list of " + mo.file + ".");
        }
        if (after != null && !after.equals(before)) {
            f.changes.add(Change.edit(mo.file, before, after, "'" + column + "' may be saved with create()/update()"));
        }
        return f;
    }

    // ---------------------------------------------------------------- names with a typo

    private Fix wrongName(String kind, String wrong, java.util.Collection<String> known, List<String> frames,
            String callPattern, String label) {
        List<String> close = LaravelIndex.closest(wrong, known, 5);
        Fix f = new Fix(kind, "**Error fix** - " + label + " `" + wrong + "` does not exist in this project.");
        if (close.isEmpty()) {
            if (kind.equals("view")) {
                return f.line("No view has a similar name. Create resources/views/" + wrong.replace('.', '/')
                        + ".blade.php, or check the name.");
            }
            return f.line("No " + kind + " has a similar name." + (kind.equals("route") ? " Give the route a name "
                    + "with ->name('" + wrong + "') in routes/web.php, or check the name." : ""));
        }
        f.line("Names that exist: " + String.join(", ", close.stream().map(c -> "`" + c + "`").toList()) + ".");
        String best = close.get(0);
        boolean sure = close.size() == 1 || LaravelIndex.distance(wrong.toLowerCase(), best.toLowerCase())
                < LaravelIndex.distance(wrong.toLowerCase(), close.get(1).toLowerCase());
        if (!sure) {
            return f.line("Several names are close, so nothing is changed: use the right one in the code.");
        }
        Pattern use = Pattern.compile("(" + callPattern + ")(['\"]?)" + Pattern.quote(wrong) + "(['\"]|[\\s/>])");
        Set<String> files = new LinkedHashSet<>();
        for (String fr : frames) {
            files.add(fr.replaceFirst(":\\d+.*$", "").strip());
        }
        for (String file : files) {
            String before = p.read(file);
            if (before.isEmpty()) {
                continue;
            }
            Matcher u = use.matcher(before);
            if (u.find()) {
                String after = u.replaceAll(Matcher.quoteReplacement("") + "$1$2" + Matcher.quoteReplacement(best) + "$3");
                f.changes.add(Change.edit(file, before, after, label + " '" + wrong + "' -> '" + best + "'"));
            }
        }
        if (f.changes.isEmpty()) {
            for (String file : searchFiles(use)) {
                String before = p.read(file);
                String after = use.matcher(before).replaceAll("$1$2" + Matcher.quoteReplacement(best) + "$3");
                f.changes.add(Change.edit(file, before, after, label + " '" + wrong + "' -> '" + best + "'"));
            }
        }
        return f.line(f.changes.isEmpty() ? "Use `" + best + "` where the code says `" + wrong + "`."
                : "The fix uses `" + best + "` in " + f.changes.size() + " file" + (f.changes.size() == 1 ? "" : "s") + ".");
    }

    /** Files of the project (app, routes, views) that match, at most 6. */
    private List<String> searchFiles(Pattern use) {
        List<String> out = new ArrayList<>();
        for (String dir : new String[] {"app", "routes", "resources/views"}) {
            try (java.util.stream.Stream<java.nio.file.Path> s = java.nio.file.Files.walk(p.root.resolve(dir), 10)) {
                for (java.nio.file.Path f : (Iterable<java.nio.file.Path>) s.filter(x -> x.toString().endsWith(".php"))::iterator) {
                    String rel = p.root.relativize(f).toString().replace('\\', '/');
                    if (out.size() < 6 && use.matcher(p.read(rel)).find()) {
                        out.add(rel);
                    }
                }
            } catch (java.io.IOException | RuntimeException ex) {
                // folder missing
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- columns and tables

    private String sqlTable(String m) {
        int sql = m.indexOf("SQL: ");
        Matcher t = SQL_TABLE.matcher(sql >= 0 ? m.substring(sql) : m);
        return t.find() ? t.group(1) : "";
    }

    private Map<String, String> columnsOf(String table) {
        if (table == null || table.isEmpty()) {
            return null;
        }
        for (Map.Entry<String, Map<String, String>> e : idx.tables.entrySet()) {
            if (e.getKey().equalsIgnoreCase(table) || e.getKey().replaceFirst("^.*\\.", "").equalsIgnoreCase(table)) {
                return e.getValue();
            }
        }
        return null;
    }

    private Fix unknownColumn(String col, String table, List<String> frames) {
        Map<String, String> cols = columnsOf(table);
        Fix f = new Fix("column", "**Error fix** - the column `" + col + "` does not exist" + (table.isEmpty() ? ""
                : " in the table `" + table + "`") + ".");
        List<String> close = cols == null ? List.of() : LaravelIndex.closest(col, cols.keySet(), 3);
        if (!close.isEmpty()) {
            f.line("Columns with a similar name: " + String.join(", ", close.stream().map(c -> "`" + c + "`").toList())
                    + ". If the code has a typo, use the right name; the frames of the error point to: "
                    + (frames.isEmpty() ? "(none)" : String.join(", ", frames.subList(0, Math.min(3, frames.size())))) + ".");
            if (close.size() == 1) {
                Pattern use = Pattern.compile("(['\"])" + Pattern.quote(col) + "(['\"])");
                for (String fr : frames) {
                    String file = fr.replaceFirst(":\\d+.*$", "").strip();
                    String before = p.read(file);
                    if (!before.isEmpty() && use.matcher(before).find() && f.changes.stream().noneMatch(c -> c.path.equals(file))) {
                        f.changes.add(Change.edit(file, before, use.matcher(before).replaceAll("$1"
                                + Matcher.quoteReplacement(close.get(0)) + "$2"), "Column '" + col + "' -> '" + close.get(0) + "'"));
                    }
                }
            }
            return f;
        }
        if (table.isEmpty()) {
            return f.line("Add the column with a migration, or check the name in the code.");
        }
        // a new migration that adds the column
        EntitySpec.Field fld = new EntitySpec.Field();
        fld.name = col;
        fld.type = SpecParser.guessType(col);
        fld.nullable = true;
        String name = "database/migrations/" + clock.format(DateTimeFormatter.ofPattern("yyyy_MM_dd_HHmmss")) + "_add_"
                + col.toLowerCase() + "_to_" + table + "_table.php";
        String column = fld.isForeign() ? "$table->foreignId('" + col + "')->nullable()" : CrudGenerator.column(fld);
        f.changes.add(Change.create(name, "<?php\n\nuse Illuminate\\Database\\Migrations\\Migration;\n"
                + "use Illuminate\\Database\\Schema\\Blueprint;\nuse Illuminate\\Support\\Facades\\Schema;\n\n"
                + "return new class extends Migration\n{\n    public function up(): void\n    {\n"
                + "        Schema::table('" + table + "', function (Blueprint $table) {\n            " + column + ";\n"
                + "        });\n    }\n\n    public function down(): void\n    {\n"
                + "        Schema::table('" + table + "', function (Blueprint $table) {\n            $table->dropColumn('"
                + col + "');\n        });\n    }\n};\n", "Add the column " + col + " to " + table));
        f.commands.add("php artisan migrate");
        return f.line("No column has a similar name, so the fix is a migration that adds `" + col + "` (" + fld.type
                + ", optional) to `" + table + "`; change the type in the migration if needed, then run php artisan migrate."
                + (cols == null ? "" : " Add it to the model's $fillable list and the form too if users fill it in "
                + "(or ask: *add a field " + col + " to " + table + "*)."));
    }

    private Fix unknownTable(String table) {
        Fix f = new Fix("table", "**Error fix** - the table `" + table + "` is not in the database.");
        boolean migration = false;
        for (String t : p.tables.keySet()) {
            if (t.equalsIgnoreCase(table)) {
                migration = true;
            }
        }
        if (migration) {
            f.commands.add("php artisan migrate");
            return f.line("A migration of the project creates it, so it has not run on this database yet: run "
                    + "`php artisan migrate`.");
        }
        List<String> close = LaravelIndex.closest(table, p.tables.keySet(), 3);
        LaravelIndex.Model owner = null;
        for (LaravelIndex.Model m : idx.models.values()) {
            if (m.table.equalsIgnoreCase(table)) {
                owner = m;
            }
        }
        if (!close.isEmpty() && owner != null) {
            String before = p.read(owner.file);
            String after = before.contains("$table") ? before.replaceFirst("(protected\\s+\\$table\\s*=\\s*['\"])"
                    + Pattern.quote(owner.table) + "(['\"])", "$1" + Matcher.quoteReplacement(close.get(0)) + "$2")
                    : PhpEdit.addProperty(before, "    protected $table = '" + close.get(0) + "';\n");
            if (after != null && !after.equals(before) && close.size() == 1) {
                f.changes.add(Change.edit(owner.file, before, after, owner.name + " uses the table " + close.get(0)));
            }
            return f.line("The model " + owner.name + " looks for `" + table + "`; the database has "
                    + String.join(", ", close.stream().map(c -> "`" + c + "`").toList()) + "."
                    + (f.changes.isEmpty() ? " Set `protected $table` in the model to the right one." : " The fix sets "
                    + "`protected $table = '" + close.get(0) + "'` in " + owner.file + "."));
        }
        if (!close.isEmpty()) {
            return f.line("Tables with a similar name: " + String.join(", ", close.stream().map(c -> "`" + c + "`")
                    .toList()) + ".");
        }
        return f.line("No migration creates it. Ask for it, for example: *create a CRUD for " + table + " with name, ...*");
    }

    private Fix notNull(String col, String table) {
        Fix f = new Fix("null-column", "**Error fix** - `" + col + "` was saved empty, but the column does not allow "
                + "NULL" + (table == null || table.isEmpty() ? "" : " (table `" + table + "`)") + ".");
        LaravelIndex.Model mo = table == null || table.isEmpty() ? null : idx.modelOfTable(table);
        if (mo != null && !mo.fillable.isEmpty() && !mo.fillable.contains(col)) {
            String before = p.read(mo.file);
            String after = PhpEdit.addToArrayProperty(before, "fillable", col);
            if (after != null) {
                f.changes.add(Change.edit(mo.file, before, after, "'" + col + "' may be saved with create()/update()"));
                return f.line("The model " + mo.name + " leaves `" + col + "` out of $fillable, so create()/update() drop "
                        + "it. The fix adds it.");
            }
        }
        return f.line("Make the form send it and the validation require it ('required'), give it a default in the "
                + "migration (->default(...)), or allow NULL (->nullable()) if it may be empty.");
    }

    // ---------------------------------------------------------------- classes, relations, methods

    private Fix missingClass(String cls, List<String> frames) {
        String shortName = cls.replaceFirst("^.*\\\\", "");
        String full = idx.classNamed(shortName);
        Fix f = new Fix("class", "**Error fix** - PHP cannot find the class `" + cls + "`.");
        if (!full.isEmpty() && !full.equals(cls)) {
            for (String fr : frames) {
                String file = fr.replaceFirst(":\\d+.*$", "").strip();
                String before = p.read(file);
                if (before.isEmpty() || !before.contains(shortName)) {
                    continue;
                }
                String after = before;
                if (cls.contains("\\")) {
                    after = after.replace(cls, full);
                }
                if (!Pattern.compile("(?m)^use\\s+" + Pattern.quote(full) + "\\s*;").matcher(after).find()) {
                    after = CrudGenerator.withUse(after.replaceFirst("(?m)^use\\s+[\\w\\\\]*\\\\" + shortName + "\\s*;\\n?", ""), full);
                }
                if (!after.equals(before)) {
                    f.changes.add(Change.edit(file, before, after, "use " + full));
                    break;
                }
            }
            return f.line("The class is `" + full + "` (" + idx.classFiles.get(full) + ")." + (f.changes.isEmpty()
                    ? " Add `use " + full + ";` to the file that uses it." : " The fix adds `use " + full + ";`."));
        }
        List<String> close = LaravelIndex.closest(shortName, idx.classes.keySet(), 3);
        if (!close.isEmpty()) {
            return f.line("Classes with a similar name: " + String.join(", ", close.stream().map(c -> "`" + c + "`").toList())
                    + ".");
        }
        if (cls.startsWith("App\\")) {
            return f.line("No class of the project has that name. If you just created it, run `composer dump-autoload`;"
                    + " check that the namespace matches the folder.");
        }
        return f.line("If it comes from a package, install it with composer; otherwise check the name and the `use` line.");
    }

    private Fix relation(String rel, String modelClass, List<String> frames) {
        String name = modelClass.replaceFirst("^.*\\\\", "");
        LaravelIndex.Model mo = idx.models.get(name);
        Fix f = new Fix("relation", "**Error fix** - the model " + name + " has no relation `" + rel + "()`.");
        if (mo == null) {
            return f;
        }
        List<String> close = LaravelIndex.closest(rel, mo.relations.keySet(), 3);
        if (close.isEmpty()) {
            return f.line(name + "'s relations: " + (mo.relations.isEmpty() ? "none" : String.join(", ", mo.relations
                    .keySet())) + ". Add the relation method to " + mo.file + ", or ask: *" + name + " belongs to ...*");
        }
        f.line("Relations with a similar name: " + String.join(", ", close.stream().map(c -> "`" + c + "`").toList()) + ".");
        if (close.size() == 1) {
            Pattern use = Pattern.compile("(['\"])" + Pattern.quote(rel) + "((?:\\.\\w+)*['\"])");
            for (String fr : frames) {
                String file = fr.replaceFirst(":\\d+.*$", "").strip();
                String before = p.read(file);
                if (!before.isEmpty() && use.matcher(before).find() && f.changes.stream().noneMatch(c -> c.path.equals(file))) {
                    f.changes.add(Change.edit(file, before, use.matcher(before).replaceAll("$1"
                            + Matcher.quoteReplacement(close.get(0)) + "$2"), "Relation '" + rel + "' -> '" + close.get(0) + "'"));
                }
            }
        }
        return f;
    }

    private Fix method(String cls, String method, List<String> frames) {
        String name = cls.replaceFirst("^.*\\\\", "");
        Fix f = new Fix("method", "**Error fix** - `" + name + "` has no method `" + method + "()`.");
        List<String> methods = new ArrayList<>();
        LaravelIndex.Model mo = idx.models.get(name);
        if (mo != null) {
            for (String mm : mo.methods.keySet()) {
                methods.add(mm.startsWith("scope") && mm.length() > 5 ? Character.toLowerCase(mm.charAt(5)) + mm.substring(6) : mm);
            }
        }
        for (String a : idx.actions.keySet()) {
            if (a.startsWith(name + "@")) {
                methods.add(a.substring(name.length() + 1));
            }
        }
        List<String> close = LaravelIndex.closest(method, methods, 3);
        if (close.isEmpty()) {
            return f.line(methods.isEmpty() ? "Check the class name and the method name."
                    : "Its methods: " + String.join(", ", methods.subList(0, Math.min(15, methods.size()))) + ".");
        }
        f.line("Methods with a similar name: " + String.join(", ", close.stream().map(c -> "`" + c + "`").toList()) + ".");
        if (close.size() == 1 && name.endsWith("Controller")) {
            Pattern use = Pattern.compile("(" + Pattern.quote(name) + "::class\\s*,\\s*['\"])" + Pattern.quote(method) + "(['\"])"
                    + "|(" + Pattern.quote(name) + "@)" + Pattern.quote(method) + "(['\"])");
            for (String file : searchFiles(use)) {
                String before = p.read(file);
                Matcher u = use.matcher(before);
                StringBuilder sb = new StringBuilder();
                while (u.find()) {
                    u.appendReplacement(sb, Matcher.quoteReplacement((u.group(1) != null ? u.group(1) : u.group(3))
                            + close.get(0) + (u.group(2) != null ? u.group(2) : u.group(4))));
                }
                u.appendTail(sb);
                f.changes.add(Change.edit(file, before, sb.toString(), name + "@" + method + " -> " + close.get(0)));
            }
        }
        return f;
    }

    // ---------------------------------------------------------------- views

    private Fix nullProperty(String prop, List<String> frames) {
        Fix f = new Fix("null", "**Error fix** - the code reads `->" + prop + "` from something that is null (a "
                + "relation without a row, or a find() that found nothing).");
        for (String fr : frames) {
            Matcher at = Pattern.compile("^(.+?):(\\d+)").matcher(fr.strip());
            if (!at.find()) {
                continue;
            }
            String file = at.group(1);
            int line = Integer.parseInt(at.group(2));
            String before = p.read(file);
            String[] lines = before.split("\n", -1);
            if (line < 1 || line > lines.length) {
                continue;
            }
            Matcher u = Pattern.compile("(\\$\\w+(?:(?:\\?)?->\\w+)*)->(" + Pattern.quote(prop) + ")\\b").matcher(lines[line - 1]);
            if (u.find() && !u.group(1).endsWith("?")) {
                lines[line - 1] = lines[line - 1].substring(0, u.end(1)) + "?" + lines[line - 1].substring(u.end(1));
                f.changes.add(Change.edit(file, before, String.join("\n", lines), "Read ->" + prop + " only when there is a value"));
                return f.line("The fix uses `?->` on " + file + " line " + line + ", so an empty value shows nothing "
                        + "instead of an error. If it should never be empty, check the data (or use findOrFail()).");
            }
        }
        return f.line("Use `?->` (or `optional()`) where the value may be missing, or findOrFail() so a missing row is a "
                + "404 page.");
    }

    private Fix undefinedVariable(String var, String message) {
        Matcher v = Pattern.compile("View: ([^)]+?\\.blade\\.php)").matcher(message);
        String view = "";
        if (v.find()) {
            String file = v.group(1).replace('\\', '/');
            int at = file.indexOf("resources/views/");
            view = at < 0 ? "" : file.substring(at + 16).replaceFirst("\\.blade\\.php$", "").replace('/', '.');
        }
        Fix f = new Fix("variable", "**Error fix** - the view " + (view.isEmpty() ? "" : "`" + view + "` ") + "uses `$"
                + var + "`, but the controller does not give it.");
        if (!view.isEmpty()) {
            for (Map.Entry<String, LaravelIndex.Loc> a : idx.actions.entrySet()) {
                String text = p.read(a.getValue().file);
                if (text.contains("'" + view + "'")) {
                    f.line("It is opened by " + a.getKey() + " (" + a.getValue().file + "): pass it there, for example "
                            + "`return view('" + view + "', compact('" + var + "'));` or `->with('" + var + "', $" + var + ")`.");
                    return f;
                }
            }
        }
        return f.line("Pass it to the view (`compact('" + var + "')`), or write `{{ $" + var + " ?? '' }}` in the view "
                + "if it may be missing.");
    }

    private static final Pattern FORM = Pattern.compile("(?is)<form\\b([^>]*)>(.*?)</form>");

    private Fix csrf(List<String> frames) {
        Fix f = new Fix("csrf", "**Error fix** - a form was sent without its CSRF token (error 419, page expired).");
        for (Map.Entry<String, LaravelIndex.Loc> e : idx.views.entrySet()) {
            String file = e.getValue().file;
            String before = p.read(file);
            if (!before.contains("<form")) {
                continue;
            }
            Matcher m = FORM.matcher(before);
            StringBuilder sb = new StringBuilder();
            boolean changed = false;
            while (m.find()) {
                String attrs = m.group(1);
                String body = m.group(2);
                boolean post = Pattern.compile("(?i)method\\s*=\\s*['\"]?post").matcher(attrs).find();
                boolean has = body.contains("@csrf") || body.contains("csrf_field") || body.contains("csrf_token")
                        || body.contains("_token");
                if (post && !has) {
                    String indent = "\n    ";
                    Matcher ind = Pattern.compile("\\n([ \\t]*)\\S").matcher(body);
                    if (ind.find()) {
                        indent = "\n" + ind.group(1);
                    }
                    m.appendReplacement(sb, Matcher.quoteReplacement("<form" + attrs + ">" + indent + "@csrf" + body + "</form>"));
                    changed = true;
                } else {
                    m.appendReplacement(sb, Matcher.quoteReplacement(m.group()));
                }
            }
            m.appendTail(sb);
            if (changed) {
                f.changes.add(Change.edit(file, before, sb.toString(), "@csrf in the form"));
            }
        }
        if (f.changes.isEmpty()) {
            return f.line("Every POST form of the views has @csrf. Other causes: the session expired (log in again), "
                    + "SESSION_DOMAIN or the session cookie do not match the address you use, or a JavaScript request does "
                    + "not send the X-CSRF-TOKEN header (add `<meta name=\"csrf-token\" content=\"{{ csrf_token() }}\">`).");
        }
        return f.line(f.changes.size() + " form file" + (f.changes.size() == 1 ? "" : "s") + " without @csrf: the fix adds "
                + "it right after the <form> tag.");
    }
}
