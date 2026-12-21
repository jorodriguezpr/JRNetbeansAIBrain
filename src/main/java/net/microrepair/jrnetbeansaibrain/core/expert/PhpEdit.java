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

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Small, exact edits of PHP and Blade text: arrays, class bodies, tags. Each returns null when it cannot apply. */
final class PhpEdit {

    private PhpEdit() {
    }

    /** The index of the "]" that closes the "[" at {@code open}, skipping strings and comments; -1 when none. */
    static int closing(String s, int open) {
        char o = s.charAt(open);
        char c = o == '[' ? ']' : o == '(' ? ')' : '}';
        int depth = 0;
        for (int i = open; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '\'' || ch == '"') {
                for (i++; i < s.length() && s.charAt(i) != ch; i++) {
                    if (s.charAt(i) == '\\') {
                        i++;
                    }
                }
            } else if (ch == '/' && i + 1 < s.length() && s.charAt(i + 1) == '/') {
                int nl = s.indexOf('\n', i);
                i = nl < 0 ? s.length() : nl;
            } else if (ch == '/' && i + 1 < s.length() && s.charAt(i + 1) == '*') {
                int e = s.indexOf("*/", i + 2);
                i = e < 0 ? s.length() : e + 1;
            } else if (ch == o) {
                depth++;
            } else if (ch == c) {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    /** The "[" of the first match of {@code pattern} (which must end just before or at the "["), or -1. */
    static int arrayAfter(String s, String pattern) {
        Matcher m = Pattern.compile(pattern).matcher(s);
        if (!m.find()) {
            return -1;
        }
        int i = s.indexOf('[', m.end() - 1);
        return i < 0 ? -1 : i;
    }

    /** True when the array at {@code open} has the key or value {@code 'name'}. */
    static boolean hasEntry(String s, int open, String name) {
        int close = closing(s, open);
        return close > 0 && Pattern.compile("['\"]" + Pattern.quote(name) + "['\"]").matcher(s.substring(open, close))
                .find();
    }

    /**
     * Adds an entry ("'priority'," or "'priority' => 'x',") at the end of the array whose "[" is at {@code open}, in
     * the style of the array: one per line with the same indentation, or on the one line.
     */
    static String addEntry(String s, int open, String entry) {
        int close = closing(s, open);
        if (close < 0) {
            return null;
        }
        String inside = s.substring(open + 1, close);
        String e = entry.endsWith(",") ? entry : entry + ",";
        if (!inside.contains("\n")) {
            String t = inside.strip();
            String joined = t.isEmpty() ? e.substring(0, e.length() - 1) : (t.endsWith(",") ? t + " " : t + ", ")
                    + e.substring(0, e.length() - 1);
            return s.substring(0, open + 1) + joined + s.substring(close);
        }
        int lineStart = s.lastIndexOf('\n', close - 1) + 1;
        String closeIndent = s.substring(lineStart, close);
        boolean closeOnOwnLine = closeIndent.isBlank();
        // the indentation of the entries: the last non-blank line inside
        String[] lines = inside.split("\n");
        String ind = null;
        for (int k = lines.length - 1; k >= 0; k--) {
            if (!lines[k].isBlank()) {
                ind = lines[k].substring(0, lines[k].length() - lines[k].stripLeading().length());
                break;
            }
        }
        if (ind == null || ind.isEmpty()) {
            ind = (closeOnOwnLine ? closeIndent : "") + "    ";
        }
        String before = s.substring(0, closeOnOwnLine ? lineStart : close).replaceAll("[ \\t]+$", "");
        String trimmed = before.stripTrailing();
        if (!trimmed.endsWith(",") && !trimmed.endsWith("[")) {
            // the last entry gets its comma; keep the comments after it
            before = trimmed + "," + before.substring(trimmed.length());
        }
        if (!before.endsWith("\n")) {
            before = before.stripTrailing() + "\n";
        }
        return before + ind + e + "\n" + (closeOnOwnLine ? closeIndent : ind.length() >= 4
                ? ind.substring(4) : "") + s.substring(close);
    }

    /**
     * The class with {@code value} added to the array property {@code prop} ($fillable ...); the same text when it
     * is already there; null when the class has no such property.
     */
    static String addToArrayProperty(String php, String prop, String value) {
        int open = arrayAfter(php, "\\$" + Pattern.quote(prop) + "\\s*=\\s*\\[");
        if (open < 0) {
            return null;
        }
        if (hasEntry(php, open, value)) {
            return php;
        }
        return addEntry(php, open, "'" + value + "',");
    }

    /** The class with a property added at the top of its body (after the trait "use" lines). */
    static String addProperty(String php, String property) {
        Matcher c = Pattern.compile("(?m)^(?:final\\s+|abstract\\s+)*class\\s+\\w+[^{]*\\{").matcher(php);
        if (!c.find()) {
            return null;
        }
        int at = c.end();
        Matcher uses = Pattern.compile("\\G\\s*\\n\\s*use\\s+[\\w\\\\, ]+;[ \\t]*").matcher(php);
        uses.region(at, php.length());
        while (uses.find()) {
            at = uses.end();
            uses.region(at, php.length());
        }
        return php.substring(0, at) + "\n\n" + property.stripTrailing() + php.substring(at).replaceFirst("^\\s*\\n(?=\\s*\\S)", "\n\n")
                .replaceFirst("^\\n\\n(\\s*})", "\n$1");
    }

    /** The class body with {@code member} added before the class's last "}". */
    static String addMember(String php, String member) {
        int end = php.lastIndexOf('}');
        if (end < 0) {
            return null;
        }
        return php.substring(0, end).stripTrailing() + "\n\n" + member.stripTrailing() + "\n}" + php.substring(end + 1);
    }

    /** The end (index after ">") of the tag that starts at {@code start}, skipping quotes and (...) of Blade. */
    static int tagEnd(String s, int start) {
        int depth = 0;
        boolean quote = false;
        for (int i = start + 1; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"') {
                quote = !quote;
            } else if (!quote && c == '(') {
                depth++;
            } else if (!quote && c == ')' && depth > 0) {
                depth--;
            } else if (!quote && depth == 0 && c == '>') {
                return i + 1;
            }
        }
        return -1;
    }

    static int lineStart(String s, int i) {
        return s.lastIndexOf('\n', Math.max(0, i - 1)) + 1;
    }

    static int lineEnd(String s, int i) {
        int nl = s.indexOf('\n', i);
        return nl < 0 ? s.length() : nl + 1;
    }

    static String indentOf(String s, int i) {
        int ls = lineStart(s, i);
        int k = ls;
        while (k < s.length() && (s.charAt(k) == ' ' || s.charAt(k) == '\t')) {
            k++;
        }
        return s.substring(ls, k);
    }
}
