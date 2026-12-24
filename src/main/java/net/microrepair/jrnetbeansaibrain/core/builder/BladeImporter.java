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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.microrepair.jrnetbeansaibrain.core.Json;
import net.microrepair.jrnetbeansaibrain.core.expert.Inflector;
import net.microrepair.jrnetbeansaibrain.core.expert.LaravelProfile;

/**
 * Reads a Blade page that was written by hand into a builder design, by rules (no AI). Forms, inputs, selects,
 * text areas, check boxes, radio buttons, headings, paragraphs, cards, rows of columns, message boxes and buttons
 * become parts; everything else (tables, components, loops, scripts ...) is kept as Blade code parts, word for word.
 * What is outside the page's content (the layout, the title, other sections and pushes) is kept as it is. The
 * design writes only the view, back to the same file, after the review.
 */
public final class BladeImporter {

    /** What reading gave. */
    public static final class Result {
        public Map<String, Object> design;
        public final List<String> notes = new ArrayList<>();
        public String message = "";
    }

    private static final Set<String> VOID = Set.of("input", "br", "hr", "img", "meta", "link", "source", "area", "col",
            "wbr", "base", "embed", "param", "track");
    private static final Set<String> RAW = Set.of("script", "style", "textarea", "pre", "svg");
    private static final Set<String> BLOCKS = Set.of("div", "section", "fieldset", "main", "article", "header", "footer",
            "span", "aside", "nav");

    private final LaravelProfile p;
    private String src;
    /** The file as written (src has @error, @csrf and @method blanked while converting). */
    private String orig = "";
    private final Map<String, String> labelsFor = new HashMap<>();
    private final List<String> notes = new ArrayList<>();
    private int rawParts;

    public BladeImporter(LaravelProfile p) {
        this.p = p;
    }

    // ---------------------------------------------------------------- the tree

    /** An element or a text, with its place in the source. */
    static final class Node {
        String tag;
        final Map<String, String> attrs = new LinkedHashMap<>();
        final List<Node> kids = new ArrayList<>();
        int start;
        int end;
        /** After the start tag (for the text inside). */
        int innerStart;
        int innerEnd;
        Node parent;

        boolean text() {
            return tag == null;
        }

        String attr(String k) {
            String v = attrs.get(k);
            return v == null ? "" : v;
        }

        boolean has(String k) {
            return attrs.containsKey(k);
        }

        String cls() {
            return attr("class");
        }
    }

    /** A tolerant HTML reader that keeps Blade as it is (quotes, (...) and {{ }} never end a tag). */
    static Node parse(String s, int from, int to) {
        Node root = new Node();
        root.tag = "#root";
        root.start = from;
        root.innerStart = from;
        Node cur = root;
        int i = from;
        int textStart = from;
        while (i < to) {
            char c = s.charAt(i);
            if (c == '<' && s.startsWith("<!--", i)) {
                int e = s.indexOf("-->", i);
                i = e < 0 ? to : e + 3;
                continue;
            }
            if (c == '{' && s.startsWith("{{--", i)) {
                int e = s.indexOf("--}}", i);
                i = e < 0 ? to : e + 4;
                continue;
            }
            if (c == '<' && i + 1 < to && (Character.isLetter(s.charAt(i + 1)) || s.charAt(i + 1) == '/')) {
                int end = tagEnd(s, i, to);
                if (end < 0) {
                    i++;
                    continue;
                }
                addText(cur, s, textStart, i);
                boolean closing = s.charAt(i + 1) == '/';
                String inner = s.substring(i + (closing ? 2 : 1), end - 1);
                boolean selfClose = inner.endsWith("/");
                if (selfClose) {
                    inner = inner.substring(0, inner.length() - 1);
                }
                Matcher nm = Pattern.compile("^[A-Za-z][A-Za-z0-9:._\\-]*").matcher(inner);
                String tag = nm.find() ? nm.group().toLowerCase(Locale.ROOT) : "";
                if (closing) {
                    for (Node n = cur; n != root; n = n.parent) {
                        if (n.tag.equals(tag)) {
                            for (Node m = cur; m != n.parent; m = m.parent) {
                                if (m.end == 0) {
                                    m.innerEnd = m == n ? i : i;
                                    m.end = m == n ? end : i;
                                }
                            }
                            cur = n.parent;
                            break;
                        }
                    }
                } else {
                    Node el = new Node();
                    el.tag = tag;
                    el.start = i;
                    el.innerStart = end;
                    el.parent = cur;
                    attrs(inner.substring(nm.end()), el.attrs);
                    cur.kids.add(el);
                    if (VOID.contains(tag) || selfClose) {
                        el.end = end;
                        el.innerEnd = end;
                    } else if (RAW.contains(tag)) {
                        int close = indexOfIgnoreCase(s, "</" + tag, end, to);
                        int closeEnd = close < 0 ? to : s.indexOf('>', close) + 1;
                        el.innerEnd = close < 0 ? to : close;
                        el.end = closeEnd <= 0 ? to : closeEnd;
                        Node t = new Node();
                        t.start = el.innerStart;
                        t.end = el.innerEnd;
                        t.parent = el;
                        el.kids.add(t);
                        end = el.end;
                    } else {
                        cur = el;
                    }
                }
                i = end;
                textStart = i;
                continue;
            }
            i++;
        }
        addText(cur, s, textStart, to);
        for (Node n = cur; n != null; n = n.parent) {
            if (n.end == 0) {
                n.end = to;
                n.innerEnd = to;
            }
        }
        return root;
    }

    private static int indexOfIgnoreCase(String s, String what, int from, int to) {
        String l = s.toLowerCase(Locale.ROOT);
        int k = l.indexOf(what.toLowerCase(Locale.ROOT), from);
        return k < 0 || k >= to ? -1 : k;
    }

    private static void addText(Node cur, String s, int a, int b) {
        if (b > a) {
            Node t = new Node();
            t.start = a;
            t.end = b;
            t.parent = cur;
            cur.kids.add(t);
        }
    }

    /** The end (after '>') of the tag at {@code i}; quotes, (...) and {{ }} are skipped. */
    static int tagEnd(String s, int i, int to) {
        int depth = 0;
        char quote = 0;
        for (int k = i + 1; k < to; k++) {
            char c = s.charAt(k);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
            } else if (s.startsWith("{{", k)) {
                int e = s.indexOf("}}", k);
                if (e < 0) {
                    return -1;
                }
                k = e + 1;
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth = Math.max(0, depth - 1);
            } else if (c == '>' && depth == 0) {
                return k + 1;
            } else if (c == '<' && depth == 0 && k > i + 1 && Character.isLetter(k + 1 < to ? s.charAt(k + 1) : ' ')) {
                return -1;
            }
        }
        return -1;
    }

    /** name="value", name='value', name=value, name, @directive(...) and {{ ... }} as attributes. */
    static void attrs(String s, Map<String, String> out) {
        int i = 0;
        int n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (Character.isWhitespace(c)) {
                i++;
                continue;
            }
            if (c == '@') {
                int k = i + 1;
                while (k < n && (Character.isLetterOrDigit(s.charAt(k)) || s.charAt(k) == '_')) {
                    k++;
                }
                String name = s.substring(i, k);
                while (k < n && (s.charAt(k) == '.' || s.charAt(k) == ':' || s.charAt(k) == '-'
                        || Character.isLetterOrDigit(s.charAt(k)))) {
                    k++; // @click.prevent, @keyup.enter
                }
                if (k < n && s.charAt(k) == '=') {
                    String full = s.substring(i, k);
                    int e = k + 1;
                    if (e < n && (s.charAt(e) == '"' || s.charAt(e) == '\'')) {
                        char q = s.charAt(e);
                        int f = s.indexOf(q, e + 1);
                        f = f < 0 ? n : f;
                        out.put(full, s.substring(e + 1, f));
                        i = Math.min(f + 1, n);
                    } else {
                        int f = e;
                        while (f < n && !Character.isWhitespace(s.charAt(f))) {
                            f++;
                        }
                        out.put(full, s.substring(e, f));
                        i = f;
                    }
                    continue;
                }
                name = s.substring(i, k);
                if (k < n && s.charAt(k) == '(') {
                    int depth = 0;
                    int e = k;
                    for (; e < n; e++) {
                        if (s.charAt(e) == '(') {
                            depth++;
                        } else if (s.charAt(e) == ')' && --depth == 0) {
                            break;
                        }
                    }
                    out.put(name, s.substring(k + 1, Math.min(e, n)));
                    i = Math.min(e + 1, n);
                } else {
                    out.put(name, "");
                    i = k;
                }
                continue;
            }
            if (s.startsWith("{{", i)) {
                int e = s.indexOf("}}", i);
                e = e < 0 ? n : e + 2;
                out.put("{{" + out.size(), s.substring(i, e));
                i = e;
                continue;
            }
            int k = i;
            while (k < n && !Character.isWhitespace(s.charAt(k)) && s.charAt(k) != '=') {
                k++;
            }
            String name = s.substring(i, k).toLowerCase(Locale.ROOT);
            while (k < n && Character.isWhitespace(s.charAt(k))) {
                k++;
            }
            if (k < n && s.charAt(k) == '=') {
                k++;
                while (k < n && Character.isWhitespace(s.charAt(k))) {
                    k++;
                }
                if (k < n && (s.charAt(k) == '"' || s.charAt(k) == '\'')) {
                    char q = s.charAt(k);
                    int e = k + 1;
                    while (e < n && s.charAt(e) != q) {
                        if (s.startsWith("{{", e)) {
                            int f = s.indexOf("}}", e);
                            e = f < 0 ? n : f + 2;
                            continue;
                        }
                        e++;
                    }
                    out.put(name, s.substring(k + 1, Math.min(e, n)));
                    i = Math.min(e + 1, n);
                } else {
                    int e = k;
                    while (e < n && !Character.isWhitespace(s.charAt(e))) {
                        e++;
                    }
                    out.put(name, s.substring(k, e));
                    i = e;
                }
            } else {
                out.put(name, "");
                i = k;
            }
        }
    }

    // ---------------------------------------------------------------- reading a file

    /** Reads resources/views/{@code rel} (a path under resources/views, or a dotted view name). */
    public Result read(String rel) {
        Result r = new Result();
        String path = rel.endsWith(".blade.php") ? rel : rel.replace('.', '/') + ".blade.php";
        path = path.replace('\\', '/').replaceFirst("^/+", "");
        if (path.contains("..") || !path.matches("[A-Za-z0-9_\\-./]+")) {
            throw new IllegalArgumentException("Choose a view under resources/views.");
        }
        String file = "resources/views/" + path;
        String text = p.read(file);
        if (text.isEmpty()) {
            throw new IllegalArgumentException(file + " was not found or is empty.");
        }
        String by = BladeWriter.madeBy(text);
        if (!by.isEmpty()) {
            Map<String, Object> d = Json.parseObjectOrNull(p.read("resources/builder/" + by + ".json"));
            if (d != null) {
                r.notes.addAll(Design.normalize(d));
                r.design = d;
                r.message = file + " was made with the builder: opened its design " + by + ".";
                return r;
            }
        }
        src = text.replace("\r\n", "\n");
        int[] content = content(src);
        String view = path.substring(0, path.length() - ".blade.php".length()).replace('/', '.');
        String title = title(src, content);
        String original = src;
        orig = original;
        src = aireMarks(blank(src, content), content);
        Node root = parse(src, content[0], content[1]);
        // one wrapper around everything (<div class="container">): it stays as it is, around the parts
        for (int k = 0; k < 3; k++) {
            List<Node> els = new ArrayList<>();
            boolean loose = false;
            for (Node n : root.kids) {
                if (!n.text()) {
                    els.add(n);
                } else if (!src.substring(n.start, n.end).isBlank()) {
                    loose = true;
                }
            }
            if (loose || els.size() != 1 || !BLOCKS.contains(els.get(0).tag) || els.get(0).cls().matches(
                    "(^|.*\\s)(row|card|alert)(\\s.*|$)|.*grid-cols.*") || !known(els.get(0))) {
                break;
            }
            Node w = els.get(0);
            int inStart = w.innerStart < src.length() && src.charAt(w.innerStart) == '\n' ? w.innerStart + 1 : w.innerStart;
            int inEnd = w.innerEnd;
            while (inEnd > inStart && src.charAt(inEnd - 1) != '\n' && Character.isWhitespace(src.charAt(inEnd - 1))) {
                inEnd--;
            }
            content = new int[] {inStart, inEnd};
            root = parse(src, inStart, inEnd);
        }
        src = original;
        String keep = src;
        src = aireMarks(blank(original, content), content);
        collectLabels(root);
        collectTabs(root);
        List<Object> items = convert(root.kids, false, "");
        src = keep;
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("schema", Design.VERSION);
        d.put("kind", "page");
        d.put("title", title);
        d.put("name", Design.slug(view.replace('.', ' '), "-"));
        d.put("view", view);
        d.put("only_view", true);
        d.put("source_view", file);
        String before = src.substring(0, content[0]);
        String after = src.substring(content[1]);
        d.put("frame", Json.obj("before", before, "after", after, "indent", indentOf(src, content[0], content[1])));
        if (usesAire) {
            d.put("aire", Design.all(Json.obj("items", items)).stream().anyMatch(x -> "facade".equals(x.get("aire")))
                    || Design.all(Json.obj("items", items)).stream().noneMatch(x -> x.containsKey("aire")) ? "facade" : "component");
        }
        String css = cssOf(src.substring(content[0], content[1]));
        if (!css.isEmpty()) {
            d.put("css", css);
        }
        d.put("items", items);
        r.notes.addAll(notes);
        r.notes.addAll(Design.normalize(d));
        int fields = Design.fields(d).size();
        r.design = d;
        r.message = "Read " + file + ": " + fields + " field" + (fields == 1 ? "" : "s") + ", " + Design.forms(d).size()
                + " form" + (Design.forms(d).size() == 1 ? "" : "s") + (rawParts == 0 ? "" : ", " + rawParts
                + " part" + (rawParts == 1 ? "" : "s") + " kept as Blade code") + " (no AI). Build page writes only this "
                + "view, after the review; the layout and the other sections stay as they are.";
        return r;
    }

    /**
     * The parts written in a piece of Blade (the code of one part, changed in the code window). Use a new importer
     * for each piece. inForm: the piece is inside a form (a plain button sends it).
     */
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> fragment(String code, boolean inForm) {
        String text = code.replace("\r\n", "\n");
        int[] content = {0, text.length()};
        orig = text;
        src = aireMarks(blank(text, content), content);
        Node root = parse(src, 0, src.length());
        collectLabels(root);
        collectTabs(root);
        List<Object> items = convert(root.kids, inForm, "");
        src = text;
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object o : items) {
            if (o instanceof Map) {
                out.add((Map<String, Object>) o);
            }
        }
        return out;
    }

    /** The same text with @error ... @enderror, @csrf and @method(...) of the content made spaces (places kept). */
    static String blank(String s, int[] content) {
        StringBuilder b = new StringBuilder(s);
        Matcher m = Pattern.compile("(?s)@error\\s*\\((?:[^()]|\\([^()]*\\))*\\).*?@enderror|@csrf\\b|@method\\s*\\([^)]*\\)")
                .matcher(s);
        m.region(content[0], content[1]);
        while (m.find()) {
            for (int k = m.start(); k < m.end(); k++) {
                if (b.charAt(k) != '\n') {
                    b.setCharAt(k, ' ');
                }
            }
        }
        return b.toString();
    }

    private final List<Aire.Chain> aire = new ArrayList<>();
    private boolean usesAire;

    /**
     * The same text with each {{ Aire::...() }} of the content made a tag of the same length: Aire::open() and
     * Aire::close() become &lt;jraireopen&gt; ... &lt;/jraireopen&gt;, the elements &lt;jraire k="n"/&gt;.
     */
    String aireMarks(String s, int[] content) {
        aire.clear();
        StringBuilder b = new StringBuilder(s);
        Matcher m = Pattern.compile("\\{\\{\\s*\\\\?Aire::|\\{!!\\s*\\\\?Aire::").matcher(s);
        m.region(content[0], content[1]);
        int from = content[0];
        while (m.find(from) && m.start() < content[1]) {
            boolean raw = s.charAt(m.start() + 1) == '!';
            String close = raw ? "!!}" : "}}";
            int end = s.indexOf(close, m.end());
            if (end < 0 || end > content[1]) {
                break;
            }
            String expr = s.substring(m.start() + (raw ? 3 : 2), end);
            int stop = end + close.length();
            from = stop;
            Aire.Chain c = Aire.parse(expr);
            if (c == null) {
                continue;
            }
            usesAire = true;
            String tag;
            if (c.factory.equals("open") || c.factory.equals("form")) {
                tag = "<jraireopen k=\"" + aire.size() + "\"";
            } else if (c.factory.equals("close")) {
                tag = "</jraireopen";
            } else {
                tag = "<jraire k=\"" + aire.size() + "\"";
            }
            String endTag = tag.startsWith("<jraire ") ? "/>" : ">";
            int len = stop - m.start();
            if (tag.length() + endTag.length() > len) {
                continue;
            }
            aire.add(c);
            String mark = tag + " ".repeat(len - tag.length() - endTag.length()) + endTag;
            for (int k = 0; k < len; k++) {
                b.setCharAt(m.start() + k, s.charAt(m.start() + k) == '\n' && mark.charAt(k) == ' ' ? '\n' : mark.charAt(k));
            }
        }
        return b.toString();
    }

    /** The CSS framework the page itself uses: bootstrap, tailwind or "" (unknown). */
    static String cssOf(String s) {
        int bs = count(s, "\\b(form-control|form-select|form-label|btn btn-|col-md-\\d|form-check|card-body|mb-3)\\b");
        int tw = count(s, "\\b(rounded-md|px-\\d|py-\\d|text-gray-\\d+|md:col-span-\\d+|space-y-\\d|bg-indigo-\\d+)");
        return bs > tw && bs >= 2 ? "bootstrap" : tw > bs && tw >= 2 ? "tailwind" : "";
    }

    private static int count(String s, String re) {
        Matcher m = Pattern.compile(re).matcher(s);
        int n = 0;
        while (m.find()) {
            n++;
        }
        return n;
    }

    /** The page's content: inside the main @section, or inside the layout component, or the whole file. */
    static int[] content(String s) {
        if (Pattern.compile("(?m)^\\s*@extends\\s*\\(").matcher(s).find()) {
            Matcher m = Pattern.compile("@section\\s*\\(\\s*['\"]([\\w.\\-]+)['\"]\\s*\\)").matcher(s);
            int[] best = null;
            while (m.find()) {
                int start = m.end();
                if (start < s.length() && s.charAt(start) == '\n') {
                    start++;
                }
                Matcher e = Pattern.compile("@(endsection|stop|show)\\b").matcher(s);
                if (!e.find(start)) {
                    continue;
                }
                int end = e.start();
                while (end > start && s.charAt(end - 1) != '\n' && Character.isWhitespace(s.charAt(end - 1))) {
                    end--;
                }
                if (best == null || end - start > best[1] - best[0]) {
                    best = new int[] {start, end};
                }
            }
            if (best != null) {
                return best;
            }
        }
        Matcher m = Pattern.compile("<x-([\\w.\\-]*layout[\\w.\\-]*)\\b[^>]*>").matcher(s);
        if (m.find()) {
            String tag = m.group(1);
            int start = m.end();
            int end = s.lastIndexOf("</x-" + tag);
            if (end > start) {
                Matcher slot = Pattern.compile("(?s)\\s*<x-slot\\b[^>]*>.*?</x-slot>").matcher(s);
                slot.region(start, end);
                while (slot.lookingAt()) {
                    start = slot.end();
                    slot.region(start, end);
                }
                if (start < end && s.charAt(start) == '\n') {
                    start++;
                }
                while (end > start && s.charAt(end - 1) != '\n' && Character.isWhitespace(s.charAt(end - 1))) {
                    end--;
                }
                return new int[] {start, end};
            }
        }
        return new int[] {0, s.length()};
    }

    private static int indentOf(String s, int a, int b) {
        Matcher m = Pattern.compile("(?m)^([ \\t]*)\\S").matcher(s);
        m.region(a, b);
        return m.find() ? m.group(1).replace("\t", "    ").length() : 0;
    }

    private static String title(String s, int[] content) {
        Matcher m = Pattern.compile("@section\\s*\\(\\s*['\"]title['\"]\\s*,\\s*(?:__\\()?['\"]([^'\"]+)['\"]").matcher(s);
        if (m.find()) {
            return m.group(1);
        }
        m = Pattern.compile("(?s)<x-slot\\s+name=\"header\"[^>]*>(.*?)</x-slot>").matcher(s);
        if (m.find()) {
            String t = clean(m.group(1));
            if (!t.isEmpty()) {
                return t;
            }
        }
        m = Pattern.compile("(?s)<h([1-4])[^>]*>(.*?)</h\\1>").matcher(s);
        m.region(content[0], content[1]);
        while (m.find()) {
            String t = clean(m.group(2));
            if (!t.isEmpty()) {
                return t;
            }
        }
        return "Page";
    }

    /** Text without tags; {{ __('Name') }} -> Name; other Blade -> "" when nothing else is left. */
    static String clean(String html) {
        String t = html.replaceAll("(?s)\\{\\{--.*?--\\}\\}", "")
                .replaceAll("\\{\\{\\s*(?:__|trans|@lang)\\(\\s*['\"]([^'\"]*)['\"]\\s*\\)\\s*\\}\\}", "$1")
                .replaceAll("@lang\\(\\s*['\"]([^'\"]*)['\"]\\s*\\)", "$1")
                .replaceAll("(?s)<[^>]*>", " ").replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<")
                .replace("&gt;", ">").replace("&quot;", "\"").replace("&#039;", "'");
        return t.replaceAll("\\s+", " ").strip();
    }

    private static boolean plain(String t) {
        return !t.contains("{{") && !t.contains("{!!") && !Pattern.compile("(?<![\\w@])@[a-zA-Z]").matcher(t).find();
    }

    private String slice(Node n) {
        return orig.isEmpty() ? src.substring(n.start, n.end) : orig.substring(n.start, n.end);
    }

    private String inner(Node n) {
        return src.substring(n.innerStart, Math.max(n.innerStart, n.innerEnd));
    }

    private void collectLabels(Node n) {
        for (Node k : n.kids) {
            if ("label".equals(k.tag) && !k.attr("for").isEmpty()) {
                labelsFor.put(k.attr("for"), clean(inner(k)).replaceAll("\\s*\\*$", ""));
            }
            if (!k.text()) {
                collectLabels(k);
            }
        }
    }

    // ---------------------------------------------------------------- converting

    private List<Object> convert(List<Node> kids, boolean inForm, String labelText) {
        List<Object> out = new ArrayList<>();
        StringBuilder raw = new StringBuilder();
        for (Node n : kids) {
            if (n.text() && src.substring(n.start, n.end).contains("@include")) {
                includes(n, out, raw);
                continue;
            }
            List<Object> parts = part(n, inForm, labelText);
            if (parts == null) {
                String piece = n.text() ? src.substring(n.start, n.end) : slice(n);
                if (n.text() && piece.isBlank() && raw.length() == 0) {
                    continue;
                }
                raw.append(piece);
                continue;
            }
            flushRaw(out, raw);
            out.addAll(parts);
        }
        flushRaw(out, raw);
        return group(out);
    }

    private static final Pattern INCLUDE = Pattern.compile("@include(If)?\\s*\\(");

    /** A text with @include('view', [...]) lines: include parts, the rest as code. */
    private void includes(Node n, List<Object> out, StringBuilder raw) {
        String t = src.substring(n.start, n.end);
        Matcher m = INCLUDE.matcher(t);
        int at = 0;
        while (m.find(at)) {
            int[] end = new int[1];
            List<String> args = Aire.args(t, m.end() - 1, end);
            String view = args == null || args.isEmpty() ? null : Aire.str(args.get(0));
            if (view == null || !view.matches("[\\w.\\-:/]+")) {
                raw.append(t, at, m.end());
                at = m.end();
                continue;
            }
            raw.append(t, at, m.start());
            flushRaw(out, raw);
            out.add(Json.obj("type", "include", "view", view, "directive", t.substring(m.start(), end[0])));
            at = end[0];
        }
        String rest = t.substring(at);
        if (!rest.isBlank() || raw.length() > 0) {
            raw.append(rest);
        }
    }

    // ---------------------------------------------------------------- tabs

    /** Pane id -> the link that shows it (data-bs-toggle / data-toggle = tab or pill). */
    private final Map<String, Node> tabLinks = new HashMap<>();
    /** A .tab-content element -> the id of its tabs part. */
    private final Map<Node, String> tabContents = new HashMap<>();
    /** A tab header element (ul.nav ...) -> the id of the tabs part it belongs to. */
    private final Map<Node, String> tabNavs = new HashMap<>();
    /** Headers that are next to their panes (written by the tabs part itself). */
    private final Set<Node> navTogether = new HashSet<>();
    private final Map<String, Node> navOfTabs = new HashMap<>();

    private static String toggle(Node n) {
        String v = n.attr("data-bs-toggle").isEmpty() ? n.attr("data-toggle") : n.attr("data-bs-toggle");
        return v.equals("tab") || v.equals("pill") ? v : "";
    }

    private static String target(Node n) {
        String t = !n.attr("data-bs-target").isEmpty() ? n.attr("data-bs-target") : !n.attr("data-target").isEmpty()
                ? n.attr("data-target") : n.attr("href");
        return t.startsWith("#") && t.length() > 1 ? t.substring(1) : "";
    }

    private void collectTabs(Node root) {
        List<Node> contents = new ArrayList<>();
        walkTabs(root, contents);
        for (Node c : contents) {
            Node firstLink = null;
            for (Node k : c.kids) {
                if (!k.text() && k.cls().matches("(^|.*\\s)tab-pane(\\s.*|$)") && tabLinks.containsKey(k.attr("id"))) {
                    firstLink = tabLinks.get(k.attr("id"));
                    break;
                }
            }
            if (firstLink == null) {
                continue;
            }
            String id = "tabs-" + Design.slug(target(firstLink), "-");
            tabContents.put(c, id);
            for (Node a = firstLink.parent; a != null; a = a.parent) {
                if (a.tag != null && !a.tag.equals("li") && (a.cls().matches("(^|.*\\s)nav(\\s.*|$)|.*nav-(tabs|pills).*")
                        || a.attr("role").equals("tablist"))) {
                    tabNavs.put(a, id);
                    navOfTabs.put(id, a);
                    if (a.parent == c.parent) {
                        navTogether.add(a);
                    }
                    break;
                }
            }
        }
    }

    private void walkTabs(Node n, List<Node> contents) {
        for (Node k : n.kids) {
            if (k.text()) {
                continue;
            }
            if (!toggle(k).isEmpty() && !target(k).isEmpty()) {
                tabLinks.put(target(k), k);
            }
            if (k.cls().matches("(^|.*\\s)tab-content(\\s.*|$)")) {
                contents.add(k);
            }
            walkTabs(k, contents);
        }
    }

    /** The tabs part of a .tab-content element and the header that goes with it. */
    private List<Object> tabs(Node content, boolean inForm) {
        String id = tabContents.get(content);
        Node nav = navOfTabs.get(id);
        Map<String, Object> t = new LinkedHashMap<>();
        t.put("type", "tabs");
        t.put("id", id);
        t.put("content_open", orig.substring(content.start, content.innerStart));
        if (nav != null) {
            t.put("nav_open", orig.substring(nav.start, nav.innerStart));
            if (!navTogether.contains(nav)) {
                t.put("nav", "separate");
            }
        }
        List<Object> kids = new ArrayList<>();
        for (Node pane : content.kids) {
            if (pane.text() || !pane.cls().matches("(^|.*\\s)tab-pane(\\s.*|$)")) {
                continue;
            }
            String paneId = pane.attr("id");
            Node link = tabLinks.get(paneId);
            if (!t.containsKey("pane_class")) {
                t.put("pane_class", pane.cls().replaceAll("\\s*\\b(show|active)\\b", "").strip());
            }
            Map<String, Object> tab = new LinkedHashMap<>();
            tab.put("type", "tab");
            tab.put("pane_id", paneId);
            if (link != null) {
                String inner = orig.substring(link.innerStart, Math.max(link.innerStart, link.innerEnd));
                Matcher icon = Pattern.compile("^\\s*(<(i|span)\\b[^>]*>\\s*</\\2>)").matcher(inner);
                if (icon.find()) {
                    tab.put("icon", icon.group(1));
                }
                tab.put("title", clean(inner));
                if (!link.attr("id").isEmpty()) {
                    tab.put("link_id", link.attr("id"));
                }
                if (!t.containsKey("link_tag")) {
                    t.put("link_tag", link.tag);
                    t.put("toggle_attr", link.attr("data-bs-toggle").isEmpty() ? "data-toggle" : "data-bs-toggle");
                    t.put("toggle", toggle(link));
                    t.put("link_class", link.cls().replaceAll("\\s*\\bactive\\b", "").strip());
                    if (link.parent != null && "li".equals(link.parent.tag)) {
                        t.put("li_class", link.parent.cls());
                    }
                }
            } else {
                tab.put("title", Inflector.label(Design.slug(paneId, "_")));
            }
            tab.put("children", convert(pane.kids, inForm, ""));
            kids.add(tab);
        }
        t.put("children", kids);
        Map<String, Map<String, Object>> byPane = new HashMap<>();
        for (Object o : kids) {
            @SuppressWarnings("unchecked")
            Map<String, Object> tab = (Map<String, Object>) o;
            byPane.put(Json.str(tab, "pane_id", ""), tab);
        }
        if (nav != null) {
            markers(nav, byPane, "nav", true);
        }
        markers(content, byPane, "pane", false);
        return List.of(t);
    }

    private static final Pattern COMMENT = Pattern.compile("(?s)\\{\\{--.*?--\\}\\}");

    /**
     * Blade comments between the tabs (the BEGIN / END marks of Duplicate a Tab) stay with their tab: an END mark
     * after the tab before it, the others before the next tab.
     */
    private void markers(Node parent, Map<String, Map<String, Object>> byPane, String kind, boolean header) {
        Map<String, Object> prev = null;
        int gapStart = parent.innerStart;
        List<Node> els = new ArrayList<>();
        for (Node k : parent.kids) {
            if (!k.text()) {
                els.add(k);
            }
        }
        for (int i = 0; i <= els.size(); i++) {
            Node el = i < els.size() ? els.get(i) : null;
            int gapEnd = el == null ? Math.max(gapStart, parent.innerEnd) : el.start;
            Map<String, Object> next = el == null ? null : byPane.get(header ? paneOf(el) : el.attr("id"));
            Matcher m = COMMENT.matcher(orig.substring(gapStart, gapEnd));
            while (m.find()) {
                String c = m.group();
                Map<String, Object> to = c.matches("(?s)\\{\\{--\\s*END\\b.*") && prev != null || next == null ? prev : next;
                if (to == null) {
                    continue;
                }
                String key = kind + (to == prev ? "_after" : "_before");
                String old = Json.str(to, key, "");
                to.put(key, old.isEmpty() ? c : old + "\n" + c);
            }
            if (el != null) {
                if (next != null) {
                    prev = next;
                }
                gapStart = el.end;
            }
        }
    }

    /** The pane a header element (li, a, button) shows. */
    private static String paneOf(Node n) {
        if (!toggle(n).isEmpty()) {
            return target(n);
        }
        for (Node k : n.kids) {
            if (!k.text()) {
                String t = paneOf(k);
                if (!t.isEmpty()) {
                    return t;
                }
            }
        }
        return "";
    }

    private void flushRaw(List<Object> out, StringBuilder raw) {
        String t = raw.toString();
        raw.setLength(0);
        if (t.isBlank()) {
            return;
        }
        String trimmed = dedent(t.replaceAll("^\\s*\\n", "").stripTrailing());
        if (trimmed.matches("(?s)\\s*@(csrf|method\\([^)]*\\))\\s*")) {
            return;
        }
        if (plain(trimmed) && !trimmed.contains("<") && !trimmed.isBlank()) {
            out.add(Json.obj("type", "paragraph", "text", trimmed.strip()));
            return;
        }
        rawParts++;
        out.add(Json.obj("type", "html", "html", trimmed));
    }

    private static String dedent(String t) {
        int min = Integer.MAX_VALUE;
        for (String l : t.split("\n")) {
            if (!l.isBlank()) {
                int k = 0;
                while (k < l.length() && l.charAt(k) == ' ') {
                    k++;
                }
                min = Math.min(min, k);
            }
        }
        if (min == Integer.MAX_VALUE || min == 0) {
            return t;
        }
        StringBuilder b = new StringBuilder();
        for (String l : t.split("\n", -1)) {
            b.append(l.length() >= min ? l.substring(min) : l.strip()).append('\n');
        }
        return b.toString().stripTrailing();
    }

    /** The parts of one node, or null to keep it as Blade code. */
    private List<Object> part(Node n, boolean inForm, String labelText) {
        if (n.text()) {
            String t = src.substring(n.start, n.end);
            String stripped = t.replaceAll("(?s)@error\\s*\\([^)]*\\).*?@enderror", "").replaceAll("@csrf|@method\\s*\\([^)]*\\)",
                    "");
            if (stripped.isBlank()) {
                return List.of();
            }
            return null;
        }
        String tag = n.tag;
        String cls = n.cls();
        if (tag.equals("jraireopen")) {
            Map<String, Object> f = Aire.form(aire.get(Integer.parseInt(n.attr("k"))));
            f.put("children", convert(n.kids, true, ""));
            return List.of(f);
        }
        if (tag.equals("jraire")) {
            Map<String, Object> f = Aire.part(aire.get(Integer.parseInt(n.attr("k"))));
            return f == null ? null : List.of(f);
        }
        if (tag.equals("x-aire::form")) {
            usesAire = true;
            Map<String, Object> f = Json.obj("type", "form", "aire", "component", "aire_attrs", rawAttrs(n));
            f.put("children", convert(n.kids, true, ""));
            return List.of(f);
        }
        if (tag.startsWith("x-aire::")) {
            usesAire = true;
            Map<String, Object> f = Aire.component(tag, n.attrs);
            return f == null ? null : List.of(f);
        }
        if (tabContents.containsKey(n)) {
            return tabs(n, inForm);
        }
        if (tabNavs.containsKey(n)) {
            return navTogether.contains(n) ? List.of() : List.of(Json.obj("type", "tabnav", "for", tabNavs.get(n)));
        }
        switch (tag) {
            case "form": {
                Map<String, Object> f = Json.obj("type", "form");
                keepAttrs(f, n, Set.of("method", "action", "enctype"));
                String action = n.attr("action");
                if (!action.isEmpty()) {
                    f.put("action", action);
                }
                Matcher m = Pattern.compile("@method\\s*\\(\\s*['\"](\\w+)['\"]").matcher(orig.substring(n.innerStart,
                        Math.max(n.innerStart, n.innerEnd)));
                if (m.find()) {
                    f.put("method", m.group(1).toUpperCase(Locale.ROOT));
                } else if (!n.attr("method").isEmpty() && !n.attr("method").equalsIgnoreCase("post")) {
                    if (n.attr("method").equalsIgnoreCase("get")) {
                        return null; // a search form: kept as it is
                    }
                }
                f.put("children", convert(n.kids, true, ""));
                return List.of(f);
            }
            case "input": case "select": case "textarea":
                return field(n, labelText);
            case "label": {
                boolean wraps = contains(n, "input") || contains(n, "select") || contains(n, "textarea");
                if (wraps) {
                    return convert(n.kids, inForm, clean(inner(n)).replaceAll("\\s*\\*$", ""));
                }
                if (!n.attr("for").isEmpty()) {
                    return List.of(); // its field takes the text
                }
                return null;
            }
            case "h1": case "h2": case "h3": case "h4": case "h5": case "h6": {
                String t = clean(inner(n));
                if (t.isEmpty() || !plain(inner(n).replaceAll("\\{\\{\\s*__\\([^)]*\\)\\s*\\}\\}", ""))) {
                    return null;
                }
                int level = Math.min(4, tag.charAt(1) - '0');
                Map<String, Object> h = Json.obj("type", "heading", "text", t, "level", level);
                Matcher icon = Pattern.compile("^\\s*(<(i|span)\\b[^>]*>\\s*</\\2>)").matcher(orig.substring(n.innerStart,
                        Math.max(n.innerStart, n.innerEnd)));
                if (icon.find()) {
                    h.put("icon", icon.group(1));
                }
                keepAttrs(h, n, Set.of());
                return List.of(h);
            }
            case "p": case "small": {
                String t = clean(inner(n));
                if (cls.matches(".*(invalid-feedback|text-red|error).*")) {
                    return List.of();
                }
                if (t.isEmpty() || !plain(inner(n).replaceAll("\\{\\{\\s*__\\([^)]*\\)\\s*\\}\\}", "")) || contains(n, "a")) {
                    return null;
                }
                if (cls.matches(".*(form-text|help|text-gray-500|text-muted).*")) {
                    return List.of(Json.obj("type", "_help", "text", t));
                }
                return List.of(Json.obj("type", "paragraph", "text", t));
            }
            case "hr":
                return List.of(Json.obj("type", "divider"));
            case "button": {
                String type = n.attr("type").toLowerCase(Locale.ROOT);
                String t = clean(inner(n));
                if (t.isEmpty() || !plain(inner(n).replaceAll("\\{\\{\\s*__\\([^)]*\\)\\s*\\}\\}", ""))) {
                    return null;
                }
                Map<String, Object> b = type.equals("submit") || type.isEmpty() && inForm
                        ? Json.obj("type", "submit", "text", t, "style", style(cls, "primary"))
                        : Json.obj("type", "button", "text", t, "style", style(cls, "secondary"), "action",
                        type.equals("reset") ? "reset" : "button");
                keepAttrs(b, n, Set.of("type"));
                return List.of(b);
            }
            case "a": {
                String t = clean(inner(n));
                String href = n.attr("href");
                if (t.isEmpty() || !cls.matches(".*(btn|button|rounded|px-).*") || !plain(inner(n).replaceAll(
                        "\\{\\{\\s*__\\([^)]*\\)\\s*\\}\\}", ""))) {
                    return null;
                }
                Map<String, Object> b = Json.obj("type", "button", "text", t, "style", style(cls, "secondary"), "action", "link");
                keepAttrs(b, n, Set.of("href"));
                Matcher rm = Pattern.compile("^\\{\\{\\s*route\\(\\s*['\"]([\\w.\\-]+)['\"]\\s*\\)\\s*\\}\\}$").matcher(href);
                Matcher um = Pattern.compile("^\\{\\{\\s*url\\(\\s*['\"]([^'\"]*)['\"]\\s*\\)\\s*\\}\\}$").matcher(href);
                if (rm.matches()) {
                    b.put("route", rm.group(1));
                } else if (um.matches()) {
                    b.put("href", um.group(1));
                } else if (plain(href)) {
                    b.put("href", href);
                } else {
                    return null;
                }
                return List.of(b);
            }
            default:
        }
        if (tag.equals("fieldset") || BLOCKS.contains(tag) && cls.strip().equals("card") && n.attrs.size() == 1) {
            String title = "";
            List<Node> rest = new ArrayList<>();
            for (Node k : n.kids) {
                if (!k.text() && title.isEmpty() && (k.tag.equals("legend") || k.cls().matches(".*card-(header|title).*"))) {
                    title = clean(inner(k));
                    continue;
                }
                if (!k.text() && k.cls().matches(".*card-body.*")) {
                    rest.addAll(k.kids);
                } else {
                    rest.add(k);
                }
            }
            if (!known(n)) {
                return null;
            }
            return List.of(Json.obj("type", "card", "title", title, "children", convert(rest, inForm, "")));
        }
        if (BLOCKS.contains(tag) && cls.matches("(^|.*\\s)alert(\\s.*|$)|.*alert-.*")) {
            String t = clean(inner(n));
            if (t.isEmpty() || !plain(inner(n))) {
                return null;
            }
            Matcher m = Pattern.compile("alert-(success|warning|danger|info)").matcher(cls);
            return List.of(Json.obj("type", "alert", "text", t, "style", m.find() ? m.group(1) : "info"));
        }
        if (BLOCKS.contains(tag) && n.attrs.size() == 1 && (cls.strip().equals("row") || cls.contains("grid-cols")
                && cls.strip().matches("grid( (sm:|md:|lg:|xl:)?(grid-cols-\\d+|gap-\\d+))*")) && plainCols(n)) {
            List<Object> cols = new ArrayList<>();
            List<Node> els = new ArrayList<>();
            for (Node k : n.kids) {
                if (!k.text()) {
                    els.add(k);
                } else if (!src.substring(k.start, k.end).isBlank()) {
                    return null;
                }
            }
            if (els.isEmpty() || !known(n)) {
                return null;
            }
            for (Node k : els) {
                Matcher m = Pattern.compile("(?:col-(?:xs-|sm-|md-|lg-|xl-)?|col-span-)(\\d{1,2})").matcher(k.cls());
                int span = m.find() ? Integer.parseInt(m.group(1)) : Math.max(1, 12 / els.size());
                cols.add(Json.obj("type", "col", "span", span, "children", convert(List.of(k).get(0).kids, inForm, "")));
            }
            return List.of(Json.obj("type", "row", "children", cols));
        }
        if (BLOCKS.contains(tag) && known(n)) {
            if (n.attrs.isEmpty() || fieldWrapper(n)) {
                return convert(n.kids, inForm, labelText); // a bare wrapper: its contents
            }
            // a wrapper with its own classes or attributes: kept as written, around its parts
            Map<String, Object> box = Json.obj("type", "box", "tag", tag);
            keepAttrs(box, n, Set.of());
            box.put("children", convert(n.kids, inForm, labelText));
            return List.of(box);
        }
        return null;
    }

    /** A wrapper of one field (form-check, mb-3 ...): the builder writes the field's own wrapper. */
    private static boolean fieldWrapper(Node n) {
        int[] c = new int[2];
        count(n, c);
        return c[0] == 1 && c[1] == 0;
    }

    /** c[0] = fields, c[1] = other structure (forms, headings, tables, tabs, wrappers with fields). */
    private static void count(Node n, int[] c) {
        for (Node k : n.kids) {
            if (k.text()) {
                continue;
            }
            String t = k.tag;
            if (t.equals("select") || t.equals("textarea") || t.equals("jraire") || t.startsWith("x-aire::")
                    || t.equals("input") && !k.attr("type").equalsIgnoreCase("hidden")) {
                c[0]++;
            } else if (t.matches("form|h[1-6]|table|ul|ol|fieldset|jraireopen|button") || !toggle(k).isEmpty()
                    || k.cls().matches("(^|.*\\s)tab-(content|pane)(\\s.*|$)")) {
                c[1]++;
            } else {
                count(k, c);
            }
        }
    }

    /** Every child of a row is a plain column (only column classes): the row can be a row part. */
    private static boolean plainCols(Node n) {
        for (Node k : n.kids) {
            if (k.text()) {
                continue;
            }
            if (k.attrs.size() != 1 || !k.cls().strip().matches("((col|col-\\w+|col-\\w+-\\d+|col-\\d+|(sm:|md:|lg:|xl:)?"
                    + "col-span-\\d+|space-y-\\d+)\\s*)+")) {
                return false;
            }
        }
        return true;
    }

    private static String style(String cls, String def) {
        if (cls.matches(".*(danger|red-).*")) {
            return "danger";
        }
        if (cls.matches(".*(primary|indigo-6|blue-6|bg-gray-8).*")) {
            return "primary";
        }
        if (cls.matches(".*(btn-link|text-indigo|underline).*") && !cls.contains("btn-")) {
            return "link";
        }
        return cls.matches(".*(secondary|outline|border).*") ? "secondary" : def;
    }

    private static boolean contains(Node n, String tag) {
        for (Node k : n.kids) {
            if (!k.text() && (k.tag.equals(tag) || contains(k, tag))) {
                return true;
            }
        }
        return false;
    }

    /** The node holds something the builder understands. */
    private boolean known(Node n) {
        for (Node k : n.kids) {
            if (k.text()) {
                if (src.substring(k.start, k.end).contains("@include")) {
                    return true;
                }
                continue;
            }
            if (k.tag.startsWith("jraire") || k.tag.startsWith("x-aire::") || !toggle(k).isEmpty()
                    || k.cls().matches("(^|.*\\s)tab-(content|pane)(\\s.*|$)")) {
                return true;
            }
            if (Set.of("form", "input", "select", "textarea", "label", "h1", "h2", "h3", "h4", "h5", "h6", "hr",
                    "fieldset", "button").contains(k.tag) || known(k)) {
                return true;
            }
        }
        return false;
    }

    /** A field from an input, select or textarea, or null to keep it as code. */
    private List<Object> field(Node n, String labelText) {
        String tag = n.tag;
        String nameAttr = n.attr("name");
        String type = tag.equals("input") ? n.attr("type").toLowerCase(Locale.ROOT) : tag;
        if (type.isEmpty()) {
            type = "text";
        }
        if (tag.equals("input") && (type.equals("submit") || type.equals("button") || type.equals("reset"))) {
            String v = n.attr("value");
            if (!plain(v)) {
                return null;
            }
            return List.of(type.equals("submit") ? Json.obj("type", "submit", "text", v.isEmpty() ? "Submit" : v)
                    : Json.obj("type", "button", "text", v.isEmpty() ? "Button" : v, "action", type.equals("reset")
                    ? "reset" : "button"));
        }
        if (nameAttr.equals("_token") || nameAttr.equals("_method")) {
            return List.of();
        }
        boolean many = nameAttr.endsWith("[]");
        String name = many ? nameAttr.substring(0, nameAttr.length() - 2) : nameAttr;
        if (name.isEmpty() || !name.matches("[A-Za-z_][A-Za-z0-9_]*")) {
            return null;
        }
        String label = labelsFor.getOrDefault(n.attr("id"), "");
        if (label.isEmpty()) {
            label = labelText;
        }
        Map<String, Object> f = new LinkedHashMap<>();
        String raw = slice(n);
        Matcher old = Pattern.compile("old\\(\\s*['\"]" + Pattern.quote(name) + "['\"]\\s*,\\s*((?:[^()]|\\([^()]*\\))*)\\)")
                .matcher(raw);
        String recordExpr = old.find() ? old.group(1).strip() : "";
        boolean literal = recordExpr.matches("'[^']*'|\"[^\"]*\"");
        switch (tag) {
            case "select": {
                f.put("type", many || n.has("multiple") ? "multiselect" : "select");
                List<Object> opts = new ArrayList<>();
                String body = inner(n);
                Matcher each = Pattern.compile("@foreach\\s*\\(\\s*\\$(\\w+)\\s+as\\s+(?:\\$(\\w+)\\s*=>\\s*)?\\$(\\w+)\\s*\\)")
                        .matcher(body);
                if (each.find()) {
                    String var = each.group(1);
                    String item = each.group(3);
                    Matcher val = Pattern.compile("value=\"\\{\\{\\s*\\$" + item + "->(\\w+)\\s*\\}\\}\"").matcher(body);
                    Matcher lab = Pattern.compile(">\\s*\\{\\{\\s*\\$" + item + "->(\\w+)\\s*\\}\\}\\s*<").matcher(body);
                    String model = Inflector.studly(Inflector.singular(Inflector.snake(var.replaceAll("(?i)options$|list$", ""))));
                    if (val.find() && lab.find()) {
                        // the page's own variables stay: the controller that shows it passes them
                        f.put("source", Json.obj("model", p.exists("app/Models/" + model + ".php") ? model : Inflector.studly(
                                var), "label", lab.group(1), "value", val.group(1), "var", var, "item", item));
                    } else {
                        return null;
                    }
                }
                for (Node o : n.kids) {
                    if (o.text() || !o.tag.equals("option")) {
                        continue;
                    }
                    String v = o.attr("value");
                    String t = clean(inner(o));
                    if (!plain(v) || !plain(t)) {
                        continue;
                    }
                    if (v.isEmpty()) {
                        f.put("placeholder", t);
                        continue;
                    }
                    opts.add(Json.obj("value", v, "label", t.isEmpty() ? v : t));
                }
                if (f.get("source") == null) {
                    f.put("options", opts);
                }
                if (!recordExpr.isEmpty() && !literal && !many) {
                    f.put("value_expr", "old('" + name + "', " + recordExpr + ")");
                }
                break;
            }
            case "textarea": {
                String rows = n.attr("rows");
                f.put("type", rows.matches("\\d+") && Integer.parseInt(rows) >= 5 ? "notes" : "textarea");
                if (rows.matches("\\d+")) {
                    f.put("rows", Integer.parseInt(rows));
                }
                String body = inner(n).strip();
                if (!recordExpr.isEmpty() && !literal) {
                    f.put("value_expr", "old('" + name + "', " + recordExpr + ")");
                } else if (literal) {
                    f.put("default", recordExpr.substring(1, recordExpr.length() - 1));
                } else if (!body.isEmpty() && plain(body)) {
                    f.put("default", body);
                } else if (!body.isEmpty() && !body.matches("\\{\\{\\s*old\\(\\s*['\"]" + Pattern.quote(name)
                        + "['\"]\\s*\\)\\s*\\}\\}")) {
                    f.put("value_expr", body.replaceAll("^\\{\\{\\s*|\\s*\\}\\}$", ""));
                }
                break;
            }
            default: {
                switch (type) {
                    case "checkbox": {
                        if (many) {
                            f.put("type", "checkboxes");
                            f.put("options", new ArrayList<>(List.of(Json.obj("value", n.attr("value"), "label",
                                    label.isEmpty() ? n.attr("value") : label))));
                            label = "";
                        } else {
                            f.put("type", n.attr("role").equals("switch") || hasAncestorClass(n, "form-switch") ? "toggle"
                                    : "checkbox");
                            String chk = n.attrs.getOrDefault("@checked", "");
                            if (!chk.isEmpty() && !chk.matches("old\\(\\s*['\"]" + Pattern.quote(name) + "['\"]\\s*(,\\s*(true|false))?\\)")) {
                                f.put("checked_expr", chk);
                            } else if (n.has("checked")) {
                                f.put("default", "true");
                            }
                        }
                        break;
                    }
                    case "radio":
                        if (!recordExpr.isEmpty() && !literal) {
                            f.put("value_expr", "old('" + name + "', " + recordExpr + ")");
                        }
                        f.put("type", "radio");
                        f.put("options", new ArrayList<>(List.of(Json.obj("value", n.attr("value"), "label",
                                label.isEmpty() ? n.attr("value") : label))));
                        label = "";
                        break;
                    case "datetime-local":
                        f.put("type", "datetime");
                        break;
                    case "text": case "email": case "password": case "number": case "tel": case "url": case "date":
                    case "time": case "file": case "hidden": case "color":
                        f.put("type", type);
                        break;
                    case "search":
                        return null;
                    default:
                        f.put("type", "text");
                }
                String t = Json.str(f, "type", "");
                if (!t.equals("checkbox") && !t.equals("toggle") && !t.equals("checkboxes") && !t.equals("radio")
                        && !t.equals("file")) {
                    String v = n.attr("value");
                    if (!recordExpr.isEmpty() && !literal) {
                        f.put("value_expr", "old('" + name + "', " + recordExpr + ")");
                    } else if (literal) {
                        f.put("default", recordExpr.substring(1, recordExpr.length() - 1));
                    } else if (!v.isEmpty() && plain(v)) {
                        f.put("default", v);
                    } else if (!v.isEmpty() && !v.matches("\\{\\{\\s*old\\(\\s*['\"]" + Pattern.quote(name)
                            + "['\"]\\s*\\)\\s*\\}\\}")) {
                        f.put("value_expr", v.replaceAll("^\\{\\{\\s*|\\s*\\}\\}$", ""));
                    }
                }
            }
        }
        f.put("name", name);
        String t = Json.str(f, "type", "");
        if (!label.isEmpty()) {
            f.put("label", label);
        } else if (!t.equals("radio") && !t.equals("checkboxes")) {
            String ph = n.attr("placeholder");
            f.put("label", !ph.isEmpty() && plain(ph) ? ph : Inflector.label(name));
        }
        if (n.has("required")) {
            f.put("required", true);
        }
        for (String k : new String[] {"placeholder", "min", "max", "step", "accept"}) {
            String v = n.attr(k);
            if (!v.isEmpty() && plain(v)) {
                f.put(k, v);
            }
        }
        if (n.attr("maxlength").matches("\\d+")) {
            f.put("maxlength", Integer.parseInt(n.attr("maxlength")));
        }
        if (n.has("multiple") && t.equals("file")) {
            f.put("multiple", true);
        }
        if (n.has("readonly")) {
            f.put("readonly", true);
        }
        if (!t.equals("radio") && !t.equals("checkboxes")) {
            keepAttrs(f, n, Aire.MODELED_ATTRS);
            Object a = f.get("attrs");
            if (a instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> am = (Map<String, Object>) a;
                am.remove("@checked");
                am.remove("@selected");
                if (name.equals(am.get("id"))) {
                    am.remove("id"); // the builder gives a field the id of its name
                }
                if (am.isEmpty()) {
                    f.remove("attrs");
                }
            }
        }
        return List.of(f);
    }

    /** The element's attributes the builder does not model (id, class, onclick, data-*, wire:*, @click ...). */
    private static void keepAttrs(Map<String, Object> part, Node n, Set<String> skip) {
        Map<String, Object> a = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : n.attrs.entrySet()) {
            if (!skip.contains(e.getKey())) {
                a.put(e.getKey(), e.getValue());
            }
        }
        if (!a.isEmpty()) {
            part.put("attrs", a);
        }
    }

    /** The attributes of a tag as written (for an Aire form component). */
    private String rawAttrs(Node n) {
        String t = orig.substring(n.start, n.innerStart);
        return t.replaceFirst("^<[^\\s>]+\\s*", "").replaceFirst("\\s*/?>$", "").strip();
    }

    private static boolean hasAncestorClass(Node n, String cls) {
        for (Node a = n.parent; a != null; a = a.parent) {
            if (a.cls().contains(cls)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Joins radio buttons and check boxes of one name into one part, gives help texts to the field before them,
     * and drops the hidden "0" next to a check box.
     */
    @SuppressWarnings("unchecked")
    private static List<Object> group(List<Object> parts) {
        List<Object> out = new ArrayList<>();
        Set<String> checks = new HashSet<>();
        for (Object o : parts) {
            Map<String, Object> m = (Map<String, Object>) o;
            String t = Design.type(m);
            if (t.equals("checkbox") || t.equals("toggle")) {
                checks.add(Json.str(m, "name", ""));
            }
        }
        for (Object o : parts) {
            Map<String, Object> m = (Map<String, Object>) o;
            String t = Design.type(m);
            if (t.equals("hidden") && checks.contains(Json.str(m, "name", "")) && Json.str(m, "default", "").equals("0")) {
                continue;
            }
            Map<String, Object> prev = out.isEmpty() ? null : (Map<String, Object>) out.get(out.size() - 1);
            if (t.equals("_help")) {
                if (prev != null && Design.FIELDS.contains(Design.type(prev)) && !prev.containsKey("help")) {
                    prev.put("help", m.get("text"));
                } else {
                    out.add(Json.obj("type", "paragraph", "text", m.get("text")));
                }
                continue;
            }
            if ((t.equals("radio") || t.equals("checkboxes")) && prev != null && Design.type(prev).equals(t)
                    && Json.str(prev, "name", "").equals(Json.str(m, "name", ""))) {
                ((List<Object>) prev.get("options")).addAll((List<Object>) m.get("options"));
                if (!prev.containsKey("value_expr") && m.containsKey("value_expr")) {
                    prev.put("value_expr", m.get("value_expr"));
                }
                if (m.containsKey("required")) {
                    prev.put("required", true);
                }
                continue;
            }
            if ((t.equals("radio") || t.equals("checkboxes")) && prev != null && Design.type(prev).equals("paragraph")
                    && !m.containsKey("label")) {
                m.put("label", prev.get("text"));
                out.remove(out.size() - 1);
            }
            out.add(m);
        }
        return out;
    }
}
