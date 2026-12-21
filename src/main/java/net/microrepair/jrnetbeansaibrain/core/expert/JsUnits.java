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

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The statements of the inline scripts of a Blade file, one by one: global functions and statements, and the
 * statements inside $(document).ready(...) / $(function () {...}) blocks. Each unit keeps the comment lines just
 * above it. Strings, comments, template literals and regular expressions are skipped while counting brackets, so a
 * "}" inside a string does not end a function.
 */
public final class JsUnits {

    /** One statement of a script. */
    public static final class Unit {
        /** Where it starts (its comment lines included) and ends, in the whole file. */
        public final int start;
        public final int end;
        /** Where the code itself starts (after its comments). */
        public final int codeStart;
        public final String text;
        /** Inside a $(document).ready(...) block: the start of that block; -1 when global. */
        public final int ready;
        /** The function it declares ("function name(" or "var name = function"), or "". */
        public final String declares;
        /** The variable it declares ("const name = ..."; not a function), or "". */
        public final String variable;

        Unit(int start, int codeStart, int end, String text, int ready, String declares, String variable) {
            this.start = start;
            this.codeStart = codeStart;
            this.end = end;
            this.text = text;
            this.ready = ready;
            this.declares = declares;
            this.variable = variable;
        }

        @Override
        public String toString() {
            String first = text.substring(codeStart - start).split("\n", 2)[0].strip();
            return (ready >= 0 ? "[ready] " : "") + (first.length() > 70 ? first.substring(0, 70) + "..." : first);
        }
    }

    private JsUnits() {
    }

    private static final Pattern SCRIPT = Pattern.compile("(?is)<script\\b([^>]*)>(.*?)</script\\s*>");
    private static final Pattern READY = Pattern.compile(
            "^\\s*(?:\\$|jQuery)\\s*\\(\\s*(?:document\\s*\\)\\s*\\.\\s*ready\\s*\\(\\s*)?(?:function\\s*\\([^)]*\\)|\\([^)]*\\)\\s*=>)\\s*\\{");
    private static final Pattern VARIABLE = Pattern.compile("^\\s*(?:var|let|const)\\s+([A-Za-z_$][\\w$]*)\\s*[=;]");
    private static final Pattern DECLARES = Pattern.compile(
            "^\\s*(?:async\\s+)?function\\s+([A-Za-z_$][\\w$]*)\\s*\\(|^\\s*(?:var|let|const)\\s+([A-Za-z_$][\\w$]*)\\s*=\\s*"
            + "(?:async\\s+)?(?:function\\b|\\([^)]*\\)\\s*=>|[A-Za-z_$][\\w$]*\\s*=>)|^\\s*window\\.([A-Za-z_$][\\w$]*)\\s*=\\s*function\\b");

    /** The units of every inline script (no src) of the file. */
    public static List<Unit> of(String file) {
        List<Unit> out = new ArrayList<>();
        Matcher m = SCRIPT.matcher(file);
        while (m.find()) {
            if (m.group(1).matches("(?is).*\\bsrc\\s*=.*")) {
                continue;
            }
            split(file, m.start(2), m.end(2), -1, out);
        }
        return out;
    }

    /** The statements between from and to (a script body or a ready block's body). */
    static void split(String s, int from, int to, int ready, List<Unit> out) {
        int i = from;
        while (i < to) {
            // the comments and blank lines before the next statement
            int commentStart = -1;
            int j = i;
            while (j < to) {
                char c = s.charAt(j);
                if (Character.isWhitespace(c)) {
                    if (c == '\n' && commentStart >= 0 && blankLineAfter(s, j, to)) {
                        commentStart = -1; // a blank line: those comments belong to no statement
                    }
                    j++;
                } else if (s.startsWith("//", j)) {
                    if (commentStart < 0) {
                        commentStart = lineStart(s, j);
                    }
                    int nl = s.indexOf('\n', j);
                    j = nl < 0 || nl > to ? to : nl;
                } else if (s.startsWith("/*", j)) {
                    if (commentStart < 0) {
                        commentStart = lineStart(s, j);
                    }
                    int e = s.indexOf("*/", j + 2);
                    j = e < 0 || e + 2 > to ? to : e + 2;
                } else if (s.startsWith("<!--", j) || s.startsWith("-->", j)) {
                    j += s.startsWith("<!--", j) ? 4 : 3;
                } else {
                    break;
                }
            }
            if (j >= to) {
                return;
            }
            int code = j;
            int end = statementEnd(s, code, to);
            String head = s.substring(code, Math.min(end, code + 400));
            int start = commentStart >= 0 ? commentStart : lineStart(s, code);
            if (start < from) {
                start = code;
            }
            int lineEnd = s.indexOf('\n', end);
            int unitEnd = lineEnd < 0 || lineEnd >= to ? end : (s.substring(end, lineEnd).isBlank() ? lineEnd + 1 : end);
            Matcher r = READY.matcher(head);
            if (r.find()) {
                int open = code + r.end() - 1;
                int close = closing(s, open, to);
                if (close > open) {
                    split(s, open + 1, close, code, out);
                    i = end;
                    continue;
                }
            }
            Matcher d = DECLARES.matcher(head);
            String name = d.find() ? first(d.group(1), d.group(2), d.group(3)) : "";
            Matcher v = VARIABLE.matcher(head);
            String variable = name.isEmpty() && v.find() ? v.group(1) : "";
            out.add(new Unit(start, code, unitEnd, s.substring(start, unitEnd), ready, name, variable));
            i = Math.max(end, code + 1);
        }
    }

    private static String first(String... v) {
        for (String x : v) {
            if (x != null) {
                return x;
            }
        }
        return "";
    }

    private static boolean blankLineAfter(String s, int nl, int to) {
        int k = nl + 1;
        while (k < to && (s.charAt(k) == ' ' || s.charAt(k) == '\t' || s.charAt(k) == '\r')) {
            k++;
        }
        return k < to && s.charAt(k) == '\n';
    }

    static int lineStart(String s, int i) {
        return s.lastIndexOf('\n', Math.max(0, i - 1)) + 1;
    }

    /**
     * The end of the statement that starts at {@code from}: after its ";" at depth 0, after the "}" of a function
     * declaration, or at the end of a line at depth 0 when the next line starts a new statement (no ";").
     */
    static int statementEnd(String s, int from, int to) {
        int depth = 0;
        boolean function = s.startsWith("function", from) || s.startsWith("async function", from);
        char last = 0;
        for (int i = from; i < to; i++) {
            char c = s.charAt(i);
            int skip = skip(s, i, to, last);
            if (skip > i) {
                i = skip - 1;
                last = 'x';
                continue;
            }
            if (c == '(' || c == '[' || c == '{') {
                depth++;
            } else if (c == ')' || c == ']' || c == '}') {
                depth--;
                if (depth == 0 && c == '}' && function) {
                    return i + 1;
                }
                if (depth < 0) {
                    return i; // the end of the enclosing block
                }
            } else if (c == ';' && depth == 0) {
                return i + 1;
            } else if (c == '\n' && depth == 0 && (last == ')' || last == '}')) {
                int k = i + 1;
                while (k < to && Character.isWhitespace(s.charAt(k))) {
                    k++;
                }
                if (k >= to || ".,?:+-*/&|=)]".indexOf(s.charAt(k)) < 0) {
                    return i;
                }
            }
            if (!Character.isWhitespace(c)) {
                last = c;
            }
        }
        return to;
    }

    /** The "}" that closes the "{" at {@code open}, or -1. */
    static int closing(String s, int open, int to) {
        int depth = 0;
        char last = 0;
        for (int i = open; i < to; i++) {
            int skip = skip(s, i, to, last);
            if (skip > i) {
                i = skip - 1;
                last = 'x';
                continue;
            }
            char c = s.charAt(i);
            if (c == '{' || c == '(' || c == '[') {
                depth++;
            } else if (c == '}' || c == ')' || c == ']') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
            if (!Character.isWhitespace(c)) {
                last = c;
            }
        }
        return -1;
    }

    /** When a string, comment, template literal or regex starts at i: the index after it; else i. */
    static int skip(String s, int i, int to, char last) {
        char c = s.charAt(i);
        if (c == '"' || c == '\'') {
            for (int k = i + 1; k < to; k++) {
                char x = s.charAt(k);
                if (x == '\\') {
                    k++;
                } else if (x == c || x == '\n') {
                    return k + 1;
                }
            }
            return to;
        }
        if (c == '`') {
            for (int k = i + 1; k < to; k++) {
                char x = s.charAt(k);
                if (x == '\\') {
                    k++;
                } else if (x == '`') {
                    return k + 1;
                }
            }
            return to;
        }
        if (c == '/' && i + 1 < to) {
            char n = s.charAt(i + 1);
            if (n == '/') {
                int nl = s.indexOf('\n', i);
                return nl < 0 || nl > to ? to : nl;
            }
            if (n == '*') {
                int e = s.indexOf("*/", i + 2);
                return e < 0 ? to : e + 2;
            }
            if (last == 0 || "(,=:[!&|?{};+-*%<>~^".indexOf(last) >= 0) {
                // a regular expression literal
                boolean cls = false;
                for (int k = i + 1; k < to; k++) {
                    char x = s.charAt(k);
                    if (x == '\\') {
                        k++;
                    } else if (x == '[') {
                        cls = true;
                    } else if (x == ']') {
                        cls = false;
                    } else if (x == '/' && !cls) {
                        int f = k + 1;
                        while (f < to && Character.isLetter(s.charAt(f))) {
                            f++;
                        }
                        return f;
                    } else if (x == '\n') {
                        return i + 1; // not a regex after all: a division
                    }
                }
            }
        }
        if (c == '{' && i + 1 < to && s.charAt(i + 1) == '{') {
            int e = s.indexOf("}}", i + 2);
            return e < 0 ? to : e + 2; // Blade {{ ... }}
        }
        return i;
    }

    // ---------------------------------------------------------------- what a unit uses

    private static final Pattern HASH_ID = Pattern.compile("#([A-Za-z_][\\w-]*)");
    private static final Pattern BY_ID = Pattern.compile("getElementById\\(\\s*['\"]([\\w-]+)['\"]\\s*\\)");
    private static final Pattern CALL = Pattern.compile("(?<![\\w$.])([A-Za-z_$][\\w$]*)\\s*\\(");

    /** The element ids a piece of script uses: "#id" in strings and getElementById("id"). */
    public static Set<String> ids(String js0) {
        Set<String> out = new LinkedHashSet<>();
        String js = withoutComments(js0);       // commented-out code uses nothing
        for (String str : strings(js)) {
            Matcher m = HASH_ID.matcher(str);
            while (m.find()) {
                out.add(m.group(1));
            }
        }
        Matcher b = BY_ID.matcher(js);
        while (b.find()) {
            out.add(b.group(1));
        }
        return out;
    }

    /** The functions a piece of script calls. */
    public static Set<String> calls(String js) {
        Set<String> out = new LinkedHashSet<>();
        Matcher m = CALL.matcher(withoutStrings(withoutComments(js)));
        while (m.find()) {
            out.add(m.group(1));
        }
        return out;
    }

    /** The string literals of a script (their contents). */
    static List<String> strings(String js) {
        List<String> out = new ArrayList<>();
        int n = js.length();
        char last = 0;
        for (int i = 0; i < n; i++) {
            char c = js.charAt(i);
            int e = skip(js, i, n, last);
            if (e > i) {
                if (c == '"' || c == '\'' || c == '`') {
                    out.add(js.substring(i + 1, Math.max(i + 1, e - 1)));
                }
                i = e - 1;
                last = 'x';
                continue;
            }
            if (!Character.isWhitespace(c)) {
                last = c;
            }
        }
        return out;
    }

    /** The script without its line and block comments (strings kept). */
    static String withoutComments(String js) {
        StringBuilder b = new StringBuilder(js.length());
        int n = js.length();
        char last = 0;
        for (int i = 0; i < n; i++) {
            char c = js.charAt(i);
            int e = skip(js, i, n, last);
            if (e > i) {
                boolean comment = c == '/' && i + 1 < n && (js.charAt(i + 1) == '/' || js.charAt(i + 1) == '*');
                b.append(comment ? " " : js.substring(i, e));
                i = e - 1;
                last = comment ? last : 'x';
                continue;
            }
            b.append(c);
            if (!Character.isWhitespace(c)) {
                last = c;
            }
        }
        return b.toString();
    }

    static String withoutStrings(String js) {
        StringBuilder b = new StringBuilder(js.length());
        int n = js.length();
        char last = 0;
        for (int i = 0; i < n; i++) {
            char c = js.charAt(i);
            int e = skip(js, i, n, last);
            if (e > i) {
                b.append(' ');
                i = e - 1;
                last = 'x';
                continue;
            }
            b.append(c);
            if (!Character.isWhitespace(c)) {
                last = c;
            }
        }
        return b.toString();
    }
}
