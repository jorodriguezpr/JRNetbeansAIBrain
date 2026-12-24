/*
 * JR NetBeans AI Brain (JRNetbeansAIBrain) - Copyright 2026 Jose Rodriguez Arroyo
 * Licensed under the Apache License, Version 2.0. SPDX-License-Identifier: Apache-2.0
 */
package net.microrepair.jrnetbeansaibrain.core.builder;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.microrepair.jrnetbeansaibrain.core.Json;
import net.microrepair.jrnetbeansaibrain.core.expert.LaravelProfile;

/**
 * The code of one part of a design, for the code window, and the part made again from changed code (no AI).
 * The code is what the builder writes for the part; changed code is read back with the Blade importer.
 * What Blade does not show (a field's extra rules, a select's model, an included file opened here) is kept.
 */
final class PartCode {

    /** Parts that must stay what they are: their code is read back only as the same kind of part. */
    private static final Set<String> STRICT = Set.of("form", "tabs", "tabnav", "row", Design.REPEATER);

    private final LaravelProfile p;
    private final Map<String, Object> design;
    private final BladeWriter bw;

    PartCode(LaravelProfile p, Map<String, Object> design, String css) {
        this.p = p;
        this.design = design;
        String theCss = css == null || css.isBlank() ? Json.str(design, "css", "") : css;
        BladeWriter w = new BladeWriter(p, theCss);
        this.bw = PageWriter.livewire(design) ? w.livewire(LivewireWriter.version(p)) : w;
    }

    /** Where a part is: its list, the design it is written in (the page or an included file), inside a form. */
    static final class Spot {
        Map<String, Object> node;
        List<Object> list;
        Map<String, Object> owner;
        boolean inForm;
    }

    Spot find(String id) {
        return find(items(design, "items"), design, false, id);
    }

    @SuppressWarnings("unchecked")
    private static List<Object> items(Map<String, Object> n, String key) {
        Object o = n.get(key);
        if (!(o instanceof List)) {
            o = new ArrayList<>();
            n.put(key, o);
        }
        return (List<Object>) o;
    }

    @SuppressWarnings("unchecked")
    private Spot find(List<Object> list, Map<String, Object> owner, boolean inForm, String id) {
        for (Object o : list) {
            if (!(o instanceof Map)) {
                continue;
            }
            Map<String, Object> c = (Map<String, Object>) o;
            if (id.equals(Json.str(c, "id", ""))) {
                Spot s = new Spot();
                s.node = c;
                s.list = list;
                s.owner = owner;
                s.inForm = inForm;
                return s;
            }
            if (!(c.get("children") instanceof List)) {
                continue;
            }
            Map<String, Object> inner = owner;
            boolean form = inForm || Design.type(c).equals("form");
            if (Design.type(c).equals("include")) {
                if (!Json.bool(c, "open", false)) {
                    continue;
                }
                inner = includeDesign(c);
                form = false;
            }
            Spot s = find((List<Object>) c.get("children"), inner, form, id);
            if (s != null) {
                return s;
            }
        }
        return null;
    }

    /** An included file opened here, as a design of its own (its parts are the include's children). */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> includeDesign(Map<String, Object> inc) {
        Map<String, Object> d = new LinkedHashMap<>();
        if (inc.get("include_design") instanceof Map) {
            d.putAll((Map<String, Object>) inc.get("include_design"));
        }
        d.put("items", items(inc, "children"));
        return d;
    }

    private static boolean childrenOnly(Map<String, Object> n) {
        String t = Design.type(n);
        return t.equals("col") || t.equals("tab") || t.equals("include") && Json.bool(n, "open", false);
    }

    /** The code of a part, as the builder writes it. */
    String code(Spot s) {
        Map<String, Object> n = s.node;
        if (Design.type(n).equals("include") && Json.bool(n, "open", false)) {
            return bw.partsCode(includeDesign(n), Design.children(n));
        }
        if (childrenOnly(n)) {
            return bw.partsCode(s.owner, Design.children(n));
        }
        return bw.partCode(s.owner, n);
    }

    /** What the window says it shows. */
    static String what(Map<String, Object> n) {
        String t = Design.type(n);
        if (t.equals("col") || t.equals("tab")) {
            return "What is inside the " + (t.equals("col") ? "column" : "tab");
        }
        if (t.equals("include")) {
            return "The included file " + Json.str(n, "view", "") + " (edited here)";
        }
        if (t.equals("tabs") && Json.str(n, "nav", "").equals("separate")) {
            return "The tab panes (the tab headers are a part of their own)";
        }
        return "";
    }

    /**
     * Puts changed code in the design in place of the part. Returns the message; throws IllegalArgumentException,
     * with a message for the person, when the code cannot be read back as that kind of part.
     */
    String apply(Spot s, String code) {
        Map<String, Object> n = s.node;
        String t = Design.type(n);
        if (t.equals("html")) {
            n.put("html", code);
            return "Changed the Blade code.";
        }
        if (childrenOnly(n)) {
            List<Map<String, Object>> parts = read(code, t.equals("include") ? false : s.inForm);
            Map<String, Object> holder = Json.obj("type", "box", "children", new ArrayList<Object>(parts));
            carryInside(n, holder, t.equals("include") ? includeDesign(n) : s.owner, s.inForm);
            List<Object> kids = items(n, "children");
            kids.clear();
            kids.addAll(items(holder, "children"));
            return "Changed the code " + (t.equals("include") ? "of the included file (Build page writes it)" : "inside the "
                    + (t.equals("col") ? "column" : "tab")) + ".";
        }
        if (t.equals("tabnav") || t.equals("tabs") && Json.str(n, "nav", "").equals("separate")) {
            return tabs(s, code);
        }
        List<Map<String, Object>> parts = read(code, s.inForm);
        if (code.isBlank()) {
            remove(s.list, n);
            return "The code is empty: the part was taken away (Undo brings it back).";
        }
        boolean field = Design.FIELDS.contains(t);
        Map<String, Object> one = parts.size() == 1 ? parts.get(0) : null;
        boolean same = one != null && (Design.type(one).equals(t) || field && Design.FIELDS.contains(Design.type(one)));
        if (same) {
            carry(n, one, s.owner, s.inForm);
            carryInside(n, one, s.owner, s.inForm);
            replace(s.list, n, List.of(one));
            return "Changed the code of the " + (Design.type(one).equals(t) ? "part" : "field (now " + Design.type(one) + ")")
                    + ".";
        }
        if (field || STRICT.contains(t)) {
            throw new IllegalArgumentException("This code is no longer read as " + (field ? "a field" : "a " + t + " part")
                    + (parts.isEmpty() ? "" : " (it reads as " + kinds(parts) + ")") + ": change it, or press Cancel. Code "
                    + "that must stay word for word goes in a Blade code part.");
        }
        for (Map<String, Object> x : parts) {
            carryInside(n, x, s.owner, s.inForm);
        }
        replace(s.list, n, parts);
        return "Changed the code: it now makes " + kinds(parts) + ".";
    }

    /** The tab headers and panes are read together, so the tabs stay linked to their headers. */
    private String tabs(Spot s, String code) {
        Map<String, Object> n = s.node;
        boolean nav = Design.type(n).equals("tabnav");
        String tabsId = nav ? Json.str(n, "for", "") : Json.str(n, "id", "");
        Spot ts = find(tabsId);
        Map<String, Object> navNode = null;
        for (Map<String, Object> x : Design.all(s.owner)) {
            if (Design.type(x).equals("tabnav") && Json.str(x, "for", "").equals(tabsId)) {
                navNode = x;
            }
        }
        if (ts == null || navNode == null) {
            throw new IllegalArgumentException("The tabs of these headers were not found.");
        }
        String all = nav ? code + "\n" + bw.partCode(ts.owner, ts.node) : bw.partCode(s.owner, navNode) + "\n" + code;
        Map<String, Object> got = null;
        for (Map<String, Object> x : Design.all(Json.obj("items", new ArrayList<Object>(read(all, ts.inForm))))) {
            if (Design.type(x).equals("tabs") && got == null) {
                got = x;
            }
        }
        if (got == null) {
            throw new IllegalArgumentException("This code is no longer read as tabs with their headers: change it, or press "
                    + "Cancel.");
        }
        got.put("id", tabsId);
        got.put("nav", "separate");
        carry(ts.node, got, ts.owner, ts.inForm);
        carryInside(ts.node, got, ts.owner, ts.inForm);
        replace(ts.list, ts.node, List.of(got));
        return "Changed the " + (nav ? "tab headers" : "tab panes") + ".";
    }

    private List<Map<String, Object>> read(String code, boolean inForm) {
        return new BladeImporter(p).fragment(code, inForm);
    }

    private static String kinds(List<Map<String, Object>> parts) {
        List<String> k = new ArrayList<>();
        for (Map<String, Object> x : parts) {
            k.add(Design.type(x).equals("html") ? "Blade code" : Design.type(x));
        }
        return k.isEmpty() ? "nothing" : String.join(", ", k);
    }

    /**
     * Keeps what the old part had that its code does not show. A key is shown when the old part's own code, read
     * back, has it: those come from the new code (a removed one stays removed); the others are kept.
     */
    private void carry(Map<String, Object> old, Map<String, Object> now, Map<String, Object> owner, boolean inForm) {
        now.put("id", old.get("id"));
        Set<String> shown = shown(old, owner, inForm);
        if (shown == null) {
            return;
        }
        for (Map.Entry<String, Object> e : old.entrySet()) {
            String k = e.getKey();
            if (!k.equals("children") && !now.containsKey(k) && !shown.contains(k)) {
                now.put(k, e.getValue());
            }
        }
    }

    private Set<String> shown(Map<String, Object> old, Map<String, Object> owner, boolean inForm) {
        String code = childrenOnly(old) ? null : bw.partCode(owner, old);
        if (code == null) {
            return null;
        }
        for (Map<String, Object> x : read(code, inForm)) {
            if (Design.type(x).equals(Design.type(old)) || Design.FIELDS.contains(Design.type(old))
                    && Design.FIELDS.contains(Design.type(x))) {
                return new HashSet<>(x.keySet());
            }
        }
        return null;
    }

    /** Fields (by name) and included files (by view) inside the new code keep what the old ones had. */
    @SuppressWarnings("unchecked")
    private void carryInside(Map<String, Object> old, Map<String, Object> now, Map<String, Object> owner, boolean inForm) {
        List<Map<String, Object>> olds = Design.all(old);
        List<Map<String, Object>> nows = new ArrayList<>(Design.all(now));
        for (Map<String, Object> x : nows) {
            String t = Design.type(x);
            for (Map<String, Object> o : olds) {
                if (Design.FIELDS.contains(t) && Design.FIELDS.contains(Design.type(o)) && !Json.str(x, "name", "").isEmpty()
                        && Json.str(x, "name", "").equals(Json.str(o, "name", ""))) {
                    carry(o, x, owner, true);
                    break;
                }
                if (t.equals("include") && Design.type(o).equals("include") && !Json.str(x, "view", "").isEmpty()
                        && Json.str(x, "view", "").equals(Json.str(o, "view", ""))) {
                    x.put("id", o.get("id"));
                    for (String k : new String[] {"open", "children", "include_design", "include"}) {
                        if (o.containsKey(k)) {
                            x.put(k, o.get(k));
                        }
                    }
                    break;
                }
            }
        }
    }

    private static void remove(List<Object> list, Object n) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i) == n) {
                list.remove(i);
                return;
            }
        }
    }

    private static void replace(List<Object> list, Object n, List<Map<String, Object>> with) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i) == n) {
                list.remove(i);
                list.addAll(i, with);
                return;
            }
        }
    }
}
