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
package net.microrepair.jrnetbeansaibrain.core.forms;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.microrepair.jrnetbeansaibrain.core.ChatClient;
import net.microrepair.jrnetbeansaibrain.core.Json;
import net.microrepair.jrnetbeansaibrain.core.PrivacyGuard;

/**
 * Changes a form JSON by a request in plain words ("make the phone required", "ask for the pharmacy only when they
 * take medication"). The AI never rewrites the form: it answers with a short list of changes, and they are checked
 * and applied here, so the rest of the form cannot be damaged. That is small enough for an offline model too.
 */
public final class FormCustomizer {

    /** What came out of a request. */
    public static final class Result {
        /** The changed form (a copy), or the original when nothing was changed. */
        public Map<String, Object> form;
        /** The changes in plain words. */
        public final List<String> changes = new ArrayList<>();
        /** Changes that were not possible, and things to know. */
        public final List<String> notes = new ArrayList<>();
        public String privacy = "";
    }

    /** A change that cannot be made; the message goes to the AI, and to the developer when it does not fix it. */
    static final class Problem extends Exception {
        Problem(String m) {
            super(m);
        }
    }

    private FormCustomizer() {
    }

    static final String SYSTEM = "You change a web form. You get the list of its sections and fields and a request. Answer "
            + "with ONE JSON array of changes and nothing else. Make only the changes the request asks for.\n\n"
            + "CHANGES:\n"
            + "{\"op\":\"set\",\"field\":\"NAME\",PROPERTY:VALUE,...}  change a field; \"field\" may be a list of names\n"
            + "{\"op\":\"add\",\"after\":\"NAME\",\"new\":{\"label\":\"...\",\"type\":\"...\",PROPERTY:VALUE,...}}  add a field after another "
            + "one; or \"section\":\"ID\" instead of \"after\" for the end of a section\n"
            + "{\"op\":\"remove\",\"field\":\"NAME\"}\n"
            + "{\"op\":\"move\",\"field\":\"NAME\",\"after\":\"NAME\"}  or \"before\":\"NAME\" or \"section\":\"ID\"\n"
            + "{\"op\":\"section\",\"section\":\"ID\",\"title\":\"...\",\"description\":\"...\"}  change a section's texts\n"
            + "{\"op\":\"add_section\",\"title\":\"...\",\"after\":\"ID\",\"fields\":[{\"label\":\"...\",\"type\":\"...\"},...]}  a new "
            + "section with its new fields; \"after\" is the section before it\n"
            + "{\"op\":\"remove_section\",\"section\":\"ID\"}  removes its fields too\n"
            + "{\"op\":\"form\",\"title\":\"...\",\"description\":\"...\",\"submit_label\":\"...\"}  the form's texts\n\n"
            + "PROPERTIES: label, type, required (true/false), width (full, half, third), help (a hint under the field), "
            + "placeholder, default, maxlength, min, max, rows, options (a list of texts, for select, radio and checkboxes; "
            + "always the complete list), accept (files, like \".pdf,image/*\"), min_rows, max_rows, "
            + "fields (the columns of a new repeater), show_if, text (of a paragraph or heading).\n"
            + "TYPES: text, textarea, email, tel, number, date, time, select, radio, checkbox (one box), checkboxes (several "
            + "choices), signature, file, repeater (a table with rows), heading, paragraph.\n"
            + "show_if shows a field only when another field has a value: {\"field\":\"NAME\",\"equals\":\"VALUE\"}, or "
            + "{\"field\":\"NAME\",\"checked\":true} for a checkbox, or {\"field\":\"NAME\",\"filled\":true}. null removes it.\n"
            + "Use the names exactly as in the list. A column of a repeater is written repeater.column. Texts that the people "
            + "who fill in the form read are in the form's language.\n\n"
            + "EXAMPLE. Request: make the e-mail required and ask for the school only if they are a student\n"
            + "[{\"op\":\"set\",\"field\":\"email\",\"required\":true},{\"op\":\"add\",\"after\":\"student\",\"new\":{\"label\":\"School\","
            + "\"type\":\"text\",\"show_if\":{\"field\":\"student\",\"equals\":\"yes\"}}}]\n"
            + "EXAMPLE. Request: add a section Vehicle with the plate and a photo\n"
            + "[{\"op\":\"add_section\",\"title\":\"Vehicle\",\"fields\":[{\"label\":\"Plate\",\"type\":\"text\"},{\"label\":\"Photo\","
            + "\"type\":\"file\",\"accept\":\"image/*\"}]}]";

    private static final String PAGE_RULES = "\n\nTHIS FORM LOOKS LIKE A PAPER DOCUMENT: the fields marked @page are on their "
            + "printed place. Their printed question cannot change, and a new field appears under the document. "
            + "{\"op\":\"place\",\"field\":\"NAME\",\"font\":10,\"bg\":\"#rrggbb\",\"align\":\"left|center|right\",\"dx\":5,\"dy\":-3,"
            + "\"dw\":20,\"dh\":0} changes the look of a field on a PDF page: font size, background, alignment, and how many "
            + "points to move it (dx right, dy down) or make it wider (dw) and taller (dh). "
            + "{\"op\":\"form\",\"layout\":\"web\"} shows the form as a normal web page instead.";

    // ---------------------------------------------------------------- the request

    /**
     * @param vault   privacy vault, null = send as is
     * @param maxList longest field list in characters (small for an offline model)
     */
    public static Result customize(ChatClient client, Map<String, Object> form, String request, PrivacyGuard.Vault vault,
            List<String> words, int maxList, Consumer<String> status) throws IOException {
        Result res = new Result();
        res.form = form;
        String user = "FORM \"" + Json.str(form, "title", "") + "\":\n" + list(form, request, maxList) + "\nREQUEST: "
                + request.strip();
        Map<String, Integer> before = vault == null ? Map.of() : vault.counts();
        if (vault != null) {
            user = PrivacyGuard.scrub(user, vault, words).text;
        }
        List<Map<String, Object>> messages = new ArrayList<>();
        messages.add(Json.obj("role", "system", "content", SYSTEM + (DocumentLayout.isDocument(form) ? PAGE_RULES : "")));
        messages.add(Json.obj("role", "user", "content", user));
        for (int attempt = 1; attempt <= 2; attempt++) {
            status.accept(attempt == 1 ? "The AI is reading the form ..." : "The AI is correcting its changes ...");
            ChatClient.Reply r = client.chat(messages, null, new ChatClient.Stream() { });
            String raw = r.content.toString();
            List<Object> ops = parse(vault == null ? raw : PrivacyGuard.restore(raw, vault));
            List<String> problems = new ArrayList<>();
            Result one = new Result();
            if (ops == null) {
                one.form = form;
                problems.add("length".equals(r.doneReason) ? "The answer was cut because it was too long. Ask for less at once."
                        : "The answer was not a JSON array of changes.");
            } else {
                one = apply(form, ops, problems);
            }
            boolean better = one.changes.size() >= res.changes.size();
            if (problems.isEmpty() || attempt == 2) {
                if (better || problems.isEmpty()) {
                    res = one;
                }
                res.notes.addAll(problems);
                break;
            }
            res = one;
            messages.add(Json.obj("role", "assistant", "content", raw));
            messages.add(Json.obj("role", "user", "content", "Problems:\n- " + (vault == null ? String.join("\n- ", problems)
                    : PrivacyGuard.scrub(String.join("\n- ", problems), vault, words).text)
                    + "\nAnswer again with the complete corrected JSON array (all the changes, also the good ones)."));
        }
        if (vault != null) {
            Map<String, Integer> added = new LinkedHashMap<>();
            vault.counts().forEach((k, v) -> {
                if (v > before.getOrDefault(k, 0)) {
                    added.put(k, v - before.getOrDefault(k, 0));
                }
            });
            res.privacy = PrivacyGuard.describe(added);
        }
        return res;
    }

    /** The JSON array in the answer; one object alone is a list of one. Null when there is none. */
    @SuppressWarnings("unchecked")
    static List<Object> parse(String answer) {
        String t = answer == null ? "" : answer.trim();
        Matcher fence = Pattern.compile("```(?:json)?\\s*(.*?)```", Pattern.DOTALL).matcher(t);
        if (fence.find()) {
            t = fence.group(1).trim();
        }
        int a = t.indexOf('[');
        int o = t.indexOf('{');
        try {
            if (a >= 0 && (o < 0 || a < o)) {
                Object v = Json.parse(t.substring(a, t.lastIndexOf(']') + 1).replaceAll(",\\s*([}\\]])", "$1"));
                return v instanceof List ? (List<Object>) v : null;
            }
            if (o >= 0) {
                String one = t.substring(o, t.lastIndexOf('}') + 1).replaceAll(",\\s*([}\\]])", "$1");
                // several objects without the brackets around them
                Object v = Json.parse("[" + one.replaceAll("\\}\\s*\\n\\s*\\{", "},{") + "]");
                List<Object> l = (List<Object>) v;
                if (l.size() == 1 && l.get(0) instanceof Map && ((Map<?, ?>) l.get(0)).get("changes") instanceof List) {
                    return (List<Object>) ((Map<?, ?>) l.get(0)).get("changes");
                }
                return l;
            }
        } catch (RuntimeException ex) {
            return null;
        }
        return null;
    }

    // ---------------------------------------------------------------- the list for the AI

    private static final int SHORT = 90;

    /**
     * One line per field. When it would be longer than {@code max}, only the sections that share words with the request
     * have all the details; the others have names only.
     */
    static String list(Map<String, Object> form, String request, int max) {
        String all = list(form, s -> true);
        if (all.length() <= max) {
            return all;
        }
        Set<String> words = new java.util.HashSet<>();
        for (String w : FormSchema.slug(request.length() > 400 ? request.substring(0, 400) : request, " ").split(" ")) {
            if (w.length() >= 4) {
                words.add(w);
            }
        }
        String some = list(form, s -> {
            String t = FormSchema.slug(Json.str(s, "title", ""), " ") + " " + Json.write(s).toLowerCase(Locale.ROOT);
            return words.stream().anyMatch(t::contains);
        });
        return some.length() <= max ? some : list(form, s -> false);
    }

    private static String list(Map<String, Object> form, java.util.function.Predicate<Map<String, Object>> detail) {
        boolean doc = DocumentLayout.isDocument(form);
        StringBuilder b = new StringBuilder();
        int text = 0;
        for (Map<String, Object> s : sections(form)) {
            b.append("SECTION ").append(Json.str(s, "id", "")).append(" \"").append(Json.str(s, "title", "")).append("\"\n");
            boolean d = detail.test(s);
            for (Map<String, Object> f : FormSchema.list(s)) {
                if (FormSchema.LAYOUT.contains(Json.str(f, "type", ""))) {
                    b.append("- text:").append(++text).append(" | ").append(Json.str(f, "type", "")).append(" | \"")
                            .append(cut(Json.str(f, "text", ""))).append("\"\n");
                    continue;
                }
                line(b, f, "", d, doc);
                for (Map<String, Object> c : "repeater".equals(Json.str(f, "type", "")) ? FormSchema.list(f)
                        : List.<Map<String, Object>>of()) {
                    line(b, c, Json.str(f, "name", "") + ".", d, false);
                }
            }
        }
        return b.toString();
    }

    private static void line(StringBuilder b, Map<String, Object> f, String prefix, boolean detail, boolean doc) {
        b.append(prefix.isEmpty() ? "- " : "  - ").append(prefix).append(Json.str(f, "name", ""));
        if (!detail) {
            b.append('\n');
            return;
        }
        b.append(" | ").append(Json.str(f, "type", "text")).append(" | \"").append(cut(Json.str(f, "label", ""))).append('"');
        if (Boolean.TRUE.equals(f.get("required"))) {
            b.append(" | required");
        }
        if (f.get("options") instanceof List) {
            b.append(" | options: ");
            int n = 0;
            for (Object o : (List<?>) f.get("options")) {
                String v = o instanceof Map ? String.valueOf(((Map<?, ?>) o).get("value")) : String.valueOf(o);
                b.append(n++ == 0 ? "" : ", ").append(v);
                if (n == 25) {
                    b.append(", ...");
                    break;
                }
            }
        }
        if (f.get("show_if") != null) {
            b.append(" | show_if ").append(Json.write(f.get("show_if")));
        }
        if (doc && !Json.str(f, "slot", "").isEmpty()) {
            b.append(" | @page");
        }
        b.append('\n');
    }

    private static String cut(String s) {
        String t = s.replaceAll("\\s+", " ").replace('"', '\'').trim();
        return t.length() > SHORT ? t.substring(0, SHORT) + "..." : t;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> sections(Map<String, Object> form) {
        Object o = form.get("sections");
        return o instanceof List ? (List<Map<String, Object>>) o : new ArrayList<>();
    }

    // ---------------------------------------------------------------- applying the changes

    private static final Set<String> PROPS = Set.of("label", "type", "required", "width", "help", "placeholder", "default",
            "maxlength", "min", "max", "step", "rows", "pattern", "accept", "max_kb", "options", "show_if", "text", "min_rows",
            "max_rows", "initial_rows", "fields", "name");
    private static final Set<String> NUMBERS = Set.of("maxlength", "rows", "min_rows", "max_rows", "initial_rows", "max_kb");

    /** Where a field is. */
    private static final class At {
        List<Map<String, Object>> list;
        int index;
        Map<String, Object> field;
        /** The repeater of a column, or null. */
        Map<String, Object> parent;
    }

    /** Apply the changes one by one on a copy; a change that is not possible is left out and goes to {@code problems}. */
    @SuppressWarnings("unchecked")
    public static Result apply(Map<String, Object> form, List<Object> ops, List<String> problems) {
        Result r = new Result();
        Map<String, Object> work = Json.parseObjectOrNull(Json.write(form));
        // the texts are numbered as in the list, also after another one was removed
        Map<String, Map<String, Object>> texts = new LinkedHashMap<>();
        for (Map<String, Object> s : sections(work)) {
            for (Map<String, Object> f : FormSchema.list(s)) {
                if (FormSchema.LAYOUT.contains(Json.str(f, "type", ""))) {
                    texts.put("text:" + (texts.size() + 1), f);
                }
            }
        }
        for (Object o : ops) {
            if (!(o instanceof Map)) {
                problems.add("A change is not an object: " + o);
                continue;
            }
            Map<String, Object> op = (Map<String, Object>) o;
            Map<String, Object> saved = Json.parseObjectOrNull(Json.write(work));
            int had = r.changes.size();
            try {
                one(work, op, texts, r);
            } catch (Problem | RuntimeException ex) {
                problems.add((ex instanceof Problem ? ex.getMessage() : "Not understood (" + ex.getMessage() + ")") + " In: "
                        + cutOp(op));
                while (r.changes.size() > had) {
                    r.changes.remove(r.changes.size() - 1);
                }
                restore(work, saved, texts);
            }
        }
        List<String> warnings = new ArrayList<>();
        List<String> errors = FormSchema.normalize(work, warnings);
        r.notes.addAll(warnings);
        if (!errors.isEmpty()) {
            problems.addAll(errors);
            r.form = form;
            r.changes.clear();
            return r;
        }
        r.form = r.changes.isEmpty() ? form : work;
        return r;
    }

    /** Put {@code saved} back into {@code work}, and point the numbered texts at the restored objects. */
    private static void restore(Map<String, Object> work, Map<String, Object> saved, Map<String, Map<String, Object>> texts) {
        List<Map<String, Object>> old = textItems(work);
        List<Map<String, Object>> now = textItems(saved);
        work.clear();
        work.putAll(saved);
        if (old.size() == now.size()) {
            texts.replaceAll((k, v) -> {
                for (int i = 0; i < old.size(); i++) {
                    if (old.get(i) == v) {
                        return now.get(i);
                    }
                }
                return v;
            });
        }
    }

    private static List<Map<String, Object>> textItems(Map<String, Object> form) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> s : sections(form)) {
            for (Map<String, Object> f : FormSchema.list(s)) {
                if (FormSchema.LAYOUT.contains(Json.str(f, "type", ""))) {
                    out.add(f);
                }
            }
        }
        return out;
    }

    private static String cutOp(Map<String, Object> op) {
        String s = Json.write(op);
        return s.length() > 160 ? s.substring(0, 160) + "..." : s;
    }

    @SuppressWarnings("unchecked")
    private static void one(Map<String, Object> form, Map<String, Object> op, Map<String, Map<String, Object>> texts, Result r)
            throws Problem {
        String kind = Json.str(op, "op", "").toLowerCase(Locale.ROOT).trim();
        switch (kind) {
            case "set": {
                List<String> names = names(op.get("field"));
                for (String n : names) {
                    At at = find(form, n, texts);
                    Map<String, Object> props = new LinkedHashMap<>(op);
                    if (op.get("set") instanceof Map) { // {"op":"set","field":"x","set":{...}}
                        props.putAll((Map<String, Object>) op.get("set"));
                    }
                    props.keySet().removeAll(Set.of("op", "field", "set"));
                    set(form, at, props, r);
                }
                break;
            }
            case "add": {
                Object nv = op.get("new") instanceof Map ? op.get("new") : op.get("field");
                if (!(nv instanceof Map)) {
                    throw new Problem("\"add\" needs \"new\" with the label and type of the field.");
                }
                add(form, op, (Map<String, Object>) nv, texts, r);
                break;
            }
            case "remove":
                for (String n : names(op.get("field"))) {
                    At at = find(form, n, texts);
                    if (at.parent != null && !Json.str(at.parent, "slot", "").isEmpty() && DocumentLayout.isDocument(form)) {
                        throw new Problem("The columns of \"" + label(at.parent) + "\" are printed on the document and cannot "
                                + "be removed.");
                    }
                    at.list.remove(at.index);
                    r.changes.add("Removed " + what(at.field));
                    if (DocumentLayout.isDocument(form) && !Json.str(at.field, "slot", "").isEmpty()) {
                        r.notes.add("The printed text of \"" + label(at.field) + "\" stays on the page; only its input is gone.");
                    }
                    if (!Json.str(at.field, "name", "").isEmpty()) {
                        dropConditions(form, at, r);
                    }
                }
                break;
            case "move":
                for (String n : names(op.get("field"))) {
                    At at = find(form, n, texts);
                    at.list.remove(at.index);
                    String where = insert(form, op, at.field, at.parent, texts);
                    r.changes.add("Moved " + what(at.field) + " " + where);
                    if (DocumentLayout.isDocument(form) && !Json.str(at.field, "slot", "").isEmpty()) {
                        r.notes.add("\"" + label(at.field) + "\" keeps its place on the page; the new order counts in the web "
                                + "layout and in the answers.");
                    }
                }
                break;
            case "section": {
                Map<String, Object> s = section(form, Json.str(op, "section", ""));
                boolean any = false;
                for (String k : new String[] {"title", "description"}) {
                    if (op.get(k) instanceof String) {
                        s.put(k, op.get(k).toString().strip());
                        r.changes.add("Section " + Json.str(s, "id", "") + ": " + k + " = \"" + s.get(k) + "\"");
                        any = true;
                    }
                }
                if (!any) {
                    throw new Problem("\"section\" needs a title or a description.");
                }
                break;
            }
            case "add_section": {
                String title = Json.str(op, "title", "").strip();
                if (title.isEmpty()) {
                    throw new Problem("\"add_section\" needs a title.");
                }
                String base = FormSchema.slug(title, "-");
                String id = base;
                for (int k = 2; hasSection(form, id); k++) {
                    id = base + "-" + k;
                }
                Map<String, Object> s = Json.obj("id", id, "title", title, "description",
                        Json.str(op, "description", ""), "fields", new ArrayList<Map<String, Object>>());
                List<Map<String, Object>> all = sections(form);
                String after = Json.str(op, "after", "");
                String before = Json.str(op, "before", "");
                int at = !after.isEmpty() ? all.indexOf(section(form, after)) + 1 : !before.isEmpty()
                        ? all.indexOf(section(form, before)) : all.size();
                all.add(at, s);
                r.changes.add("Added the section \"" + title + "\"");
                if (op.get("fields") instanceof List) {
                    for (Object f : (List<Object>) op.get("fields")) {
                        add(form, Json.obj("section", id), f instanceof Map ? (Map<String, Object>) f
                                : Json.obj("label", String.valueOf(f), "type", "text"), texts, r);
                    }
                }
                break;
            }
            case "remove_section": {
                Map<String, Object> s = section(form, Json.str(op, "section", ""));
                int n = FormSchema.list(s).size();
                sections(form).remove(s);
                r.changes.add("Removed the section \"" + Json.str(s, "title", "") + "\"" + (n == 0 ? "" : " with its " + n
                        + " item" + (n == 1 ? "" : "s")));
                break;
            }
            case "form": {
                boolean any = false;
                for (String k : new String[] {"title", "description", "submit_label"}) {
                    if (op.get(k) instanceof String && !op.get(k).toString().isBlank()) {
                        form.put(k, op.get(k).toString().strip());
                        r.changes.add("Form " + k.replace('_', ' ') + " = \"" + form.get(k) + "\"");
                        any = true;
                    }
                }
                String layout = Json.str(op, "layout", "");
                if (!layout.isEmpty()) {
                    if (layout.equals("document") && !(form.get("document") instanceof Map) || !Set.of("web", "document")
                            .contains(layout)) {
                        throw new Problem("The layout can be \"web\"" + (form.get("document") instanceof Map
                                ? " or \"document\"." : "; this form has no document to look like."));
                    }
                    form.put("layout", layout);
                    r.changes.add("Layout = " + (layout.equals("web") ? "web form" : "same as the document"));
                    any = true;
                }
                if (!any) {
                    throw new Problem("\"form\" needs a title, description, submit_label or layout.");
                }
                break;
            }
            case "place":
                for (String n : names(op.get("field"))) {
                    place(form, find(form, n, texts).field, op, r);
                }
                break;
            default:
                throw new Problem("Unknown \"op\": \"" + kind + "\".");
        }
    }

    private static List<String> names(Object v) throws Problem {
        List<String> out = new ArrayList<>();
        for (Object o : v instanceof List ? (List<?>) v : java.util.Collections.singletonList(v)) {
            if (o != null && !o.toString().isBlank()) {
                out.add(o.toString().trim());
            }
        }
        if (out.isEmpty()) {
            throw new Problem("\"field\" is missing.");
        }
        return out;
    }

    private static String label(Map<String, Object> f) {
        return Json.str(f, "label", Json.str(f, "text", Json.str(f, "name", "?")));
    }

    private static String what(Map<String, Object> f) {
        String l = label(f);
        return (FormSchema.LAYOUT.contains(Json.str(f, "type", "")) ? "the text \"" : "\"")
                + (l.length() > 60 ? l.substring(0, 60) + "..." : l) + "\"";
    }

    /** By name, "repeater.column" or "text:N"; else by a label or name that only one field has. */
    private static At find(Map<String, Object> form, String ref, Map<String, Map<String, Object>> texts) throws Problem {
        Map<String, Object> t = texts.get(ref);
        List<At> near = new ArrayList<>();
        String want = FormSchema.slug(ref.replace('.', ' '), "_");
        for (Map<String, Object> s : sections(form)) {
            List<Map<String, Object>> l = FormSchema.list(s);
            for (int k = 0; k < l.size(); k++) {
                At a = at(l, k, null);
                if (t != null ? a.field == t : ref.equals(Json.str(a.field, "name", ""))) {
                    return a;
                }
                if (want.equals(Json.str(a.field, "name", "")) || want.equals(FormSchema.slug(Json.str(a.field, "label", ""), "_"))) {
                    near.add(a);
                }
                if ("repeater".equals(Json.str(a.field, "type", ""))) {
                    List<Map<String, Object>> cols = FormSchema.list(a.field);
                    for (int c = 0; c < cols.size(); c++) {
                        At ca = at(cols, c, a.field);
                        String cn = Json.str(ca.field, "name", "");
                        if (ref.equals(Json.str(a.field, "name", "") + "." + cn)) {
                            return ca;
                        }
                        if (want.equals(cn)) {
                            near.add(ca);
                        }
                    }
                }
            }
        }
        if (near.size() == 1) {
            return near.get(0);
        }
        throw new Problem("There is " + (near.isEmpty() ? "no" : "more than one") + " field \"" + ref + "\". Use a name of the "
                + "list.");
    }

    private static At at(List<Map<String, Object>> l, int k, Map<String, Object> parent) {
        At a = new At();
        a.list = l;
        a.index = k;
        a.field = l.get(k);
        a.parent = parent;
        return a;
    }

    private static boolean hasSection(Map<String, Object> form, String id) {
        return sections(form).stream().anyMatch(s -> id.equals(Json.str(s, "id", "")));
    }

    private static Map<String, Object> section(Map<String, Object> form, String ref) throws Problem {
        String want = FormSchema.slug(ref, "-");
        for (Map<String, Object> s : sections(form)) {
            if (ref.equals(Json.str(s, "id", "")) || !want.isEmpty() && (want.equals(Json.str(s, "id", ""))
                    || want.equals(FormSchema.slug(Json.str(s, "title", ""), "-")))) {
                return s;
            }
        }
        throw new Problem("There is no section \"" + ref + "\". Use a section id of the list.");
    }

    /** Put a field where the change says; returns the place in words. */
    private static String insert(Map<String, Object> form, Map<String, Object> op, Map<String, Object> f,
            Map<String, Object> parent, Map<String, Map<String, Object>> texts) throws Problem {
        for (String k : new String[] {"after", "before"}) {
            String ref = Json.str(op, k, "");
            if (!ref.isEmpty()) {
                At at = find(form, ref, texts);
                if (parent != at.parent && (parent != null || "repeater".equals(Json.str(f, "type", "")))) {
                    throw new Problem("\"" + label(f) + "\" cannot go in or out of a repeater.");
                }
                if (at.parent != null) {
                    checkColumns(form, at.parent);
                }
                at.list.add(at.index + (k.equals("after") ? 1 : 0), f);
                return k + " " + what(at.field);
            }
        }
        String sec = Json.str(op, "section", "");
        if (parent != null) {
            throw new Problem("Say after which column of the repeater it goes (\"after\":\"repeater.column\").");
        }
        List<Map<String, Object>> all = sections(form);
        if (sec.isEmpty() && all.isEmpty()) {
            throw new Problem("The form has no section.");
        }
        Map<String, Object> s = sec.isEmpty() ? all.get(all.size() - 1) : section(form, sec);
        List<Map<String, Object>> l = FormSchema.list(s);
        int at = l.size();
        if (sec.isEmpty()) { // not said where: before the signature at the end
            while (at > 0 && Json.str(l.get(at - 1), "name", "").matches(".*(signature|date_signed|signed).*")) {
                at--;
            }
        }
        l.add(at, f);
        return "in the section \"" + Json.str(s, "title", "") + "\"";
    }

    private static void checkColumns(Map<String, Object> form, Map<String, Object> repeater) throws Problem {
        if (DocumentLayout.isDocument(form) && !Json.str(repeater, "slot", "").isEmpty()) {
            throw new Problem("The columns of \"" + label(repeater) + "\" are printed on the document and cannot change.");
        }
    }

    @SuppressWarnings("unchecked")
    private static void add(Map<String, Object> form, Map<String, Object> op, Map<String, Object> given,
            Map<String, Map<String, Object>> texts, Result r) throws Problem {
        Map<String, Object> f = new LinkedHashMap<>();
        String type = type(Json.str(given, "type", "text"));
        boolean text = FormSchema.LAYOUT.contains(type);
        String lab = Json.str(given, text ? "text" : "label", Json.str(given, "label", "")).strip();
        if (lab.isEmpty()) {
            throw new Problem("A new field needs a \"" + (text ? "text" : "label") + "\".");
        }
        if (text) {
            f.put("type", type);
            f.put("text", lab);
        } else {
            String base = FormSchema.slug(Json.str(given, "name", lab), "_");
            base = base.isEmpty() ? "field" : base.length() > 44 ? base.substring(0, 44) : base;
            String name = base;
            for (int k = 2; taken(form, name); k++) {
                name = base + "_" + k;
            }
            f.put("name", name);
            f.put("label", lab);
            f.put("type", type);
            f.put("required", false);
        }
        String where = insert(form, op, f, null, texts);
        At at = null;
        for (Map<String, Object> s : sections(form)) {
            for (int k = 0; k < FormSchema.list(s).size(); k++) {
                Map<String, Object> x = FormSchema.list(s).get(k);
                if (x == f) {
                    at = at(FormSchema.list(s), k, null);
                } else if ("repeater".equals(Json.str(x, "type", "")) && FormSchema.list(x).stream().anyMatch(c -> c == f)) {
                    at = at(FormSchema.list(x), FormSchema.list(x).indexOf(f), x);
                }
            }
        }
        Map<String, Object> props = new LinkedHashMap<>(given);
        props.keySet().removeAll(Set.of("name", "label", "text", "type", "slot", "slot_rows"));
        if ("repeater".equals(type)) {
            List<Map<String, Object>> cols = new ArrayList<>();
            if (given.get("fields") instanceof List) {
                for (Object c : (List<Object>) given.get("fields")) {
                    Map<String, Object> col = c instanceof Map ? new LinkedHashMap<>((Map<String, Object>) c)
                            : Json.obj("label", String.valueOf(c), "type", "text");
                    col.keySet().removeAll(Set.of("slot", "show_if"));
                    col.put("type", type(Json.str(col, "type", "text")));
                    cols.add(col);
                }
            }
            if (cols.isEmpty()) {
                throw new Problem("A repeater needs \"fields\": its columns.");
            }
            f.put("fields", cols);
            props.remove("fields");
        }
        Result quiet = new Result();
        if (!text) {
            if (FormSchema.CHOICE.contains(type) && !(props.get("options") instanceof List)) {
                throw new Problem("A " + type + " needs \"options\".");
            }
            if (!props.isEmpty()) {
                set(form, at, props, quiet);
            }
        }
        r.notes.addAll(quiet.notes);
        r.changes.add("Added " + (text ? what(f) : "\"" + lab + "\" (" + type + (Boolean.TRUE.equals(f.get("required"))
                ? ", required" : "") + ")") + " " + where + (f.get("show_if") == null ? "" : ", shown only when "
                + condition(form, (Map<String, Object>) f.get("show_if"))));
        if (DocumentLayout.isDocument(form)) {
            r.notes.add("\"" + (lab.length() > 60 ? lab.substring(0, 60) + "..." : lab) + "\" has no place on the document"
                    + (text ? ", so it only shows in the web layout." : ", so it shows under it."));
        }
    }

    private static boolean taken(Map<String, Object> form, String name) {
        for (Map<String, Object> s : sections(form)) {
            for (Map<String, Object> f : FormSchema.list(s)) {
                if (name.equals(Json.str(f, "name", ""))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String type(String t) throws Problem {
        String v = t.toLowerCase(Locale.ROOT).trim();
        switch (v) {
            case "phone": v = "tel"; break;
            case "dropdown": v = "select"; break;
            case "table": v = "repeater"; break;
            case "string": v = "text"; break;
            case "integer": v = "number"; break;
            default: break;
        }
        if (!FormSchema.TYPES.contains(v)) {
            throw new Problem("There is no type \"" + t + "\".");
        }
        return v;
    }

    @SuppressWarnings("unchecked")
    private static void set(Map<String, Object> form, At at, Map<String, Object> props, Result r) throws Problem {
        Map<String, Object> f = at.field;
        Map<String, Object> holder = at.parent == null ? f : at.parent;
        boolean onPage = DocumentLayout.isDocument(form) && !Json.str(holder, "slot", "").isEmpty();
        boolean text = FormSchema.LAYOUT.contains(Json.str(f, "type", ""));
        String who = what(f);
        if (props.isEmpty()) {
            throw new Problem("No property to change was given.");
        }
        if (text) {
            Object v = props.getOrDefault("text", props.get("label"));
            if (v == null) {
                throw new Problem("Only \"text\" can change in a heading or paragraph.");
            }
            f.put("text", v.toString().strip());
            r.changes.add("Changed " + who + " to \"" + cut(v.toString()) + "\"");
            return;
        }
        // the type and its options belong together
        if (props.containsKey("type") || props.containsKey("options")) {
            String old = Json.str(f, "type", "text");
            String now = props.containsKey("type") ? type(String.valueOf(props.get("type"))) : old;
            List<Map<String, Object>> options = props.get("options") instanceof List ? options((List<Object>) props.get("options"), f)
                    : null;
            int had = f.get("options") instanceof List ? ((List<?>) f.get("options")).size() : 0;
            if (onPage && !DocumentLayout.compatible(old, now)) {
                throw new Problem(who + " is printed on the document as " + old + " and cannot become " + now + ".");
            }
            if (onPage && options != null && options.size() != had) {
                throw new Problem("The " + had + " choices of " + who + " are printed on the document; choices cannot be added "
                        + "or removed there.");
            }
            if (FormSchema.LAYOUT.contains(now) || "repeater".equals(now) != "repeater".equals(old)
                    || at.parent != null && "repeater".equals(now)) {
                throw new Problem(who + " cannot change from " + old + " to " + now + ". Remove it and add a new one.");
            }
            if (FormSchema.CHOICE.contains(now)) {
                if (options == null && had == 0) {
                    throw new Problem("A " + now + " needs \"options\".");
                }
                if (options != null) {
                    if (options.isEmpty()) {
                        throw new Problem("\"options\" is empty.");
                    }
                    if (!Json.write(options).equals(Json.write(f.get("options")))) {
                        f.put("options", options);
                        r.changes.add(who + ": options = " + labels(options));
                    }
                }
            } else {
                if (options != null && !props.containsKey("type")) {
                    throw new Problem(who + " is a " + now + " and has no options. Change its type to select, radio or "
                            + "checkboxes too.");
                }
                f.remove("options");
            }
            if (!now.equals(old)) {
                f.put("type", now);
                r.changes.add(who + ": type = " + now);
            }
        }
        for (Map.Entry<String, Object> e : props.entrySet()) {
            String k = e.getKey();
            Object v = e.getValue();
            if (k.equals("type") || k.equals("options") || k.equals("op")) {
                continue;
            }
            if (!PROPS.contains(k) || k.equals("fields") || k.equals("text")) {
                throw new Problem("A field has no property \"" + k + "\" that can be changed.");
            }
            if (k.equals("show_if")) {
                showIf(form, at, v, r, who);
                continue;
            }
            if (v == null || v.toString().isBlank() && !k.equals("label") && !k.equals("name")) {
                if (k.equals("label") || k.equals("name")) {
                    throw new Problem("\"" + k + "\" cannot be empty.");
                }
                if (k.equals("required")) {
                    v = false;
                } else {
                    if (f.remove(k) != null) {
                        r.changes.add(who + ": no " + k);
                    }
                    continue;
                }
            }
            v = value(f, k, v);
            if (Json.write(v).equals(Json.write(f.get(k)))) {
                continue;
            }
            if (k.equals("name")) {
                rename(form, at, v.toString(), r);
            } else {
                f.put(k, v);
            }
            r.changes.add(who + ": " + (k.equals("required") ? (Boolean.TRUE.equals(v) ? "required" : "not required")
                    : k.replace('_', ' ') + " = " + (v instanceof String ? "\"" + v + "\"" : v)));
            if (k.equals("label") && onPage) {
                r.notes.add("The printed question stays as it is on the page; the new label of \"" + v + "\" shows in messages, "
                        + "in the answers and in the web layout.");
            }
        }
    }

    private static Object value(Map<String, Object> f, String k, Object v) throws Problem {
        String s = v.toString().strip();
        if (k.equals("required")) {
            if (!s.equalsIgnoreCase("true") && !s.equalsIgnoreCase("false")) {
                throw new Problem("\"required\" is true or false.");
            }
            return s.equalsIgnoreCase("true");
        }
        if (k.equals("width") && !Set.of("full", "half", "third").contains(s)) {
            throw new Problem("\"width\" is full, half or third.");
        }
        if (NUMBERS.contains(k)) {
            if (!s.matches("\\d{1,7}(\\.0+)?")) {
                throw new Problem("\"" + k + "\" must be a whole number.");
            }
            return Integer.parseInt(s.replaceAll("\\..*", ""));
        }
        if (k.equals("min") || k.equals("max") || k.equals("step")) {
            String type = Json.str(f, "type", "");
            if ("number".equals(type) && s.matches("-?\\d+(\\.\\d+)?")) {
                return v instanceof Number ? v : s.contains(".") ? (Object) Double.valueOf(s) : (Object) Long.valueOf(s);
            }
            if ("date".equals(type) && s.matches("\\d{4}-\\d\\d-\\d\\d|today|tomorrow|yesterday")) {
                return s;
            }
            throw new Problem("\"" + k + "\" is only for number fields (a number) and date fields (YYYY-MM-DD); for the length of "
                    + "a text use maxlength.");
        }
        if (k.equals("pattern")) {
            try {
                Pattern.compile(s);
            } catch (java.util.regex.PatternSyntaxException ex) {
                throw new Problem("\"pattern\" is not a valid regular expression.");
            }
        }
        if (k.equals("name")) {
            String n = FormSchema.slug(s, "_");
            if (n.isEmpty() || Character.isDigit(n.charAt(0))) {
                throw new Problem("\"" + s + "\" cannot be a field name.");
            }
            return n;
        }
        return k.equals("default") && !(v instanceof String) ? v : s;
    }

    /** A list of texts or {value, label}; an option that was there keeps its value. */
    private static List<Map<String, Object>> options(List<Object> given, Map<String, Object> f) {
        Map<String, String> known = new LinkedHashMap<>();
        if (f.get("options") instanceof List) {
            for (Object o : (List<?>) f.get("options")) {
                if (o instanceof Map) {
                    String v = String.valueOf(((Map<?, ?>) o).get("value"));
                    Object l = ((Map<?, ?>) o).get("label");
                    known.put(FormSchema.slug(l == null ? v : l.toString(), "_"), v);
                    known.put(FormSchema.slug(v, "_"), v);
                }
            }
        }
        Map<String, String> oldLabels = new LinkedHashMap<>();
        if (f.get("options") instanceof List) {
            for (Object o : (List<?>) f.get("options")) {
                if (o instanceof Map && ((Map<?, ?>) o).get("label") != null) {
                    oldLabels.put(String.valueOf(((Map<?, ?>) o).get("value")), ((Map<?, ?>) o).get("label").toString());
                }
            }
        }
        List<Map<String, Object>> out = new ArrayList<>();
        Set<String> used = new java.util.HashSet<>();
        for (Object o : given) {
            String l = o instanceof Map ? String.valueOf(((Map<?, ?>) o).get("label") != null ? ((Map<?, ?>) o).get("label")
                    : ((Map<?, ?>) o).get("value")) : String.valueOf(o);
            l = l.strip();
            String slug = FormSchema.slug(o instanceof Map && ((Map<?, ?>) o).get("value") != null
                    ? ((Map<?, ?>) o).get("value").toString() : l, "_");
            String v = known.getOrDefault(slug, slug.isEmpty() ? l : slug);
            if (!(o instanceof Map) && l.equals(v) && oldLabels.containsKey(v)) {
                l = oldLabels.get(v); // the list for the AI shows values: an unchanged option keeps its text
            }
            if (!l.isEmpty() && used.add(v)) {
                out.add(Json.obj("value", v, "label", l));
            }
        }
        return out;
    }

    private static String labels(List<Map<String, Object>> options) {
        List<String> l = new ArrayList<>();
        options.forEach(o -> l.add(Json.str(o, "label", "")));
        return String.join(", ", l);
    }

    @SuppressWarnings("unchecked")
    private static void showIf(Map<String, Object> form, At at, Object v, Result r, String who) throws Problem {
        if (v == null || v instanceof Boolean || v instanceof Map && ((Map<?, ?>) v).isEmpty()) {
            if (at.field.remove("show_if") != null) {
                r.changes.add(who + ": always shown");
            }
            return;
        }
        if (at.parent != null) {
            throw new Problem("A column of a repeater cannot have show_if.");
        }
        if (!(v instanceof Map)) {
            throw new Problem("show_if is an object like {\"field\":\"NAME\",\"equals\":\"VALUE\"}.");
        }
        Map<String, Object> c = (Map<String, Object>) v;
        At other = find(form, Json.str(c, "field", ""), Map.of());
        if (other.parent != null || other.field == at.field) {
            throw new Problem("show_if must name another field that is not in a repeater.");
        }
        Map<String, Object> seen = other.field;
        for (int k = 0; k < 20 && seen != null && seen.get("show_if") instanceof Map; k++) {
            Object next = ((Map<?, ?>) seen.get("show_if")).get("field");
            if (Json.str(at.field, "name", "-").equals(next)) {
                throw new Problem("This show_if would make two fields wait for each other.");
            }
            try {
                seen = find(form, String.valueOf(next), Map.of()).field;
            } catch (Problem ex) {
                seen = null;
            }
        }
        String type = Json.str(other.field, "type", "");
        Map<String, Object> out = Json.obj("field", Json.str(other.field, "name", ""));
        if ("checkbox".equals(type)) {
            Object e = c.getOrDefault("equals", c.getOrDefault("checked", true));
            boolean no = String.valueOf(e).matches("(?i)false|0|no|unchecked");
            if (c.containsKey("not_equals")) {
                no = !String.valueOf(c.get("not_equals")).matches("(?i)false|0|no|unchecked");
            }
            if (no) {
                out.put("not_equals", true);
            } else {
                out.put("checked", true);
            }
        } else if (c.get("in") instanceof List) {
            List<Object> in = new ArrayList<>();
            for (Object o : (List<Object>) c.get("in")) {
                in.add(option(other.field, o));
            }
            out.put("in", in);
        } else if (c.containsKey("equals")) {
            out.put("equals", option(other.field, c.get("equals")));
        } else if (c.containsKey("not_equals")) {
            out.put("not_equals", option(other.field, c.get("not_equals")));
        } else {
            out.put("filled", true);
        }
        at.field.put("show_if", out);
        r.changes.add(who + ": shown only when " + condition(form, out));
    }

    /** The stored value of an option, by its value or its text. */
    private static Object option(Map<String, Object> f, Object v) throws Problem {
        if (!(f.get("options") instanceof List)) {
            return v instanceof Boolean ? v : String.valueOf(v);
        }
        String want = FormSchema.slug(v instanceof Boolean ? ((Boolean) v ? "yes" : "no") : String.valueOf(v), "_");
        List<String> all = new ArrayList<>();
        for (Object o : (List<?>) f.get("options")) {
            if (o instanceof Map) {
                String val = String.valueOf(((Map<?, ?>) o).get("value"));
                all.add(val);
                if (want.equals(FormSchema.slug(val, "_")) || want.equals(FormSchema.slug(String.valueOf(
                        ((Map<?, ?>) o).get("label")), "_"))) {
                    return val;
                }
            }
        }
        throw new Problem("\"" + label(f) + "\" has no option \"" + v + "\"; its options are " + String.join(", ", all) + ".");
    }

    private static String condition(Map<String, Object> form, Map<String, Object> c) {
        String n = Json.str(c, "field", "");
        for (Map<String, Object> s : sections(form)) {
            for (Map<String, Object> f : FormSchema.list(s)) {
                if (n.equals(Json.str(f, "name", ""))) {
                    n = label(f);
                }
            }
        }
        return "\"" + cut(n) + "\" " + (c.containsKey("equals") ? "is " + c.get("equals") : c.containsKey("in") ? "is one of "
                + c.get("in") : c.get("not_equals") == Boolean.TRUE ? "is not checked" : c.containsKey("not_equals") ? "is not "
                + c.get("not_equals") : c.containsKey("checked") ? "is checked" : "is filled in");
    }

    private static void rename(Map<String, Object> form, At at, String name, Result r) throws Problem {
        String old = Json.str(at.field, "name", "");
        if (at.parent == null && taken(form, name)) {
            throw new Problem("There is already a field \"" + name + "\".");
        }
        at.field.put("name", name);
        if (at.parent == null) {
            for (Map<String, Object> s : sections(form)) {
                for (Map<String, Object> f : FormSchema.list(s)) {
                    Object c = f.get("show_if");
                    if (c instanceof Map && old.equals(((Map<?, ?>) c).get("field"))) {
                        Map<String, Object> n = new LinkedHashMap<>();
                        ((Map<?, ?>) c).forEach((k, v) -> n.put(String.valueOf(k), "field".equals(k) ? name : v));
                        f.put("show_if", n);
                    }
                }
            }
        }
        r.notes.add("\"" + old + "\" is now \"" + name + "\": answers that were already saved keep the old name.");
    }

    private static void dropConditions(Map<String, Object> form, At gone, Result r) {
        if (gone.parent != null) {
            return;
        }
        String n = Json.str(gone.field, "name", "");
        for (Map<String, Object> s : sections(form)) {
            for (Map<String, Object> f : FormSchema.list(s)) {
                if (f.get("show_if") instanceof Map && n.equals(((Map<?, ?>) f.get("show_if")).get("field"))) {
                    f.remove("show_if");
                    r.notes.add(what(f) + " depended on it and is now always shown.");
                }
            }
        }
    }

    /** The look and position of an input on a PDF page. */
    @SuppressWarnings("unchecked")
    private static void place(Map<String, Object> form, Map<String, Object> f, Map<String, Object> op, Result r) throws Problem {
        String slot = Json.str(f, "slot", "");
        Object places = DocumentLayout.isDocument(form) ? ((Map<String, Object>) form.get("document")).get("places") : null;
        if (slot.isEmpty() || !(places instanceof Map)) {
            throw new Problem("\"place\" is only for fields on a PDF page.");
        }
        List<Map<String, Object>> boxes = new ArrayList<>();
        ((Map<String, Object>) places).forEach((k, v) -> {
            if ((k.equals(slot) || k.startsWith(slot + ":")) && v instanceof Map) {
                boxes.add((Map<String, Object>) v);
            }
        });
        if (boxes.isEmpty()) {
            throw new Problem("\"" + label(f) + "\" has no place on the page.");
        }
        List<String> did = new ArrayList<>();
        for (Map<String, Object> b : boxes) {
            did.clear();
            if (op.get("font") != null) {
                double v = number(op, "font");
                if (v < 4 || v > 40) {
                    throw new Problem("The font size is between 4 and 40.");
                }
                b.put("font", plain(v));
                did.add("font " + plain(v));
            }
            if (op.get("bg") != null) {
                String v = op.get("bg").toString().trim();
                if (v.isEmpty() || v.equalsIgnoreCase("none")) {
                    b.remove("bg");
                    did.add("no background");
                } else if (v.matches("#[0-9a-fA-F]{6}")) {
                    b.put("bg", v.toLowerCase(Locale.ROOT));
                    did.add("background " + v);
                } else {
                    throw new Problem("A color is written #rrggbb.");
                }
            }
            if (op.get("align") != null) {
                String v = op.get("align").toString().trim();
                if (!Set.of("left", "center", "right").contains(v)) {
                    throw new Problem("\"align\" is left, center or right.");
                }
                if (!v.equals(Json.str(b, "align", "left"))) {
                    b.put("align", v);
                    did.add("aligned " + v);
                }
            }
            String[][] moves = {{"dx", "x", "moved right"}, {"dy", "y", "moved down"}, {"dw", "w", "wider by"},
                {"dh", "h", "taller by"}};
            for (String[] m : moves) {
                double v = op.get(m[0]) == null ? 0 : number(op, m[0]);
                if (v != 0) {
                    double n = number(b, m[1]) + v;
                    if (n < (m[0].length() == 2 && (m[1].equals("w") || m[1].equals("h")) ? 4 : 0) || n > 3000) {
                        throw new Problem("That would put \"" + label(f) + "\" outside the page or make it too small.");
                    }
                    b.put(m[1], plain(n));
                    did.add(m[2] + " " + plain(v) + " pt");
                }
            }
        }
        if (did.isEmpty() && op.get("align") != null) {
            return;
        }
        if (did.isEmpty()) {
            throw new Problem("\"place\" needs font, bg, align, dx, dy, dw or dh.");
        }
        r.changes.add(what(f) + " on the page: " + String.join(", ", did));
    }

    private static double number(Map<String, Object> m, String k) throws Problem {
        try {
            return Double.parseDouble(String.valueOf(m.get(k)));
        } catch (NumberFormatException ex) {
            throw new Problem("\"" + k + "\" must be a number.");
        }
    }

    private static Object plain(double v) {
        double r = Math.round(v * 10) / 10.0;
        return r == Math.rint(r) ? (Object) (int) r : (Object) r;
    }
}
