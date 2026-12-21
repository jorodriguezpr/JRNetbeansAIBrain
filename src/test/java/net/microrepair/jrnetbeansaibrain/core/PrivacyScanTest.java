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

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

/**
 * Manual check for false positives: mvn test -Dtest=PrivacyScanTest -Djrbrain.scan=C:\path\to\project
 * Prints each changed line with the value already replaced (never the value itself).
 */
class PrivacyScanTest {

    @Test
    void scan() throws Exception {
        String dir = System.getProperty("jrbrain.scan");
        Assumptions.assumeTrue(dir != null && !dir.isBlank(), "set -Djrbrain.scan=<project folder>");
        Path root = Paths.get(dir);
        Map<String, Integer> kinds = new TreeMap<>();
        int files = 0;
        int dataFiles = 0;
        try (Stream<Path> s = Files.walk(root)) {
            for (Path p : (Iterable<Path>) s.filter(Files::isRegularFile)::iterator) {
                String rel = root.relativize(p).toString().replace('\\', '/');
                if (rel.startsWith("vendor/") || rel.startsWith("node_modules/") || rel.startsWith(".git/")
                        || rel.startsWith("public/build/") || Files.size(p) > 300_000) {
                    continue;
                }
                if (PrivacyGuard.isDataFile(rel)) {
                    dataFiles++;
                    continue;
                }
                String t;
                try {
                    t = Files.readString(p, StandardCharsets.UTF_8);
                } catch (Exception e) {
                    continue;
                }
                files++;
                PrivacyGuard.Result r = PrivacyGuard.scrub(t, new PrivacyGuard.Vault(), List.of());
                if (r.found.isEmpty()) {
                    continue;
                }
                r.found.forEach((k, v) -> kinds.merge(k, v, Integer::sum));
                String[] a = t.split("\n", -1);
                String[] b = r.text.split("\n", -1);
                for (int i = 0; i < Math.min(a.length, b.length); i++) {
                    if (!a[i].equals(b[i])) {
                        String line = b[i].strip();
                        System.out.println("SCAN " + rel + ":" + (i + 1) + "  " + (line.length() > 160 ? line.substring(0, 160) : line));
                    }
                }
            }
        }
        System.out.println("SCAN TOTAL code files " + files + ", data files left out " + dataFiles + ", replaced " + kinds);
    }
}
