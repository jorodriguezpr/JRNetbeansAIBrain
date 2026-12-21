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

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.microrepair.jrnetbeansaibrain.core.Json;

/**
 * The form JSON ("jrbrain-form/1") that the Laravel runtime renders and validates:
 *
 * <pre>
 * { "schema": "jrbrain-form/1", "id": "patient-intake", "title": "...", "description": "...",
 *   "submit_label": "Submit", "source": {"file": "intake.pdf", "format": "pdf", "generated": "2026-12-11"},
 *   "sections": [ { "id": "patient", "title": "Patient", "description": "", "fields": [
 *     { "name": "first_name", "label": "First name", "type": "text", "required": true, "width": "half",
 *       "maxlength": 50, "placeholder": "", "help": "", "default": "" },
 *     { "name": "sex", "label": "Sex", "type": "radio", "options": [{"value": "male", "label": "Male"}] },
 *     { "name": "pregnant", "label": "Pregnant?", "type": "radio", "options": [...],
 *       "show_if": {"field": "sex", "equals": "female"} },
 *     { "name": "medications", "label": "Medications", "type": "repeater", "min_rows": 1, "max_rows": 20,
 *       "fields": [ {"name": "drug", "label": "Drug", "type": "text"}, ... ] },
 *     { "type": "paragraph", "text": "Instructions..." } ] } ] }
 * </pre>
 *
 * Types: text, textarea, email, tel, number, date, time, select, radio, checkbox, checkboxes, signature,
 * file, repeater, heading, paragraph. show_if: {"field": name, and one of "equals", "not_equals", "in"
 * (list), "filled": true, "checked": true}.
 */
public final class FormSchema {

    public static final String VERSION = "jrbrain-form/1";
    public static final Set<String> TYPES = Set.of("text", "textarea", "email", "tel", "number", "date", "time",
            "select", "radio", "checkbox", "checkboxes", "signature", "file", "repeater", "heading", "paragraph");
    static final Set<String> CHOICE = Set.of("select", "radio", "checkboxes");
    static final Set<String> LAYOUT = Set.of("heading", "paragraph");

    private FormSchema() {
    }

    // ---------------------------------------------------------------- draft from the document

    /** A first schema built by rules from what was read (the AI refines it). */
    public static Map<String, Object> draft(DocModel doc, String id, String title) {
        return draft(doc, id, title, false);
    }

    /**
     * A first schema built by rules. With {@code document}, every field keeps its "slot" (its place on the
     * document, see {@link DocumentLayout}) so the form can look like the original.
     */
    public static Map<String, Object> draft(DocModel doc, String id, String title, boolean document) {
        Map<String, Object> form = new LinkedHashMap<>();
        form.put("schema", VERSION);
        form.put("id", id);
        form.put("title", title == null || title.isBlank() ? (doc.title.isBlank() ? humanTitle(id) : doc.title) : title);
        form.put("description", "");
        form.put("submit_label", "Submit");
        form.put("source", Json.obj("file", doc.fileName, "format", doc.format, "generated", LocalDate.now().toString()));
        List<Map<String, Object>> sections = new ArrayList<>();
        form.put("sections", sections);
        Map<String, Object> sec = null;
        List<Map<String, Object>> fields = null;
        String pendingText = null;
        List<DocModel.Block> bl = doc.blocks;
        for (int k = 0; k < bl.size(); k++) {
            DocModel.Block b = bl.get(k);
            switch (b.kind) {
                case HEADING:
                    if (b.level == 1 && sections.isEmpty() && (fields == null || fields.isEmpty())
                            && String.valueOf(form.get("title")).equals(b.text)) {
                        continue; // the document title
                    }
                    flushText(fields, pendingText);
                    pendingText = null;
                    if (sec != null && fields.isEmpty() && sec.get("title").toString().isEmpty()) {
                        sec.put("title", b.text);
                    } else {
                        sec = section(b.text);
                        sections.add(sec);
                        fields = list(sec);
                    }
                    break;
                case TEXT:
                    if (sec == null && TextFields.words(b.text).size() >= 3 && b.text.length() <= 400) {
                        String d = Json.str(form, "description", "");
                        form.put("description", d.isEmpty() ? b.text : d + " " + b.text);
                        continue;
                    }
                    if (sec == null) {
                        sec = section("");
                        sections.add(sec);
                        fields = list(sec);
                    }
                    flushText(fields, pendingText);
                    pendingText = b.text;
                    break;
                case FIELD: {
                    if (sec == null) {
                        sec = section("");
                        sections.add(sec);
                        fields = list(sec);
                    }
                    DocModel.Field f = b.field;
                    String label = f.label;
                    if (label.isBlank() && pendingText != null && pendingText.length() <= 200) {
                        label = TextFields.clean(pendingText);
                        pendingText = null;
                        // more answer lines under the same question: one bigger box
                        int extra = 0;
                        while (k + 1 < bl.size() && bl.get(k + 1).kind == DocModel.Kind.FIELD
                                && bl.get(k + 1).field.label.isBlank() && !"checkbox".equals(bl.get(k + 1).field.type)) {
                            k++;
                            extra++;
                            DocModel.Place mine = doc.places.get(f.anchor);
                            DocModel.Place more = doc.places.get(bl.get(k).field.anchor);
                            if (document && mine != null && more != null && mine.page == more.page) {
                                doc.places.put(f.anchor, mine.union(more));
                            }
                        }
                        if (extra > 0 || label.endsWith("?") || label.length() > 60) {
                            f.type = "text".equals(f.type) ? "textarea" : f.type;
                        }
                        if ("text".equals(f.type)) {
                            f.type = TextFields.guessType(label, "text");
                        }
                    } else {
                        flushText(fields, pendingText);
                        pendingText = null;
                    }
                    if (label.isBlank()) {
                        label = "Field " + (countFields(sections) + 1);
                    }
                    fields.add(field(f, label, document));
                    break;
                }
                case TABLE:
                    if (sec == null) {
                        sec = section("");
                        sections.add(sec);
                        fields = list(sec);
                    }
                    String hint = pendingText != null && pendingText.trim().endsWith(":") && pendingText.length() <= 80
                            ? TextFields.clean(pendingText) : null;
                    if (hint == null) {
                        flushText(fields, pendingText);
                    }
                    pendingText = null;
                    if (!table(b, fields, hint, document) && hint != null) {
                        flushText(fields, hint + ":");
                    }
                    break;
                default:
                    break;
            }
        }
        flushText(fields, pendingText);
        sections.removeIf(s -> list(s).isEmpty());
        for (int k = 0; k < sections.size(); k++) {
            Map<String, Object> s = sections.get(k);
            if (s.get("title").toString().isEmpty()) {
                s.put("title", k == 0 ? "General information" : "Part " + (k + 1));
            }
        }
        normalize(form, new ArrayList<>());
        return form;
    }

    private static Map<String, Object> section(String title) {
        return Json.obj("id", "", "title", title, "description", "", "fields", new ArrayList<Map<String, Object>>());
    }

    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> list(Map<String, Object> m) {
        Object o = m.get("fields");
        return o instanceof List ? (List<Map<String, Object>>) o : new ArrayList<>();
    }

    private static void flushText(List<Map<String, Object>> fields, String text) {
        if (fields != null && text != null && TextFields.words(text).size() >= 3) {
            fields.add(Json.obj("type", "paragraph", "text", text));
        }
    }

    private static int countFields(List<Map<String, Object>> sections) {
        int n = 0;
        for (Map<String, Object> s : sections) {
            n += list(s).size();
        }
        return n;
    }

    private static Map<String, Object> field(DocModel.Field f, String label, boolean document) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", f.name.isBlank() || f.name.matches("(?i)(text|check ?box|field|dropdown)\\s*\\d*") ? "" : f.name);
        m.put("label", label);
        String type = TYPES.contains(f.type) ? f.type : "text";
        if (CHOICE.contains(type) && f.options.isEmpty()) {
            type = "text";
        }
        m.put("type", type);
        m.put("required", f.required);
        if (CHOICE.contains(type)) {
            List<Map<String, Object>> opts = new ArrayList<>();
            for (String o : f.options) {
                opts.add(Json.obj("value", slug(o, "_"), "label", o));
            }
            m.put("options", opts);
        }
        if (f.maxLength > 0) {
            m.put("maxlength", f.maxLength);
        }
        if (!f.help.isBlank()) {
            m.put("help", f.help);
        }
        if (!f.defaultValue.isBlank()) {
            m.put("default", f.defaultValue);
        }
        if (document && !f.anchor.isEmpty()) {
            m.put("slot", f.anchor);
        }
        return m;
    }

    /** A table: a list with a header and empty rows becomes a repeater; label | empty cells become fields. */
    /** Returns true when the table became a repeater (and used {@code hint} as its label). */
    private static boolean table(DocModel.Block t, List<Map<String, Object>> fields, String hint, boolean document) {
        List<List<String>> rows = t.rows;
        if (rows.isEmpty()) {
            return false;
        }
        List<String> head = rows.get(0);
        boolean headIsText = head.size() >= 2 && head.stream().allMatch(c -> !c.isBlank())
                && t.cellFields.get(0).stream().allMatch(List::isEmpty);
        int empty = 0;
        List<Integer> emptyRows = new ArrayList<>();
        for (int r = 1; r < rows.size(); r++) {
            if (rows.get(r).stream().allMatch(String::isBlank)) {
                empty++;
                emptyRows.add(r);
            }
        }
        if (headIsText && empty >= 1 && empty >= (rows.size() - 1) / 2) {
            Map<String, Object> rep = new LinkedHashMap<>();
            String label = hint != null && !hint.isBlank() ? hint : String.join(" / ", head);
            rep.put("name", "");
            rep.put("label", label.length() > 60 ? "Rows" : label);
            rep.put("type", "repeater");
            rep.put("required", false);
            rep.put("min_rows", 0);
            rep.put("max_rows", Math.max(10, empty * 2));
            rep.put("initial_rows", 1);
            List<Map<String, Object>> cols = new ArrayList<>();
            for (String h : head) {
                String l = TextFields.clean(h);
                cols.add(Json.obj("name", "", "label", l, "type", TextFields.guessType(l, "text"), "required", false));
            }
            rep.put("fields", cols);
            if (document && !t.anchor.isEmpty()) {
                rep.put("slot", t.anchor);
                rep.put("slot_rows", emptyRows);
                rep.put("max_rows", emptyRows.size());
                rep.put("initial_rows", emptyRows.size());
            }
            fields.add(rep);
            return true;
        }
        for (int r = 0; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            List<List<DocModel.Field>> cf = t.cellFields.get(r);
            for (int c = 0; c < row.size(); c++) {
                String cell = row.get(c);
                List<DocModel.Field> fs = c < cf.size() ? cf.get(c) : List.of();
                if (!fs.isEmpty()) {
                    for (DocModel.Field f : fs) {
                        String l = f.label.isBlank() ? TextFields.clean(cell) : f.label;
                        fields.add(field(f, l.isBlank() ? "Field " + (fields.size() + 1) : l, document));
                    }
                    continue;
                }
                if (cell.isBlank()) {
                    continue;
                }
                boolean nextEmpty = c + 1 < row.size() && row.get(c + 1).isBlank()
                        && (c + 1 >= cf.size() || cf.get(c + 1).isEmpty());
                boolean belowEmpty = r + 1 < rows.size() && c < rows.get(r + 1).size() && rows.get(r + 1).get(c).isBlank()
                        && !headIsText;
                String l = TextFields.clean(cell);
                if ((nextEmpty || belowEmpty && cell.endsWith(":")) && l.length() <= 120) {
                    DocModel.Field f = new DocModel.Field(l, TextFields.guessType(l, "text"), "table");
                    if (!t.anchor.isEmpty()) {
                        f.anchor = nextEmpty ? t.anchor + ":" + r + ":" + (c + 1) : t.anchor + ":" + (r + 1) + ":" + c;
                    }
                    fields.add(field(f, l, document));
                    if (nextEmpty) {
                        c++;
                    }
                } else if (TextFields.words(l).size() >= 4) {
                    fields.add(Json.obj("type", "paragraph", "text", l));
                }
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- checks

    /**
     * Fix what can be fixed (names, ids, option format, unknown types) and report problems. Returns the
     * errors that make the form unusable (empty list = fine); {@code warnings} gets the rest.
     */
    @SuppressWarnings("unchecked")
    public static List<String> normalize(Map<String, Object> form, List<String> warnings) {
        List<String> errors = new ArrayList<>();
        form.put("schema", VERSION);
        String id = slug(Json.str(form, "id", ""), "-");
        if (id.isEmpty()) {
            id = slug(Json.str(form, "title", "form"), "-");
        }
        form.put("id", id.isEmpty() ? "form" : id);
        if (Json.str(form, "title", "").isBlank()) {
            form.put("title", humanTitle(id));
        }
        Object so = form.get("sections");
        if (!(so instanceof List) || ((List<?>) so).isEmpty()) {
            errors.add("The form has no sections.");
            return errors;
        }
        Set<String> names = new HashSet<>();
        Set<String> sectionIds = new HashSet<>();
        int total = 0;
        List<Object> sections = (List<Object>) so;
        for (int k = 0; k < sections.size(); k++) {
            if (!(sections.get(k) instanceof Map)) {
                errors.add("Section " + (k + 1) + " is not an object.");
                continue;
            }
            Map<String, Object> s = (Map<String, Object>) sections.get(k);
            String title = Json.str(s, "title", "");
            String sid = slug(Json.str(s, "id", "").isBlank() ? title : Json.str(s, "id", ""), "-");
            sid = unique(sid.isEmpty() ? "section-" + (k + 1) : sid, sectionIds, "-");
            s.put("id", sid);
            if (!(s.get("fields") instanceof List)) {
                s.put("fields", new ArrayList<>());
            }
            total += fixFields(list(s), names, warnings, "section \"" + title + "\"");
        }
        if (total == 0) {
            errors.add("The form has no input fields.");
        }
        // show_if must point at a field that exists (top-level or same repeater)
        for (Object o : sections) {
            if (o instanceof Map) {
                checkConditions(list((Map<String, Object>) o), names, warnings);
            }
        }
        return errors;
    }

    @SuppressWarnings("unchecked")
    private static int fixFields(List<Map<String, Object>> fields, Set<String> names, List<String> warnings, String where) {
        int count = 0;
        for (int k = 0; k < fields.size(); k++) {
            Object o = fields.get(k);
            if (!(o instanceof Map)) {
                fields.remove(k--);
                continue;
            }
            Map<String, Object> f = (Map<String, Object>) o;
            String type = Json.str(f, "type", "text").toLowerCase(Locale.ROOT).trim();
            switch (type) {
                case "string": case "input": type = "text"; break;
                case "phone": case "telephone": type = "tel"; break;
                case "integer": case "decimal": case "currency": type = "number"; break;
                case "dropdown": case "combo": type = "select"; break;
                case "multiselect": case "check_list": case "multi_checkbox": type = "checkboxes"; break;
                case "boolean": case "yesno_check": type = "checkbox"; break;
                case "datetime": case "datetime-local": type = "date"; break;
                case "table": case "group": case "list": type = "repeater"; break;
                case "upload": type = "file"; break;
                case "label": case "html": case "text_block": case "info": type = "paragraph"; break;
                default: break;
            }
            if (!TYPES.contains(type)) {
                warnings.add("\"" + Json.str(f, "label", Json.str(f, "name", "?")) + "\" had the unknown type '" + type
                        + "'; it is now a text field.");
                type = "text";
            }
            f.put("type", type);
            if (LAYOUT.contains(type)) {
                if (Json.str(f, "text", "").isBlank()) {
                    f.put("text", Json.str(f, "label", ""));
                }
                f.remove("name");
                continue;
            }
            String label = Json.str(f, "label", "").trim();
            String name = slug(Json.str(f, "name", "").replaceAll("([a-z0-9])([A-Z])", "$1_$2"), "_");
            if (name.isEmpty()) {
                name = slug(label, "_");
            }
            if (name.isEmpty()) {
                name = "field";
            }
            if (name.length() > 48) {
                name = name.substring(0, 48).replaceAll("_+$", "");
            }
            if (Character.isDigit(name.charAt(0))) {
                name = "f_" + name;
            }
            name = unique(name, names, "_");
            f.put("name", name);
            if (label.isEmpty()) {
                f.put("label", humanTitle(name));
            }
            Object req = f.get("required");
            f.put("required", req instanceof Boolean ? req : "true".equalsIgnoreCase(String.valueOf(req)));
            if (label.matches("(?s).*\\S\\s*\\*+$")) { // "Phone *": the star means required
                label = label.replaceAll("\\s*\\*+$", "").trim();
                f.put("label", label);
                f.put("required", true);
            }
            if (CHOICE.contains(type)) {
                Object oo = f.get("options");
                List<Map<String, Object>> opts = new ArrayList<>();
                Set<String> values = new HashSet<>();
                if (oo instanceof List) {
                    for (Object op : (List<Object>) oo) {
                        String v;
                        String l;
                        if (op instanceof Map) {
                            l = Json.str((Map<String, Object>) op, "label", Json.str((Map<String, Object>) op, "value", ""));
                            v = Json.str((Map<String, Object>) op, "value", l);
                        } else {
                            l = String.valueOf(op);
                            v = l;
                        }
                        v = v.trim();
                        if (v.isEmpty() || !values.add(v)) {
                            continue;
                        }
                        opts.add(Json.obj("value", v, "label", l.isBlank() ? v : l.trim()));
                    }
                }
                if (opts.isEmpty()) {
                    warnings.add("\"" + label + "\" is a " + type + " without options; it is now a text field.");
                    f.put("type", "text");
                    f.remove("options");
                } else {
                    f.put("options", opts);
                }
            }
            if ("repeater".equals(type)) {
                Object fo = f.get("fields");
                List<Map<String, Object>> sub = fo instanceof List ? (List<Map<String, Object>>) fo : new ArrayList<>();
                f.put("fields", sub);
                Set<String> subNames = new HashSet<>();
                int n = fixFields(sub, subNames, warnings, "repeater \"" + label + "\"");
                sub.removeIf(x -> "repeater".equals(Json.str(x, "type", "")));
                if (n == 0) {
                    warnings.add("The repeater \"" + label + "\" has no columns; it is now a text box.");
                    f.put("type", "textarea");
                    f.remove("fields");
                } else {
                    int min = Math.max(0, Json.num(f, "min_rows", f.get("required") == Boolean.TRUE ? 1 : 0));
                    f.put("min_rows", min);
                    f.put("max_rows", Math.max(Math.max(1, min), Json.num(f, "max_rows", 20)));
                }
            }
            String width = Json.str(f, "width", "");
            if (!width.equals("full") && !width.equals("half") && !width.equals("third")) {
                f.put("width", defaultWidth(Json.str(f, "type", "text"), Json.str(f, "label", "")));
            }
            count++;
        }
        return count;
    }

    private static String defaultWidth(String type, String label) {
        switch (type) {
            case "date": case "time": case "tel": case "email": case "number": case "select":
                return "half";
            case "text":
                return label.length() <= 28 ? "half" : "full";
            default:
                return "full";
        }
    }

    @SuppressWarnings("unchecked")
    private static void checkConditions(List<Map<String, Object>> fields, Set<String> names, List<String> warnings) {
        for (Map<String, Object> f : fields) {
            Object c = f.get("show_if");
            if (c != null) {
                if (!(c instanceof Map) || !names.contains(Json.str((Map<String, Object>) c, "field", ""))) {
                    warnings.add("\"" + Json.str(f, "label", "?") + "\" had a show_if on an unknown field; it is "
                            + "now always shown.");
                    f.remove("show_if");
                }
            }
            if ("repeater".equals(Json.str(f, "type", ""))) {
                for (Map<String, Object> sub : list(f)) {
                    sub.remove("show_if");
                }
            }
        }
    }

    // ---------------------------------------------------------------- helpers

    /** "Date of Birth:" -> date_of_birth (sep "_") or date-of-birth (sep "-"). Accents are dropped. */
    public static String slug(String s, String sep) {
        String t = java.text.Normalizer.normalize(s == null ? "" : s, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).replace("#", " number ")
                .replaceAll("[^a-z0-9]+", sep).replaceAll("^" + java.util.regex.Pattern.quote(sep) + "+|"
                + java.util.regex.Pattern.quote(sep) + "+$", "");
        if (t.length() > 60) {
            t = t.substring(0, 60);
            int cut = t.lastIndexOf(sep);
            if (cut > 20) {
                t = t.substring(0, cut);
            }
        }
        return t;
    }

    private static String unique(String base, Set<String> used, String sep) {
        String n = base;
        for (int k = 2; used.contains(n); k++) {
            n = base + sep + k;
        }
        used.add(n);
        return n;
    }

    static String humanTitle(String id) {
        String t = id.replaceAll("[-_]+", " ").trim();
        return t.isEmpty() ? "Form" : Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    /** Counts for messages: sections, fields, required, repeaters, conditions. */
    @SuppressWarnings("unchecked")
    public static String stats(Map<String, Object> form) {
        int sections = 0;
        int fields = 0;
        int required = 0;
        int repeaters = 0;
        int conditions = 0;
        Object so = form.get("sections");
        if (so instanceof List) {
            for (Object s : (List<Object>) so) {
                if (!(s instanceof Map)) {
                    continue;
                }
                sections++;
                for (Map<String, Object> f : list((Map<String, Object>) s)) {
                    String t = Json.str(f, "type", "");
                    if (LAYOUT.contains(t)) {
                        continue;
                    }
                    fields++;
                    required += Boolean.TRUE.equals(f.get("required")) ? 1 : 0;
                    repeaters += "repeater".equals(t) ? 1 : 0;
                    conditions += f.get("show_if") != null ? 1 : 0;
                }
            }
        }
        return sections + " section" + (sections == 1 ? "" : "s") + ", " + fields + " field" + (fields == 1 ? "" : "s")
                + " (" + required + " required" + (repeaters > 0 ? ", " + repeaters + " repeating group"
                + (repeaters == 1 ? "" : "s") : "") + (conditions > 0 ? ", " + conditions + " shown only when needed"
                : "") + ")";
    }

    /** Number of input fields (repeater columns count once each). */
    @SuppressWarnings("unchecked")
    public static int fieldCount(Map<String, Object> form) {
        int n = 0;
        Object so = form.get("sections");
        if (so instanceof List) {
            for (Object s : (List<Object>) so) {
                if (s instanceof Map) {
                    for (Map<String, Object> f : list((Map<String, Object>) s)) {
                        String t = Json.str(f, "type", "");
                        n += "repeater".equals(t) ? Math.max(1, list(f).size()) : LAYOUT.contains(t) ? 0 : 1;
                    }
                }
            }
        }
        return n;
    }

    /** JSON with 2-space indents; short lists of plain values and small objects stay on one line. */
    public static String pretty(Object o) {
        StringBuilder b = new StringBuilder();
        pretty(o, b, 0);
        return b.append('\n').toString();
    }

    @SuppressWarnings("unchecked")
    private static void pretty(Object o, StringBuilder b, int ind) {
        String one = Json.write(o);
        if (!(o instanceof Map || o instanceof List) || one.length() + ind <= 100 && !hasNested(o)) {
            b.append(one);
            return;
        }
        String pad = "  ".repeat(ind + 1);
        if (o instanceof Map) {
            b.append("{\n");
            int k = 0;
            Map<String, Object> m = (Map<String, Object>) o;
            for (Map.Entry<String, Object> e : m.entrySet()) {
                b.append(pad).append(Json.write(e.getKey())).append(": ");
                pretty(e.getValue(), b, ind + 1);
                b.append(++k < m.size() ? ",\n" : "\n");
            }
            b.append("  ".repeat(ind)).append('}');
        } else {
            List<Object> l = (List<Object>) o;
            b.append("[\n");
            for (int k = 0; k < l.size(); k++) {
                b.append(pad);
                pretty(l.get(k), b, ind + 1);
                b.append(k + 1 < l.size() ? ",\n" : "\n");
            }
            b.append("  ".repeat(ind)).append(']');
        }
    }

    private static boolean hasNested(Object o) {
        if (o instanceof Map) {
            for (Object v : ((Map<?, ?>) o).values()) {
                if (v instanceof List && !((List<?>) v).isEmpty() && ((List<?>) v).get(0) instanceof Map) {
                    return true;
                }
            }
        }
        if (o instanceof List) {
            for (Object v : (List<?>) o) {
                if (v instanceof Map && hasNested(v) || v instanceof Map && ((Map<?, ?>) v).size() > 3) {
                    return true;
                }
            }
        }
        return false;
    }
}
