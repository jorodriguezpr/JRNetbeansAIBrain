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
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.microrepair.jrnetbeansaibrain.core.Json;
import net.microrepair.jrnetbeansaibrain.core.expert.EntitySpec;
import net.microrepair.jrnetbeansaibrain.core.expert.Inflector;
import net.microrepair.jrnetbeansaibrain.core.expert.LaravelExpert;
import net.microrepair.jrnetbeansaibrain.core.expert.LaravelProfile;
import net.microrepair.jrnetbeansaibrain.core.expert.SpecParser;

/**
 * The builder's "describe it" box. Rules first: a list of fields makes a page ("a customer form with name, email,
 * phone, birth date, notes"), and simple changes need no AI ("add phone, city", "remove fax", "make email
 * required", "rename title to Subject", "two columns"). Only what the rules cannot do (layout in words, a whole module
 * described in sentences, changes to many parts) goes to the AI, which must answer with the design JSON.
 */
public final class BuilderAssistant {

    /** What the box did. */
    public static final class Answer {
        public Map<String, Object> design;
        public String message = "";
        public boolean usedAi;
        public final List<String> warnings = new ArrayList<>();
    }

    /** Words the rules do not handle when making a page: the AI (if on) is asked. */
    private static final Pattern LAYOUT_WORDS = Pattern.compile("(?iu)\\b(tabs?|pesta\u00f1as?|sections?|secciones?|"
            + "secci\u00f3n|cards?|tarjetas?|wizard|steps?|pasos?|table|tabla|dashboard|"
            + "panel|columns?|columnas?|sidebar|header|footer|if |when |si |cuando )");
    private static final Pattern ADD = Pattern.compile("(?iu)^\\s*(?:please\\s+)?(?:add|a\u00f1ade|a\u00f1adir|agrega|"
            + "agregar|include|incluye)\\s+(?:the\\s+|a\\s+|an\\s+|el\\s+|la\\s+|los\\s+|las\\s+|un\\s+|una\\s+)?"
            + "(?:fields?\\s+|campos?\\s+)?(.+)$");
    private static final Pattern REMOVE = Pattern.compile("(?iu)^\\s*(?:please\\s+)?(?:remove|delete|drop|quita|quitar|"
            + "elimina|eliminar|borra|borrar)\\s+(?:the\\s+|el\\s+|la\\s+|los\\s+|las\\s+)?(?:fields?\\s+|campos?\\s+)?"
            + "(.+)$");
    private static final Pattern REQUIRED = Pattern.compile("(?iu)^\\s*(?:make\\s+)?(.+?)\\s+(?:is\\s+|are\\s+)?"
            + "(required|optional|obligatori[oa]s?|opcional(?:es)?)\\s*$");
    private static final Pattern MAKE_REQUIRED = Pattern.compile("(?iu)^\\s*make\\s+(.+?)\\s+(required|optional)\\s*$");
    private static final Pattern RENAME = Pattern.compile("(?iu)^\\s*(?:rename|relabel|cambia|renombra)\\s+(.+?)\\s+"
            + "(?:to|a|como)\\s+(.+)$");
    private static final Pattern COLUMNS = Pattern.compile("(?iu)^\\s*(?:in\\s+|use\\s+|en\\s+|usa\\s+)?(one|two|three|"
            + "four|1|2|3|4|una|dos|tres|cuatro)\\s+(?:columns?|columnas?)\\s*$");

    private final LaravelProfile p;
    private final LaravelExpert.Ai ai;

    /** {@code ai}: the AI chosen in AI Brain (a provider, or the offline model), or null when the AI is off. */
    public BuilderAssistant(LaravelProfile p, LaravelExpert.Ai ai) {
        this.p = p;
        this.ai = ai;
    }

    public boolean hasAi() {
        return ai != null;
    }

    // ---------------------------------------------------------------- a new page

    /** A new page from words. */
    public Answer describe(String request) throws IOException {
        Answer a = new Answer();
        String q = request == null ? "" : request.strip();
        if (q.isEmpty()) {
            a.message = "Describe the page first, for example: a customer form with name, email, phone, birth date, notes.";
            return a;
        }
        String kind = MODULE.matcher(q).find() ? "module" : MODAL.matcher(q).find() ? "modal" : "page";
        // line items: "lines (product, quantity integer, price decimal)"
        List<String[]> reps = new ArrayList<>();
        Matcher rm = LINES.matcher(q);
        StringBuffer rest = new StringBuffer();
        while (rm.find()) {
            String name = rm.group(1).strip();
            String inner = rm.group(2);
            if (REPEATER_NAME.matcher(name).matches() || TYPE_WORD.matcher(inner).find()) {
                reps.add(new String[] {name, inner});
                rm.appendReplacement(rest, "");
            } else {
                rm.appendReplacement(rest, Matcher.quoteReplacement(rm.group()));
            }
        }
        rm.appendTail(rest);
        String body = rest.toString().replaceAll(",\\s*,", ",").replaceAll(",\\s*$", "").replaceAll("(?i)\\s+and\\s*$", "");
        // "a customer registration form with ..." -> the entity is "customer", not "form"
        Matcher head = Pattern.compile("(?iu)\\s(with|con|having|including|que\\s+tenga|fields?|campos?)\\b|:").matcher(body);
        int cut = head.find() ? head.start() : body.length();
        String named = body.substring(0, cut).replaceAll("(?iu)\\b(livewire|forms?|pages?|screens?|registration|register|sign ?up|"
                + "formularios?|p\u00e1ginas?|pantallas?|registros?|de|modules?|m\u00f3dulos?|crud|modal|dialog|popup|manage|"
                + "manager|administrar|gestionar|list of|lista de)\\b", " ") + body.substring(cut);
        EntitySpec s = SpecParser.crud(named, p);
        boolean layout = LAYOUT_WORDS.matcher(body).find();
        if (s != null) {
            compound(s.fields);
        }
        if (s != null && (!s.fields.isEmpty() || !reps.isEmpty()) && (!layout || ai == null)) {
            String label = Inflector.label(Inflector.snake(s.model));
            String title = kind.equals("module") ? Inflector.label(s.table) : label + (q.matches("(?iu).*\\b(register|"
                    + "registration|registro|sign ?up)\\b.*") ? " registration" : " form");
            a.design = Design.fromFields(title, s.fields);
            List<Map<String, Object>> form = target(a.design);
            int at = form.size() - 1;
            for (String[] r : reps) {
                List<String> ign = new ArrayList<>();
                List<EntitySpec.Field> cols = SpecParser.fields(r[1], ign);
                compound(cols);
                List<Object> kids = new ArrayList<>();
                for (EntitySpec.Field c : cols) {
                    kids.add(Design.fieldFor(c));
                }
                String rn = Design.slug(r[0], "_");
                form.add(Math.max(0, at++), Json.obj("type", Design.REPEATER, "name", rn, "label", Inflector.label(rn),
                        "model", s.model + Inflector.studly(Inflector.singular(rn)), "children", kids));
            }
            boolean api = Pattern.compile("(?iu)\\b(api|rest|json)\\b").matcher(q).find();
            if (api && kind.equals("module")) {
                a.design.put("api", true);
            } else if (api) {
                kind = "api";
            }
            if (Pattern.compile("(?iu)\\blivewire\\b").matcher(q).find() && !kind.equals("api")) {
                a.design.put("stack", "livewire");
            }
            a.design.put("kind", kind);
            a.design.put("model", s.model);
            a.design.put("table", s.table);
            a.design.put("save", kind.equals("module") || kind.equals("api") ? "new" : "none");
            if (kind.equals("module") || kind.equals("api")) {
                a.design.put("name", s.table.replace('_', '-'));
                a.design.put("view", s.viewFolder());
                a.design.put("route", "/" + s.table.replace('_', '-'));
                a.design.put("controller", s.model + "Controller");
            } else {
                a.design.put("name", Design.slug(title, "-"));
                a.design.put("view", (kind.equals("modal") ? "components." : s.viewFolder() + ".") + Design.slug(
                        kind.equals("modal") ? title : title.replaceFirst("(?i)^" + Pattern.quote(label) + "\\s*", ""), "-")
                        .replaceFirst("^$", "form"));
            }
            if (p.exists("app/Models/" + s.model + ".php")) {
                a.design.put("save", "model");
            }
            a.warnings.addAll(Design.normalize(a.design));
            String what = (kind.equals("module") ? "a module (list, add, show, change, delete)" : kind.equals("modal")
                    ? "a modal" : kind.equals("api") ? "a JSON API" : "a form") + (Json.bool(a.design, "api", false)
                    ? " with a JSON API" : "") + ("livewire".equals(a.design.get("stack")) ? " in Livewire" : "");
            String save = Json.str(a.design, "save", "none");
            a.message = "Made " + what + " with " + Design.fields(a.design).size() + " fields" + (reps.isEmpty() ? ""
                    : " and line items") + " from your list (no AI). " + (save.equals("model") ? "It saves with the model "
                    + s.model : save.equals("new") ? "It saves in a new table " + s.table : "It checks the data; choose where "
                    + "it saves") + " in the Page tab."
                    + (layout ? " The AI is off, so the layout words were not used: arrange the parts by dragging them."
                    : "") + (s.ignored.isEmpty() ? "" : " Not understood: " + String.join(", ", s.ignored) + ".");
            return a;
        }
        if (ai == null) {
            a.message = "The rules need a list of fields, for example: a customer form with name, email, phone, birth "
                    + "date, notes (or: a products module with name, price decimal, active). The AI is off, so nothing "
                    + "else can read this request (turn the AI on in Tools > AI Brain > Settings).";
            return a;
        }
        return askAi(null, q, a);
    }

    private static final Pattern MODULE = Pattern.compile("(?iu)\\b(modules?|m\u00f3dulos?|crud|manage|manager|administrar|"
            + "gestionar|list of|lista de)\\b");
    private static final Pattern MODAL = Pattern.compile("(?iu)\\b(modal|dialog|popup|pop-up|di\u00e1logo)\\b");
    private static final Pattern LINES = Pattern.compile("(?iu)([\\p{L}][\\p{L}\\d_ ]{0,40}?)\\s*\\(([^()]*)\\)");
    private static final Pattern REPEATER_NAME = Pattern.compile("(?iu)(line ?items?|lines?|items?|details?|rows?|"
            + "l\u00edneas?|lineas?|partidas?|detalles?|renglones?|art\u00edculos?|productos?|products?)");
    private static final Pattern TYPE_WORD = Pattern.compile("(?iu)\\b(integer|int|decimal|number|numeric|date|datetime|"
            + "time|text|string|boolean|email|money|price|quantity|qty|cantidad|precio|fecha)\\b");

    // ---------------------------------------------------------------- changing a page

    /** The page changed by words. The design given is not touched. */
    public Answer change(Map<String, Object> design, String request) throws IOException {
        Answer a = new Answer();
        String q = request == null ? "" : request.strip().replaceAll("[.!]+$", "");
        Map<String, Object> d = Design.copy(design);
        if (q.isEmpty()) {
            a.message = "Write what to change, for example: add phone, city; remove fax; make email required.";
            return a;
        }
        List<String> done = new ArrayList<>();
        boolean all = true;
        for (String part : q.split("(?u)\\s*;\\s*|\\s*\\n\\s*")) {
            if (part.isBlank()) {
                continue;
            }
            String r = rule(d, part.strip());
            if (r == null) {
                all = false;
                break;
            }
            done.add(r);
        }
        if (all && !done.isEmpty()) {
            a.warnings.addAll(Design.normalize(d));
            a.design = d;
            a.message = String.join(" ", done) + " (no AI)";
            return a;
        }
        if (ai == null) {
            a.message = "The rules know: add FIELDS, remove FIELDS, make FIELD required/optional, rename FIELD to LABEL, "
                    + "two columns (separate several with ;). The AI is off, so nothing else can do this change: "
                    + "drag the parts instead, or turn the AI on.";
            return a;
        }
        return askAi(design, q, a);
    }

    /** One change by rule, or null when no rule applies. */
    private String rule(Map<String, Object> d, String q) {
        Matcher m = COLUMNS.matcher(q);
        if (m.matches()) {
            int n = number(m.group(1));
            int changed = columns(d, n);
            return "Placed the short fields " + n + " to a row (" + changed + " rows).";
        }
        m = RENAME.matcher(q);
        if (m.matches()) {
            Map<String, Object> f = find(d, m.group(1));
            if (f == null) {
                return null;
            }
            String label = m.group(2).strip().replaceAll("^[\"']|[\"']$", "");
            if (Design.FIELDS.contains(Design.type(f))) {
                f.put("label", label);
            } else {
                f.put(f.containsKey("title") ? "title" : "text", label);
            }
            return "Renamed " + m.group(1).strip() + " to \"" + label + "\".";
        }
        m = MAKE_REQUIRED.matcher(q);
        if (!m.matches()) {
            m = REQUIRED.matcher(q);
        }
        if (m.matches() && !ADD.matcher(q).matches()) {
            boolean req = !m.group(2).toLowerCase(Locale.ROOT).startsWith("op");
            List<String> names = new ArrayList<>();
            for (String w : m.group(1).split("(?iu)\\s*,\\s*|\\s+and\\s+|\\s+y\\s+")) {
                Map<String, Object> f = find(d, w);
                if (f == null || !Design.FIELDS.contains(Design.type(f))) {
                    return null;
                }
                f.put("required", req);
                names.add(Json.str(f, "name", ""));
            }
            return "Made " + String.join(", ", names) + (req ? " required." : " optional.");
        }
        m = REMOVE.matcher(q);
        if (m.matches()) {
            List<String> gone = new ArrayList<>();
            for (String w : m.group(1).split("(?iu)\\s*,\\s*|\\s+and\\s+|\\s+y\\s+")) {
                Map<String, Object> f = find(d, w);
                if (f == null) {
                    return null;
                }
                remove(d, f);
                gone.add(w.strip());
            }
            return "Removed " + String.join(", ", gone) + ".";
        }
        m = ADD.matcher(q);
        if (m.matches()) {
            List<String> ignored = new ArrayList<>();
            List<EntitySpec.Field> fs = SpecParser.fields(m.group(1), ignored);
            if (fs.isEmpty() || !ignored.isEmpty() || LAYOUT_WORDS.matcher(m.group(1)).find()) {
                return null;
            }
            compound(fs);
            List<Map<String, Object>> target = target(d);
            int at = target.size();
            for (int k = 0; k < target.size(); k++) {
                String t = Design.type(target.get(k));
                if (t.equals("submit") || t.equals("button")) {
                    at = k;
                    break;
                }
            }
            List<String> names = new ArrayList<>();
            for (EntitySpec.Field f : fs) {
                target.add(at++, Design.fieldFor(f));
                names.add(f.name);
            }
            return "Added " + String.join(", ", names) + ".";
        }
        return null;
    }

    /**
     * In a page description "birth date" is the field birth_date, not a field "birth" of type date (the CRUD rule
     * "price decimal"): a date or time word after a name joins the name.
     */
    static void compound(List<EntitySpec.Field> fields) {
        for (EntitySpec.Field f : fields) {
            String end = f.type.equals("time") ? "time" : f.type.equals("date") || f.type.equals("datetime") ? "date" : "";
            if (!f.guessed && !end.isEmpty() && !f.name.endsWith("_" + end) && !f.name.endsWith("_at")
                    && !f.name.equals(end)) {
                f.name = f.name + "_" + end;
            }
        }
    }

    private static int number(String w) {
        switch (w.toLowerCase(Locale.ROOT)) {
            case "one": case "1": case "una": return 1;
            case "three": case "3": case "tres": return 3;
            case "four": case "4": case "cuatro": return 4;
            default: return 2;
        }
    }

    /** The list that new fields go to: the first form's children (or the page's). */
    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> target(Map<String, Object> d) {
        List<Map<String, Object>> forms = Design.forms(d);
        Map<String, Object> owner = forms.isEmpty() ? d : forms.get(0);
        String key = owner == d ? "items" : "children";
        Object c = owner.get(key);
        if (!(c instanceof List)) {
            c = new ArrayList<>();
            owner.put(key, c);
        }
        return (List<Map<String, Object>>) c;
    }

    /** A part by field name, label, title or id (case and spaces ignored). */
    static Map<String, Object> find(Map<String, Object> d, String word) {
        String w = Design.slug(word.replaceAll("(?iu)^(the|el|la|field|campo)\\s+|\\s+(field|campo)$", ""), "_");
        if (w.isEmpty()) {
            return null;
        }
        for (Map<String, Object> n : Design.all(d)) {
            for (String k : new String[] {"name", "label", "title", "text", "id"}) {
                if (w.equals(Design.slug(Json.str(n, k, ""), "_"))) {
                    return n;
                }
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    static boolean remove(Map<String, Object> parent, Map<String, Object> node) {
        for (String key : new String[] {"items", "children"}) {
            Object c = parent.get(key);
            if (c instanceof List) {
                Iterator<Object> it = ((List<Object>) c).iterator();
                while (it.hasNext()) {
                    Object o = it.next();
                    if (o == node) {
                        it.remove();
                        return true;
                    }
                    if (o instanceof Map && remove((Map<String, Object>) o, node)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * Re-arranges every form's short fields {@code n} to a row (n = 1: one per line). Rows of the builder are
     * dissolved first. Returns the number of rows made.
     */
    @SuppressWarnings("unchecked")
    static int columns(Map<String, Object> d, int n) {
        int made = 0;
        for (Map<String, Object> form : Design.forms(d)) {
            List<Object> flat = new ArrayList<>();
            for (Map<String, Object> c : Design.children(form)) {
                if (Design.type(c).equals("row")) {
                    for (Map<String, Object> col : Design.children(c)) {
                        flat.addAll(Design.children(col));
                    }
                } else {
                    flat.add(c);
                }
            }
            List<Object> out = new ArrayList<>();
            List<Map<String, Object>> group = new ArrayList<>();
            for (Object o : flat) {
                Map<String, Object> f = (Map<String, Object>) o;
                String t = Design.type(f);
                boolean shortField = Design.FIELDS.contains(t) && !t.matches("textarea|notes|checkboxes|radio|hidden");
                if (shortField && n > 1) {
                    group.add(f);
                    if (group.size() == n) {
                        made += flushRow(out, group, n);
                    }
                } else {
                    made += flushRow(out, group, n);
                    out.add(f);
                }
            }
            made += flushRow(out, group, n);
            form.put("children", out);
        }
        return made;
    }

    private static int flushRow(List<Object> out, List<Map<String, Object>> group, int n) {
        if (group.isEmpty()) {
            return 0;
        }
        List<Object> cols = new ArrayList<>();
        for (Map<String, Object> f : group) {
            cols.add(Json.obj("type", "col", "span", 12 / n, "children", new ArrayList<>(List.of(f))));
        }
        out.add(Json.obj("type", "row", "children", cols));
        group.clear();
        return 1;
    }

    // ---------------------------------------------------------------- the AI

    static final String CATALOG = "The page is JSON (schema \"jrbuilder/1\"): {\"schema\": \"jrbuilder/1\", \"name\": "
            + "\"kebab-name\", \"title\": \"...\", \"view\": \"folder.page\", \"route\": \"/url\", \"save\": \"none|model|new\", "
            + "\"model\": \"StudlyModel\", \"items\": [parts]}. Each part is {\"type\": T, ...}. Containers have "
            + "\"children\": form; card {title}; row (children are only col {span 1-12}); tabs (children are only tab "
            + "{title}). Fields have name (snake_case), label, required (bool), placeholder, help, default: text, email, "
            + "password, number {min, max, step}, tel, url, date, time, datetime, textarea {rows}, notes {rows}, color, "
            + "hidden, file {accept, multiple}, checkbox, toggle, select, multiselect, radio, checkboxes (these four have "
            + "options [{value, label}] or source {model, label, value} for a table). Others: heading {text, level 2-4}, "
            + "paragraph {text}, divider, alert {text, style info|success|warning|danger}, button {text, style "
            + "primary|secondary|danger|link, action button|link|reset, href or route}, submit {text}, table {title, "
            + "model, columns [{field, label}], per_page}, html {html: Blade code kept word for word}. Line items: "
            + "repeater {name, label, min_rows, max_rows, model: the line model or empty, children: simple fields only "
            + "(text, email, number, tel, url, date, time, datetime, select, checkbox, toggle, hidden, color, textarea)}. "
            + "Fields that send data go inside a form, which ends with a submit. The page has \"kind\": \"page\" (forms), "
            + "\"module\" (list, create, edit, show and delete of the model; \"list\": {columns, search, filters: field "
            + "names, per_page}) or \"modal\" (a component with a dialog; \"trigger\": the button text) or \"api\" (a JSON API, no pages). "
            + "\"stack\": \"blade\" or \"livewire\"; a module can have \"api\": true. Any part may have \"attrs\" "
            + "(its own HTML attributes: id, class, onclick ...) and \"aire\": \"facade\" or \"component\" (written as "
            + "Laravel Aire); keep those, \"aire_open\", \"aire_chain\", \"aire_attrs\" and \"options_expr\" as they are.";

    private Answer askAi(Map<String, Object> design, String request, Answer a) throws IOException {
        StringBuilder q = new StringBuilder();
        q.append("You design pages for a Laravel visual builder. ").append(CATALOG).append("\n\n");
        q.append("The project: ").append(p.describe()).append(".\n\n");
        if (design != null) {
            Map<String, Object> sent = Design.copy(design);
            sent.remove("frame"); // the layout around a read page is not sent and never changed
            q.append("The page now:\n```json\n").append(Json.write(sent)).append("\n```\n\nChange it: ").append(request);
        } else {
            q.append("Make a new page: ").append(request);
        }
        q.append("\n\nAnswer with the whole page as one JSON object in a ```json block, nothing else. Keep the ids of "
                + "parts you keep; new parts need no id.");
        String text = ai.ask(List.of(Json.obj("role", "user", "content", q.toString())));
        Map<String, Object> d = parse(text);
        a.usedAi = true;
        if (d == null) {
            a.message = "The AI did not answer with a page the builder can read. Try again, or say it in other words.";
            return a;
        }
        if (design != null) {
            for (String k : new String[] {"name", "view", "route", "controller", "kind", "save", "model", "table", "list",
                "trigger", "css", "stack", "api"}) {
                if (!d.containsKey(k) && design.containsKey(k)) {
                    d.put(k, design.get(k));
                }
            }
            // a page read from a hand-written file keeps its frame and file, whatever the answer says
            for (String k : new String[] {"frame", "source_view", "only_view"}) {
                if (design.containsKey(k)) {
                    d.put(k, design.get(k));
                } else {
                    d.remove(k);
                }
            }
        }
        a.warnings.addAll(Design.normalize(d));
        a.design = d;
        a.message = (design == null ? "The AI made the page" : "The AI changed the page") + " ("
                + Design.fields(d).size() + " fields). Check it on the canvas: Undo puts the page back.";
        return a;
    }

    /** The design JSON from an AI answer (a ```json block or the whole text), or null. */
    static Map<String, Object> parse(String text) {
        if (text == null) {
            return null;
        }
        Matcher m = Pattern.compile("```(?:json)?\\s*\\n(.*?)```", Pattern.DOTALL).matcher(text);
        List<String> tries = new ArrayList<>();
        while (m.find()) {
            tries.add(m.group(1));
        }
        tries.add(text);
        int a = text.indexOf('{');
        int b = text.lastIndexOf('}');
        if (a >= 0 && b > a) {
            tries.add(text.substring(a, b + 1));
        }
        for (String t : tries) {
            Map<String, Object> d = Json.parseObjectOrNull(t.strip());
            if (d != null && d.get("items") instanceof List) {
                return d;
            }
        }
        return null;
    }
}
