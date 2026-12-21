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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Laravel facts for the system prompt, read once per chat so the agent needs fewer tool calls: the table
 * columns built from the migrations, the names of the .env settings (never their values), and optionally
 * the routes from {@code php artisan route:list} (off by default: it starts the application).
 */
public final class LaravelFacts {

    private LaravelFacts() {
    }

    private static final Pattern SCHEMA = Pattern.compile("Schema::(create|table)\\s*\\(\\s*['\"](\\w+)['\"]");
    private static final Pattern COLUMN = Pattern.compile("\\$table->(\\w+)\\(\\s*(?:['\"](\\w+)['\"])?");
    private static final Pattern DROP = Pattern.compile("\\$table->dropColumn\\(\\s*\\[?([^)\\]]*)");
    private static final Pattern RENAME = Pattern.compile(
            "\\$table->renameColumn\\(\\s*['\"](\\w+)['\"]\\s*,\\s*['\"](\\w+)['\"]");
    private static final Pattern ENV_NAME = Pattern.compile("(?m)^\\s*(?:export\\s+)?([A-Z][A-Z0-9_]*)\\s*=");

    /** Table -> columns (name -> type), from the migrations' up() methods in file (date) order. */
    public static Map<String, Map<String, String>> tables(Path root) {
        Map<String, Map<String, String>> tables = new TreeMap<>();
        Path dir = root.resolve("database").resolve("migrations");
        if (!Files.isDirectory(dir)) {
            return tables;
        }
        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.walk(dir, 3)) {
            s.filter(p -> p.getFileName().toString().endsWith(".php") && Files.isRegularFile(p)).forEach(files::add);
        } catch (IOException ex) {
            return tables;
        }
        files.sort((a, b) -> a.getFileName().toString().compareTo(b.getFileName().toString()));
        for (Path f : files) {
            String t;
            try {
                t = Files.readString(f, StandardCharsets.UTF_8);
            } catch (IOException | RuntimeException ex) {
                continue;
            }
            int down = t.indexOf("function down");
            if (down > 0) {
                t = t.substring(0, down);
            }
            Matcher s = SCHEMA.matcher(t);
            List<int[]> starts = new ArrayList<>();
            List<String> names = new ArrayList<>();
            List<Boolean> creates = new ArrayList<>();
            while (s.find()) {
                starts.add(new int[] {s.start(), s.end()});
                names.add(s.group(2));
                creates.add(s.group(1).equals("create"));
            }
            for (int k = 0; k < starts.size(); k++) {
                String body = t.substring(starts.get(k)[1], k + 1 < starts.size() ? starts.get(k + 1)[0] : t.length());
                Map<String, String> cols = creates.get(k) ? new LinkedHashMap<>()
                        : tables.computeIfAbsent(names.get(k), x -> new LinkedHashMap<>());
                if (creates.get(k)) {
                    tables.put(names.get(k), cols);
                }
                Matcher d = DROP.matcher(body);
                while (d.find()) {
                    for (String c : d.group(1).split(",")) {
                        cols.remove(c.replaceAll("['\"\\s]", ""));
                    }
                }
                Matcher rn = RENAME.matcher(body);
                while (rn.find()) {
                    Map<String, String> renamed = new LinkedHashMap<>();
                    for (Map.Entry<String, String> e : cols.entrySet()) {
                        renamed.put(e.getKey().equals(rn.group(1)) ? rn.group(2) : e.getKey(), e.getValue());
                    }
                    cols.clear();
                    cols.putAll(renamed);
                }
                Matcher c = COLUMN.matcher(body);
                while (c.find()) {
                    String type = c.group(1);
                    String col = c.group(2);
                    switch (type) {
                        case "id":
                            cols.put(col == null ? "id" : col, "id");
                            break;
                        case "timestamps": case "timestampsTz": case "nullableTimestamps":
                            cols.put("created_at", "timestamp");
                            cols.put("updated_at", "timestamp");
                            break;
                        case "softDeletes": case "softDeletesTz":
                            cols.put("deleted_at", "timestamp");
                            break;
                        case "rememberToken":
                            cols.put("remember_token", "string");
                            break;
                        case "morphs": case "nullableMorphs":
                            if (col != null) {
                                cols.put(col + "_id", "bigint");
                                cols.put(col + "_type", "string");
                            }
                            break;
                        case "dropColumn": case "renameColumn": case "index": case "unique": case "primary":
                        case "foreign": case "dropForeign": case "dropIndex": case "dropUnique": case "dropTimestamps":
                        case "engine": case "charset": case "collation": case "comment": case "after":
                            break;
                        default:
                            if (col != null) {
                                cols.put(col, type);
                            }
                    }
                }
            }
        }
        return tables;
    }

    /** Names of the .env settings (never their values); .env.example when there is no .env. */
    public static List<String> envNames(Path root) {
        Path env = root.resolve(".env");
        if (!Files.isRegularFile(env)) {
            env = root.resolve(".env.example");
        }
        List<String> out = new ArrayList<>();
        if (!Files.isRegularFile(env)) {
            return out;
        }
        try {
            Matcher m = ENV_NAME.matcher(Files.readString(env, StandardCharsets.UTF_8));
            while (m.find()) {
                out.add(m.group(1));
            }
        } catch (IOException | RuntimeException ex) {
            // unreadable: no names
        }
        return out;
    }

    /** php artisan route:list as compact lines (METHOD uri name -> action), or "" when it fails. */
    @SuppressWarnings("unchecked")
    public static String routes(Path root, int timeoutSec) {
        CommandRunner.Result r;
        try {
            r = new CommandRunner().run("php artisan route:list --json --no-ansi", root, timeoutSec, null);
        } catch (IOException ex) {
            return "";
        }
        String out = r.output.toString();
        int start = out.indexOf('[');
        if (r.exit != 0 || start < 0) {
            return "";
        }
        try {
            Object v = Json.parse(out.substring(start).trim());
            StringBuilder b = new StringBuilder();
            for (Object o : (List<Object>) v) {
                Map<String, Object> m = (Map<String, Object>) o;
                String method = String.valueOf(m.get("method")).replace("|HEAD", "");
                String uri = String.valueOf(m.get("uri"));
                if (uri.startsWith("_ignition") || uri.startsWith("_debugbar") || uri.startsWith("telescope")
                        || uri.startsWith("sanctum/") || uri.startsWith("livewire/") || uri.equals("up")) {
                    continue;
                }
                Object name = m.get("name");
                String action = String.valueOf(m.get("action")).replace("App\\Http\\Controllers\\", "");
                b.append(method).append(' ').append(uri);
                if (name != null && !"null".equals(String.valueOf(name))) {
                    b.append("  name=").append(name);
                }
                b.append("  -> ").append(action).append('\n');
            }
            return b.toString();
        } catch (RuntimeException ex) {
            return "";
        }
    }

    /** The facts as a prompt section (at most {@code maxChars}), "" when there is nothing to say. */
    public static String facts(Path root, boolean columns, boolean env, String routes, int maxChars) {
        StringBuilder b = new StringBuilder();
        if (columns) {
            Map<String, Map<String, String>> tables = tables(root);
            if (!tables.isEmpty()) {
                b.append("Database tables (from the migrations; read the migration before relying on details):\n");
                int n = 0;
                for (Map.Entry<String, Map<String, String>> e : tables.entrySet()) {
                    List<String> cols = new ArrayList<>();
                    e.getValue().forEach((c, ty) -> cols.add(ty.isEmpty() || ty.equals("id") ? c : c + " " + ty));
                    String line = "- " + e.getKey() + ": " + String.join(", ", cols) + "\n";
                    if (b.length() + line.length() > maxChars * 2 / 3) {
                        b.append("- ... (").append(tables.size() - n).append(" more tables)\n");
                        break;
                    }
                    b.append(line);
                    n++;
                }
            }
        }
        if (routes != null && !routes.isBlank()) {
            String r = routes.strip();
            int room = Math.max(0, maxChars - b.length() - 300);
            if (r.length() > room) {
                r = r.substring(0, room) + "\n... (more routes)";
            }
            b.append(b.length() > 0 ? "\n" : "").append("Routes (php artisan route:list):\n").append(r).append('\n');
        }
        if (env) {
            List<String> names = envNames(root);
            if (!names.isEmpty()) {
                b.append(b.length() > 0 ? "\n" : "").append(".env settings (names only, values hidden): ")
                        .append(String.join(", ", names)).append('\n');
            }
        }
        String s = b.toString();
        return s.length() > maxChars ? s.substring(0, maxChars) : s;
    }
}
