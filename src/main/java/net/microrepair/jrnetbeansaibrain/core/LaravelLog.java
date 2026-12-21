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
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The newest error in storage/logs, made short and safer to send: the values in SQL, "Duplicate entry" values, the
 * call arguments in the stack trace and the log context (user ids, request data) are left out. The AI itself never
 * reads the log file.
 */
public final class LaravelLog {

    private LaravelLog() {
    }

    /** One error of the log. */
    public static final class Entry {
        public String file = "";
        public String time = "";
        public String level = "";
        /** Exception class, "" when it was a plain log message. */
        public String exception = "";
        public String message = "";
        /** "app/Http/Controllers/PostController.php:31" lines, the project's own files first. */
        public final List<String> frames = new ArrayList<>();

        /** The text for the AI. */
        public String describe() {
            StringBuilder b = new StringBuilder();
            b.append('[').append(time).append("] ").append(level);
            if (!exception.isEmpty()) {
                b.append(' ').append(exception);
            }
            b.append("\n").append(message);
            if (!frames.isEmpty()) {
                b.append("\n\nWhere (the project's files first):");
                for (String f : frames) {
                    b.append("\n  ").append(f);
                }
            }
            return b.toString();
        }
    }

    private static final int TAIL = 3_000_000;
    private static final Pattern HEAD = Pattern.compile("(?m)^\\[(\\d{4}-\\d\\d-\\d\\d[ T][^\\]]{5,40})\\] [\\w.-]+\\."
            + "(DEBUG|INFO|NOTICE|WARNING|ERROR|CRITICAL|ALERT|EMERGENCY): ");
    private static final Pattern OBJECT = Pattern.compile("\\[object\\] \\(([\\w\\\\/]+)\\(code: [^)]*\\): ");
    private static final Pattern AT = Pattern.compile(" at ((?:[A-Za-z]:)?[\\\\/][^\\n]*?\\.php):(\\d+)\\)");
    private static final Pattern FRAME = Pattern.compile("(?m)^#\\d+ (.+?\\.php)\\((\\d+)\\): ?([^\\n]*)$");

    /** The newest laravel*.log file, or null. */
    public static Path newest(Path root) {
        Path dir = root.resolve("storage/logs");
        if (!Files.isDirectory(dir)) {
            return null;
        }
        Path best = null;
        long at = -1;
        try (Stream<Path> s = Files.list(dir)) {
            for (Path p : (Iterable<Path>) s::iterator) {
                String n = p.getFileName().toString();
                if (n.startsWith("laravel") && n.endsWith(".log") && Files.isRegularFile(p) && Files.size(p) > 0) {
                    long t = Files.getLastModifiedTime(p).toMillis();
                    if (t > at) {
                        at = t;
                        best = p;
                    }
                }
            }
        } catch (IOException ex) {
            return best;
        }
        return best;
    }

    /** The last error of the newest log, or null when there is none. */
    public static Entry lastError(Path root) throws IOException {
        Path log = newest(root);
        if (log == null) {
            return null;
        }
        Entry e = parse(tail(log), root);
        if (e != null) {
            e.file = "storage/logs/" + log.getFileName();
        }
        return e;
    }

    private static String tail(Path p) throws IOException {
        try (RandomAccessFile f = new RandomAccessFile(p.toFile(), "r")) {
            long from = Math.max(0, f.length() - TAIL);
            byte[] b = new byte[(int) (f.length() - from)];
            f.seek(from);
            f.readFully(b);
            return new String(b, StandardCharsets.UTF_8).replace("\r\n", "\n");
        }
    }

    static Entry parse(String log, Path root) {
        Matcher m = HEAD.matcher(log);
        int body = -1;
        int end = -1;
        String time = "";
        String level = "";
        while (m.find()) {
            if (body >= 0 && end < 0) {
                end = m.start();
            }
            if (m.group(2).matches("ERROR|CRITICAL|ALERT|EMERGENCY")) {
                body = m.end();
                end = -1;
                time = m.group(1);
                level = m.group(2);
            }
        }
        if (body < 0) {
            return null;
        }
        String t = log.substring(body, end < 0 ? log.length() : end);
        Entry e = new Entry();
        e.time = time;
        e.level = level;
        int ctx = t.indexOf(" {\"");
        String first = ctx >= 0 ? t.substring(0, ctx) : t.split("\n\\[stacktrace\\]|\n#0 ", 2)[0];
        String rest = ctx >= 0 ? t.substring(ctx) : t;
        Matcher o = OBJECT.matcher(rest);
        if (o.find()) {
            e.exception = o.group(1).replace('/', '\\').replace("\\\\", "\\");
        }
        e.message = redact(relative(first.strip(), root));
        if (e.message.length() > 1500) {
            e.message = e.message.substring(0, 1500) + "...";
        }
        List<String> own = new ArrayList<>();
        List<String> vendor = new ArrayList<>();
        // a Blade error names its view in the message; the stack only has the compiled copy in storage/framework
        Matcher v = Pattern.compile("\\(View: ([^)\\n]+\\.blade\\.php)\\)").matcher(first);
        while (v.find()) {
            String view = relative(v.group(1), root).replace('\\', '/');
            if (!own.contains(view)) {
                own.add(view);
            }
        }
        Matcher a = AT.matcher(rest.replace("\\\\", "\\"));
        if (a.find()) {
            add(own, vendor, a.group(1), a.group(2), "", root);
        }
        Matcher f = FRAME.matcher(rest);
        while (f.find()) {
            add(own, vendor, f.group(1), f.group(2), call(f.group(3)), root);
        }
        e.frames.addAll(own.size() > 10 ? own.subList(0, 10) : own);
        e.frames.addAll(vendor.size() > 3 ? vendor.subList(0, 3) : vendor);
        return e;
    }

    private static void add(List<String> own, List<String> vendor, String file, String line, String call, Path root) {
        String rel = relative(file, root).replace('\\', '/');
        String s = rel + ":" + line + (call.isEmpty() ? "" : "  " + call);
        boolean out = rel.contains("vendor/") || rel.contains("storage/framework/") || rel.startsWith("/") || rel.matches("^[A-Za-z]:.*")
                || rel.equals("public/index.php") || rel.equals("artisan") || rel.equals("server.php");
        List<String> to = out ? vendor : own;
        if (!to.contains(s)) {
            to.add(s);
        }
    }

    /** "PostController->store('John', Object(...))" without its arguments, which can hold private values. */
    private static String call(String c) {
        int p = c.indexOf('(');
        String n = p < 0 ? c : c.substring(0, p) + "()";
        return n.length() > 160 ? n.substring(0, 160) : n;
    }

    private static String relative(String s, Path root) {
        String a = root.toAbsolutePath().toString();
        String r = s;
        for (String v : new String[] {a, a.replace('\\', '/'), a.replace("\\", "\\\\")}) {
            r = r.replaceAll("(?i)" + Pattern.quote(v) + "[\\\\/]+", "");
        }
        return r;
    }

    /** Take out the values that an exception message repeats from the database or the request. */
    static String redact(String msg) {
        String s = msg.replaceAll("(?is)(Duplicate entry )'.*?'( for key)", "$1'[value]'$2")
                .replaceAll("(?i)(Incorrect [\\w ]+ value: )'[^']*'", "$1'[value]'")
                .replaceAll("(?i)(Key \\([^)]*\\)=)\\([^)]*\\)", "$1([value])");
        int sql = s.indexOf("SQL: ");
        if (sql < 0) {
            return s;
        }
        String q = s.substring(sql);
        q = q.replaceAll("(?is)(\\bvalues\\s*)\\(.*\\)", "$1([values]))");
        q = q.replaceAll("(?is)(\\bin\\s*)\\((?!\\s*select\\b)[^)]*\\)", "$1([values])");
        q = q.replaceAll("(?is)(\\bbetween\\s+).*?(\\s+and\\s+).*?(?=\\s+(?:and|or|order|group|limit)\\b|\\)|$)",
                "$1[value]$2[value]");
        // "`col` = value" up to the next column, keyword or the end; a compared column (`a`.`b`) stays
        q = q.replaceAll("(?is)((?:<>|!=|<=|>=|=|<|>|\\blike)\\s+)(?![`\"\\[]|\\(select)(.*?)"
                + "(?=,\\s*[`\"]|\\s+(?:where|and|or|order by|group by|having|limit|union)\\b|\\)|$)", "$1[value]");
        return s.substring(0, sql) + q;
    }
}
