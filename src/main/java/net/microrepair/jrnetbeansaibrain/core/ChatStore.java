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
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Saved chats of one project, kept in the NetBeans user folder (never in the project): one JSON file per
 * chat with what the window showed and the conversation the AI sees, so a chat can be reopened and
 * continued. The files are on this PC only.
 */
public final class ChatStore {

    /** One saved chat in the list. */
    public static final class Info {
        public final Path file;
        public final String title;
        public final long updated;
        public final int questions;
        public final String provider;

        Info(Path file, String title, long updated, int questions, String provider) {
            this.file = file;
            this.title = title;
            this.updated = updated;
            this.questions = questions;
            this.provider = provider;
        }
    }

    private final Path dir;

    /** @param base the plugin's folder in the NetBeans user folder */
    public ChatStore(Path base, Path projectRoot) {
        String name = projectRoot.getFileName() == null ? "project" : projectRoot.getFileName().toString();
        name = name.replaceAll("[^A-Za-z0-9._-]", "_");
        String key = projectRoot.toAbsolutePath().normalize().toString().toLowerCase(Locale.ROOT);
        this.dir = base.resolve("chats").resolve(name + "-" + Integer.toHexString(key.hashCode()));
    }

    public Path dir() {
        return dir;
    }

    /** A new chat id (file name without .json). */
    public static String newId() {
        return java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
                + "-" + Integer.toHexString((int) (Math.random() * 0xfff));
    }

    /** Write the chat (atomically). */
    public Path save(String id, String title, String provider, int questions, List<Map<String, Object>> entries,
            List<Map<String, Object>> history) throws IOException {
        Files.createDirectories(dir);
        Path f = dir.resolve(id + ".json");
        Map<String, Object> doc = Json.obj("version", 1, "title", title, "provider", provider,
                "updated", System.currentTimeMillis(), "questions", questions, "entries", entries, "history", history);
        Path tmp = dir.resolve(id + ".json.tmp");
        Files.writeString(tmp, Json.write(doc), StandardCharsets.UTF_8);
        Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
        return f;
    }

    /** Saved chats, newest first. */
    public List<Info> list() {
        List<Info> out = new ArrayList<>();
        if (!Files.isDirectory(dir)) {
            return out;
        }
        try (Stream<Path> s = Files.list(dir)) {
            s.filter(p -> p.getFileName().toString().endsWith(".json")).forEach(p -> {
                Map<String, Object> m = read(p);
                if (m != null) {
                    Object u = m.get("updated");
                    long upd = u instanceof Number ? ((Number) u).longValue() : 0L;
                    out.add(new Info(p, Json.str(m, "title", "(untitled)"), upd, Json.num(m, "questions", 0),
                            Json.str(m, "provider", "")));
                }
            });
        } catch (IOException ex) {
            return out;
        }
        out.sort((a, b) -> Long.compare(b.updated, a.updated));
        return out;
    }

    /** The saved document, or null when it cannot be read. */
    public Map<String, Object> load(Path f) {
        return read(f);
    }

    public void delete(Path f) throws IOException {
        if (f.startsWith(dir)) {
            Files.deleteIfExists(f);
        }
    }

    private static Map<String, Object> read(Path p) {
        try {
            return Json.parseObjectOrNull(Files.readString(p, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException ex) {
            return null;
        }
    }

    /** "Add the users table" from the first question, at most 70 characters. */
    public static String title(String firstQuestion) {
        String t = firstQuestion == null ? "" : firstQuestion.strip().replaceAll("\\s+", " ");
        return t.isEmpty() ? "(untitled)" : t.length() > 70 ? t.substring(0, 67) + "..." : t;
    }

    // ---------------------------------------------------------------- project notes

    /**
     * Add a note line to the project notes ({@code memoryFile}, or JRBRAIN.md when there is none).
     * Returns the file name written.
     */
    public static String addNote(Path root, String memoryFile, String note) throws IOException {
        String name = memoryFile == null || memoryFile.isBlank() ? "JRBRAIN.md" : memoryFile;
        Path f = root.resolve(name);
        String clean = note.strip().replaceAll("\\s+", " ");
        if (Files.isRegularFile(f)) {
            String old = Files.readString(f, StandardCharsets.UTF_8);
            if (old.contains(clean)) {
                return name;
            }
            String nl = old.contains("\r\n") ? "\r\n" : "\n";
            String add = (old.isEmpty() || old.endsWith("\n") ? "" : nl) + "- " + clean + nl;
            Files.writeString(f, old + add, StandardCharsets.UTF_8);
        } else {
            Files.writeString(f, "# Project notes for JR NetBeans AI Brain\n\nThe AI reads this file at the start of "
                    + "every chat. Write your rules and facts about the project here.\n\n- " + clean + "\n",
                    StandardCharsets.UTF_8);
        }
        return name;
    }

    /** The "REMEMBER: ..." notes in an answer. */
    public static List<String> rememberLines(String answer) {
        List<String> out = new ArrayList<>();
        if (answer == null) {
            return out;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(?m)^\\s*(?:[-*>]\\s*)?\\**REMEMBER:?\\**:?\\s*(.+?)\\s*$").matcher(answer);
        while (m.find()) {
            String n = m.group(1).replaceAll("^[*`\\s]+|[*`\\s]+$", "");
            if (n.length() >= 5 && !out.contains(n)) {
                out.add(n);
            }
        }
        return out;
    }
}
