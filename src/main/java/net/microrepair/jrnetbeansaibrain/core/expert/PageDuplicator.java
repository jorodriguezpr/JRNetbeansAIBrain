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
 * Duplicates a whole Blade page (a form page): a new view with new element ids, copies of the @include partials only
 * this page uses (with new ids too; shared partials and layouts stay shared), the route and controller method that
 * open the page (copied to open the new one), and the routes and methods only this page uses. The page's own
 * scripts come with it. Everything new is marked with BEGIN / END comments. It works from the project's own files.
 */
public final class PageDuplicator {

    /** A partial the page includes. */
    public static final class Partial {
        public final String view;
        public String newView = "";
        /** No other view includes it: copied by default. */
        public boolean onlyThisPage;
        /** Copy it (the developer can change this in the preview). */
        public boolean copy;

        Partial(String view) {
            this.view = view;
        }

        @Override
        public String toString() {
            return view;
        }
    }

    /** What the duplication will do; the developer sees it before anything changes. */
    public static final class Plan {
        public String page = "";
        public String view = "";
        public String newView = "";
        public final List<Partial> partials = new ArrayList<>();
        /** The new names (ids, prefix, token), in the form the tab tool's renaming uses. */
        public final TabDuplicator.Plan names = new TabDuplicator.Plan();
        public final List<TabDuplicator.Endpoint> endpoints = new ArrayList<>();
        /** The routes that open the page (always copied, to open the new one). */
        public final Set<TabDuplicator.Endpoint> opens = new LinkedHashSet<>();
        /** Ids kept as they are because a .js file of the project uses them. */
        public final List<String> keptIds = new ArrayList<>();
        public final List<String> notes = new ArrayList<>();

        public String title() {
            return names.title;
        }
    }

    private final LaravelProfile p;

    public PageDuplicator(LaravelProfile p) {
        this.p = p;
    }

    /** "duplicate this form", "copy the page", "duplica este formulario / la vista": a request for this tool. */
    public static boolean asked(String request) {
        return Pattern.compile("(?iu)\\b(duplicate|duplicar|duplica|copy|copia|copiar|clone|clona|clonar|replicate|replica"
                + "|replicar)\\b[^.?!]{0,40}?\\b(page|pages|form|forms|view|views|screen|blade|pagina|paginas|formulario"
                + "|formularios|vista|vistas|pantalla)\\b").matcher(SpecParser.plain(request)).find();
    }

    /** The view name of a file: resources/views/a/b.blade.php -> a.b; "" when it is not a view. */
    public static String viewOf(String rel) {
        String r = rel == null ? "" : rel.replace('\\', '/');
        if (!r.startsWith("resources/views/") || !r.endsWith(".blade.php")) {
            return "";
        }
        return r.substring("resources/views/".length(), r.length() - ".blade.php".length()).replace('/', '.');
    }

    private static final Pattern INCLUDE = Pattern.compile(
            "@include(?:If|When|Unless|First)?\\(\\s*(?:\\[\\s*)?(?:\\$\\w+\\s*,\\s*)?['\"]([\\w./-]+)['\"]");

    /** The views a Blade text includes (not the layout, not components). */
    static Set<String> includes(String blade) {
        Set<String> out = new LinkedHashSet<>();
        Matcher m = INCLUDE.matcher(blade);
        while (m.find()) {
            out.add(m.group(1));
        }
        return out;
    }

    /** Every view of the project: view name -> text. */
    private Map<String, String> allViews() {
        Map<String, String> out = new LinkedHashMap<>();
        try (Stream<Path> st = Files.walk(p.root.resolve("resources/views"))) {
            for (Path f : (Iterable<Path>) st.filter(x -> x.toString().endsWith(".blade.php")).sorted()::iterator) {
                String rel = p.root.relativize(f).toString().replace('\\', '/');
                out.put(viewOf(rel), p.read(rel));
            }
        } catch (IOException ex) {
            // no views
        }
        return out;
    }

    public Plan plan(String pageRel, String title, String prefixIn) {
        Plan plan = new Plan();
        plan.page = pageRel.replace('\\', '/');
        plan.view = viewOf(plan.page);
        TabDuplicator.Plan n = plan.names;
        n.title = title.strip();
        n.prefix = prefixIn.strip().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        if (n.prefix.isEmpty()) {
            n.prefix = TabDuplicator.suggestPrefix(title);
        }
        String page = p.read(plan.page);
        Map<String, String> views = allViews();
        // the partials, and those of the partials (a few levels)
        Set<String> seen = new LinkedHashSet<>();
        List<String> todo = new ArrayList<>(includes(page));
        for (int depth = 0; depth < 5 && !todo.isEmpty(); depth++) {
            List<String> next = new ArrayList<>();
            for (String v : todo) {
                if (!seen.add(v) || v.equals(plan.view) || !views.containsKey(v)) {
                    continue;
                }
                Partial part = new Partial(v);
                plan.partials.add(part);
                next.addAll(includes(views.get(v)));
            }
            todo = next;
        }
        // a partial is this page's own when only this page and its own partials include it
        Set<String> family = new LinkedHashSet<>(seen);
        family.add(plan.view);
        for (Partial part : plan.partials) {
            boolean elsewhere = false;
            for (Map.Entry<String, String> v : views.entrySet()) {
                if (!family.contains(v.getKey()) && includes(v.getValue()).contains(part.view)) {
                    elsewhere = true;
                    break;
                }
            }
            part.onlyThisPage = !elsewhere;
            part.copy = !elsewhere;
        }
        // the ids of the page and of its own partials
        StringBuilder all = new StringBuilder(page);
        for (Partial part : plan.partials) {
            if (part.copy) {
                all.append('\n').append(views.get(part.view));
            }
        }
        String code = all.toString();
        Set<String> ids = TabDuplicator.ids(code);
        TabDuplicator.Tab key = new TabDuplicator.Tab();
        key.paneId = plan.view.substring(plan.view.lastIndexOf('.') + 1);
        n.sourceToken = TabDuplicator.token(ids, key);
        String external = externalScripts();
        Set<String> taken = new LinkedHashSet<>(ids);
        for (String id : ids) {
            if (Pattern.compile("['\"]#" + Pattern.quote(id) + "\\b|getElementById\\(\\s*['\"]" + Pattern.quote(id) + "['\"]")
                    .matcher(external).find()) {
                plan.keptIds.add(id); // a .js file of the project finds it by this id
                continue;
            }
            n.ids.put(id, TabDuplicator.unique(TabDuplicator.rename(id, n, TabDuplicator.Kind.ID), taken));
        }
        // the new view names
        String base = plan.view.substring(plan.view.lastIndexOf('.') + 1);
        Set<String> takenViews = new LinkedHashSet<>(views.keySet());
        plan.newView = newView(plan.view, fileName(base, n), takenViews);
        for (Partial part : plan.partials) {
            // every part gets its new name, so a shared one the developer ticks can be copied too
            String b = part.view.substring(part.view.lastIndexOf('.') + 1);
            part.newView = newView(part.view, fileName(b, n), takenViews);
        }
        endpoints(plan, code, views);
        if (!plan.keptIds.isEmpty()) {
            plan.notes.add("These ids are used by .js files of the project, so the copy keeps them as they are: "
                    + String.join(", ", plan.keptIds) + ".");
        }
        if (plan.opens.isEmpty()) {
            plan.notes.add("No route opens " + plan.view + " (no controller returns view('" + plan.view + "')): add one "
                    + "for " + plan.newView + " yourself.");
        }
        return plan;
    }

    /** A file name in its own style with the prefix: "Order_Form" -> "Returns_Order_Form", "order-form" -> "returns-order-form". */
    static String fileName(String base, TabDuplicator.Plan n) {
        if (!n.sourceToken.isEmpty() && base.toLowerCase(Locale.ROOT).contains(n.sourceToken)) {
            return TabDuplicator.rename(base, n, TabDuplicator.Kind.FILE);
        }
        if (base.contains("_")) {
            return (Character.isUpperCase(base.charAt(0)) ? Inflector.studly(n.prefix) : n.prefix) + "_" + base;
        }
        if (!base.contains("-") && Character.isUpperCase(base.charAt(0))) {
            return Inflector.studly(n.prefix) + base;
        }
        if (!base.contains("-") && !base.equals(base.toLowerCase(Locale.ROOT))) {
            return n.prefix + Character.toUpperCase(base.charAt(0)) + base.substring(1);
        }
        return n.prefix + "-" + base;
    }

    private static String newView(String old, String newBase, Set<String> existing) {
        String dir = old.contains(".") ? old.substring(0, old.lastIndexOf('.') + 1) : "";
        String v = dir + newBase;
        for (int k = 2; existing.contains(v); k++) {
            v = dir + newBase + "-" + k;
        }
        existing.add(v);
        return v;
    }

    /** The project's own .js files (not node_modules, vendor or minified files), for the ids they use. */
    private String externalScripts() {
        StringBuilder b = new StringBuilder();
        for (String dir : new String[] {"public/js", "public/assets/js", "resources/js"}) {
            Path d = p.root.resolve(dir);
            if (!Files.isDirectory(d)) {
                continue;
            }
            try (Stream<Path> st = Files.walk(d, 4)) {
                for (Path f : (Iterable<Path>) st.filter(x -> x.toString().endsWith(".js")
                        && !x.toString().endsWith(".min.js") && !x.toString().contains("vendor")
                        && !x.toString().contains("node_modules"))::iterator) {
                    if (Files.size(f) < 400_000 && b.length() < 8_000_000) {
                        b.append(Files.readString(f)).append('\n');
                    }
                }
            } catch (IOException ex) {
                // skip
            }
        }
        return b.toString();
    }

    private static final Pattern ROUTE_CALL = Pattern.compile("(?:\\broute|->route)\\(\\s*['\"]([\\w.\\-]+)['\"]");
    private static final Pattern URL_STRING = Pattern.compile("['\"](/[\\w\\-./]*)['\"]");

    private void endpoints(Plan plan, String code, Map<String, String> views) {
        TabDuplicator.Plan n = plan.names;
        List<TabDuplicator.Endpoint> routes = TabDuplicator.routes(p);
        // the rest of the project's views, for "who else uses this"
        Set<String> mine = new LinkedHashSet<>();
        mine.add(plan.view);
        plan.partials.stream().filter(x -> x.copy).forEach(x -> mine.add(x.view));
        StringBuilder rest = new StringBuilder();
        views.forEach((k, v) -> {
            if (!mine.contains(k)) {
                rest.append(v).append('\n');
            }
        });
        String others = rest.toString();
        Set<TabDuplicator.Endpoint> found = new LinkedHashSet<>();
        Matcher rc = ROUTE_CALL.matcher(code);
        while (rc.find()) {
            for (TabDuplicator.Endpoint e : routes) {
                if (e.name.equals(rc.group(1))) {
                    found.add(e);
                }
            }
        }
        Matcher us = URL_STRING.matcher(code);
        while (us.find()) {
            for (TabDuplicator.Endpoint e : routes) {
                if (TabDuplicator.matchesPath(e.path, us.group(1))) {
                    found.add(e);
                }
            }
        }
        // the routes that open the page: their controller method returns view('the.page')
        Map<String, String> controllers = new LinkedHashMap<>();
        Pattern returnsView = Pattern.compile("(?:view|View::make|->view)\\(\\s*['\"](?:" + Pattern.quote(plan.view) + "|"
                + Pattern.quote(plan.view.replace('.', '/')) + ")['\"]");
        for (TabDuplicator.Endpoint e : routes) {
            String file = controllers.computeIfAbsent(e.controller, c -> p.read(TabDuplicator.controllerFile(p, c)));
            String body = TabDuplicator.method(file, e.method);
            if (body != null && returnsView.matcher(body).find()) {
                plan.opens.add(e);
                found.add(e);
            }
        }
        Set<String> takenNames = new LinkedHashSet<>();
        Set<String> takenPaths = new LinkedHashSet<>();
        routes.forEach(e -> {
            takenNames.add(e.name);
            takenPaths.add(TabDuplicator.norm(e.path));
        });
        Map<String, Set<String>> methods = new LinkedHashMap<>();
        Map<String, String> sameMethod = new LinkedHashMap<>();
        for (TabDuplicator.Endpoint e : found) {
            boolean used = !plan.opens.contains(e) && (!e.name.isEmpty()
                    && Pattern.compile("['\"]" + Pattern.quote(e.name) + "['\"]").matcher(others).find()
                    || Pattern.compile("['\"]/?" + Pattern.quote(TabDuplicator.staticPart(e.path)) + "(?:['\"/])").matcher(others)
                            .find());
            e.onlyThisTab = !used;
            e.duplicate = !used;
            String np = TabDuplicator.rename(TabDuplicator.norm(e.path), n, TabDuplicator.Kind.PATH).replaceFirst("^/", "");
            e.newPath = (e.path.startsWith("/") ? "/" : "") + TabDuplicator.unique(np, takenPaths);
            e.newName = e.name.isEmpty() ? "" : TabDuplicator.unique(TabDuplicator.rename(e.name, n,
                    TabDuplicator.Kind.ROUTE_NAME), takenNames);
            String k = e.controller + "@" + e.method;
            if (sameMethod.containsKey(k)) {
                e.newMethod = sameMethod.get(k);
            } else {
                Set<String> ms = methods.computeIfAbsent(e.controller, c -> TabDuplicator.methodsOf(p, c));
                e.newMethod = TabDuplicator.unique(TabDuplicator.rename(e.method, n, TabDuplicator.Kind.METHOD), ms);
                sameMethod.put(k, e.newMethod);
            }
            plan.endpoints.add(e);
        }
    }

    // ---------------------------------------------------------------- the changes

    private static String begin(Plan plan, String kind) {
        return "BEGIN " + kind + " of page \"" + plan.title() + "\" (copy of " + plan.view + ")";
    }

    private static String end(Plan plan, String kind) {
        return "END " + kind + " of page \"" + plan.title() + "\"";
    }

    public List<Change> generate(Plan plan) {
        List<Change> out = new ArrayList<>();
        Map<String, String> routeNames = new LinkedHashMap<>();
        Map<String, String> paths = new LinkedHashMap<>();
        for (TabDuplicator.Endpoint e : plan.endpoints) {
            if (e.duplicate) {
                if (!e.name.isEmpty()) {
                    routeNames.put(e.name, e.newName);
                }
                paths.put(e.path, e.newPath);
            }
        }
        Map<String, String> viewNames = new LinkedHashMap<>();
        viewNames.put(plan.view, plan.newView);
        for (Partial part : plan.partials) {
            if (part.copy) {
                viewNames.put(part.view, part.newView);
            }
        }
        // the new page and the copies of its partials
        out.add(Change.create(TabDuplicator.viewFile(plan.newView), copyOf(p.read(plan.page), plan, routeNames, paths,
                viewNames, true), "The new page \"" + plan.title() + "\""));
        for (Partial part : plan.partials) {
            if (part.copy) {
                out.add(Change.create(TabDuplicator.viewFile(part.newView), copyOf(p.read(TabDuplicator.viewFile(part.view)),
                        plan, routeNames, paths, viewNames, false), "A part of the new page (copy of " + part.view + ")"));
            }
        }
        out.addAll(TabDuplicator.routesAndMethods(p, plan.endpoints, routeNames, viewNames, begin(plan, "routes"),
                end(plan, "routes"), begin(plan, "methods"), end(plan, "methods"), plan.title(), plan.notes));
        return out;
    }

    private static String copyOf(String text, Plan plan, Map<String, String> routeNames, Map<String, String> paths,
            Map<String, String> viewNames, boolean page) {
        String t = TabDuplicator.renameAll(text, plan.names, routeNames, paths, true);
        for (Map.Entry<String, String> v : viewNames.entrySet()) {
            t = t.replaceAll("(@include(?:If|When|Unless|First)?\\(\\s*(?:\\[\\s*)?(?:\\$\\w+\\s*,\\s*)?['\"])"
                    + Pattern.quote(v.getKey()) + "(['\"])", "$1" + Matcher.quoteReplacement(v.getValue()) + "$2");
        }
        if (page) {
            // the page title, when it is a plain text
            t = t.replaceFirst("(@section\\(\\s*['\"]title['\"]\\s*,\\s*['\"])[^'\"$]*(['\"]\\s*\\))",
                    "$1" + Matcher.quoteReplacement(plan.title().replace("'", "\\'")) + "$2");
            Matcher sec = Pattern.compile("(@section\\(\\s*['\"]title['\"]\\s*\\))[^@\\n]*(@endsection)").matcher(t);
            if (sec.find() && !sec.group().contains("{{")) {
                t = t.substring(0, sec.start()) + sec.group(1) + plan.title() + sec.group(2) + t.substring(sec.end());
            }
        }
        return "{{-- " + begin(plan, page ? "page" : "part") + " --}}\n" + t.stripTrailing() + "\n{{-- "
                + end(plan, page ? "page" : "part") + " --}}\n";
    }

    /** For the chat: what the plan will do. */
    public static String describe(Plan plan) {
        StringBuilder b = new StringBuilder();
        b.append("- new page **").append(plan.title()).append("**: `").append(TabDuplicator.viewFile(plan.newView)).append("`\n");
        long copied = plan.partials.stream().filter(x -> x.copy).count();
        b.append("- ").append(copied).append(" of its parts copied with new ids");
        plan.partials.stream().filter(x -> x.copy).forEach(x -> b.append("\n  - `").append(x.view).append("` -> `")
                .append(x.newView).append("`"));
        b.append('\n');
        List<String> shared = new ArrayList<>();
        plan.partials.stream().filter(x -> !x.copy).forEach(x -> shared.add(x.view));
        if (!shared.isEmpty()) {
            b.append("- parts shared with other pages, used as they are: ").append(String.join(", ", shared)).append('\n');
        }
        b.append("- ").append(plan.names.ids.size()).append(" element ids renamed")
                .append(plan.names.sourceToken.isEmpty() ? " (prefix \"" + plan.names.prefix + "\" added)"
                        : " (\"" + plan.names.sourceToken + "\" -> \"" + plan.names.prefix + "\")").append('\n');
        long dup = plan.endpoints.stream().filter(e -> e.duplicate).count();
        b.append("- ").append(dup).append(" routes and controller methods copied");
        for (TabDuplicator.Endpoint e : plan.endpoints) {
            if (e.duplicate) {
                b.append("\n  - `").append(e.newPath).append("`").append(e.newName.isEmpty() ? "" : " (" + e.newName + ")")
                        .append(" -> ").append(e.controller).append("@").append(e.newMethod)
                        .append(plan.opens.contains(e) ? " - opens the new page" : "");
            }
        }
        b.append('\n');
        List<String> sharedRoutes = new ArrayList<>();
        plan.endpoints.stream().filter(e -> !e.duplicate).forEach(e -> sharedRoutes.add(e.name.isEmpty() ? e.path : e.name));
        if (!sharedRoutes.isEmpty()) {
            b.append("- routes shared with other pages, used as they are: ").append(String.join(", ", sharedRoutes)).append('\n');
        }
        return b.toString();
    }
}
