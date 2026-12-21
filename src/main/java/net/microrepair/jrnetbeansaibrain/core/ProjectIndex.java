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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A local search index of the project's files, so the offline model gets the files a question is about without
 * reading the whole project each time: every file's words are kept in memory (names split: StoreInvoiceRequest ->
 * store, invoice, request), files are read again only when they changed, and a question scores the files with
 * BM25 (the words of the file's path count more).
 */
public final class ProjectIndex {

    private static final class Entry {
        long modified;
        long size;
        final Map<String, Integer> terms = new HashMap<>();
        int length;
    }

    private final Map<String, Entry> files = new ConcurrentHashMap<>();
    private final Map<String, Integer> df = new HashMap<>();
    private double avgLength = 1;
    private boolean dirty = true;

    private static final Map<Path, ProjectIndex> BY_ROOT = new ConcurrentHashMap<>();

    /** The index of a project, kept while NetBeans runs. */
    public static ProjectIndex of(Path root) {
        return BY_ROOT.computeIfAbsent(root.toAbsolutePath().normalize(), r -> new ProjectIndex());
    }

    /** Reads the files that are new or changed and forgets the ones that are gone. Returns how many were read. */
    public synchronized int refresh(Map<String, Path> current) {
        int read = 0;
        files.keySet().removeIf(rel -> {
            boolean gone = !current.containsKey(rel);
            dirty |= gone;
            return gone;
        });
        for (Map.Entry<String, Path> e : current.entrySet()) {
            try {
                long m = Files.getLastModifiedTime(e.getValue()).toMillis();
                long size = Files.size(e.getValue());
                Entry old = files.get(e.getKey());
                if (old != null && old.modified == m && old.size == size) {
                    continue;
                }
                if (size > 300_000) {
                    files.remove(e.getKey());
                    continue;
                }
                Entry x = new Entry();
                x.modified = m;
                x.size = size;
                String text = Files.readString(e.getValue(), StandardCharsets.UTF_8);
                List<String> words = terms(text);
                for (String w : words) {
                    x.terms.merge(w, 1, Integer::sum);
                }
                for (String w : terms(e.getKey().replace('/', ' ').replace('.', ' '))) {
                    x.terms.merge(w, 4, Integer::sum);
                }
                x.length = words.size() + 1;
                files.put(e.getKey(), x);
                dirty = true;
                read++;
            } catch (IOException | RuntimeException ex) {
                files.remove(e.getKey()); // binary or unreadable
            }
        }
        if (dirty) {
            df.clear();
            long total = 0;
            for (Entry x : files.values()) {
                for (String w : x.terms.keySet()) {
                    df.merge(w, 1, Integer::sum);
                }
                total += x.length;
            }
            avgLength = files.isEmpty() ? 1 : (double) total / files.size();
            dirty = false;
        }
        return read;
    }

    public int size() {
        return files.size();
    }

    /** The files (relative paths) that fit the question best, best first. */
    public synchronized List<String> search(String question, int max) {
        Set<String> q = new HashSet<>(terms(question));
        record Hit(String file, double score) {
        }
        List<Hit> hits = new ArrayList<>();
        int n = files.size();
        for (Map.Entry<String, Entry> e : files.entrySet()) {
            Entry x = e.getValue();
            double score = 0;
            for (String w : q) {
                Integer tf = x.terms.get(w);
                if (tf == null) {
                    continue;
                }
                int d = df.getOrDefault(w, 1);
                double idf = Math.log(1 + (n - d + 0.5) / (d + 0.5));
                score += idf * (tf * 2.2) / (tf + 1.2 * (0.25 + 0.75 * x.length / avgLength));
            }
            String rel = e.getKey();
            if (score > 0 && (rel.startsWith("app/") || rel.startsWith("routes/") || rel.startsWith("resources/views/"))) {
                score *= 1.15;
            }
            if (score > 0) {
                hits.add(new Hit(rel, score));
            }
        }
        hits.sort((a, b) -> Double.compare(b.score, a.score));
        List<String> out = new ArrayList<>();
        for (Hit h : hits) {
            if (out.size() >= max) {
                break;
            }
            out.add(h.file);
        }
        return out;
    }

    private static final Set<String> STOP = Set.of("the", "and", "for", "this", "that", "with", "from", "return",
            "function", "public", "private", "protected", "class", "use", "namespace", "new", "null", "true", "false",
            "array", "string", "int", "void", "self", "static", "php", "div", "span", "endif", "endforeach", "else",
            "what", "how", "where", "which", "does", "file", "code", "para", "como", "donde", "que", "los", "las", "del");

    /** Words of code or a question: lower case, names split at capitals and underscores, light stems. */
    static List<String> terms(String text) {
        List<String> out = new ArrayList<>();
        Matcher m = Pattern.compile("[A-Za-z][A-Za-z0-9_]{1,60}").matcher(text);
        while (m.find()) {
            String w = m.group();
            String low = w.toLowerCase(Locale.ROOT);
            if (low.length() >= 3 && !STOP.contains(low)) {
                out.add(LaravelDocs.stem(low));
            }
            String[] parts = w.replaceAll("([a-z0-9])([A-Z])", "$1_$2").split("_");
            if (parts.length > 1) {
                for (String part : parts) {
                    String p = part.toLowerCase(Locale.ROOT);
                    if (p.length() >= 3 && !STOP.contains(p)) {
                        out.add(LaravelDocs.stem(p));
                    }
                }
            }
        }
        return out;
    }
}
