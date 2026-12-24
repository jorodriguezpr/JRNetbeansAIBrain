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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.microrepair.jrnetbeansaibrain.core.Json;

/**
 * Finds the JavaScript connected to the parts of a page, by rules (no AI): inline handlers (onclick, onsubmit,
 * onchange, Alpine @click / x-on:, Livewire wire:click) and listeners that scripts attach by id, class, name or form
 * (getElementById, querySelector, jQuery, document.forms, delegated events with matches() / closest()). Scripts are
 * read from the page itself (its &lt;script&gt; blocks and @push sections), the local files it loads
 * (&lt;script src&gt;, asset(), @vite) and resources/js and public/js. Also lists the page's functions, for the
 * builder's "runs" choices.
 */
public final class JsLinks {

    /** One link between a part and some JavaScript. */
    public static final class Link {
        public final String event;
        public final String handler;
        public final String file;
        public final int line;
        public final String how;
        /** Only in the page as the builder writes it now (not built yet): no file line to show. */
        public final boolean unsaved;

        Link(String event, String handler, String file, int line, String how) {
            this(event, handler, file, line, how, false);
        }

        Link(String event, String handler, String file, int line, String how, boolean unsaved) {
            this.event = event;
            this.handler = handler;
            this.file = file;
            this.line = line;
            this.how = how;
            this.unsaved = unsaved;
        }

        Map<String, Object> json() {
            Map<String, Object> m = Json.obj("event", event, "handler", handler, "file", file, "line", line, "how", how);
            if (unsaved) {
                m.put("unsaved", true);
            }
            return m;
        }
    }

    /** A listener a script attaches to a selector. */
    static final class Bound {
        final String selector;
        final String event;
        final String handler;
        final String file;
        final int line;
        final boolean unsaved;

        Bound(String selector, String event, String handler, String file, int line) {
            this(selector, event, handler, file, line, false);
        }

        Bound(String selector, String event, String handler, String file, int line, boolean unsaved) {
            this.selector = selector;
            this.event = event;
            this.handler = handler;
            this.file = file;
            this.line = line;
            this.unsaved = unsaved;
        }

        boolean same(Bound o) {
            return selector.equals(o.selector) && event.equals(o.event) && handler.equals(o.handler);
        }
    }

    private static final int MAX_FILES = 300;
    private static final long MAX_SIZE = 400_000;
    private static final Map<Path, Object[]> CACHE = new ConcurrentHashMap<>();

    private static final Pattern GET = Pattern.compile("(?:document\\s*\\.\\s*)?getElementById\\(\\s*(['\"`])([\\w\\-:.]+)\\1\\s*\\)"
            + "|(?:document|[\\w$]+)\\s*\\.\\s*querySelector(?:All)?\\(\\s*(['\"`])(.+?)\\3\\s*\\)"
            + "|(?<![\\w$.])(?:\\$|jQuery)\\(\\s*(['\"`])(.+?)\\5\\s*\\)"
            + "|document\\s*\\.\\s*forms\\s*\\[\\s*(['\"`])([\\w\\-]+)\\7\\s*\\]");
    private static final Pattern BIND = Pattern.compile("^\\s*(?:\\.\\s*(?:first|last|eq\\(\\d+\\))\\s*\\(?\\)?)?\\s*"
            + "(?:\\.\\s*addEventListener\\(\\s*['\"`](\\w+)['\"`]\\s*,\\s*([\\w$.]+)?"
            + "|\\.\\s*on\\(\\s*['\"`]([\\w. ]+)['\"`]\\s*,\\s*(?:['\"`]([^'\"`]+)['\"`]\\s*,\\s*)?([\\w$.]+)?"
            + "|\\.\\s*(click|submit|change|input|keyup|keydown|focus|blur|dblclick)\\(\\s*([\\w$.]+)?"
            + "|\\.\\s*on(click|submit|change|input|keyup|focus|blur)\\s*=\\s*([\\w$.]+)?"
            + "|\\.\\s*forEach\\(\\s*\\(?\\s*(\\w+)\\s*\\)?\\s*=>\\s*\\{?\\s*\\10\\s*\\.\\s*addEventListener\\(\\s*['\"`](\\w+)['\"`]\\s*,\\s*([\\w$.]+)?)");
    private static final Pattern VAR = Pattern.compile("(?:const|let|var)\\s+([\\w$]+)\\s*=\\s*$");
    private static final Pattern DELEGATE = Pattern.compile("(?:document|window|document\\.body)\\s*\\.\\s*addEventListener\\(\\s*['\"`](\\w+)['\"`]");
    /** $(document).on("click", "#save", fn) and the same on window, body or html. */
    private static final Pattern JQ_DELEGATE = Pattern.compile("(?:\\$|jQuery)\\(\\s*(?:document|window|document\\.body|(['\"`])"
            + "(?:body|html)\\1)\\s*\\)\\s*\\.\\s*on\\(\\s*(['\"`])([\\w.: ]+)\\2\\s*,\\s*(['\"`])(.+?)\\4\\s*,\\s*"
            + "(?:async\\s+)?([\\w$.]+)?");
    private static final Pattern MATCHES = Pattern.compile("\\.\\s*(?:matches|closest)\\(\\s*(['\"`])(.+?)\\1\\s*\\)");
    private static final Pattern FUNC = Pattern.compile("(?:^|[^\\w$.])function\\s+([\\w$]+)\\s*\\("
            + "|(?:const|let|var)\\s+([\\w$]+)\\s*=\\s*(?:async\\s*)?(?:function\\b|\\([^)]*\\)\\s*=>|[\\w$]+\\s*=>)"
            + "|window\\s*\\.\\s*([\\w$]+)\\s*=\\s*(?:async\\s*)?(?:function\\b|\\()");
    private static final Pattern SCRIPT = Pattern.compile("(?is)<script\\b([^>]*)>(.*?)</script>");
    private static final Pattern SRC = Pattern.compile("src\\s*=\\s*[\"'](?:\\{\\{\\s*(?:asset|mix|url)\\(\\s*['\"]([^'\"]+)['\"]\\s*\\)\\s*\\}\\}|([^\"']+))[\"']");
    private static final Pattern VITE = Pattern.compile("@vite\\(\\s*\\[?([^)\\]]*)\\]?");

    private final Path root;
    private final List<Bound> bound = new ArrayList<>();
    private final List<Map<String, Object>> functions = new ArrayList<>();
    private final Set<String> seenFiles = new HashSet<>();
    /** The local script files the pages load (script src, asset(), @vite), for new functions. */
    private final Set<String> loaded = new LinkedHashSet<>();

    public JsLinks(Path root) {
        this.root = root;
    }

    /**
     * Reads the scripts: the page's text (the view file, with its frame), the files it loads, and the project's
     * resources/js and public/js.
     */
    public JsLinks scan(String pageRel, String pageText) {
        if (pageText != null && !pageText.isEmpty()) {
            Matcher sm = SCRIPT.matcher(pageText);
            while (sm.find()) {
                if (!sm.group(2).isBlank()) {
                    read(pageRel, pageText.substring(0, sm.start(2)).split("\n", -1).length, sm.group(2));
                }
                Matcher src = SRC.matcher(sm.group(1));
                if (src.find()) {
                    String f = src.group(1) != null ? src.group(1) : src.group(2);
                    if (!f.matches("(?i)(https?:)?//.*") && !f.contains("{{")) {
                        String rel = "public/" + f.replaceFirst("^/+", "").replaceFirst("\\?.*$", "");
                        readFile(rel);
                        loadedFile(rel);
                    }
                }
            }
            Matcher vm = VITE.matcher(pageText);
            while (vm.find()) {
                for (String part : vm.group(1).split(",")) {
                    String f = part.strip().replaceAll("^['\"]|['\"]$", "");
                    if (f.endsWith(".js") || f.endsWith(".ts")) {
                        readFile(f);
                        loadedFile(f);
                    }
                }
            }
        }
        for (String dir : new String[] {"resources/js", "public/js"}) {
            Path d = root.resolve(dir);
            if (!Files.isDirectory(d)) {
                continue;
            }
            try (Stream<Path> s = Files.walk(d, 4)) {
                s.filter(p -> {
                    String n = p.getFileName().toString();
                    String rel = root.relativize(p).toString().replace('\\', '/');
                    return (n.endsWith(".js") || n.endsWith(".ts")) && !n.endsWith(".min.js") && !rel.contains("/vendor/")
                            && !rel.contains("/node_modules/") && !rel.contains("/build/");
                }).sorted().limit(MAX_FILES).forEach(p -> readFile(root.relativize(p).toString().replace('\\', '/')));
            } catch (IOException ex) {
                // what was read stays
            }
        }
        return this;
    }

    private void loadedFile(String rel) {
        Path f = root.resolve(rel).normalize();
        if (f.startsWith(root) && Files.isRegularFile(f) && rel.endsWith(".js") && !rel.endsWith(".min.js")) {
            loaded.add(rel);
        }
    }

    /**
     * The scripts of the page as the builder writes it now, when that is not the file on disk yet: the listeners
     * and functions that are not on disk are added, marked as not built yet (their lines are not in a file).
     */
    public JsLinks scanUnsaved(String pageRel, String pageText) {
        if (pageText == null || pageText.isEmpty()) {
            return this;
        }
        JsLinks now = new JsLinks(root);
        Matcher sm = SCRIPT.matcher(pageText);
        while (sm.find()) {
            if (!sm.group(2).isBlank()) {
                now.read(pageRel, 1, sm.group(2));
            }
        }
        for (Bound b : now.bound) {
            if (bound.stream().noneMatch(b::same)) {
                bound.add(new Bound(b.selector, b.event, b.handler, pageRel, 0, true));
            }
        }
        for (Map<String, Object> f : now.functions) {
            if (functions.stream().noneMatch(x -> x.get("name").equals(f.get("name")))) {
                functions.add(Json.obj("name", f.get("name"), "file", pageRel, "line", 0, "unsaved", true));
            }
        }
        return this;
    }

    private void readFile(String rel) {
        if (!seenFiles.add(rel) || seenFiles.size() > MAX_FILES + 20) {
            return;
        }
        Path f = root.resolve(rel).normalize();
        if (!f.startsWith(root) || !Files.isRegularFile(f)) {
            return;
        }
        try {
            long size = Files.size(f);
            if (size > MAX_SIZE) {
                return;
            }
            long time = Files.getLastModifiedTime(f).toMillis();
            Object[] c = CACHE.get(f);
            String text;
            if (c != null && (long) c[0] == time) {
                text = (String) c[1];
            } else {
                text = Files.readString(f, StandardCharsets.UTF_8);
                CACHE.put(f, new Object[] {time, text});
            }
            read(rel, 1, text);
        } catch (IOException | RuntimeException ex) {
            // not readable: left out
        }
    }

    /** The listeners and functions of one script; {@code firstLine} is the line of its first character. */
    void read(String file, int firstLine, String js) {
        int[] lines = lineStarts(js);
        Map<String, String> vars = new HashMap<>();
        Matcher g = GET.matcher(js);
        while (g.find()) {
            String sel = g.group(2) != null ? "#" + g.group(2) : g.group(4) != null ? g.group(4) : g.group(6) != null
                    ? g.group(6) : "form#" + g.group(8);
            int line = firstLine + line(lines, g.start()) - 1;
            String before = js.substring(Math.max(0, g.start() - 80), g.start());
            Matcher vm = VAR.matcher(before);
            if (vm.find()) {
                vars.put(vm.group(1), sel);
            }
            String after = js.substring(g.end(), Math.min(js.length(), g.end() + 300));
            bind(sel, after, file, line);
        }
        for (Map.Entry<String, String> v : vars.entrySet()) {
            Matcher u = Pattern.compile("(?<![\\w$.])" + Pattern.quote(v.getKey()) + "(?=\\s*\\.)").matcher(js);
            while (u.find()) {
                bind(v.getValue(), js.substring(u.end(), Math.min(js.length(), u.end() + 300)), file, firstLine
                        + line(lines, u.start()) - 1);
            }
        }
        Matcher jq = JQ_DELEGATE.matcher(js);
        while (jq.find()) {
            String handler = jq.group(6);
            for (String ev : jq.group(3).strip().split("\\s+")) {
                bound.add(new Bound(jq.group(5), ev.replaceFirst("\\..*$", ""), handler == null || handler.equals("function")
                        ? "(inline function)" : handler, file, firstLine + line(lines, jq.start()) - 1));
            }
        }
        Matcher dm = DELEGATE.matcher(js);
        while (dm.find()) {
            String body = js.substring(dm.end(), Math.min(js.length(), dm.end() + 800));
            Matcher mm = MATCHES.matcher(body);
            while (mm.find()) {
                bound.add(new Bound(mm.group(2), dm.group(1), "(delegated listener)", file, firstLine + line(lines,
                        dm.end() + mm.start()) - 1));
            }
        }
        Matcher fm = FUNC.matcher(js);
        while (fm.find()) {
            int grp = fm.group(1) != null ? 1 : fm.group(2) != null ? 2 : 3;
            String name = fm.group(grp);
            int line = firstLine + line(lines, fm.start(grp)) - 1; // the name's line (the match may start on the line before)
            if (functions.stream().noneMatch(x -> x.get("name").equals(name) && x.get("file").equals(file))) {
                functions.add(Json.obj("name", name, "file", file, "line", line));
            }
        }
    }

    private void bind(String sel, String after, String file, int line) {
        Matcher b = BIND.matcher(after);
        if (!b.find()) {
            return;
        }
        String event;
        String handler;
        String selector = sel;
        if (b.group(1) != null) {
            event = b.group(1);
            handler = b.group(2);
        } else if (b.group(3) != null) {
            event = b.group(3).strip();
            if (b.group(4) != null) {
                selector = b.group(4); // $(document).on('click', '#save', fn)
            }
            handler = b.group(5);
        } else if (b.group(6) != null) {
            event = b.group(6);
            handler = b.group(7);
        } else if (b.group(8) != null) {
            event = b.group(8);
            handler = b.group(9);
        } else {
            event = b.group(11);
            handler = b.group(12);
        }
        if (selector.equals("document") || selector.equals("window")) {
            return;
        }
        bound.add(new Bound(selector, event, handler == null || handler.equals("function") || handler.equals("async")
                ? "(inline function)" : handler, file, line));
    }

    private static int[] lineStarts(String s) {
        List<Integer> l = new ArrayList<>();
        l.add(0);
        for (int k = 0; k < s.length(); k++) {
            if (s.charAt(k) == '\n') {
                l.add(k + 1);
            }
        }
        return l.stream().mapToInt(Integer::intValue).toArray();
    }

    private static int line(int[] starts, int pos) {
        int lo = 0;
        int hi = starts.length - 1;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (starts[mid] <= pos) {
                lo = mid;
            } else {
                hi = mid - 1;
            }
        }
        return lo + 1;
    }

    // ---------------------------------------------------------------- matching parts

    /** The id, classes, name and form id a part has in the page. */
    @SuppressWarnings("unchecked")
    static Map<String, Object> keys(Map<String, Object> n, String formId) {
        Map<String, Object> attrs = n.get("attrs") instanceof Map ? (Map<String, Object>) n.get("attrs") : Map.of();
        String t = Design.type(n);
        String name = Json.str(n, "name", "");
        String id = Json.str(attrs, "id", Design.FIELDS.contains(t) ? name : "");
        Set<String> classes = new HashSet<>();
        for (String c : Json.str(attrs, "class", "").split("\\s+")) {
            if (!c.isBlank() && !c.contains("{") && !c.contains("@")) {
                classes.add(c);
            }
        }
        return Json.obj("id", id, "classes", classes, "name", name, "form", formId, "type", t);
    }

    /** A CSS selector (a list of simple ones) matches a part with these keys. */
    @SuppressWarnings("unchecked")
    static boolean matches(String selector, Map<String, Object> k) {
        String id = Json.str(k, "id", "");
        String name = Json.str(k, "name", "");
        Set<String> classes = (Set<String>) k.get("classes");
        String type = Json.str(k, "type", "");
        for (String one : selector.split(",")) {
            String last = one.strip();
            String[] parts = last.split("[\\s>+~]+");
            last = parts[parts.length - 1];
            Matcher idm = Pattern.compile("#([\\w\\-:]+)").matcher(last);
            Matcher nm = Pattern.compile("\\[name=['\"]?([\\w\\-\\[\\]]+)['\"]?\\]").matcher(last);
            Matcher cm = Pattern.compile("\\.([\\w\\-]+)").matcher(last);
            boolean any = false;
            boolean ok = true;
            if (idm.find()) {
                any = true;
                ok = !id.isEmpty() && idm.group(1).equals(id);
            }
            if (ok && nm.find()) {
                any = true;
                ok = !name.isEmpty() && nm.group(1).replace("[]", "").equals(name);
            }
            List<String> need = new ArrayList<>();
            while (cm.find()) {
                need.add(cm.group(1));
            }
            if (ok && !need.isEmpty()) {
                any = true;
                ok = classes.containsAll(need);
            }
            if (ok && !any && last.matches("(?i)form") && type.equals("form")) {
                any = true;
            }
            if (any && ok) {
                return true;
            }
        }
        return false;
    }

    /** part id -> its links, for every part of the design. */
    @SuppressWarnings("unchecked")
    public Map<String, Object> links(Map<String, Object> design, String pageRel) {
        Map<String, Object> out = new LinkedHashMap<>();
        walk(design, "", pageRel, out);
        return out;
    }

    @SuppressWarnings("unchecked")
    private void walk(Map<String, Object> node, String formId, String pageRel, Map<String, Object> out) {
        for (Map<String, Object> n : Design.children(node)) {
            String t = Design.type(n);
            Map<String, Object> attrs = n.get("attrs") instanceof Map ? (Map<String, Object>) n.get("attrs") : Map.of();
            String fid = t.equals("form") ? Json.str(attrs, "id", "") : formId;
            if (Design.FIELDS.contains(t) || t.equals("form") || t.equals("button") || t.equals("submit")
                    || t.equals(Design.REPEATER)) {
                List<Object> links = new ArrayList<>();
                for (Map.Entry<String, Object> a : attrs.entrySet()) {
                    String k = a.getKey().toLowerCase(Locale.ROOT);
                    String ev = k.startsWith("on") && k.length() > 2 ? k.substring(2) : k.startsWith("@") && !k.equals("@checked")
                            && !k.equals("@selected") ? k.substring(1) : k.startsWith("x-on:") ? k.substring(5) : k.startsWith(
                            "wire:") && !k.startsWith("wire:model") && !k.startsWith("wire:key") ? k.substring(5) : null;
                    if (ev != null && !String.valueOf(a.getValue()).isBlank()) {
                        links.add(new Link(ev.replaceFirst("\\..*$", ""), String.valueOf(a.getValue()), pageRel, 0, "inline "
                                + a.getKey()).json());
                    }
                }
                Map<String, Object> keys = keys(n, fid);
                for (Bound b : bound) {
                    boolean submitOfForm = t.equals("form") && b.event.equals("submit") && !fid.isEmpty()
                            && b.selector.equals("#" + fid);
                    if (submitOfForm || matches(b.selector, keys)) {
                        links.add(new Link(b.event, b.handler, b.file, b.line, b.selector, b.unsaved).json());
                    }
                }
                if (!links.isEmpty()) {
                    out.put(Json.str(n, "id", ""), links);
                }
            }
            walk(n, fid, pageRel, out);
        }
    }

    public List<Map<String, Object>> functions() {
        return functions;
    }

    /** The local .js files the scanned pages load. */
    public List<String> loaded() {
        return new ArrayList<>(loaded);
    }
}
