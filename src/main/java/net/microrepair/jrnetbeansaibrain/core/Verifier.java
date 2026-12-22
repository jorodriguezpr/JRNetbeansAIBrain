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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.microrepair.jrnetbeansaibrain.core.expert.LaravelIndex;
import net.microrepair.jrnetbeansaibrain.core.expert.NameContext;

/**
 * Checks the files the AI just changed, the way a developer would before saying "done": PHP / Blade /
 * JSON syntax, and route and view names that the project does not have (the most common invented names).
 * Names that were already wrong before the change are not blamed on it. The affected tests are run by the
 * IDE next to this; {@link #message} turns both into the next request for the AI.
 */
public final class Verifier {

    /** What the checks found. */
    public static final class Report {
        public final List<String> problems = new ArrayList<>();
        /** What was checked, for the chat: "syntax of 3 files", "route and view names". */
        public final List<String> checked = new ArrayList<>();
        public int files;

        public boolean ok() {
            return problems.isEmpty();
        }

        public String signature() {
            return String.join("\n", problems);
        }
    }

    private Verifier() {
    }

    /**
     * @param changed project-relative files the AI changed (deleted ones are skipped)
     * @param before  the text a file had before the change (null = new file), for not blaming old problems
     * @param x       the Laravel index after the change, or null for a project that is not Laravel
     */
    public static Report check(Tools tools, Collection<String> changed, java.util.function.Function<String, String> before,
            LaravelIndex x) {
        Report r = new Report();
        WriteTools w = new WriteTools(tools);
        int syntax = 0;
        boolean names = false;
        for (String rel : new java.util.LinkedHashSet<>(changed)) {
            Path p = tools.ws.root().resolve(rel).normalize();
            if (!p.startsWith(tools.ws.root()) || !Files.isRegularFile(p) || Workspace.isSecretFile(p)) {
                continue;
            }
            String name = p.getFileName().toString();
            if (!name.matches("(?i).*\\.(php|json)$")) {
                continue;
            }
            String text;
            try {
                text = tools.text(p);
            } catch (Workspace.ToolError | java.io.IOException | RuntimeException ex) {
                continue;
            }
            r.files++;
            syntax++;
            String warn = w.checkText(p, text);
            if (!warn.isEmpty()) {
                r.problems.add(rel + ": " + warn.strip());
                continue; // the names of a file that does not parse are not worth checking yet
            }
            if (x != null && name.endsWith(".php")) {
                names = true;
                Set<String> old = new HashSet<>();
                String was = before == null ? null : before.apply(rel);
                if (was != null) {
                    for (NameContext.Unknown u : NameContext.unknownIn(x, rel, was)) {
                        old.add(u.kind + " " + u.name);
                    }
                }
                for (NameContext.Unknown u : NameContext.unknownIn(x, rel, text)) {
                    if (old.contains(u.kind + " " + u.name)) {
                        continue;
                    }
                    r.problems.add(rel + ":" + u.line + ": the " + u.kind + " name '" + u.name + "' does not exist in "
                            + "this project" + (u.close.isEmpty() ? "" : " (did you mean " + String.join(" or ", u.close)
                            + "?)") + (u.kind.equals("view") ? "" : ". Route names are in routes/*.php (php artisan "
                            + "route:list)."));
                }
            }
        }
        if (syntax > 0) {
            r.checked.add("syntax of " + syntax + " file" + (syntax == 1 ? "" : "s"));
        }
        if (names) {
            r.checked.add("route and view names");
        }
        return r;
    }

    /**
     * The request that sends the problems back to the AI.
     *
     * @param tests the affected tests when they ran and failed, else null
     */
    public static String message(Report r, TestRunner.Report tests, int round) {
        StringBuilder b = new StringBuilder(round <= 1 ? "The IDE checked your changes and found problems:\n"
                : "The IDE checked your changes again and there are still problems:\n");
        for (String p : r.problems) {
            b.append("- ").append(p).append('\n');
        }
        if (tests != null && !tests.passed()) {
            b.append("- The tests that use the changed files ").append(tests.broken.isEmpty()
                    ? "fail (" + tests.failures.size() + " of " + tests.tests + ")" : "could not finish").append(":\n```\n")
                    .append(tests.describe(7000).replace("```", "'''")).append("\n```\n");
        }
        b.append("\nFix these problems now with the tools. Change only what is needed; do not rewrite code that works. "
                + "The tests describe what the code should do: do not delete, skip or weaken a test to make it pass. "
                + "Do not run the test suite yourself; the IDE checks again after your answer. Finish with one "
                + "sentence on what was wrong.");
        return b.toString();
    }

    /** A request that says what the IDE checked when everything was fine (for the chat, not the AI). */
    public static String passed(Report r, TestRunner.Report tests) {
        List<String> what = new ArrayList<>(r.checked);
        if (tests != null) {
            what.add(tests.tests + " test" + (tests.tests == 1 ? "" : "s") + " of the changed files");
        }
        return what.isEmpty() ? "" : "Checked: " + String.join(", ", what) + " - all OK.";
    }
}
