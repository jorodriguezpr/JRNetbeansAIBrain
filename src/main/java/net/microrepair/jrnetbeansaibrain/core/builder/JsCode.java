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
package net.microrepair.jrnetbeansaibrain.core.builder;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.microrepair.jrnetbeansaibrain.core.Json;

/**
 * The JavaScript statement that starts at a line of a file (a listener such as
 * {@code $('#save').on('click', function () { ... });}, or a function definition), with a few lines around it,
 * for the builder's code window; and putting edited code back in its place. Brackets are matched past strings,
 * template literals and comments. No AI.
 */
public final class JsCode {

    private static final int MAX = 40_000;
    private static final int CONTEXT = 4;

    private JsCode() {
    }

    /** The offset where line {@code line} (1-based) starts, or -1. */
    static int lineStart(String text, int line) {
        int at = 0;
        for (int k = 1; k < line; k++) {
            at = text.indexOf('\n', at);
            if (at < 0) {
                return -1;
            }
            at++;
        }
        return at;
    }

    /** [start, end) of the statement that begins on that line: up to its matching brackets and the end of line. */
    static int[] statement(String text, int line) {
        int ls = lineStart(text, line);
        if (ls < 0) {
            return null;
        }
        int i = ls;
        while (i < text.length() && (text.charAt(i) == ' ' || text.charAt(i) == '\t')) {
            i++;
        }
        int start = i;
        int depth = 0;
        boolean bracket = false;
        char last = 0;
        int limit = Math.min(text.length(), start + MAX);
        while (i < limit) {
            char c = text.charAt(i);
            if (c == '/' && i + 1 < limit && text.charAt(i + 1) == '/') {
                int e = text.indexOf('\n', i);
                i = e < 0 ? limit : e;
                continue;
            }
            if (c == '/' && i + 1 < limit && text.charAt(i + 1) == '*') {
                int e = text.indexOf("*/", i + 2);
                i = e < 0 ? limit : e + 2;
                continue;
            }
            if (c == '\'' || c == '"' || c == '`') {
                i = skipString(text, i, limit);
                last = c;
                continue;
            }
            if (c == '(' || c == '[' || c == '{') {
                depth++;
                bracket = true;
            } else if (c == ')' || c == ']' || c == '}') {
                depth--;
                if (depth < 0) {
                    return new int[] {start, trimEnd(text, start, i)}; // the line was inside a block: up to its end
                }
            } else if (depth == 0 && c == ';') {
                return new int[] {start, i + 1};
            } else if (depth == 0 && c == '\n' && bracket && (last == ')' || last == '}')) {
                return new int[] {start, trimEnd(text, start, i)};
            } else if (depth == 0 && c == '\n' && !bracket && last != ',' && last != '(' && last != '=' && last != 0) {
                return new int[] {start, trimEnd(text, start, i)};
            }
            if (!Character.isWhitespace(c)) {
                last = c;
            }
            i++;
        }
        return new int[] {start, trimEnd(text, start, i)};
    }

    private static int trimEnd(String text, int start, int end) {
        int e = end;
        while (e > start && Character.isWhitespace(text.charAt(e - 1))) {
            e--;
        }
        return e;
    }

    private static int skipString(String text, int i, int limit) {
        char q = text.charAt(i);
        int k = i + 1;
        while (k < limit) {
            char c = text.charAt(k);
            if (c == '\\') {
                k += 2;
                continue;
            }
            if (q == '`' && c == '$' && k + 1 < limit && text.charAt(k + 1) == '{') {
                int depth = 1;
                k += 2;
                while (k < limit && depth > 0) {
                    char d = text.charAt(k);
                    if (d == '{') {
                        depth++;
                    } else if (d == '}') {
                        depth--;
                    } else if (d == '\'' || d == '"' || d == '`') {
                        k = skipString(text, k, limit) - 1;
                    }
                    k++;
                }
                continue;
            }
            if (c == q) {
                return k + 1;
            }
            if (c == '\n' && q != '`') {
                return k; // an unclosed quote ends with the line
            }
            k++;
        }
        return limit;
    }

    /** The line (1-based) of an offset. */
    static int lineOf(String text, int offset) {
        int n = 1;
        for (int k = 0; k < offset && k < text.length(); k++) {
            if (text.charAt(k) == '\n') {
                n++;
            }
        }
        return n;
    }

    /**
     * The code at a line for the window: {start, end, startLine, endLine, code, before, after, original} (code and
     * the context without carriage returns; original exactly as in the file, to check it when saving).
     */
    public static Map<String, Object> at(String text, int line) {
        int[] r = statement(text, line);
        if (r == null) {
            return null;
        }
        int sl = lineOf(text, r[0]);
        int el = lineOf(text, r[1]);
        int bs = lineStart(text, Math.max(1, sl - CONTEXT));
        int ls = lineStart(text, sl);
        int afterEnd = lineStart(text, el + CONTEXT + 1);
        int lineEnd = text.indexOf('\n', r[1]);
        String before = text.substring(Math.max(0, bs), Math.max(0, ls)) + text.substring(ls, r[0]);
        String after = lineEnd < 0 ? text.substring(r[1]) : text.substring(r[1], afterEnd < 0 ? text.length() : afterEnd);
        return Json.obj("start", r[0], "end", r[1], "startLine", sl, "endLine", el,
                "code", text.substring(r[0], r[1]).replace("\r", ""), "original", text.substring(r[0], r[1]),
                "before", before.replace("\r", ""), "beforeLine", Math.max(1, sl - CONTEXT), "after", after.replace("\r", ""));
    }

    /** The line where a function is defined in a file (function NAME, const NAME = ..., window.NAME = ...), or 0. */
    public static int definition(String text, String name) {
        if (name == null || !name.matches("[\\w$.]+")) {
            return 0;
        }
        String n = Pattern.quote(name.replaceFirst("^window\\.", ""));
        Matcher m = Pattern.compile("(?m)(?:^|[^\\w$.])function\\s+" + n + "\\s*\\(|(?:const|let|var)\\s+" + n
                + "\\s*=\\s*(?:async\\s*)?(?:function\\b|\\(|[\\w$]+\\s*=>)|window\\s*\\.\\s*" + n + "\\s*=").matcher(text);
        return m.find() ? lineOf(text, m.start() + (Character.isLetterOrDigit(text.charAt(m.start())) || text.charAt(m.start())
                == '$' || text.charAt(m.start()) == '_' ? 0 : 1)) : 0;
    }

    /**
     * The file with the code put back: the original must still be at its place (else, when it is in the file only
     * once, there). Returns null when the file changed so that the place is not known.
     */
    public static String replace(String text, int start, int end, String original, String code) {
        int s = start;
        int e = end;
        if (s < 0 || e > text.length() || s > e || !text.substring(s, e).equals(original)) {
            int at = text.indexOf(original);
            if (original.isEmpty() || at < 0 || text.indexOf(original, at + 1) >= 0) {
                return null;
            }
            s = at;
            e = at + original.length();
        }
        String nl = text.contains("\r\n") ? "\r\n" : "\n";
        String put = code.replace("\r\n", "\n").replace("\n", nl);
        return text.substring(0, s) + put + text.substring(e);
    }
}
