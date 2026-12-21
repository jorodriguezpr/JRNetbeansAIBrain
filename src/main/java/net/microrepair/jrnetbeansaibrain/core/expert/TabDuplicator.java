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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Duplicates one tab of a Blade page whose tab bodies are in @include files: a new include file with new element
 * ids (nothing repeated), the new tab header and pane in the main page, a copy of the JavaScript that belongs to the
 * tab (handlers and functions, with the new ids and function names), the routes and controller methods only that tab
 * uses (new URLs, route names and method names), and the page's PHP variables only that tab uses. Everything new
 * is marked with BEGIN / END comments. It works from the project's own files: nothing about one project is built in.
 */
public final class TabDuplicator {

    /** One tab of the page. */
    public static final class Tab {
        public String label = "";
        /** The id of the tab's link or button, "" when it has none. */
        public String navId = "";
        /** The id of its pane (the href="#..." or data-bs-target of the link). */
        public String paneId = "";
        /** The view of its body ("reporting.pages.includes.letters-tab"), "" when the body is in the page. */
        public String view = "";
        int navStart;
        int navEnd;
        int paneStart;
        int paneEnd;

        @Override
        public String toString() {
            return label + "  (#" + paneId + (view.isEmpty() ? ", body in the page" : ", " + view) + ")";
        }
    }

    /** A route the tab uses. */
    public static final class Endpoint {
        public final String file;
        public final String path;
        public final String name;
        public final String controller;
        public final String method;
        public final String statement;
        final int start;
        final int end;
        /** Only this tab uses it: duplicated by default. */
        public boolean onlyThisTab;
        /** Duplicate it (the developer can change this in the preview). */
        public boolean duplicate;
        public String newPath = "";
        public String newName = "";
        public String newMethod = "";

        Endpoint(String file, String path, String name, String controller, String method, String statement, int start,
                int end) {
            this.file = file;
            this.path = path;
            this.name = name;
            this.controller = controller;
            this.method = method;
            this.statement = statement;
            this.start = start;
            this.end = end;
        }

        @Override
        public String toString() {
            return (name.isEmpty() ? path : name) + " -> " + controller + "@" + method;
        }
    }

    /** What the duplication will do; the developer sees it before anything changes. */
    public static final class Plan {
        public Tab source;
        public String title = "";
        public String prefix = "";
        /** The prefix found in the source tab's names ("bhcc"), "" when it has none. */
        public String sourceToken = "";
        public String newView = "";
        public String newViewFile = "";
        public String newPaneId = "";
        public String newNavId = "";
        public final Map<String, String> ids = new LinkedHashMap<>();
        public final Map<String, String> functions = new LinkedHashMap<>();
        public final Map<String, String> variables = new LinkedHashMap<>();
        /** Script variables declared by the copied blocks (a second "const x" would stop the page's script). */
        public final Map<String, String> jsVariables = new LinkedHashMap<>();
        public final List<JsUnits.Unit> units = new ArrayList<>();
        /** Script units that use this tab and other tabs: not copied, listed for the developer. */
        public final List<JsUnits.Unit> mixed = new ArrayList<>();
        /** Why each of {@link #mixed} was not copied: what of the other tabs it uses. */
        public final Map<Integer, String> why = new LinkedHashMap<>();
        /** Copied units that also use other tabs' elements: a NOTE comment goes above their copy. */
        public final Map<Integer, String> noted = new LinkedHashMap<>();
        public final List<Endpoint> endpoints = new ArrayList<>();
        public final List<String> notes = new ArrayList<>();
        /** Put the new tab right after the source (else at the end of the tabs). */
        public boolean afterSource = true;
    }

    private final LaravelProfile p;
    private final String mainRel;
    private final String main;

    public TabDuplicator(LaravelProfile p, String mainRel) {
        this.p = p;
        this.mainRel = mainRel.replace('\\', '/');
        this.main = p.read(this.mainRel);
    }

    // ---------------------------------------------------------------- the tabs of the page

    private static final Pattern TAB_LINK = Pattern.compile(
            "(?is)<(a|button)\\b(?=[^>]*\\bdata-(?:bs-)?toggle\\s*=\\s*[\"'](?:tab|pill)[\"']|[^>]*\\brole\\s*=\\s*[\"']tab[\"'])[^>]*>");

    /** The tabs of the page, in order. */
    public List<Tab> tabs() {
        return tabs(main);
    }

    static List<Tab> tabs(String page) {
        List<Tab> out = new ArrayList<>();
        Matcher m = TAB_LINK.matcher(page);
        while (m.find()) {
            String tag = m.group();
            String pane = attr(tag, "href");
            if (pane == null || !pane.startsWith("#")) {
                pane = attr(tag, "data-bs-target");
            }
            if (pane == null || !pane.startsWith("#")) {
                pane = attr(tag, "data-target");
            }
            if (pane == null || !pane.startsWith("#") || pane.length() < 2) {
                continue;
            }
            Tab t = new Tab();
            t.paneId = pane.substring(1);
            t.navId = attr(tag, "id") == null ? "" : attr(tag, "id");
            int close = page.indexOf("</" + m.group(1), m.end());
            t.label = close < 0 ? "" : page.substring(m.end(), close).replaceAll("(?s)<[^>]*>", " ")
                    .replaceAll("\\{\\{.*?\\}\\}", "").replaceAll("\\s+", " ").strip();
            // the header: its <li> when there is one, else the link itself
            int li = page.lastIndexOf("<li", m.start());
            int liEnd = li < 0 ? -1 : page.indexOf("</li>", li);
            if (li >= 0 && liEnd > m.end() && page.substring(li, m.start()).matches("(?s)<li\\b[^>]*>\\s*")) {
                t.navStart = lineStartOf(page, li);
                t.navEnd = lineEndOf(page, liEnd + 5);
            } else {
                t.navStart = lineStartOf(page, m.start());
                t.navEnd = lineEndOf(page, (close < 0 ? m.end() : page.indexOf('>', close) + 1));
            }
            // the pane: the element with that id
            Matcher pm = Pattern.compile("(?is)<(\\w+)\\b[^>]*\\bid\\s*=\\s*[\"']" + Pattern.quote(t.paneId) + "[\"'][^>]*>")
                    .matcher(page);
            if (!pm.find()) {
                continue;
            }
            int end = elementEnd(page, pm.start(), pm.group(1));
            if (end < 0) {
                continue;
            }
            t.paneStart = lineStartOf(page, pm.start());
            t.paneEnd = lineEndOf(page, end);
            Matcher inc = Pattern.compile("@include(?:If|When)?\\(\\s*['\"]([\\w./-]+)['\"]").matcher(
                    page.substring(pm.end(), end));
            if (inc.find()) {
                t.view = inc.group(1);
            }
            if (t.label.isEmpty()) {
                t.label = t.paneId;
            }
            out.add(t);
        }
        return out;
    }

    static String attr(String tag, String name) {
        Matcher m = Pattern.compile("(?i)\\b" + Pattern.quote(name) + "\\s*=\\s*([\"'])(.*?)\\1").matcher(tag);
        return m.find() ? m.group(2) : null;
    }

    /** The end (after its closing tag) of the element that starts at {@code start}. */
    static int elementEnd(String s, int start, String tag) {
        Matcher m = Pattern.compile("(?i)<" + tag + "\\b[^>]*?(/?)>|</" + tag + "\\s*>").matcher(s);
        int depth = 0;
        int from = start;
        while (m.find(from)) {
            from = m.end();
            if (m.group().startsWith("</")) {
                depth--;
                if (depth == 0) {
                    return m.end();
                }
            } else if (m.group(1) == null || m.group(1).isEmpty()) {
                depth++;
            }
        }
        return -1;
    }

    static int lineStartOf(String s, int i) {
        return s.lastIndexOf('\n', Math.max(0, i - 1)) + 1;
    }

    static int lineEndOf(String s, int i) {
        int nl = s.indexOf('\n', i);
        return nl < 0 ? s.length() : nl + 1;
    }

    // ---------------------------------------------------------------- the plan

    /**
     * The page whose tabs are to be copied: the file itself when it has tabs, else the page that @includes it (the
     * editor shows a tab's body), or "".
     */
    public static String pageFor(LaravelProfile p, String rel) {
        String r = rel == null ? "" : rel.replace('\\', '/');
        if (r.endsWith(".blade.php") && !tabs(p.read(r)).isEmpty()) {
            return r;
        }
        if (!r.startsWith("resources/views/") || !r.endsWith(".blade.php")) {
            return "";
        }
        String view = r.substring("resources/views/".length(), r.length() - ".blade.php".length()).replace('/', '.');
        Pattern inc = Pattern.compile("@include(?:If|When)?\\(\\s*['\"]" + Pattern.quote(view) + "['\"]");
        try (Stream<Path> st = Files.walk(p.root.resolve("resources/views"))) {
            for (Path f : (Iterable<Path>) st.filter(x -> x.toString().endsWith(".blade.php")).sorted()::iterator) {
                String fr = p.root.relativize(f).toString().replace('\\', '/');
                String t = p.read(fr);
                if (inc.matcher(t).find() && !tabs(t).isEmpty()) {
                    return fr;
                }
            }
        } catch (IOException ex) {
            // not found
        }
        return "";
    }

    /** "duplicate the tab", "copy this tab", "duplica la pestaña / el tab": a request for this tool. */
    public static boolean asked(String request) {
        return Pattern.compile("(?iu)\\b(duplicate|duplicar|duplica|copy|copia|copiar|clone|clona|clonar|replicate|replica"
                + "|replicar)\\b[^.?!]{0,40}?\\b(tabs?|pesta[ñn]as?)\\b").matcher(SpecParser.plain(request)).find();
    }

    /** The view file of a view name: "a.b.c" -> resources/views/a/b/c.blade.php. */
    public static String viewFile(String view) {
        return "resources/views/" + view.replace('.', '/') + ".blade.php";
    }

    /** A prefix from a title: "Medicare Queue" -> "medicare". */
    public static String suggestPrefix(String title) {
        for (String w : SpecParser.plain(title).toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
            if (w.length() >= 2 && !w.matches("tab|the|new|nuevo|nueva|el|la|de|del|queue|list|lista")) {
                return w;
            }
        }
        String w = SpecParser.plain(title).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        return w.isEmpty() ? "copy" : w.length() > 12 ? w.substring(0, 12) : w;
    }

    public Plan plan(Tab source, String title, String prefixIn) {
        Plan plan = new Plan();
        plan.source = source;
        plan.title = title.strip();
        plan.prefix = prefixIn.strip().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        if (plan.prefix.isEmpty()) {
            plan.prefix = suggestPrefix(title);
        }
        List<Tab> all = tabs();
        String body = source.view.isEmpty() ? main.substring(source.paneStart, source.paneEnd) : p.read(viewFile(source.view));
        if (!source.view.isEmpty() && body.isEmpty()) {
            plan.notes.add(viewFile(source.view) + " was not found.");
        }
        // the ids of this tab, and those of the other tabs
        Set<String> mine = new LinkedHashSet<>(ids(body));
        mine.add(source.paneId);
        if (!source.navId.isEmpty()) {
            mine.add(source.navId);
        }
        Set<String> others = new LinkedHashSet<>();
        for (Tab t : all) {
            if (t == source || t.paneId.equals(source.paneId)) {
                continue;
            }
            String b = t.view.isEmpty() ? main.substring(t.paneStart, t.paneEnd) : p.read(viewFile(t.view));
            others.addAll(ids(b));
            others.add(t.paneId);
            if (!t.navId.isEmpty()) {
                others.add(t.navId);
            }
        }
        Set<String> otherOnly = new LinkedHashSet<>(others);
        otherOnly.removeAll(mine);
        plan.sourceToken = token(mine, source);
        // new names for every id of the tab
        Set<String> taken = new LinkedHashSet<>(ids(main));
        taken.addAll(others);
        for (String id : mine) {
            plan.ids.put(id, unique(rename(id, plan, Kind.ID), taken));
        }
        plan.newPaneId = plan.ids.get(source.paneId);
        plan.newNavId = source.navId.isEmpty() ? "" : plan.ids.get(source.navId);
        // the new include file
        if (!source.view.isEmpty()) {
            String base = source.view.substring(source.view.lastIndexOf('.') + 1);
            String dir = source.view.contains(".") ? source.view.substring(0, source.view.lastIndexOf('.') + 1) : "";
            String nb = rename(base, plan, Kind.FILE);
            String v = dir + nb;
            for (int n = 2; p.exists(viewFile(v)); n++) {
                v = dir + nb + "-" + n;
            }
            plan.newView = v;
            plan.newViewFile = viewFile(v);
        }
        // the script units of the tab: they use its ids, or functions that do; not those that also use other tabs
        List<JsUnits.Unit> units = JsUnits.of(main);
        units.addAll(includeUnitsOtherThan(source));
        Set<String> tabFunctions = new LinkedHashSet<>();
        Set<String> otherFunctions = new LinkedHashSet<>();
        Set<JsUnits.Unit> chosen = new LinkedHashSet<>();
        List<JsUnits.Unit> pageUnits = JsUnits.of(main);
        for (int round = 0; round < 8; round++) {
            boolean changed = false;
            for (JsUnits.Unit u : pageUnits) {
                if (chosen.contains(u) || plan.mixed.contains(u)) {
                    continue;
                }
                Set<String> used = JsUnits.ids(u.text);
                Set<String> calls = JsUnits.calls(u.text);
                calls.remove(u.declares);
                boolean usesMine = used.stream().anyMatch(mine::contains) || calls.stream().anyMatch(tabFunctions::contains);
                boolean usesOthers = used.stream().anyMatch(otherOnly::contains)
                        || calls.stream().anyMatch(otherFunctions::contains);
                if (!usesMine) {
                    if (usesOthers && !u.declares.isEmpty() && otherFunctions.add(u.declares)) {
                        changed = true;
                    }
                    continue;
                }
                if (usesOthers) {
                    plan.mixed.add(u);
                    List<String> w = new ArrayList<>();
                    used.stream().filter(otherOnly::contains).forEach(x -> w.add("#" + x));
                    calls.stream().filter(otherFunctions::contains).forEach(x -> w.add(x + "()"));
                    plan.why.put(u.start, String.join(", ", w));
                    if (!u.declares.isEmpty()) {
                        otherFunctions.add(u.declares);
                    }
                    changed = true;
                    continue;
                }
                chosen.add(u);
                changed = true;
                if (!u.declares.isEmpty()) {
                    tabFunctions.add(u.declares);
                }
            }
            if (!changed) {
                break;
            }
        }
        // a "mixed" unit that belongs to this tab (bound to one of its elements, or a function the copied code calls)
        // is copied too, as the original works: with a note about the other tab's elements it uses
        for (int round = 0; round < 8; round++) {
            boolean moved = false;
            Set<String> called = new LinkedHashSet<>();
            chosen.forEach(u -> called.addAll(JsUnits.calls(u.text)));
            for (JsUnits.Unit u : new ArrayList<>(plan.mixed)) {
                Set<String> used = JsUnits.ids(u.text);
                String primary = used.isEmpty() ? "" : used.iterator().next();
                boolean belongs = u.declares.isEmpty() ? mine.contains(primary) && bound(u, primary)
                        : called.contains(u.declares) || mine.contains(primary) && bound(u, primary);
                if (belongs) {
                    plan.mixed.remove(u);
                    chosen.add(u);
                    plan.noted.put(u.start, plan.why.remove(u.start));
                    if (!u.declares.isEmpty()) {
                        tabFunctions.add(u.declares);
                    }
                    moved = true;
                }
            }
            if (!moved) {
                break;
            }
        }
        plan.units.addAll(chosen);
        plan.units.sort((a, b) -> Integer.compare(a.start, b.start));
        Set<String> declared = new LinkedHashSet<>();
        for (JsUnits.Unit u : units) {
            if (!u.declares.isEmpty()) {
                declared.add(u.declares);
            }
        }
        // functions declared in the include's own scripts are this tab's too
        for (JsUnits.Unit u : JsUnits.of(body)) {
            if (!u.declares.isEmpty()) {
                tabFunctions.add(u.declares);
            }
        }
        for (String fn : tabFunctions) {
            plan.functions.put(fn, unique(rename(fn, plan, Kind.FUNCTION), declared));
        }
        Set<String> names = new LinkedHashSet<>(declared);
        for (JsUnits.Unit u : units) {
            if (!u.variable.isEmpty()) {
                names.add(u.variable);
            }
        }
        List<JsUnits.Unit> copied = new ArrayList<>(plan.units);
        copied.addAll(JsUnits.of(body));
        for (JsUnits.Unit u : copied) {
            if (!u.variable.isEmpty() && !plan.jsVariables.containsKey(u.variable)) {
                plan.jsVariables.put(u.variable, unique(rename(u.variable, plan, Kind.FUNCTION), names));
            }
        }
        // the page's PHP variables that only this tab uses
        variables(plan, body, all);
        // the routes the tab uses
        endpoints(plan, body);
        if (plan.units.isEmpty()) {
            plan.notes.add("No script of the page uses this tab's ids, so no JavaScript is copied.");
        }
        // ids the source tab already repeats stay repeated in the copy (a script could not tell them apart)
        Map<String, Integer> times = new LinkedHashMap<>();
        Matcher im = ID_ATTR.matcher(body);
        while (im.find()) {
            times.merge(im.group(1) != null ? im.group(1) : im.group(2), 1, Integer::sum);
        }
        List<String> twice = new ArrayList<>();
        times.forEach((k, v) -> {
            if (v > 1 && plan.ids.containsKey(k)) {
                twice.add(k + " -> " + plan.ids.get(k));
            }
        });
        if (!twice.isEmpty()) {
            plan.notes.add("The source tab uses these ids more than once, so the new tab does too (fix both if needed): "
                    + String.join(", ", twice) + ".");
        }
        return plan;
    }

    /** True when the unit is a handler bound to that element: $('#id').on / $(document).on("click", "#id", ...). */
    static boolean bound(JsUnits.Unit u, String id) {
        String code = u.text.substring(u.codeStart - u.start);
        return Pattern.compile("^\\s*(?:\\$|jQuery)\\(\\s*(?:['\"]#" + Pattern.quote(id) + "\\b|document\\s*\\)\\s*\\.\\s*on\\(\\s*['\"]"
                + "[\\w\\s]+['\"]\\s*,\\s*['\"]#" + Pattern.quote(id) + "\\b)").matcher(code).find()
                || Pattern.compile("getElementById\\(\\s*['\"]" + Pattern.quote(id) + "['\"]\\s*\\)\\s*\\.\\s*(?:addEventListener|on\\w+)")
                .matcher(code).find();
    }

    /** Script units of the other tabs' include files, so their functions are known. */
    private List<JsUnits.Unit> includeUnitsOtherThan(Tab source) {
        List<JsUnits.Unit> out = new ArrayList<>();
        for (Tab t : tabs()) {
            if (!t.view.isEmpty() && !t.view.equals(source.view)) {
                out.addAll(JsUnits.of(p.read(viewFile(t.view))));
            }
        }
        return out;
    }

    private static final Pattern ID_ATTR = Pattern.compile(
            "(?i)\\bid\\s*=\\s*[\"']([A-Za-z_][\\w-]*)[\"']|->id\\(\\s*['\"]([A-Za-z_][\\w-]*)['\"]\\s*\\)");

    /** The element ids written in a Blade text (not the dynamic ones). */
    static Set<String> ids(String blade) {
        Set<String> out = new LinkedHashSet<>();
        Matcher m = ID_ATTR.matcher(blade);
        while (m.find()) {
            String id = m.group(1) != null ? m.group(1) : m.group(2);
            if (id.length() >= 2) {
                out.add(id);
            }
        }
        return out;
    }

    /**
     * The tab's own prefix: a word that (in any case) is in most of its ids and in its pane or link id ("bhcc" in
     * bhccqueue-tab, BhccHealthPlan, frm-bhcc-queue), or "".
     */
    static String token(Set<String> ids, Tab source) {
        Map<String, Integer> count = new LinkedHashMap<>();
        for (String id : ids) {
            Set<String> seen = new LinkedHashSet<>();
            for (String w : words(id)) {
                String l = w.toLowerCase(Locale.ROOT);
                if (l.length() >= 3 && seen.add(l)) {
                    count.merge(l, 1, Integer::sum);
                }
            }
        }
        String best = "";
        int n = 0;
        String key = (source.paneId + " " + source.navId).toLowerCase(Locale.ROOT);
        for (Map.Entry<String, Integer> e : count.entrySet()) {
            if (e.getValue() > n && key.contains(e.getKey()) && e.getValue() * 10 >= ids.size() * 4
                    && !e.getKey().matches("tab|tabs|pane|search|queue|list|form|grid|btn|button|select|all|letters?|"
                    + "data|table|filter|clear|refresh|generate|generated|download|send")) {
                best = e.getKey();
                n = e.getValue();
            }
        }
        return best;
    }

    /** The words of a name: "frm-bhcc-queue" -> frm, bhcc, queue; "LettersBHCCQueueGrid" -> Letters, BHCC, Queue, Grid. */
    static List<String> words(String name) {
        List<String> out = new ArrayList<>();
        for (String part : name.split("[-_.\\s/]+")) {
            Matcher m = Pattern.compile("[A-Z]+(?![a-z])|[A-Z]?[a-z]+|\\d+").matcher(part);
            while (m.find()) {
                out.add(m.group());
            }
        }
        return out;
    }

    enum Kind {
        ID, FUNCTION, FILE, ROUTE_NAME, PATH, METHOD, VARIABLE
    }

    /**
     * The new name of a name of the source tab: the source tab's own prefix replaced by the new one (in the same
     * case), or the new prefix added in the name's own style.
     */
    static String rename(String old, Plan plan, Kind kind) {
        String t = plan.sourceToken;
        String np = plan.prefix;
        if (!t.isEmpty()) {
            Matcher m = Pattern.compile("(?i)" + Pattern.quote(t)).matcher(old);
            if (m.find()) {
                StringBuilder b = new StringBuilder();
                m.reset();
                while (m.find()) {
                    String found = m.group();
                    // an all-caps acronym ("BHCC") stays all caps for a short new prefix ("UMP"), else StudlyCase
                    String rep = found.equals(found.toUpperCase(Locale.ROOT)) && found.length() > 1 && np.length() <= 4
                            ? np.toUpperCase(Locale.ROOT)
                            : Character.isUpperCase(found.charAt(0)) ? Inflector.studly(np) : np;
                    m.appendReplacement(b, Matcher.quoteReplacement(rep));
                }
                m.appendTail(b);
                return b.toString();
            }
        }
        switch (kind) {
            case FUNCTION:
            case METHOD:
                return old + Inflector.studly(np);
            case VARIABLE:
                return old + Inflector.studly(np);
            case PATH: {
                String s = old.startsWith("/") ? old.substring(1) : old;
                return (old.startsWith("/") ? "/" : "") + np + "-" + s;
            }
            case ROUTE_NAME:
            case FILE:
                return np + "-" + old;
            default:
                if (old.contains("-")) {
                    return np + "-" + old;
                }
                if (old.contains("_")) {
                    return np + "_" + old;
                }
                if (Character.isUpperCase(old.charAt(0))) {
                    return Inflector.studly(np) + old;
                }
                if (!old.equals(old.toLowerCase(Locale.ROOT))) {
                    return np + Character.toUpperCase(old.charAt(0)) + old.substring(1);
                }
                return np + "-" + old;
        }
    }

    static String unique(String name, Set<String> taken) {
        String n = name;
        for (int k = 2; taken.contains(n); k++) {
            n = name + k;
        }
        taken.add(n);
        return n;
    }

    // ---------------------------------------------------------------- PHP variables of the page

    private static final Pattern PHP_BLOCK = Pattern.compile("(?s)@php\\b(.*?)@endphp");

    private void variables(Plan plan, String body, List<Tab> all) {
        Set<String> used = vars(body);
        StringBuilder rest = new StringBuilder();
        for (Tab t : all) {
            if (!t.paneId.equals(plan.source.paneId) && !t.view.isEmpty()) {
                rest.append(p.read(viewFile(t.view)));
            }
        }
        String pageWithoutTabs = main;
        Matcher blocks = PHP_BLOCK.matcher(main);
        Set<String> defined = new LinkedHashSet<>();
        while (blocks.find()) {
            Matcher a = Pattern.compile("(?m)^\\s*\\$(\\w+)\\s*=").matcher(blocks.group(1));
            while (a.find()) {
                defined.add(a.group(1));
            }
        }
        // the page without its @php blocks: a variable also used there (or by another tab) is shared
        String outside = PHP_BLOCK.matcher(pageWithoutTabs).replaceAll("") + rest;
        Set<String> taken = new LinkedHashSet<>(defined);
        for (String v : used) {
            if (defined.contains(v) && !Pattern.compile("\\$" + Pattern.quote(v) + "\\b").matcher(outside).find()) {
                plan.variables.put(v, unique(rename(v, plan, Kind.VARIABLE), taken));
            }
        }
    }

    static Set<String> vars(String s) {
        Set<String> out = new LinkedHashSet<>();
        Matcher m = Pattern.compile("\\$([A-Za-z_]\\w*)").matcher(s);
        while (m.find()) {
            if (!m.group(1).matches("this|loop|errors|message|slot|attributes|component|__env|app")) {
                out.add(m.group(1));
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- routes and controller methods

    private static final Pattern ROUTE = Pattern.compile(
            "Route::(get|post|put|patch|delete|any|options)\\(\\s*['\"]([^'\"]*)['\"]\\s*,\\s*\\[\\s*([\\\\\\w]+)::class\\s*,"
            + "\\s*['\"](\\w+)['\"]\\s*\\]\\s*\\)([^;]*);");

    List<Endpoint> routes() {
        return routes(p);
    }

    /** Every route of the project's route files. */
    static List<Endpoint> routes(LaravelProfile p) {
        List<Endpoint> out = new ArrayList<>();
        Path dir = p.root.resolve("routes");
        if (!Files.isDirectory(dir)) {
            return out;
        }
        try (Stream<Path> st = Files.walk(dir)) {
            for (Path f : (Iterable<Path>) st.filter(x -> x.toString().endsWith(".php")).sorted()::iterator) {
                String rel = p.root.relativize(f).toString().replace('\\', '/');
                String t = p.read(rel);
                Matcher m = ROUTE.matcher(t);
                while (m.find()) {
                    Matcher n = Pattern.compile("->name\\(\\s*['\"]([^'\"]+)['\"]").matcher(m.group(5));
                    String ctrl = m.group(3).substring(m.group(3).lastIndexOf('\\') + 1);
                    out.add(new Endpoint(rel, m.group(2), n.find() ? n.group(1) : "", ctrl, m.group(4), m.group(),
                            m.start(), m.end()));
                }
            }
        } catch (IOException ex) {
            // no routes
        }
        return out;
    }

    private static final Pattern ROUTE_CALL = Pattern.compile("(?:\\broute|->route)\\(\\s*['\"]([\\w.\\-]+)['\"]");
    private static final Pattern URL_STRING = Pattern.compile("['\"](/[\\w\\-./]*)['\"]");

    private void endpoints(Plan plan, String body) {
        StringBuilder tabCode = new StringBuilder(body);
        plan.units.forEach(u -> tabCode.append('\n').append(u.text));
        String code = tabCode.toString();
        // what the rest of the project uses: the page outside this tab, and every other view
        StringBuilder rest = new StringBuilder(without(main, plan));
        try (Stream<Path> st = Files.walk(p.root.resolve("resources/views"))) {
            for (Path f : (Iterable<Path>) st.filter(x -> x.toString().endsWith(".php"))::iterator) {
                String rel = p.root.relativize(f).toString().replace('\\', '/');
                if (!rel.equals(mainRel) && !rel.equals(viewFile(plan.source.view))) {
                    rest.append('\n').append(p.read(rel));
                }
            }
        } catch (IOException ex) {
            // only the page
        }
        String others = rest.toString();
        List<Endpoint> routes = routes();
        Set<Endpoint> found = new LinkedHashSet<>();
        Matcher rc = ROUTE_CALL.matcher(code);
        while (rc.find()) {
            for (Endpoint e : routes) {
                if (e.name.equals(rc.group(1))) {
                    found.add(e);
                }
            }
        }
        Matcher us = URL_STRING.matcher(code);
        while (us.find()) {
            String url = us.group(1);
            for (Endpoint e : routes) {
                if (matchesPath(e.path, url)) {
                    found.add(e);
                }
            }
        }
        Set<String> takenNames = new LinkedHashSet<>();
        Set<String> takenPaths = new LinkedHashSet<>();
        routes.forEach(e -> {
            takenNames.add(e.name);
            takenPaths.add(norm(e.path));
        });
        Map<String, Set<String>> methods = new LinkedHashMap<>();
        for (Endpoint e : found) {
            boolean used = !e.name.isEmpty() && Pattern.compile("['\"]" + Pattern.quote(e.name) + "['\"]").matcher(others).find()
                    || Pattern.compile("['\"]/?" + Pattern.quote(staticPart(e.path)) + "(?:['\"/])").matcher(others).find();
            e.onlyThisTab = !used;
            e.duplicate = !used;
            String np = rename(norm(e.path), plan, Kind.PATH).replaceFirst("^/", "");
            e.newPath = (e.path.startsWith("/") ? "/" : "") + unique(np, takenPaths);
            e.newName = e.name.isEmpty() ? "" : unique(rename(e.name, plan, Kind.ROUTE_NAME), takenNames);
            Set<String> ctrlMethods = methods.computeIfAbsent(e.controller, c -> methodsOf(c));
            e.newMethod = unique(rename(e.method, plan, Kind.METHOD), ctrlMethods);
            plan.endpoints.add(e);
        }
        // two routes of one method: one copy of it
        Map<String, String> sameMethod = new LinkedHashMap<>();
        for (Endpoint e : plan.endpoints) {
            String k = e.controller + "@" + e.method;
            if (sameMethod.containsKey(k)) {
                e.newMethod = sameMethod.get(k);
            } else {
                sameMethod.put(k, e.newMethod);
            }
        }
    }

    static String norm(String path) {
        return path.startsWith("/") ? path.substring(1) : path;
    }

    /** "reports/{id}/x" -> "reports" (the part before the first parameter, without the slash). */
    static String staticPart(String path) {
        String s = norm(path);
        int b = s.indexOf('{');
        return (b < 0 ? s : s.substring(0, b)).replaceAll("/+$", "");
    }

    static boolean matchesPath(String routePath, String url) {
        String r = staticPart(routePath);
        String u = norm(url).replaceAll("/+$", "");
        if (r.isEmpty()) {
            return false;
        }
        return routePath.contains("{") ? u.equals(r) || u.startsWith(r + "/") : u.equals(norm(routePath).replaceAll("/+$", ""));
    }

    /** The page without the source tab's own parts and copied units, for "who else uses this". */
    private String without(String page, Plan plan) {
        StringBuilder b = new StringBuilder(page);
        List<int[]> cut = new ArrayList<>();
        cut.add(new int[] {plan.source.navStart, plan.source.navEnd});
        cut.add(new int[] {plan.source.paneStart, plan.source.paneEnd});
        plan.units.forEach(u -> cut.add(new int[] {u.start, u.end}));
        cut.sort((x, y) -> Integer.compare(y[0], x[0]));
        for (int[] c : cut) {
            if (c[0] >= 0 && c[1] <= b.length() && c[0] < c[1]) {
                b.replace(c[0], c[1], "");
            }
        }
        return b.toString();
    }

    String controllerFile(String controller) {
        return controllerFile(p, controller);
    }

    /** The controller's file: app/Http/Controllers/Name.php (or a sub folder). */
    static String controllerFile(LaravelProfile p, String controller) {
        String direct = "app/Http/Controllers/" + controller + ".php";
        if (p.exists(direct)) {
            return direct;
        }
        try (Stream<Path> st = Files.walk(p.root.resolve("app/Http/Controllers"))) {
            for (Path f : (Iterable<Path>) st::iterator) {
                if (f.getFileName().toString().equals(controller + ".php")) {
                    return p.root.relativize(f).toString().replace('\\', '/');
                }
            }
        } catch (IOException ex) {
            // not found
        }
        return "";
    }

    private Set<String> methodsOf(String controller) {
        return methodsOf(p, controller);
    }

    static Set<String> methodsOf(LaravelProfile p, String controller) {
        Set<String> out = new LinkedHashSet<>();
        Matcher m = Pattern.compile("function\\s+(\\w+)\\s*\\(").matcher(p.read(controllerFile(p, controller)));
        while (m.find()) {
            out.add(m.group(1));
        }
        return out;
    }

    // ---------------------------------------------------------------- the changes

    private String begin(Plan plan, String kind) {
        return "BEGIN " + kind + " of tab \"" + plan.title + "\" (copy of \"" + plan.source.label + "\")";
    }

    private String end(Plan plan, String kind) {
        return "END " + kind + " of tab \"" + plan.title + "\"";
    }

    /** All the files, created and changed. */
    public List<Change> generate(Plan plan) {
        List<Change> out = new ArrayList<>();
        Map<String, String> routeNames = new LinkedHashMap<>();
        Map<String, String> paths = new LinkedHashMap<>();
        for (Endpoint e : plan.endpoints) {
            if (e.duplicate) {
                if (!e.name.isEmpty()) {
                    routeNames.put(e.name, e.newName);
                }
                paths.put(e.path, e.newPath);
            }
        }
        // 1. the new tab body
        String body;
        if (!plan.source.view.isEmpty()) {
            body = renameAll(p.read(viewFile(plan.source.view)), plan, routeNames, paths, true);
            body = "{{-- " + begin(plan, "body") + " --}}\n" + body.stripTrailing() + "\n{{-- " + end(plan, "body") + " --}}\n";
            out.add(Change.create(plan.newViewFile, body, "The body of the new tab \"" + plan.title + "\""));
        }
        // 2. the page: header, pane, PHP variables, scripts
        String page = main;
        List<int[]> spots = new ArrayList<>();
        List<String> texts = new ArrayList<>();
        Tab last = lastTab();
        int navAt = plan.afterSource || last == null ? plan.source.navEnd : last.navEnd;
        int paneAt = plan.afterSource || last == null ? plan.source.paneEnd : last.paneEnd;
        String nav = newHeader(plan);
        String pane = newPane(plan, routeNames, paths);
        String ind = indentOf(main, plan.source.navStart);
        spots.add(new int[] {navAt});
        texts.add(ind + "{{-- " + begin(plan, "header") + " --}}\n" + nav + ind + "{{-- " + end(plan, "header") + " --}}\n");
        String pind = indentOf(main, plan.source.paneStart);
        spots.add(new int[] {paneAt});
        texts.add(pind + "{{-- " + begin(plan, "pane") + " --}}\n" + pane + pind + "{{-- " + end(plan, "pane") + " --}}\n");
        // PHP variables: copies after the last definition of the ones copied
        if (!plan.variables.isEmpty()) {
            Matcher blocks = PHP_BLOCK.matcher(main);
            int at = -1;
            StringBuilder defs = new StringBuilder();
            while (blocks.find()) {
                for (String v : plan.variables.keySet()) {
                    Matcher a = Pattern.compile("(?m)^([ \\t]*)\\$" + Pattern.quote(v) + "\\s*=").matcher(main);
                    a.region(blocks.start(1), blocks.end(1));
                    while (a.find()) {
                        int stmtEnd = statementEndPhp(main, a.end(), blocks.end(1));
                        if (stmtEnd < 0) {
                            continue;
                        }
                        String stmt = main.substring(a.start(), stmtEnd);
                        String copy = stmt;
                        for (Map.Entry<String, String> e : plan.variables.entrySet()) {
                            copy = copy.replaceAll("\\$" + Pattern.quote(e.getKey()) + "\\b",
                                    Matcher.quoteReplacement("$" + e.getValue()));
                        }
                        defs.append(copy.stripTrailing()).append('\n');
                        at = Math.max(at, lineEndOf(main, stmtEnd - 1));
                    }
                }
            }
            if (at > 0) {
                String vi = "  ";
                spots.add(new int[] {at});
                texts.add(vi + "// " + begin(plan, "variables") + "\n" + defs + vi + "// " + end(plan, "variables") + "\n");
            }
        }
        // scripts: the copies right after the last unit of the tab, in the same block (global or ready)
        Map<Integer, List<JsUnits.Unit>> byPlace = new LinkedHashMap<>();
        for (JsUnits.Unit u : plan.units) {
            byPlace.computeIfAbsent(u.ready, k -> new ArrayList<>()).add(u);
        }
        for (List<JsUnits.Unit> group : byPlace.values()) {
            int at = group.get(group.size() - 1).end;
            String ui = indentOf(main, group.get(0).codeStart);
            StringBuilder js = new StringBuilder("\n" + ui + "// ===== " + begin(plan, "JavaScript") + " =====\n");
            for (JsUnits.Unit u : group) {
                String note = plan.noted.get(u.start);
                if (note != null && !note.isEmpty()) {
                    js.append(ui).append("// NOTE: the original also uses ").append(note)
                            .append(" of another tab: check that the new tab needs them\n");
                }
                js.append(renameAll(u.text, plan, routeNames, paths, false).stripTrailing()).append("\n\n");
            }
            js.append(ui).append("// ===== ").append(end(plan, "JavaScript")).append(" =====\n");
            spots.add(new int[] {at});
            texts.add(js.toString());
        }
        page = insertAll(page, spots, texts);
        out.add(Change.edit(mainRel, main, page, "The new tab \"" + plan.title + "\": header, pane"
                + (plan.units.isEmpty() ? "" : ", " + plan.units.size() + " JavaScript block" + (plan.units.size() == 1 ? "" : "s"))
                + (plan.variables.isEmpty() ? "" : ", PHP variables")));
        // 3. and 4. routes and controller methods
        out.addAll(routesAndMethods(p, plan.endpoints, routeNames, Map.of(), begin(plan, "routes"), end(plan, "routes"),
                begin(plan, "methods"), end(plan, "methods"), plan.title, plan.notes));
        return out;
    }

    /**
     * The copies of the routes to duplicate (after the last copied route of each file, in the same group) and of
     * their controller methods (at the end of each controller), each block between BEGIN / END comments. In the
     * copied methods the copied route names and the given view names are replaced.
     */
    static List<Change> routesAndMethods(LaravelProfile p, List<Endpoint> endpoints, Map<String, String> routeNames,
            Map<String, String> views, String beginRoutes, String endRoutes, String beginMethods, String endMethods,
            String title, List<String> notes) {
        List<Change> out = new ArrayList<>();
        Map<String, List<Endpoint>> byFile = new LinkedHashMap<>();
        for (Endpoint e : endpoints) {
            if (e.duplicate) {
                byFile.computeIfAbsent(e.file, k -> new ArrayList<>()).add(e);
            }
        }
        Map<String, Map<String, String>> methodCopies = new LinkedHashMap<>();
        for (Map.Entry<String, List<Endpoint>> f : byFile.entrySet()) {
            String before = p.read(f.getKey());
            int at = 0;
            StringBuilder b = new StringBuilder();
            Set<String> done = new LinkedHashSet<>();
            for (Endpoint e : f.getValue()) {
                at = Math.max(at, lineEndOf(before, e.end - 1));
                if (!done.add(e.statement)) {
                    continue;
                }
                String s = e.statement
                        .replaceFirst("(['\"])" + Pattern.quote(e.path) + "\\1", Matcher.quoteReplacement("'" + e.newPath + "'"));
                if (!e.method.isEmpty()) {
                    s = s.replaceFirst("(::class\\s*,\\s*['\"])" + Pattern.quote(e.method) + "(['\"])", "$1" + e.newMethod + "$2");
                    methodCopies.computeIfAbsent(e.controller, k -> new LinkedHashMap<>()).put(e.method, e.newMethod);
                }
                if (!e.name.isEmpty()) {
                    s = s.replaceFirst("(->name\\(\\s*['\"])" + Pattern.quote(e.name) + "(['\"])",
                            "$1" + Matcher.quoteReplacement(e.newName) + "$2");
                }
                for (Map.Entry<String, String> v : views.entrySet()) {
                    s = s.replaceAll("(['\"])" + Pattern.quote(v.getKey()) + "(['\"])", "$1" + Matcher.quoteReplacement(v.getValue()) + "$2");
                }
                b.append(indentOf(before, e.start)).append(s).append('\n');
            }
            String ri = indentOf(before, f.getValue().get(0).start);
            String block = "\n" + ri + "// ===== " + beginRoutes + " =====\n" + b + ri + "// ===== " + endRoutes + " =====\n";
            out.add(Change.edit(f.getKey(), before, before.substring(0, at) + block + before.substring(at),
                    "Routes of \"" + title + "\""));
        }
        for (Map.Entry<String, Map<String, String>> c : methodCopies.entrySet()) {
            String file = controllerFile(p, c.getKey());
            if (file.isEmpty()) {
                notes.add("The controller " + c.getKey() + " was not found: its methods were not copied.");
                continue;
            }
            String before = p.read(file);
            StringBuilder m = new StringBuilder();
            for (Map.Entry<String, String> e : c.getValue().entrySet()) {
                String method = method(before, e.getKey());
                if (method == null) {
                    notes.add(c.getKey() + "::" + e.getKey() + "() was not found: it was not copied.");
                    continue;
                }
                String copy = method.replaceFirst("function\\s+" + Pattern.quote(e.getKey()) + "\\s*\\(",
                        "function " + e.getValue() + "(");
                for (Map.Entry<String, String> r : routeNames.entrySet()) {
                    copy = copy.replaceAll("(route\\(\\s*['\"])" + Pattern.quote(r.getKey()) + "(['\"])",
                            "$1" + Matcher.quoteReplacement(r.getValue()) + "$2");
                }
                for (Map.Entry<String, String> v : views.entrySet()) {
                    copy = copy.replaceAll("((?:view|View::make|->view)\\(\\s*['\"])" + Pattern.quote(v.getKey()) + "(['\"])",
                            "$1" + Matcher.quoteReplacement(v.getValue()) + "$2");
                }
                m.append("\n    // copied from ").append(e.getKey()).append("(): change what is different in \"")
                        .append(title).append("\"\n").append(copy.stripTrailing()).append('\n');
            }
            if (m.length() == 0) {
                continue;
            }
            int close = before.lastIndexOf('}');
            String after = before.substring(0, close).stripTrailing() + "\n\n    // ===== " + beginMethods
                    + " =====" + m + "    // ===== " + endMethods + " =====\n}" + before.substring(close + 1);
            out.add(Change.edit(file, before, after, "Controller methods of \"" + title + "\""));
        }
        return out;
    }

    private Tab lastTab() {
        List<Tab> t = tabs();
        return t.isEmpty() ? null : t.get(t.size() - 1);
    }

    /** The end of a PHP statement (after its ";" at depth 0) from {@code from}, or -1. */
    static int statementEndPhp(String s, int from, int to) {
        int depth = 0;
        for (int i = from; i < to; i++) {
            char c = s.charAt(i);
            if (c == '\'' || c == '"') {
                for (i++; i < to && s.charAt(i) != c; i++) {
                    if (s.charAt(i) == '\\') {
                        i++;
                    }
                }
            } else if (c == '(' || c == '[' || c == '{') {
                depth++;
            } else if (c == ')' || c == ']' || c == '}') {
                depth--;
            } else if (c == ';' && depth == 0) {
                return i + 1;
            } else if (c == '/' && i + 1 < to && s.charAt(i + 1) == '/') {
                int nl = s.indexOf('\n', i);
                i = nl < 0 ? to : nl;
            }
        }
        return -1;
    }

    /** A method of a class with the comment lines just above it, or null. */
    static String method(String php, String name) {
        Matcher m = Pattern.compile("(?m)^[ \\t]*(?:(?:public|protected|private|static|final)\\s+)*function\\s+"
                + Pattern.quote(name) + "\\s*\\(").matcher(php);
        if (!m.find()) {
            return null;
        }
        int start = m.start();
        // comment lines right above
        while (start > 0) {
            int prev = lineStartOf(php, start - 1);
            String l = php.substring(prev, start).strip();
            if (l.startsWith("//") || l.startsWith("*") || l.startsWith("/*") || l.startsWith("#[")) {
                start = prev;
            } else {
                break;
            }
        }
        int brace = php.indexOf('{', m.end());
        int close = brace < 0 ? -1 : PhpEdit.closing(php, brace);
        return close < 0 ? null : php.substring(start, lineEndOf(php, close));
    }

    static String indentOf(String s, int at) {
        int ls = lineStartOf(s, at);
        int k = ls;
        while (k < s.length() && (s.charAt(k) == ' ' || s.charAt(k) == '\t')) {
            k++;
        }
        return s.substring(ls, k);
    }

    private static String insertAll(String text, List<int[]> spots, List<String> texts) {
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < spots.size(); i++) {
            order.add(i);
        }
        order.sort((a, b) -> Integer.compare(spots.get(b)[0], spots.get(a)[0]));
        StringBuilder b = new StringBuilder(text);
        for (int i : order) {
            b.insert(spots.get(i)[0], texts.get(i));
        }
        return b.toString();
    }

    private String newHeader(Plan plan) {
        String h = main.substring(plan.source.navStart, plan.source.navEnd);
        h = h.replaceAll("(href\\s*=\\s*[\"'])#" + Pattern.quote(plan.source.paneId) + "([\"'])", "$1#" + plan.newPaneId + "$2")
                .replaceAll("(data-(?:bs-)?target\\s*=\\s*[\"'])#" + Pattern.quote(plan.source.paneId) + "([\"'])",
                        "$1#" + plan.newPaneId + "$2")
                .replaceAll("(aria-controls\\s*=\\s*[\"'])" + Pattern.quote(plan.source.paneId) + "([\"'])", "$1" + plan.newPaneId + "$2");
        if (!plan.source.navId.isEmpty()) {
            h = h.replaceAll("(\\bid\\s*=\\s*[\"'])" + Pattern.quote(plan.source.navId) + "([\"'])", "$1" + plan.newNavId + "$2");
        }
        // not the active tab; the new label
        h = h.replaceAll("(class\\s*=\\s*[\"'][^\"']*?)\\s+active\\b", "$1").replace("aria-selected=\"true\"",
                "aria-selected=\"false\"");
        String label = plan.source.label;
        int at = h.lastIndexOf(label);
        if (at >= 0 && !label.isEmpty()) {
            h = h.substring(0, at) + CrudGenerator.esc(plan.title) + h.substring(at + label.length());
        } else {
            h = h.replaceFirst("(<(a|button)\\b[^>]*>)([^<]*)", "$1" + Matcher.quoteReplacement(CrudGenerator.esc(plan.title)));
        }
        return h;
    }

    private String newPane(Plan plan, Map<String, String> routeNames, Map<String, String> paths) {
        String pane = main.substring(plan.source.paneStart, plan.source.paneEnd);
        if (plan.source.view.isEmpty()) {
            pane = renameAll(pane, plan, routeNames, paths, true);
        } else {
            pane = pane.replaceAll("(\\bid\\s*=\\s*[\"'])" + Pattern.quote(plan.source.paneId) + "([\"'])", "$1" + plan.newPaneId + "$2")
                    .replaceAll("(aria-labelledby\\s*=\\s*[\"'])" + Pattern.quote(plan.source.navId) + "([\"'])",
                            "$1" + plan.newNavId + "$2")
                    .replaceAll("(@include(?:If|When)?\\(\\s*['\"])" + Pattern.quote(plan.source.view) + "(['\"])",
                            "$1" + Matcher.quoteReplacement(plan.newView) + "$2");
        }
        return pane.replaceAll("(class\\s*=\\s*[\"'][^\"']*?)\\s+(?:show\\s+active|active\\s+show|active|show)\\b(?=[^\"']*[\"'])",
                "$1").replaceAll("(class\\s*=\\s*[\"'][^\"']*?)\\s+(?:show|active)\\b(?=[^\"']*[\"'])", "$1");
    }

    /**
     * A piece of the tab (its body, or one of its scripts) with the new names: element ids where they are ids
     * (id/for/aria/data-target attributes, ->id(), "#id" in strings, getElementById), function names, the page's
     * PHP variables, and the routes that are copied. Field names, classes and other text stay as they are.
     */
    static String renameAll(String text, Plan plan, Map<String, String> routeNames, Map<String, String> paths, boolean blade) {
        String t = text;
        for (Map.Entry<String, String> e : plan.ids.entrySet()) {
            String o = Pattern.quote(e.getKey());
            String n = Matcher.quoteReplacement(e.getValue());
            t = t.replaceAll("(\\b(?:id|for|aria-controls|aria-labelledby|aria-describedby|form|list|data-modal)\\s*=\\s*[\"'])"
                    + o + "([\"'])", "$1" + n + "$2");
            t = t.replaceAll("(->(?:id|for)\\(\\s*['\"])" + o + "(['\"])", "$1" + n + "$2");
            t = t.replaceAll("(getElementById\\(\\s*['\"])" + o + "(['\"])", "$1" + n + "$2");
            t = t.replaceAll("#" + o + "(?![\\w-])", "#" + n);
        }
        for (Map.Entry<String, String> e : plan.functions.entrySet()) {
            t = t.replaceAll("(?<![\\w$.])" + Pattern.quote(e.getKey()) + "(?=\\s*\\(|\\s*=\\s*function\\b)",
                    Matcher.quoteReplacement(e.getValue()));
        }
        for (Map.Entry<String, String> e : plan.variables.entrySet()) {
            t = t.replaceAll("\\$" + Pattern.quote(e.getKey()) + "\\b", Matcher.quoteReplacement("$" + e.getValue()));
        }
        if (!plan.jsVariables.isEmpty()) {
            if (blade) {
                // in a Blade file only inside its <script> blocks: the HTML text keeps its words
                Matcher sc = Pattern.compile("(?is)(<script\\b[^>]*>)(.*?)(</script\\s*>)").matcher(t);
                StringBuilder out = new StringBuilder();
                while (sc.find()) {
                    String js = sc.group(2);
                    for (Map.Entry<String, String> e : plan.jsVariables.entrySet()) {
                        js = renameJsName(js, e.getKey(), e.getValue());
                    }
                    sc.appendReplacement(out, Matcher.quoteReplacement(sc.group(1) + js + sc.group(3)));
                }
                sc.appendTail(out);
                t = out.toString();
            } else {
                for (Map.Entry<String, String> e : plan.jsVariables.entrySet()) {
                    t = renameJsName(t, e.getKey(), e.getValue());
                }
            }
        }
        for (Map.Entry<String, String> e : routeNames.entrySet()) {
            t = t.replaceAll("((?:\\broute|->route)\\(\\s*['\"])" + Pattern.quote(e.getKey()) + "(['\"])",
                    "$1" + Matcher.quoteReplacement(e.getValue()) + "$2");
        }
        for (Map.Entry<String, String> e : paths.entrySet()) {
            String sp = staticPart(e.getKey());
            String nsp = staticPart(e.getValue());
            if (sp.isEmpty()) {
                continue;
            }
            t = t.replaceAll("(['\"]/?)" + Pattern.quote(sp) + "(?=['\"/])", "$1" + Matcher.quoteReplacement(nsp));
        }
        return t;
    }

    /** A script name replaced where it is code (not inside strings, not after a "."). */
    static String renameJsName(String text, String old, String now) {
        StringBuilder b = new StringBuilder(text.length());
        int n = text.length();
        char last = 0;
        Pattern name = Pattern.compile("(?<![\\w$.])" + Pattern.quote(old) + "(?![\\w$])");
        int from = 0;
        for (int i = 0; i < n; i++) {
            int e = JsUnits.skip(text, i, n, last);
            if (e > i) {
                b.append(name.matcher(text.substring(from, i)).replaceAll(Matcher.quoteReplacement(now)));
                b.append(text, i, e);
                from = e;
                i = e - 1;
                last = 'x';
                continue;
            }
            if (!Character.isWhitespace(text.charAt(i))) {
                last = text.charAt(i);
            }
        }
        b.append(name.matcher(text.substring(from)).replaceAll(Matcher.quoteReplacement(now)));
        return b.toString();
    }

    /** For the chat: what the plan will do, in a few lines. */
    public static String describe(Plan plan) {
        StringBuilder b = new StringBuilder();
        b.append("- new tab **").append(plan.title).append("** (#").append(plan.newPaneId).append(")")
                .append(plan.newViewFile.isEmpty() ? "" : ", body in `" + plan.newViewFile + "`").append('\n');
        b.append("- ").append(plan.ids.size()).append(" element ids renamed")
                .append(plan.sourceToken.isEmpty() ? " (prefix \"" + plan.prefix + "\" added)"
                        : " (\"" + plan.sourceToken + "\" -> \"" + plan.prefix + "\")").append('\n');
        b.append("- ").append(plan.units.size()).append(" JavaScript blocks copied")
                .append(plan.functions.isEmpty() ? "" : ", functions: " + String.join(", ", plan.functions.values())).append('\n');
        long dup = plan.endpoints.stream().filter(e -> e.duplicate).count();
        b.append("- ").append(dup).append(" routes and controller methods copied");
        for (Endpoint e : plan.endpoints) {
            if (e.duplicate) {
                b.append("\n  - `").append(e.newPath).append("`").append(e.newName.isEmpty() ? "" : " (" + e.newName + ")")
                        .append(" -> ").append(e.controller).append("@").append(e.newMethod);
            }
        }
        b.append('\n');
        List<String> shared = new ArrayList<>();
        plan.endpoints.stream().filter(e -> !e.duplicate).forEach(e -> shared.add(e.name.isEmpty() ? e.path : e.name));
        if (!shared.isEmpty()) {
            b.append("- shared with other tabs, used as they are: ").append(String.join(", ", shared)).append('\n');
        }
        if (!plan.variables.isEmpty()) {
            b.append("- PHP variables of the page copied: ").append(String.join(", ", plan.variables.values())).append('\n');
        }
        if (!plan.mixed.isEmpty()) {
            b.append("- not copied (they use this tab and other tabs; adapt them by hand if needed):");
            plan.mixed.forEach(u -> b.append("\n  - `").append(u.toString().replace("`", "'")).append("`")
                    .append(plan.why.getOrDefault(u.start, "").isEmpty() ? "" : " - it uses " + plan.why.get(u.start)));
            b.append('\n');
        }
        return b.toString();
    }

    /** For tests: read a file. */
    static String read(Path f) throws IOException {
        return Files.readString(f, StandardCharsets.UTF_8);
    }
}
