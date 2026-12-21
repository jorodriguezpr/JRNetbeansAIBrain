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
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Laravel knowledge cards for the guided agent: the plugin's own cards plus the project's .jrbrain/knowledge/*.md.
 * A card starts with "## title | tags: a, b". The cards that share the most words with a text are given to the
 * model, so a small model gets the exact Laravel facts it needs for one step without a large prompt.
 */
public final class Knowledge {

    /** One card. */
    public static final class Card {
        public final String title;
        public final Set<String> tags;
        public final String text;
        public final boolean project;
        /** The Laravel versions the card is for: 0 = any. */
        public final int minVersion;
        public final int maxVersion;

        Card(String title, Set<String> tags, String text, boolean project) {
            this(title, tags, text, project, 0, 0);
        }

        Card(String title, Set<String> tags, String text, boolean project, int min, int max) {
            this.title = title;
            this.tags = tags;
            this.text = text;
            this.project = project;
            this.minVersion = min;
            this.maxVersion = max;
        }

        /** True when the card is for Laravel {@code major} (or when the version is unknown). */
        public boolean fits(int major) {
            return major <= 0 || (minVersion == 0 || major >= minVersion) && (maxVersion == 0 || major <= maxVersion);
        }
    }

    private static final String[] BUILT_IN = {"/net/microrepair/jrnetbeansaibrain/knowledge/laravel.md",
        "/net/microrepair/jrnetbeansaibrain/knowledge/laravel-versions.md",
        "/net/microrepair/jrnetbeansaibrain/knowledge/laravel-expert.md"};
    private static volatile List<Card> builtIn;

    private final List<Card> cards = new ArrayList<>();
    /** The project's Laravel major version (0 = unknown): cards for other versions are not given. */
    private int major;

    private Knowledge() {
    }

    public int major() {
        return major;
    }

    /** Only cards for this Laravel version (0 = all). */
    public Knowledge forVersion(int major) {
        this.major = major;
        return this;
    }

    /** The built-in cards and those of the project (project cards first). */
    public static Knowledge load(Path root) {
        Knowledge k = new Knowledge();
        if (root != null) {
            Path dir = root.resolve(".jrbrain/knowledge");
            if (Files.isDirectory(dir)) {
                List<Path> files = new ArrayList<>();
                try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "*.md")) {
                    ds.forEach(files::add);
                } catch (IOException ex) {
                    // no project cards
                }
                files.sort(Comparator.naturalOrder());
                for (Path f : files) {
                    try {
                        k.cards.addAll(parse(Files.readString(f, StandardCharsets.UTF_8), true));
                    } catch (IOException ex) {
                        // unreadable card file
                    }
                }
            }
        }
        k.cards.addAll(builtIn());
        if (root != null && Files.isRegularFile(root.resolve("artisan"))) {
            k.major = net.microrepair.jrnetbeansaibrain.core.expert.LaravelProfile.majorOf(
                    ProjectInfo.detect(root, "").frameworkVersion);
        }
        return k;
    }

    static List<Card> builtIn() {
        List<Card> b = builtIn;
        if (b == null) {
            List<Card> all = new ArrayList<>();
            for (String r : BUILT_IN) {
                try (InputStream in = Knowledge.class.getResourceAsStream(r)) {
                    if (in != null) {
                        all.addAll(parse(new String(in.readAllBytes(), StandardCharsets.UTF_8), false));
                    }
                } catch (IOException ex) {
                    // a missing file: its cards are not there
                }
            }
            b = List.copyOf(all);
            builtIn = b;
        }
        return b;
    }

    public List<Card> cards() {
        return cards;
    }

    static List<Card> parse(String text, boolean project) {
        List<Card> out = new ArrayList<>();
        String[] lines = text.replace("\r\n", "\n").split("\n", -1);
        String title = null;
        int[] versions = {0, 0};
        Set<String> tags = new LinkedHashSet<>();
        StringBuilder body = new StringBuilder();
        boolean fence = false;
        for (String l : lines) {
            if (l.startsWith("```")) {
                fence = !fence;
            }
            if (!fence && l.startsWith("## ")) {
                if (title != null) {
                    out.add(new Card(title, tags, body.toString().strip(), project, versions[0], versions[1]));
                }
                String[] parts = l.substring(3).split("\\|");
                title = parts[0].strip();
                tags = new LinkedHashSet<>();
                versions = new int[] {0, 0};
                for (int k = 1; k < parts.length; k++) {
                    String part = parts[k].strip();
                    if (part.startsWith("tags:")) {
                        for (String t : part.substring(5).split(",")) {
                            if (!t.isBlank()) {
                                tags.add(t.strip().toLowerCase(Locale.ROOT));
                            }
                        }
                    } else if (part.startsWith("versions:")) {
                        versions = versions(part.substring(9).strip());
                    }
                }
                body.setLength(0);
            } else if (title != null) {
                body.append(l).append('\n');
            }
        }
        if (title != null) {
            out.add(new Card(title, tags, body.toString().strip(), project, versions[0], versions[1]));
        }
        return out;
    }

    /** "11+" -> {11, 0}, "10" -> {10, 10}, "10-12" -> {10, 12}. */
    static int[] versions(String v) {
        try {
            if (v.endsWith("+")) {
                return new int[] {Integer.parseInt(v.substring(0, v.length() - 1).strip()), 0};
            }
            int dash = v.indexOf('-');
            if (dash > 0) {
                return new int[] {Integer.parseInt(v.substring(0, dash).strip()), Integer.parseInt(v.substring(dash + 1).strip())};
            }
            int n = Integer.parseInt(v.strip());
            return new int[] {n, n};
        } catch (NumberFormatException ex) {
            return new int[] {0, 0};
        }
    }

    /** The best cards for {@code text}, at most {@code max} of them and {@code maxChars} characters in all. */
    public List<Card> find(String text, int max, int maxChars) {
        Set<String> words = OfflineHelper.words(text);
        record Scored(Card card, int score, int order) {
        }
        List<Scored> s = new ArrayList<>();
        for (int i = 0; i < cards.size(); i++) {
            Card c = cards.get(i);
            if (!c.fits(major)) {
                continue;
            }
            String title = c.title.toLowerCase(Locale.ROOT);
            String body = c.text.toLowerCase(Locale.ROOT);
            int score = 0;
            for (String w : words) {
                for (String t : c.tags) {
                    if (t.equals(w) || t.startsWith(w) || w.startsWith(t) && t.length() >= 4) {
                        score += 3;
                        break;
                    }
                }
                score += (title.contains(w) ? 2 : 0) + (body.contains(w) ? 1 : 0);
            }
            if (score >= 3) {
                s.add(new Scored(c, score + (c.project ? 1000 : 0), i));
            }
        }
        s.sort(Comparator.comparingInt((Scored x) -> -x.score).thenComparingInt(x -> x.order));
        List<Card> out = new ArrayList<>();
        int size = 0;
        LaravelDocs docs = LaravelDocs.get(major);
        // with the documentation downloaded, one place is kept for its best section
        int cardMax = docs == null || max < 2 ? max : max - 1;
        for (Scored x : s) {
            if (out.size() >= cardMax) {
                break;
            }
            if (size + x.card.text.length() <= maxChars) {
                out.add(x.card);
                size += x.card.text.length();
            }
        }
        if (docs != null) {
            for (LaravelDocs.Hit h : docs.search(text, max - out.size())) {
                int room = maxChars - size;
                if (h.score < 2.5 || room < 500) {
                    break;
                }
                String t = h.section.text.length() > room ? h.section.text.substring(0, room - 4) + "\n..." : h.section.text;
                out.add(new Card("Laravel " + docs.branch + " docs: " + h.section.title(), Set.of(), t + "\n(" + h.section.url(
                        docs.branch) + ")", false));
                size += t.length();
            }
        }
        return out;
    }

    /** The cards as prompt text. */
    public static String text(List<Card> cards) {
        StringBuilder b = new StringBuilder();
        for (Card c : cards) {
            b.append("## ").append(c.title).append(c.project ? " (rule of this project)" : "")
                    .append(c.minVersion == 0 ? "" : " (Laravel " + c.minVersion + (c.maxVersion == 0 ? "+"
                            : c.maxVersion == c.minVersion ? "" : "-" + c.maxVersion) + ")").append('\n')
                    .append(c.text).append("\n\n");
        }
        return b.toString();
    }
}
