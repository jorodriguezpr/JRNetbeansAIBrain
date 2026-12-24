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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.microrepair.jrnetbeansaibrain.core.Json;
import net.microrepair.jrnetbeansaibrain.core.expert.CrudGenerator;
import net.microrepair.jrnetbeansaibrain.core.expert.Inflector;
import net.microrepair.jrnetbeansaibrain.core.expert.LaravelProfile;
import net.microrepair.jrnetbeansaibrain.core.expert.Ui;

/**
 * Writes the Blade page of a {@link Design}, inside the project's layout and with the classes of its CSS framework
 * (Tailwind, Bootstrap 5 or none). No AI: the same design always gives the same page.
 */
public final class BladeWriter {

    /** The first line of every page the builder writes; a page without it is never replaced. */
    public static final String MARK = "jrbuilder:";
    private static final Pattern MARK_NAME = Pattern.compile("\\{\\{--\\s*Made with the Visual Builder \\(jrbuilder:"
            + "([a-z0-9\\-]+)\\)");

    private final LaravelProfile p;
    private final String css;
    private final Ui ui;
    /** Variables the controller passes to the view: name -> [PHP expression, model class]. */
    private final Map<String, String[]> data = new LinkedHashMap<>();
    private boolean tabsScript;
    private boolean rowsScript;
    /** page, create, edit (module pages: values from $record), modal. */
    private String mode = "page";
    private String routeBase = "";
    private Map<String, Object> design;

    public BladeWriter(LaravelProfile p) {
        this(p, "");
    }

    /** {@code css}: tailwind, bootstrap, plain, or "" for the project's own. */
    public BladeWriter(LaravelProfile p, String css) {
        this.p = p;
        this.css = css == null || css.isBlank() || css.equals("auto") ? p.css : css;
        this.ui = Ui.of(this.css);
    }

    public String css() {
        return css;
    }

    /** The name of the page the builder wrote, from the first line of a Blade file, or "" when none. */
    public static String madeBy(String blade) {
        Matcher m = MARK_NAME.matcher(blade == null ? "" : blade);
        return m.find() && m.start() < 200 ? m.group(1) : "";
    }

    /** Variables the controller must pass (after {@link #page} or {@link #body}): name -> [expression, model]. */
    public Map<String, String[]> data() {
        return data;
    }

    /** The whole file. */
    public String page(Map<String, Object> d) {
        mode = "page";
        String body = body(d);
        Object frame = d.get("frame");
        if (frame instanceof Map) {
            // read from a hand-written file: its layout and other sections stay as they were
            @SuppressWarnings("unchecked")
            Map<String, Object> f = (Map<String, Object>) frame;
            StringBuilder b = new StringBuilder(indent(body, Json.num(f, "indent", 4)));
            scripts(b);
            String before = Json.str(f, "before", "");
            return mark(d) + before + (before.isEmpty() || before.endsWith("\n") ? "" : "\n") + b
                    + Json.str(f, "after", "");
        }
        String title = Json.str(d, "title", "");
        boolean header = !p.layout.equals("x-app-layout");
        String flashKey = p.flashInLayout.isEmpty() ? "success" : p.flashInLayout;
        StringBuilder b = new StringBuilder();
        b.append("<div").append(Ui.cls(ui.page)).append(">\n");
        if (header) {
            b.append("    <div").append(Ui.cls(ui.header)).append(">\n        <h1").append(Ui.cls(ui.h1)).append(">")
                    .append(text(title)).append("</h1>\n    </div>\n\n");
        }
        if (p.flashInLayout.isEmpty() && !Design.forms(d).isEmpty()) {
            b.append("    @if (session('").append(flashKey).append("'))\n        <div").append(Ui.cls(ui.alert))
                    .append(">{{ session('").append(flashKey).append("') }}</div>\n    @endif\n\n");
        }
        b.append(indent(body, 4)).append("</div>\n");
        scripts(b);
        return "{{-- Made with the Visual Builder (" + MARK + Json.str(d, "name", "") + "). Change it in Tools > Laravel "
                + "Tools > Visual Builder: building the page again replaces this file. --}}\n"
                + CrudGenerator.wrapPage(p, title, b.toString());
    }

    private String mark(Map<String, Object> d) {
        return "{{-- Made with the Visual Builder (" + MARK + Json.str(d, "name", "") + "). Change it in Tools > Laravel "
                + "Tools > Visual Builder: building the page again replaces this file. --}}\n";
    }

    private String flash() {
        if (!p.flashInLayout.isEmpty()) {
            return "";
        }
        return "    @if (session('success'))\n        <div" + Ui.cls(ui.alert) + ">{{ session('success') }}</div>\n"
                + "    @endif\n\n";
    }

    private String header(String title, String buttons) {
        if (p.layout.equals("x-app-layout") && buttons.isEmpty()) {
            return "";
        }
        return "    <div" + Ui.cls(ui.header) + ">\n        <h1" + Ui.cls(ui.h1) + ">" + text(title) + "</h1>\n"
                + (buttons.isEmpty() ? "" : "        <div" + Ui.cls(ui.buttons) + ">\n" + indent(buttons, 12) + "        </div>\n")
                + "    </div>\n\n";
    }

    // ---------------------------------------------------------------- module: list, create, edit, show

    /** The label of one record: Customer -> customer. */
    private String one(Map<String, Object> d) {
        return Inflector.label(Inflector.snake(Json.str(d, "model", "record"))).toLowerCase(Locale.ROOT);
    }

    /** One page of a module: index, create, edit or show. */
    public String modulePage(Map<String, Object> d, String which) {
        design = d;
        data.clear();
        tabsScript = false;
        rowsScript = false;
        routeBase = Json.str(d, "name", "page");
        String one = one(d);
        String title;
        StringBuilder b = new StringBuilder("<div" + Ui.cls(ui.page) + ">\n");
        switch (which) {
            case "index": {
                title = Json.str(d, "title", "");
                mode = "index";
                b.append(header(title, "<a href=\"{{ route('" + routeBase + ".create') }}\"" + Ui.cls(ui.primary) + ">New "
                        + text(one) + "</a>\n")).append(flash()).append(indent(index(d), 4));
                break;
            }
            case "show": {
                title = Character.toUpperCase(one.charAt(0)) + one.substring(1);
                mode = "show";
                b.append(header(title, "<a href=\"{{ route('" + routeBase + ".edit', $record) }}\"" + Ui.cls(ui.primary)
                        + ">Edit</a>\n<a href=\"{{ route('" + routeBase + ".index') }}\"" + Ui.cls(ui.secondary)
                        + ">Back to the list</a>\n")).append(flash()).append(indent(show(d), 4));
                break;
            }
            default: {
                boolean edit = which.equals("edit");
                mode = edit ? "edit" : "create";
                title = (edit ? "Edit " : "New ") + one;
                b.append(header(title, "<a href=\"{{ route('" + routeBase + ".index') }}\"" + Ui.cls(ui.secondary)
                        + ">Back to the list</a>\n")).append(indent(nodes(Design.children(d)), 4));
            }
        }
        b.append("</div>\n");
        scripts(b);
        mode = "page";
        return mark(d) + CrudGenerator.wrapPage(p, title, b.toString());
    }

    private Map<String, Map<String, Object>> fieldMap(Map<String, Object> d) {
        Map<String, Map<String, Object>> m = new LinkedHashMap<>();
        List<Map<String, Object>> forms = Design.forms(d);
        for (Map<String, Object> f : Design.fields(forms.isEmpty() ? d : forms.get(0))) {
            m.put(Json.str(f, "name", ""), f);
        }
        return m;
    }

    private String index(Map<String, Object> d) {
        Map<String, Object> l = Design.list(d);
        Map<String, Map<String, Object>> fields = fieldMap(d);
        List<String> cols = Design.names(l.get("columns"));
        List<String> search = Design.names(l.get("search"));
        List<String> filters = Design.names(l.get("filters"));
        boolean bs = css.equals("bootstrap");
        boolean tw = css.equals("tailwind");
        StringBuilder b = new StringBuilder();
        if (!search.isEmpty() || !filters.isEmpty()) {
            List<String> keys = new ArrayList<>();
            b.append("<form method=\"GET\" action=\"{{ route('").append(routeBase).append(".index') }}\"")
                    .append(Ui.cls(bs ? "row g-2 align-items-end mb-3" : tw ? "flex flex-wrap items-end gap-3" : "")).append(">\n");
            String wrap = bs ? "col-auto" : "";
            if (!search.isEmpty()) {
                keys.add("q");
                b.append("    <div").append(Ui.cls(wrap)).append(">\n        <input type=\"search\" name=\"q\" value=\"{{ request('q') }}\""
                        + " placeholder=\"Search\"").append(Ui.cls(bs ? "form-control" : ui.input.replace("mt-1 ", "")))
                        .append(" aria-label=\"Search\">\n    </div>\n");
            }
            for (String fn : filters) {
                Map<String, Object> f = fields.get(fn);
                if (f == null) {
                    continue;
                }
                keys.add(fn);
                String t = Design.type(f);
                String label = text(Json.str(f, "label", fn));
                b.append("    <div").append(Ui.cls(wrap)).append(">\n        <select name=\"").append(fn).append("\"")
                        .append(Ui.cls(bs ? "form-select" : ui.select.replace("mt-1 ", ""))).append(" aria-label=\"").append(label)
                        .append("\">\n            <option value=\"\">").append(label).append(": all</option>\n");
                if (t.equals("checkbox") || t.equals("toggle")) {
                    b.append("            <option value=\"1\" ").append(selected("request('" + fn + "') === '1'"))
                            .append(">Yes</option>\n            <option value=\"0\" ").append(selected("request('" + fn + "') === '0'"))
                            .append(">No</option>\n");
                } else if (Design.source(f) != null) {
                    String var = optionsVar(Design.source(f));
                    b.append("            @foreach ($").append(var).append(" as $value => $text)\n                <option value=\"{{ $value }}\" ")
                            .append(selected("(string) request('" + fn + "') === (string) $value")).append(">{{ $text }}</option>\n")
                            .append("            @endforeach\n");
                } else {
                    for (Map<String, Object> o : Design.options(f)) {
                        String v = Json.str(o, "value", "");
                        b.append("            <option value=\"").append(attr(v)).append("\" ").append(selected("request('" + fn
                                + "') === '" + php(v) + "'")).append(">").append(text(Json.str(o, "label", v))).append("</option>\n");
                    }
                }
                b.append("        </select>\n    </div>\n");
            }
            b.append("    <div").append(Ui.cls(wrap)).append(">\n        <button type=\"submit\"").append(Ui.cls(ui.secondary))
                    .append(">").append(search.isEmpty() ? "Filter" : "Search").append("</button>\n");
            StringBuilder has = new StringBuilder();
            for (String k : keys) {
                has.append(has.length() == 0 ? "" : ", ").append("'").append(k).append("'");
            }
            b.append("        @if (request()->hasAny([").append(has).append("]))\n            <a href=\"{{ route('").append(routeBase)
                    .append(".index') }}\"").append(Ui.cls(ui.link)).append(">Clear</a>\n        @endif\n    </div>\n</form>\n\n");
        }
        b.append("<div").append(Ui.cls(ui.tableWrap)).append(">\n    <table").append(Ui.cls(ui.table)).append(">\n")
                .append("        <thead>\n            <tr>\n");
        for (String c : cols) {
            Map<String, Object> f = fields.get(c);
            b.append("                <th").append(Ui.cls(ui.th)).append(">").append(text(f == null ? Inflector.label(c)
                    : Json.str(f, "label", c))).append("</th>\n");
        }
        b.append("                <th").append(Ui.cls(ui.th)).append("></th>\n            </tr>\n        </thead>\n")
                .append("        <tbody>\n            @forelse ($records as $record)\n                <tr>\n");
        for (String c : cols) {
            Map<String, Object> f = fields.get(c);
            b.append("                    <td").append(Ui.cls(ui.td)).append(">").append(f == null ? "{{ $record->" + c + " }}"
                    : display(f)).append("</td>\n");
        }
        b.append("                    <td").append(Ui.cls(ui.actions)).append(">\n").append(indent(actions(), 24))
                .append("                    </td>\n                </tr>\n            @empty\n                <tr>\n")
                .append("                    <td colspan=\"").append(cols.size() + 1).append("\"").append(Ui.cls((ui.td + " "
                + ui.muted).strip())).append(">No records yet.</td>\n                </tr>\n            @endforelse\n")
                .append("        </tbody>\n    </table>\n</div>\n\n{{ $records->links(").append(ui.pagination).append(") }}\n");
        return b.toString();
    }

    private String actions() {
        return "<a href=\"{{ route('" + routeBase + ".show', $record) }}\"" + Ui.cls(ui.link) + ">Show</a>\n"
                + "<a href=\"{{ route('" + routeBase + ".edit', $record) }}\"" + Ui.cls(ui.link) + ">Edit</a>\n"
                + "<form method=\"POST\" action=\"{{ route('" + routeBase + ".destroy', $record) }}\""
                + Ui.cls(css.equals("bootstrap") ? "d-inline" : css.equals("tailwind") ? "inline" : "")
                + " onsubmit=\"return confirm('Delete this record?')\">\n    @csrf\n    @method('DELETE')\n"
                + "    <button type=\"submit\"" + Ui.cls(ui.danger) + ">Delete</button>\n</form>\n";
    }

    /** How a field's value shows in the list and on the show page. */
    private String display(Map<String, Object> f) {
        String t = Design.type(f);
        String n = Json.str(f, "name", "");
        String v = "$record->" + n;
        switch (t) {
            case "checkbox": case "toggle":
                return "{{ " + v + " ? 'Yes' : 'No' }}";
            case "multiselect": case "checkboxes":
                return "{{ implode(', ', (array) " + v + ") }}";
            case "file":
                return "@if (" + v + ")<a href=\"{{ asset('storage/' . " + v + ") }}\"" + Ui.cls(ui.link) + ">Open</a>@endif";
            case "password":
                return "";
            case "color":
                return "<span style=\"display:inline-block;width:1em;height:1em;border-radius:3px;background:{{ " + v
                        + " }}\"></span> {{ " + v + " }}";
            default:
        }
        Map<String, Object> src = Design.source(f);
        if (src != null) {
            String rel = Inflector.camel(n.endsWith("_id") ? n.substring(0, n.length() - 3) : n);
            String model = Json.str(design, "model", "");
            boolean hasRel = Json.str(design, "save", "").equals("new") || p.read("app/Models/" + model + ".php")
                    .contains("function " + rel + "(");
            return hasRel ? "{{ $record->" + rel + "?->" + Json.str(src, "label", "name") + " ?? " + v + " }}" : "{{ " + v + " }}";
        }
        List<Map<String, Object>> opts = Design.options(f);
        if (!opts.isEmpty()) {
            StringBuilder m = new StringBuilder("[");
            for (Map<String, Object> o : opts) {
                m.append(m.length() == 1 ? "" : ", ").append("'").append(php(Json.str(o, "value", ""))).append("' => '")
                        .append(php(Json.str(o, "label", ""))).append("'");
            }
            return "{{ " + m + "][" + v + "] ?? " + v + " }}";
        }
        return "{{ " + v + " }}";
    }

    private String show(Map<String, Object> d) {
        boolean bs = css.equals("bootstrap");
        StringBuilder b = new StringBuilder("<div" + Ui.cls(bs ? "card card-body" : ui.card) + ">\n    <dl" + Ui.cls(ui.dl)
                + ">\n");
        for (Map<String, Object> f : fieldMap(d).values()) {
            String t = Design.type(f);
            if (t.equals("password") || t.equals("hidden")) {
                continue;
            }
            String value;
            if (t.equals(Design.REPEATER)) {
                value = lines(f);
            } else {
                value = display(f);
            }
            b.append("        <div").append(Ui.cls(bs ? "row mb-2" : css.equals("tailwind") ? "py-3" : "")).append(">\n")
                    .append("            <dt").append(Ui.cls(ui.dt)).append(">").append(text(Json.str(f, "label", ""))).append("</dt>\n")
                    .append("            <dd").append(Ui.cls(ui.dd)).append(">").append(value.contains("\n") ? "\n"
                    + indent(value, 16) + "            " : value).append("</dd>\n        </div>\n");
        }
        b.append("    </dl>\n</div>\n");
        return b.toString();
    }

    /** The line items of a record as a small table. */
    private String lines(Map<String, Object> rep) {
        String n = Json.str(rep, "name", "lines");
        List<Map<String, Object>> cols = new ArrayList<>();
        for (Map<String, Object> c : Design.children(rep)) {
            if (!Design.type(c).equals("hidden")) {
                cols.add(c);
            }
        }
        StringBuilder b = new StringBuilder("<table" + Ui.cls(ui.table) + ">\n    <thead>\n        <tr>\n");
        for (Map<String, Object> c : cols) {
            b.append("            <th").append(Ui.cls(ui.th)).append(">").append(text(Json.str(c, "label", ""))).append("</th>\n");
        }
        b.append("        </tr>\n    </thead>\n    <tbody>\n        @foreach (collect($record->").append(n).append(") as $line)\n")
                .append("            <tr>\n");
        for (Map<String, Object> c : cols) {
            String cn = Json.str(c, "name", "");
            String t = Design.type(c);
            String v = "data_get($line, '" + cn + "')";
            b.append("                <td").append(Ui.cls(ui.td)).append(">{{ ").append(t.equals("checkbox") || t.equals("toggle")
                    ? v + " ? 'Yes' : 'No'" : v).append(" }}</td>\n");
        }
        b.append("            </tr>\n        @endforeach\n    </tbody>\n</table>\n");
        return b.toString();
    }

    // ---------------------------------------------------------------- modal

    /** The id of a modal's dialog element. */
    public static String modalId(Map<String, Object> d) {
        return "jr-modal-" + Json.str(d, "name", "form");
    }

    /** A Blade component: a button that opens a dialog with the design's parts (no CSS framework JavaScript). */
    public String modal(Map<String, Object> d) {
        mode = "modal";
        String body = body(d);
        mode = "modal";
        String id = modalId(d);
        boolean bs = css.equals("bootstrap");
        boolean tw = css.equals("tailwind");
        StringBuilder b = new StringBuilder(mark(d));
        b.append("@props(['trigger' => '").append(php(Json.str(d, "trigger", "Open"))).append("'])\n");
        if (!data.isEmpty()) {
            b.append("@php\n");
            for (Map.Entry<String, String[]> e : data.entrySet()) {
                b.append("    $").append(e.getKey()).append(" = \\App\\Models\\").append(e.getValue()[0]).append(";\n");
            }
            b.append("@endphp\n");
        }
        b.append("\n<div>\n    @if ($trigger)\n        <button type=\"button\"").append(Ui.cls(ui.primary))
                .append(" onclick=\"document.getElementById('").append(id).append("').showModal()\">{{ $trigger }}</button>\n")
                .append("    @endif\n\n");
        b.append("    <dialog id=\"").append(id).append("\" aria-labelledby=\"").append(id).append("-title\"")
                .append(Ui.cls(tw ? "w-full max-w-2xl rounded-lg p-0 shadow-xl backdrop:bg-black/40" : bs
                        ? "border-0 rounded-3 shadow p-0" : "")).append(tw ? "" : " style=\"width:100%;max-width:640px\"").append(">\n");
        b.append("        <div").append(Ui.cls(tw ? "flex items-center justify-between border-b border-gray-200 px-6 py-4" : bs
                ? "d-flex justify-content-between align-items-center border-bottom px-4 py-3" : "")).append(">\n")
                .append("            <h2 id=\"").append(id).append("-title\"").append(Ui.cls(tw ? "text-lg font-semibold text-gray-900"
                        : bs ? "h5 mb-0" : "")).append(">").append(text(Json.str(d, "title", ""))).append("</h2>\n")
                .append("            <form method=\"dialog\">\n                <button type=\"submit\" aria-label=\"Close\"")
                .append(Ui.cls(bs ? "btn-close" : tw ? "text-2xl leading-none text-gray-400 hover:text-gray-600" : ""))
                .append(">").append(bs ? "" : "&times;").append("</button>\n            </form>\n        </div>\n");
        b.append("        <div").append(Ui.cls(tw ? "space-y-4 px-6 py-4" : bs ? "px-4 py-3" : "")).append(">\n")
                .append(indent(body, 12)).append("        </div>\n    </dialog>\n");
        List<String> names = new ArrayList<>();
        for (Map<String, Object> f : Design.fields(d)) {
            names.add("'" + Json.str(f, "name", "") + "'");
        }
        if (!names.isEmpty()) {
            b.append("\n    @if ($errors->hasAny([").append(String.join(", ", names)).append("]))\n        <script>\n")
                    .append("            document.getElementById('").append(id).append("').showModal();\n")
                    .append("        </script>\n    @endif\n");
        }
        b.append("</div>\n");
        scripts(b);
        mode = "page";
        return b.toString();
    }

    // ---------------------------------------------------------------- the part's own attributes

    private static final Set<String> BLADE_ATTR_DIRECTIVES = Set.of("@checked", "@selected", "@disabled", "@readonly",
            "@required", "@class", "@style");

    /** The part's kept attributes (id, class, onclick, data-*, wire:*, @click ...) on its main element. */
    @SuppressWarnings("unchecked")
    String withAttrs(String html, Map<String, Object> n, String what) {
        Object a = n.get("attrs");
        if (!(a instanceof Map) || ((Map<String, Object>) a).isEmpty()) {
            return html;
        }
        Map<String, Object> attrs = (Map<String, Object>) a;
        Matcher m = Pattern.compile(what.equals("form") ? "<form\\b" : what.equals("button") ? "<(button|a)\\b"
                : what.equals("field") ? "<input\\b(?![^>]*type=\"hidden\")|<select\\b|<textarea\\b" : "<" + what + "\\b")
                .matcher(html);
        if (!m.find()) {
            return html;
        }
        int start = m.start();
        int end = BladeImporter.tagEnd(html, start, html.length());
        if (end < 0) {
            return html;
        }
        String tag = html.substring(start, end);
        boolean self = tag.endsWith("/>");
        String body = tag.substring(0, tag.length() - (self ? 2 : 1)).stripTrailing();
        String out = html;
        for (Map.Entry<String, Object> e : attrs.entrySet()) {
            String k = e.getKey();
            String v = String.valueOf(e.getValue());
            String piece;
            if (k.startsWith("{{")) {
                piece = v;
            } else if (BLADE_ATTR_DIRECTIVES.contains(k)) {
                piece = k + "(" + v + ")";
            } else if (v.isEmpty() && !k.startsWith("@") && !k.startsWith(":")) {
                piece = k;
            } else {
                piece = k + "=" + (v.contains("\"") ? "'" + v + "'" : "\"" + v + "\"");
            }
            Pattern existing = Pattern.compile("\\s" + Pattern.quote(k) + "=\"[^\"]*\"");
            Matcher em = existing.matcher(body);
            if (!k.startsWith("{{") && em.find()) {
                if (k.equals("id")) {
                    String old = em.group().replaceFirst("^\\s*id=\"", "").replaceFirst("\"$", "");
                    out = out.replace("for=\"" + old + "\"", "for=\"" + v + "\"");
                }
                body = body.substring(0, em.start()) + " " + piece + body.substring(em.end());
            } else {
                body = body + " " + piece;
            }
        }
        String newTag = body + (self ? " />" : ">");
        int at = out.indexOf(tag);
        return out.substring(0, at) + newTag + out.substring(at + tag.length());
    }

    // ---------------------------------------------------------------- Aire

    /** The part is written as Laravel Aire (not in Livewire output). */
    private boolean aire(Map<String, Object> n) {
        String a = Json.str(n, "aire", "");
        if (lw > 0 || a.isEmpty() || a.equals("false")) {
            return false;
        }
        String t = Design.type(n);
        return t.equals("form") || Aire.writes(t) && !(t.equals("button") && Json.str(n, "action", "").equals("link"));
    }

    private boolean component(Map<String, Object> n) {
        return Json.str(n, "aire", "").equals("component");
    }

    private String aireOptions(Map<String, Object> f) {
        Map<String, Object> src = Design.source(f);
        if (src != null && Json.str(f, "options_expr", "").isEmpty()) {
            String var = optionsVar(src);
            return Json.str(src, "var", "").isEmpty() ? Aire.options(f, var) : "collect($" + var + ")->all()";
        }
        return Aire.options(f, null);
    }

    private String aireField(Map<String, Object> f) {
        String t = Design.type(f);
        if (component(f)) {
            return Aire.componentTag(f, Design.CHOICE.contains(t) ? aireOptions(f) : "") + "\n";
        }
        return "{{ " + Aire.field(f, Design.CHOICE.contains(t) ? aireOptions(f) : "") + " }}\n";
    }

    private String aireButton(Map<String, Object> n) {
        if (component(n)) {
            return Aire.componentTag(n, "");
        }
        String t = Design.type(n);
        String reset = Json.str(n, "action", "").equals("reset") ? "->setAttribute('type', 'reset')" : "";
        return "{{ Aire::" + (t.equals("submit") ? "submit" : "button") + "(" + Aire.q(Json.str(n, "text", "Save")) + ")"
                + reset + Aire.attrs(n) + Json.str(n, "aire_chain", "") + " }}";
    }

    private String aireForm(Map<String, Object> n) {
        String body = indent(nodes(Design.children(n)), 4);
        boolean files = Design.fields(n).stream().anyMatch(f -> Design.type(f).equals("file"));
        if (component(n) && !Json.str(n, "aire_attrs", "").isEmpty()) {
            // a form component read from the page: its attributes as written
            return "<x-aire::form " + Json.str(n, "aire_attrs", "") + ">\n" + body + "</x-aire::form>\n";
        }
        String open = Json.str(n, "aire_open", "");
        if (open.isEmpty()) {
            String given = Json.str(n, "action", "").strip();
            Matcher gm = Pattern.compile("^\\{\\{\\s*(.+?)\\s*\\}\\}$").matcher(given);
            switch (mode) {
                case "edit":
                    open = "->route('" + routeBase + ".update', $record)->bind($record)->put()";
                    break;
                case "create": case "modal":
                    open = "->route('" + routeBase + ".store')";
                    break;
                default:
                    open = given.isEmpty() ? "->route('" + routeBase + "." + Design.handler(design, n) + "')"
                            : gm.find() ? "->action(" + gm.group(1) + ")" : "->action(" + Aire.q(given) + ")";
                    if (Json.str(n, "method", "").equalsIgnoreCase("PUT")) {
                        open += "->put()";
                    }
            }
            if (files) {
                open += "->encType('multipart/form-data')";
            }
        }
        return "{{ Aire::open()" + open + Aire.attrs(n) + " }}\n" + body + "{{ Aire::close() }}\n";
    }

    // ---------------------------------------------------------------- Livewire views

    /** Livewire major version of the views (2 or 3); 0 = classic Blade with a controller. */
    private int lw;

    public BladeWriter livewire(int version) {
        this.lw = version;
        return this;
    }

    private String wm() {
        return lw == 2 ? "wire:model.defer" : "wire:model";
    }

    private String wlive() {
        return lw == 2 ? "wire:model.debounce.300ms" : "wire:model.live.debounce.300ms";
    }

    private String wsel() {
        return lw == 2 ? "wire:model" : "wire:model.live";
    }

    private String wsubmit() {
        return lw == 2 ? "wire:submit.prevent" : "wire:submit";
    }

    private String confirm(String q) {
        return lw == 2 ? "onclick=\"confirm('" + q + "') || event.stopImmediatePropagation()\"" : "wire:confirm=\"" + q + "\"";
    }

    /** The component property of a file field: photo -> photoUpload. */
    public static String upload(String name) {
        return Inflector.camel(name) + "Upload";
    }

    private String lwFlash() {
        return "@if (session()->has('success'))\n    <div" + Ui.cls(ui.alert) + ">{{ session('success') }}</div>\n@endif\n";
    }

    /** A Livewire page component's view: one root element. */
    public String livewirePage(Map<String, Object> d) {
        mode = "page";
        String body = body(d);
        return mark(d) + "<div" + Ui.cls(css.equals("tailwind") ? "space-y-6" : "") + ">\n" + indent(lwFlash(), 4)
                + indent(body, 4) + "</div>\n";
    }

    /** A Livewire modal: a button and a dialog shown while $open is true. */
    public String livewireModal(Map<String, Object> d) {
        mode = "modal";
        String body = body(d);
        mode = "page";
        return mark(d) + "<div>\n    <button type=\"button\"" + Ui.cls(ui.primary) + " wire:click=\"$set('open', true)\">"
                + text(Json.str(d, "trigger", "Open")) + "</button>\n\n    @if ($open)\n"
                + indent(overlay(text(Json.str(d, "title", "")), indent(lwFlash(), 0) + body, "$set('open', false)"), 8)
                + "    @endif\n</div>\n";
    }

    /** A dialog over the page (no JavaScript: Livewire shows it while a property is true). */
    private String overlay(String title, String inner, String close) {
        if (css.equals("bootstrap")) {
            return "<div class=\"modal d-block\" tabindex=\"-1\" style=\"background: rgba(0, 0, 0, .4)\">\n"
                    + "    <div class=\"modal-dialog modal-lg modal-dialog-scrollable\">\n        <div class=\"modal-content\">\n"
                    + "            <div class=\"modal-header\">\n                <h5 class=\"modal-title\">" + title + "</h5>\n"
                    + "                <button type=\"button\" class=\"btn-close\" aria-label=\"Close\" wire:click=\"" + close
                    + "\"></button>\n            </div>\n            <div class=\"modal-body\">\n" + indent(inner, 16)
                    + "            </div>\n        </div>\n    </div>\n</div>\n";
        }
        if (css.equals("tailwind")) {
            return "<div class=\"fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-black/40 p-4\">\n"
                    + "    <div class=\"mt-10 w-full max-w-2xl rounded-lg bg-white shadow-xl\">\n"
                    + "        <div class=\"flex items-center justify-between border-b border-gray-200 px-6 py-4\">\n"
                    + "            <h2 class=\"text-lg font-semibold text-gray-900\">" + title + "</h2>\n"
                    + "            <button type=\"button\" aria-label=\"Close\" class=\"text-2xl leading-none text-gray-400 "
                    + "hover:text-gray-600\" wire:click=\"" + close + "\">&times;</button>\n        </div>\n"
                    + "        <div class=\"space-y-4 px-6 py-4\">\n" + indent(inner, 12) + "        </div>\n    </div>\n</div>\n";
        }
        return "<div style=\"position: fixed; inset: 0; z-index: 50; display: flex; align-items: flex-start; justify-content: "
                + "center; padding: 2rem; overflow: auto; background: rgba(0, 0, 0, .4)\">\n"
                + "    <div style=\"width: 100%; max-width: 640px; background: #fff; border-radius: 8px; padding: 1rem\">\n"
                + "        <div style=\"display: flex; justify-content: space-between; align-items: center\">\n"
                + "            <h2>" + title + "</h2>\n            <button type=\"button\" aria-label=\"Close\" wire:click=\""
                + close + "\">&times;</button>\n        </div>\n" + indent(inner, 8) + "    </div>\n</div>\n";
    }

    /** A Livewire module: the list (live search, filters, sorting, pages) and the add / change dialog. */
    public String livewireModule(Map<String, Object> d) {
        design = d;
        data.clear();
        tabsScript = false;
        rowsScript = false;
        routeBase = Json.str(d, "name", "records");
        mode = "index";
        String one = one(d);
        Map<String, Object> l = Design.list(d);
        Map<String, Map<String, Object>> fields = fieldMap(d);
        List<String> cols = Design.names(l.get("columns"));
        boolean bs = css.equals("bootstrap");
        boolean tw = css.equals("tailwind");
        StringBuilder b = new StringBuilder("<div" + Ui.cls(ui.page) + ">\n");
        b.append(header(Json.str(d, "title", ""), "<button type=\"button\" wire:click=\"create\"" + Ui.cls(ui.primary) + ">New "
                + text(one) + "</button>\n"));
        b.append(indent(lwFlash(), 4)).append("\n");
        List<String> search = Design.names(l.get("search"));
        List<String> filters = Design.names(l.get("filters"));
        if (!search.isEmpty() || !filters.isEmpty()) {
            b.append("    <div").append(Ui.cls(bs ? "row g-2 mb-3" : tw ? "flex flex-wrap gap-3" : "")).append(">\n");
            String wrap = bs ? "col-auto" : "";
            if (!search.isEmpty()) {
                b.append("        <div").append(Ui.cls(wrap)).append(">\n            <input type=\"search\" ").append(wlive())
                        .append("=\"search\" placeholder=\"Search\" aria-label=\"Search\"")
                        .append(Ui.cls(bs ? "form-control" : ui.input.replace("mt-1 ", ""))).append(">\n        </div>\n");
            }
            for (String fn : filters) {
                Map<String, Object> f = fields.get(fn);
                if (f == null) {
                    continue;
                }
                String label = text(Json.str(f, "label", fn));
                b.append("        <div").append(Ui.cls(wrap)).append(">\n            <select ").append(wsel()).append("=\"filters.")
                        .append(fn).append("\" aria-label=\"").append(label).append("\"")
                        .append(Ui.cls(bs ? "form-select" : ui.select.replace("mt-1 ", ""))).append(">\n")
                        .append("                <option value=\"\">").append(label).append(": all</option>\n");
                String t = Design.type(f);
                if (t.equals("checkbox") || t.equals("toggle")) {
                    b.append("                <option value=\"1\">Yes</option>\n                <option value=\"0\">No</option>\n");
                } else if (Design.source(f) != null) {
                    Map<String, Object> src = Design.source(f);
                    String var = optionsVar(src);
                    b.append("                @foreach ($").append(var).append(" as $value => $text)\n")
                            .append("                    <option value=\"{{ $value }}\">{{ $text }}</option>\n")
                            .append("                @endforeach\n");
                } else {
                    for (Map<String, Object> o : Design.options(f)) {
                        b.append("                <option value=\"").append(attr(Json.str(o, "value", ""))).append("\">")
                                .append(text(Json.str(o, "label", ""))).append("</option>\n");
                    }
                }
                b.append("            </select>\n        </div>\n");
            }
            b.append("    </div>\n\n");
        }
        b.append("    <div").append(Ui.cls(ui.tableWrap)).append(">\n        <table").append(Ui.cls(ui.table)).append(">\n")
                .append("            <thead>\n                <tr>\n");
        for (String c : cols) {
            Map<String, Object> f = fields.get(c);
            String label = text(f == null ? Inflector.label(c) : Json.str(f, "label", c));
            b.append("                    <th").append(Ui.cls(ui.th)).append(">\n                        <button type=\"button\" "
                    + "wire:click=\"sortBy('").append(c).append("')\"").append(Ui.cls(bs ? "btn btn-link p-0 text-reset "
                    + "text-decoration-none fw-semibold" : tw ? "font-medium text-gray-600 hover:text-gray-900" : ""))
                    .append(">").append(label).append(" @if ($sortField === '").append(c)
                    .append("'){{ $sortDir === 'asc' ? '\u2191' : '\u2193' }}@endif</button>\n                    </th>\n");
        }
        b.append("                    <th").append(Ui.cls(ui.th)).append("></th>\n                </tr>\n            </thead>\n")
                .append("            <tbody>\n                @forelse ($records as $record)\n")
                .append("                    <tr wire:key=\"row-{{ $record->getKey() }}\">\n");
        for (String c : cols) {
            Map<String, Object> f = fields.get(c);
            b.append("                        <td").append(Ui.cls(ui.td)).append(">").append(f == null ? "{{ $record->" + c
                    + " }}" : display(f)).append("</td>\n");
        }
        b.append("                        <td").append(Ui.cls(ui.actions)).append(">\n")
                .append("                            <button type=\"button\" wire:click=\"edit('{{ $record->getKey() }}')\"")
                .append(Ui.cls(bs ? "btn btn-sm btn-outline-primary" : ui.link)).append(">Edit</button>\n")
                .append("                            <button type=\"button\" wire:click=\"delete('{{ $record->getKey() }}')\" ")
                .append(confirm("Delete this record?")).append(Ui.cls(bs ? "btn btn-sm btn-outline-danger" : ui.danger))
                .append(">Delete</button>\n                        </td>\n                    </tr>\n")
                .append("                @empty\n                    <tr>\n                        <td colspan=\"").append(cols.size() + 1)
                .append("\"").append(Ui.cls((ui.td + " " + ui.muted).strip())).append(">No records yet.</td>\n")
                .append("                    </tr>\n                @endforelse\n            </tbody>\n        </table>\n    </div>\n\n")
                .append("    {{ $records->links() }}\n");
        Map<String, String[]> listData = new LinkedHashMap<>(data);
        mode = "edit";
        String form = nodes(Design.children(d));
        data.putAll(listData);
        mode = "page";
        b.append("\n    @if ($showForm)\n").append(indent(overlay("{{ $editingId ? 'Edit " + php(one) + "' : 'New " + php(one)
                + "' }}", form, "cancel"), 8)).append("    @endif\n</div>\n");
        return mark(d) + b;
    }

    private String lwField(Map<String, Object> f) {
        String t = Design.type(f);
        String name = Json.str(f, "name", "field");
        String key = t.equals("file") ? upload(name) : "form." + name;
        String label = text(Json.str(f, "label", name));
        boolean req = Json.bool(f, "required", false);
        boolean bs = css.equals("bootstrap");
        String star = req ? (css.equals("tailwind") ? " <span class=\"text-red-600\">*</span>" : bs
                ? " <span class=\"text-danger\">*</span>" : " *") : "";
        String help = Json.str(f, "help", "").strip();
        String helpLine = help.isEmpty() ? "" : "    <p" + Ui.cls(bs ? "form-text" : css.equals("tailwind")
                ? "mt-1 text-sm text-gray-500" : "") + ">" + text(help) + "</p>\n";
        String error = "    @error('" + key + "')\n        <p" + Ui.cls(bs ? "invalid-feedback d-block" : ui.error)
                + ">{{ $message }}</p>\n    @enderror\n";
        String model = " " + wm() + "=\"" + key + "\"";
        String attrs = extra(f, t);
        String open = "<div" + Ui.cls(bs ? "mb-3" : "") + ">\n";
        String labelTag = "    <label for=\"" + name + "\"" + Ui.cls(ui.label) + ">" + label + star + "</label>\n";
        switch (t) {
            case "hidden":
                return "<input type=\"hidden\"" + model + ">\n";
            case "textarea": case "notes":
                return open + labelTag + "    <textarea id=\"" + name + "\" rows=\"" + Json.num(f, "rows", 3) + "\""
                        + ui.inputClass(ui.textarea, key) + model + attrs + "></textarea>\n" + error + helpLine + "</div>\n";
            case "select": case "multiselect": {
                boolean many = t.equals("multiselect");
                StringBuilder b = new StringBuilder(open + labelTag);
                b.append("    <select id=\"").append(name).append("\"").append(ui.inputClass(bs ? "form-select" : ui.select, key))
                        .append(model).append(many ? " multiple" : "").append(">\n");
                if (!many) {
                    String ph = Json.str(f, "placeholder", "");
                    b.append("        <option value=\"\">").append(text(ph.isBlank() ? "Choose..." : ph)).append("</option>\n");
                }
                b.append(lwOptions(f, "        "));
                return b.append("    </select>\n").append(error).append(helpLine).append("</div>\n").toString();
            }
            case "checkbox": case "toggle": {
                String row = bs ? (t.equals("toggle") ? "form-check form-switch mb-3" : "form-check mb-3") : ui.checkRow;
                return "<div" + Ui.cls(row) + ">\n    <input type=\"checkbox\" id=\"" + name + "\""
                        + ui.inputClass(bs ? "form-check-input" : ui.checkbox, key) + (t.equals("toggle") ? " role=\"switch\"" : "")
                        + model + ">\n    <label for=\"" + name + "\"" + Ui.cls(bs ? "form-check-label" : ui.label) + ">" + label
                        + star + "</label>\n" + error + helpLine + "</div>\n";
            }
            case "checkboxes": case "radio": {
                boolean radio = t.equals("radio");
                StringBuilder b = new StringBuilder(open);
                b.append("    <div").append(Ui.cls(ui.label)).append(">").append(label).append(star).append("</div>\n");
                Map<String, Object> src = Design.source(f);
                String row = bs ? "form-check" : ui.checkRow;
                String box = Ui.cls(bs ? "form-check-input" : ui.checkbox);
                if (src != null) {
                    String var = optionsVar(src);
                    b.append("    @foreach ($").append(var).append(" as $value => $text)\n        <div").append(Ui.cls(row))
                            .append(">\n            <input type=\"").append(radio ? "radio" : "checkbox").append("\" id=\"")
                            .append(name).append("_{{ $value }}\" value=\"{{ $value }}\"").append(box).append(model)
                            .append(">\n            <label for=\"").append(name).append("_{{ $value }}\">{{ $text }}</label>\n")
                            .append("        </div>\n    @endforeach\n");
                } else {
                    for (Map<String, Object> o : Design.options(f)) {
                        String v = Json.str(o, "value", "");
                        String id = name + "_" + Design.slug(v, "_");
                        b.append("    <div").append(Ui.cls(row)).append(">\n        <input type=\"").append(radio ? "radio"
                                : "checkbox").append("\" id=\"").append(id).append("\" value=\"").append(attr(v)).append("\"")
                                .append(box).append(model).append(">\n        <label for=\"").append(id).append("\">")
                                .append(text(Json.str(o, "label", v))).append("</label>\n    </div>\n");
                    }
                }
                return b.append(error).append(helpLine).append("</div>\n").toString();
            }
            case "file": {
                boolean multiple = Json.bool(f, "multiple", false);
                String accept = Json.str(f, "accept", "").strip();
                return open + labelTag + "    <input type=\"file\" id=\"" + name + "\"" + ui.inputClass(ui.input, key)
                        + " wire:model=\"" + key + "\"" + (multiple ? " multiple" : "") + (accept.isEmpty() ? "" : " accept=\""
                        + attr(accept) + "\"") + ">\n    <div wire:loading wire:target=\"" + key + "\"" + Ui.cls(ui.muted)
                        + ">Uploading...</div>\n" + error + helpLine + "</div>\n";
            }
            default: {
                String type = t.equals("datetime") ? "datetime-local" : t;
                String cls = t.equals("color") && bs ? "form-control form-control-color" : ui.input;
                return open + labelTag + "    <input type=\"" + type + "\" id=\"" + name + "\"" + ui.inputClass(cls, key)
                        + model + attrs + ">\n" + error + helpLine + "</div>\n";
            }
        }
    }

    private String lwOptions(Map<String, Object> f, String pad) {
        Map<String, Object> src = Design.source(f);
        if (src != null) {
            String var = optionsVar(src);
            String item = Json.str(src, "item", "");
            String value = item.isEmpty() ? "$value" : "$" + item + "->" + Json.str(src, "value", "id");
            String label = item.isEmpty() ? "$text" : "$" + item + "->" + Json.str(src, "label", "name");
            return pad + "@foreach ($" + var + " as " + (item.isEmpty() ? "$value => $text" : "$" + item) + ")\n" + pad
                    + "    <option value=\"{{ " + value + " }}\">{{ " + label + " }}</option>\n" + pad + "@endforeach\n";
        }
        StringBuilder b = new StringBuilder();
        for (Map<String, Object> o : Design.options(f)) {
            String v = Json.str(o, "value", "");
            b.append(pad).append("<option value=\"").append(attr(v)).append("\">").append(text(Json.str(o, "label", v)))
                    .append("</option>\n");
        }
        return b.toString();
    }

    private String lwRepeater(Map<String, Object> n) {
        String name = Json.str(n, "name", "lines");
        boolean bs = css.equals("bootstrap");
        List<Map<String, Object>> cols = Design.children(n);
        StringBuilder b = new StringBuilder("<div" + Ui.cls(bs ? "mb-3" : "") + ">\n");
        b.append("    <div").append(Ui.cls(ui.label)).append(">").append(text(Json.str(n, "label", name))).append("</div>\n")
                .append("    <div").append(Ui.cls(ui.tableWrap)).append(">\n        <table").append(Ui.cls(ui.table)).append(">\n")
                .append("            <thead>\n                <tr>\n");
        for (Map<String, Object> c : cols) {
            if (!Design.type(c).equals("hidden")) {
                b.append("                    <th").append(Ui.cls(ui.th)).append(">").append(text(Json.str(c, "label", "")))
                        .append("</th>\n");
            }
        }
        b.append("                    <th").append(Ui.cls(ui.th)).append("></th>\n                </tr>\n            </thead>\n")
                .append("            <tbody>\n                @foreach ($form['").append(name).append("'] ?? [] as $i => $line)\n")
                .append("                    <tr wire:key=\"").append(name).append("-{{ $i }}\">\n");
        for (Map<String, Object> c : cols) {
            String t = Design.type(c);
            if (t.equals("hidden")) {
                continue;
            }
            String cn = Json.str(c, "name", "");
            String key = "form." + name + ".{{ $i }}." + cn;
            String model = " " + wm() + "=\"" + key + "\"";
            String input = bs ? (t.equals("select") ? "form-select form-select-sm" : "form-control form-control-sm") : ui.input;
            String cell;
            switch (t) {
                case "textarea":
                    cell = "<textarea rows=\"2\"" + Ui.cls(input) + model + "></textarea>";
                    break;
                case "checkbox": case "toggle":
                    cell = "<input type=\"checkbox\"" + Ui.cls(bs ? "form-check-input" : ui.checkbox) + model + ">";
                    break;
                case "select":
                    cell = "<select" + Ui.cls(input) + model + ">\n    <option value=\"\"></option>\n" + lwOptions(c, "    ")
                            + "</select>";
                    break;
                default:
                    cell = "<input type=\"" + (t.equals("datetime") ? "datetime-local" : t) + "\"" + Ui.cls(input) + model
                            + extra(c, t) + ">";
            }
            b.append("                        <td").append(Ui.cls(ui.td)).append(">\n").append(indent(cell, 28))
                    .append("                            @error('form.").append(name).append(".' . $i . '.").append(cn)
                    .append("')\n                                <p").append(Ui.cls(bs ? "invalid-feedback d-block" : ui.error))
                    .append(">{{ $message }}</p>\n                            @enderror\n                        </td>\n");
        }
        b.append("                        <td").append(Ui.cls(ui.td)).append(">\n                            <button type=\"button\" "
                + "wire:click=\"removeLine('").append(name).append("', {{ $i }})\"").append(Ui.cls(bs
                ? "btn btn-sm btn-outline-danger" : ui.danger)).append(">Remove</button>\n                        </td>\n")
                .append("                    </tr>\n                @endforeach\n            </tbody>\n        </table>\n    </div>\n")
                .append("    <button type=\"button\" wire:click=\"addLine('").append(name).append("')\"")
                .append(Ui.cls(bs ? "btn btn-sm btn-outline-primary" : ui.secondary)).append(">Add a line</button>\n")
                .append("    @error('form.").append(name).append("')\n        <p").append(Ui.cls(bs ? "invalid-feedback d-block"
                : ui.error)).append(">{{ $message }}</p>\n    @enderror\n</div>\n");
        return b.toString();
    }

    /** Tabs with Alpine (it comes with Livewire 3): they survive Livewire's updates. */
    private String lwTabs(Map<String, Object> n) {
        List<Map<String, Object>> tabs = Design.children(n);
        boolean bs = css.equals("bootstrap");
        boolean tw = css.equals("tailwind");
        StringBuilder b = new StringBuilder("<div x-data=\"{ tab: 0 }\">\n    <div" + Ui.cls(bs ? "nav nav-tabs mb-3" : tw
                ? "flex gap-2 border-b border-gray-200" : "") + " role=\"tablist\">\n");
        for (int k = 0; k < tabs.size(); k++) {
            b.append("        <button type=\"button\" role=\"tab\" @click=\"tab = ").append(k).append("\"")
                    .append(Ui.cls(bs ? "nav-link" : tw ? "-mb-px border-b-2 px-4 py-2 text-sm font-medium" : ""))
                    .append(" :class=\"").append(bs ? "{ 'active': tab === " + k + " }" : tw ? "tab === " + k
                    + " ? 'border-indigo-600 text-indigo-600' : 'border-transparent text-gray-600'" : "{}").append("\">")
                    .append(text(Json.str(tabs.get(k), "title", "Tab " + (k + 1)))).append("</button>\n");
        }
        b.append("    </div>\n");
        for (int k = 0; k < tabs.size(); k++) {
            b.append("    <div role=\"tabpanel\" x-show=\"tab === ").append(k).append("\"").append(Ui.cls(tw ? "space-y-4 pt-4" : ""))
                    .append(">\n").append(indent(nodes(Design.children(tabs.get(k))), 8)).append("    </div>\n");
        }
        return b.append("</div>\n").toString();
    }

    /** The tag that shows a modal in any page: components.customer-form -> &lt;x-customer-form /&gt;. */
    public static String modalTag(Map<String, Object> d) {
        return "<x-" + Json.str(d, "view", "components.form").replaceFirst("^components\\.", "") + " />";
    }

    /** The page's parts, without the layout. */
    public String body(Map<String, Object> d) {
        design = d;
        data.clear();
        tabsScript = false;
        rowsScript = false;
        routeBase = Json.str(d, "name", "page");
        return nodes(Design.children(d));
    }

    /** The code one part writes in design d (a part of a module is written as on its edit page). */
    public String partCode(Map<String, Object> d, Map<String, Object> n) {
        prepare(d);
        String t = Design.type(n);
        if (t.equals("button") || t.equals("submit")) {
            return (aire(n) ? aireButton(n) : withAttrs(button(n), n, "button")) + "\n";
        }
        return node(n);
    }

    /** The code of a list of parts (what is inside a column, a tab or an included file). */
    public String partsCode(Map<String, Object> d, List<Map<String, Object>> list) {
        prepare(d);
        return nodes(list);
    }

    private void prepare(Map<String, Object> d) {
        design = d;
        data.clear();
        tabsScript = false;
        rowsScript = false;
        routeBase = Json.str(d, "name", "page");
        String k = Design.kind(d);
        mode = k.equals("module") ? "edit" : k.equals("modal") ? "modal" : "page";
    }

    // ---------------------------------------------------------------- parts

    private String nodes(List<Map<String, Object>> list) {
        StringBuilder b = new StringBuilder();
        List<Map<String, Object>> buttons = new ArrayList<>();
        for (Map<String, Object> n : list) {
            String t = Design.type(n);
            if (t.equals("button") || t.equals("submit")) {
                buttons.add(n);
                continue;
            }
            flushButtons(b, buttons);
            b.append(node(n));
        }
        flushButtons(b, buttons);
        return b.toString();
    }

    private void flushButtons(StringBuilder b, List<Map<String, Object>> buttons) {
        if (buttons.isEmpty()) {
            return;
        }
        b.append("<div").append(Ui.cls(css.equals("bootstrap") ? "d-flex gap-2 mt-3" : ui.buttons)).append(">\n");
        for (Map<String, Object> n : buttons) {
            b.append("    ").append(aire(n) ? aireButton(n) : withAttrs(button(n), n, "button")).append("\n");
        }
        b.append("</div>\n");
        buttons.clear();
    }

    private String node(Map<String, Object> n) {
        String t = Design.type(n);
        if (lw > 0) {
            if (Design.FIELDS.contains(t)) {
                return lwField(n);
            }
            switch (t) {
                case "form": return "<form " + wsubmit() + "=\"save\"" + Ui.cls(css.equals("tailwind") ? "space-y-6" : "")
                        + ">\n" + indent(nodes(Design.children(n)), 4) + "</form>\n";
                case Design.REPEATER: return lwRepeater(n);
                case "tabs": return lwTabs(n);
                default:
            }
        }
        if (aire(n)) {
            return t.equals("form") ? aireForm(n) : aireField(n);
        }
        if (Design.FIELDS.contains(t)) {
            return withAttrs(field(n), n, "field");
        }
        switch (t) {
            case "form": return withAttrs(form(n), n, "form");
            case "card": return card(n);
            case "row": return row(n);
            case "tabs": return tabs(n);
            case "col": case "tab": return nodes(Design.children(n));
            case "heading": {
                int level = Json.num(n, "level", 2);
                String c = css.equals("tailwind") ? (level == 1 ? "text-2xl font-semibold text-gray-900" : level == 2
                        ? "text-xl font-semibold text-gray-900" : level == 3
                        ? "text-lg font-semibold text-gray-900" : "font-semibold text-gray-900")
                        : css.equals("bootstrap") ? (level == 1 ? "h3 mb-3" : level == 2 ? "h4 mt-3" : level == 3 ? "h5 mt-3"
                        : "h6 mt-3") : "";
                String icon = Json.str(n, "icon", "");
                return withAttrs("<h" + level + Ui.cls(c) + ">" + (icon.isEmpty() ? "" : icon + " ") + text(Json.str(n, "text", ""))
                        + "</h" + level + ">\n", n, "h" + level);
            }
            case "paragraph":
                return "<p" + Ui.cls(css.equals("tailwind") ? "text-sm text-gray-600" : css.equals("bootstrap")
                        ? "text-muted" : "") + ">" + text(Json.str(n, "text", "")).replace("\n", "<br>\n") + "</p>\n";
            case "divider":
                return "<hr" + Ui.cls(css.equals("tailwind") ? "border-gray-200" : "") + ">\n";
            case "alert":
                return "<div" + Ui.cls(alertClass(Json.str(n, "style", "info"))) + " role=\"alert\">"
                        + text(Json.str(n, "text", "")) + "</div>\n";
            case "table": return table(n);
            case "box": return box(n);
            case "include": return Json.str(n, "directive", "@include('" + Json.str(n, "view", "") + "')") + "\n";
            case "tabnav": {
                for (Map<String, Object> x : Design.all(design)) {
                    if (Design.type(x).equals("tabs") && Json.str(x, "id", "").equals(Json.str(n, "for", ""))) {
                        return tabNav(x);
                    }
                }
                return "";
            }
            case "html": return Json.str(n, "html", "").stripTrailing() + "\n";
            case Design.REPEATER: return repeater(n);
            default: return "";
        }
    }

    private String form(Map<String, Object> n) {
        boolean files = Design.fields(n).stream().anyMatch(f -> Design.type(f).equals("file"));
        String action;
        String method = Json.str(n, "method", "").strip().toUpperCase(Locale.ROOT);
        switch (mode) {
            case "create": case "modal":
                action = "{{ route('" + routeBase + ".store') }}";
                break;
            case "edit":
                action = "{{ route('" + routeBase + ".update', $record) }}";
                method = "PUT";
                break;
            default: {
                String given = Json.str(n, "action", "").strip();
                action = given.isEmpty() ? "{{ route('" + routeBase + "." + Design.handler(design, n) + "') }}"
                        : given.contains("{{") ? given : attr(given);
            }
        }
        boolean spoof = method.equals("PUT") || method.equals("PATCH") || method.equals("DELETE");
        return "<form method=\"POST\" action=\"" + action + "\"" + (files ? " enctype=\"multipart/form-data\"" : "")
                + Ui.cls(css.equals("tailwind") ? "space-y-6" : "") + ">\n    @csrf\n"
                + (spoof ? "    @method('" + method + "')\n" : "") + "\n"
                + indent(nodes(Design.children(n)), 4) + "</form>\n";
    }

    // ---------------------------------------------------------------- values

    private boolean record() {
        return mode.equals("create") || mode.equals("edit");
    }

    /** The value of a field: old input, then the record (module pages), then the default. */
    private String valueExpr(Map<String, Object> f, String name, String def) {
        String given = Json.str(f, "value_expr", "").strip();
        if (!given.isEmpty()) {
            return given;
        }
        String d = def.isEmpty() ? "" : "'" + php(def) + "'";
        if (record()) {
            return "old('" + name + "', $record->" + name + " ?? " + (d.isEmpty() ? "''" : d) + ")";
        }
        return "old('" + name + "'" + (d.isEmpty() ? "" : ", " + d) + ")";
    }

    private String listExpr(String name) {
        return record() ? "(array) old('" + name + "', $record->" + name + " ?? [])" : "(array) old('" + name + "', [])";
    }

    private String boolExpr(Map<String, Object> f, String name, boolean on) {
        String given = Json.str(f, "checked_expr", "").strip();
        if (!given.isEmpty()) {
            return given;
        }
        return "old('" + name + "', " + (record() ? "$record->" + name + " ?? " : "") + (on ? "true" : "false") + ")";
    }

    private void scripts(StringBuilder b) {
        if (tabsScript) {
            b.append("\n").append(TABS_SCRIPT);
        }
        if (rowsScript) {
            b.append("\n").append(ROWS_SCRIPT);
        }
    }

    // ---------------------------------------------------------------- line items

    private String repeater(Map<String, Object> n) {
        rowsScript = true;
        String name = Json.str(n, "name", "lines");
        String label = text(Json.str(n, "label", name));
        int min = Json.num(n, "min_rows", 1);
        int max = Json.num(n, "max_rows", 50);
        List<Map<String, Object>> cols = Design.children(n);
        boolean bs = css.equals("bootstrap");
        StringBuilder b = new StringBuilder();
        b.append("<div").append(Ui.cls(bs ? "mb-3" : "")).append(" data-jr-rows data-jr-max=\"").append(max).append("\">\n");
        b.append("    <div").append(Ui.cls(ui.label)).append(">").append(label)
                .append(Json.bool(n, "required", false) ? (bs ? " <span class=\"text-danger\">*</span>" : " *") : "")
                .append("</div>\n");
        b.append("    <div").append(Ui.cls(ui.tableWrap)).append(">\n        <table").append(Ui.cls(ui.table)).append(">\n")
                .append("            <thead>\n                <tr>\n");
        for (Map<String, Object> c : cols) {
            if (!Design.type(c).equals("hidden")) {
                b.append("                    <th").append(Ui.cls(ui.th)).append(">").append(text(Json.str(c, "label", "")))
                        .append("</th>\n");
            }
        }
        b.append("                    <th").append(Ui.cls(ui.th)).append("></th>\n                </tr>\n            </thead>\n")
                .append("            <tbody data-jr-body>\n");
        String rows = record() ? "old('" + name + "', isset($record) ? collect($record->" + name + ")->toArray() : [])"
                : "old('" + name + "', [])";
        b.append("                @php($jrRows = array_pad(array_values((array) ").append(rows).append("), ").append(min)
                .append(", []))\n");
        b.append("                @foreach ($jrRows as $i => $row)\n");
        b.append(indent(rowHtml(name, cols, "{{ $i }}", true), 20));
        b.append("                @endforeach\n            </tbody>\n        </table>\n    </div>\n");
        b.append("    <template data-jr-template>\n").append(indent(rowHtml(name, cols, "__INDEX__", false), 8))
                .append("    </template>\n");
        b.append("    <button type=\"button\" data-jr-add").append(Ui.cls(bs ? "btn btn-sm btn-outline-primary" : ui.secondary))
                .append(">Add a line</button>\n");
        b.append("    @error('").append(name).append("')\n        <p").append(Ui.cls(bs ? "invalid-feedback d-block" : ui.error))
                .append(">{{ $message }}</p>\n    @enderror\n</div>\n");
        return b.toString();
    }

    /** One line: an input per field and a Remove button; {@code idx} is the line's number in the names. */
    private String rowHtml(String rep, List<Map<String, Object>> cols, String idx, boolean values) {
        boolean bs = css.equals("bootstrap");
        StringBuilder b = new StringBuilder("<tr>\n");
        StringBuilder hidden = new StringBuilder();
        for (Map<String, Object> c : cols) {
            String t = Design.type(c);
            String n = Json.str(c, "name", "field");
            String nm = rep + "[" + idx + "][" + n + "]";
            String def = Json.str(c, "default", "");
            String val = values ? "{{ $row['" + n + "'] ?? '" + php(def) + "' }}" : attr(def);
            String req = Json.bool(c, "required", false) ? " required" : "";
            String input = css.equals("bootstrap") ? (t.equals("select") ? "form-select form-select-sm" : "form-control "
                    + "form-control-sm") : ui.input;
            String cell;
            switch (t) {
                case "hidden":
                    hidden.append("<input type=\"hidden\" name=\"").append(nm).append("\" value=\"").append(val).append("\">");
                    continue;
                case "textarea":
                    cell = "<textarea name=\"" + nm + "\" rows=\"2\"" + Ui.cls(input) + req + ">" + val + "</textarea>";
                    break;
                case "checkbox":
                case "toggle":
                    cell = "<input type=\"hidden\" name=\"" + nm + "\" value=\"0\">\n<input type=\"checkbox\" name=\"" + nm
                            + "\" value=\"1\"" + Ui.cls(bs ? "form-check-input" : ui.checkbox) + (values ? " "
                            + checked("!empty($row['" + n + "'])") : def.matches("(?i)1|true|yes|on") ? " checked" : "")
                            + ">";
                    break;
                case "select": {
                    StringBuilder o = new StringBuilder("<select name=\"" + nm + "\"" + Ui.cls(input) + req + ">\n"
                            + "    <option value=\"\"></option>\n");
                    Map<String, Object> src = Design.source(c);
                    String cur = values ? "($row['" + n + "'] ?? '" + php(def) + "')" : "'" + php(def) + "'";
                    if (src != null) {
                        String var = optionsVar(src);
                        o.append("    @foreach ($").append(var).append(" as $value => $text)\n        <option value=\"{{ $value }}\" ")
                                .append(selected("(string) " + cur + " === (string) $value")).append(">{{ $text }}</option>\n")
                                .append("    @endforeach\n");
                    } else {
                        for (Map<String, Object> op : Design.options(c)) {
                            String v = Json.str(op, "value", "");
                            o.append("    <option value=\"").append(attr(v)).append("\" ").append(selected(cur + " == '" + php(v)
                                    + "'")).append(">").append(text(Json.str(op, "label", v))).append("</option>\n");
                        }
                    }
                    cell = o.append("</select>").toString();
                    break;
                }
                default: {
                    String type = t.equals("datetime") ? "datetime-local" : t;
                    cell = "<input type=\"" + type + "\" name=\"" + nm + "\" value=\"" + val + "\"" + Ui.cls(input) + req
                            + extra(c, t) + ">";
                }
            }
            String err = values ? "\n@error(\"" + rep + ".$i." + n + "\")\n    <p" + Ui.cls(bs ? "invalid-feedback d-block"
                    : ui.error) + ">{{ $message }}</p>\n@enderror" : "";
            b.append("    <td").append(Ui.cls(ui.td)).append(">\n").append(indent(cell + err, 8)).append("    </td>\n");
        }
        b.append("    <td").append(Ui.cls(ui.td)).append(">\n");
        if (hidden.length() > 0) {
            b.append("        ").append(hidden).append("\n");
        }
        b.append("        <button type=\"button\" data-jr-remove").append(Ui.cls(bs ? "btn btn-sm btn-outline-danger"
                : ui.danger)).append(">Remove</button>\n    </td>\n</tr>\n");
        return b.toString();
    }

    private static final String ROWS_SCRIPT = "<script>\n"
            + "    document.querySelectorAll('[data-jr-rows]').forEach(function (box) {\n"
            + "        var body = box.querySelector('[data-jr-body]');\n"
            + "        var template = box.querySelector('[data-jr-template]');\n"
            + "        var max = parseInt(box.getAttribute('data-jr-max') || '500', 10);\n"
            + "        var next = Date.now();\n"
            + "        box.querySelector('[data-jr-add]').addEventListener('click', function () {\n"
            + "            if (body.children.length < max) {\n"
            + "                body.insertAdjacentHTML('beforeend', template.innerHTML.replace(/__INDEX__/g, String(next++)));\n"
            + "            }\n"
            + "        });\n"
            + "        box.addEventListener('click', function (e) {\n"
            + "            var remove = e.target.closest('[data-jr-remove]');\n"
            + "            if (remove) {\n"
            + "                remove.closest('tr').remove();\n"
            + "            }\n"
            + "        });\n"
            + "    });\n"
            + "</script>\n";

    private String card(Map<String, Object> n) {
        String title = Json.str(n, "title", "");
        if (css.equals("bootstrap")) {
            return "<div class=\"card mb-3\">\n" + (title.isEmpty() ? "" : "    <div class=\"card-header\">" + text(title)
                    + "</div>\n") + "    <div class=\"card-body\">\n" + indent(nodes(Design.children(n)), 8)
                    + "    </div>\n</div>\n";
        }
        boolean tw = css.equals("tailwind");
        return "<div" + Ui.cls(tw ? "space-y-4 rounded-lg border border-gray-200 bg-white p-6 shadow-sm" : "") + ">\n"
                + (title.isEmpty() ? "" : "    <h2" + Ui.cls(tw ? "text-lg font-semibold text-gray-900" : "") + ">"
                + text(title) + "</h2>\n") + indent(nodes(Design.children(n)), 4) + "</div>\n";
    }

    private String row(Map<String, Object> n) {
        boolean bs = css.equals("bootstrap");
        boolean tw = css.equals("tailwind");
        StringBuilder b = new StringBuilder("<div" + Ui.cls(bs ? "row" : tw ? "grid grid-cols-1 gap-4 md:grid-cols-12"
                : "") + (css.equals("plain") || css.isEmpty() ? " style=\"display:flex;gap:1rem;flex-wrap:wrap\"" : "")
                + ">\n");
        for (Map<String, Object> c : Design.children(n)) {
            int span = Json.num(c, "span", 6);
            String cc = bs ? "col-md-" + span : tw ? "md:col-span-" + span + " space-y-4" : "";
            b.append("    <div").append(Ui.cls(cc)).append(bs || tw ? "" : " style=\"flex:" + span + " 1 0\"")
                    .append(">\n").append(indent(nodes(Design.children(c)), 8)).append("    </div>\n");
        }
        return b.append("</div>\n").toString();
    }

    /** An element read from the page, as written, around its parts. */
    @SuppressWarnings("unchecked")
    private String box(Map<String, Object> n) {
        String tag = Json.str(n, "tag", "div");
        String open = withAttrs("<" + tag + ">", n, tag);
        return open + "\n" + indent(nodes(Design.children(n)), 4) + "</" + tag + ">\n";
    }

    /** Tabs read from a page keep its markup: its header element, link style, ids, icons and pane classes. */
    private static boolean pageTabs(Map<String, Object> n) {
        return n.containsKey("content_open") || n.containsKey("nav_open");
    }

    private static String paneId(Map<String, Object> tabs, Map<String, Object> tab) {
        String id = Json.str(tab, "pane_id", "");
        return id.isEmpty() ? Json.str(tabs, "id", "tabs") + "-" + Json.str(tab, "id", "tab") : id;
    }

    /** The tab header of a tabs part (also where it was, apart from the panes). */
    private String tabNav(Map<String, Object> n) {
        String open = Json.str(n, "nav_open", "<ul class=\"nav nav-tabs\" role=\"tablist\">");
        Matcher tm = Pattern.compile("^<([\\w\\-]+)").matcher(open);
        String tag = tm.find() ? tm.group(1) : "ul";
        String linkTag = Json.str(n, "link_tag", "a");
        String toggleAttr = Json.str(n, "toggle_attr", "data-bs-toggle");
        String toggle = Json.str(n, "toggle", "tab");
        String linkClass = Json.str(n, "link_class", "nav-link");
        String liClass = Json.str(n, "li_class", tag.equals("ul") || tag.equals("ol") ? "nav-item" : "");
        StringBuilder b = new StringBuilder(open).append("\n");
        List<Map<String, Object>> tabs = Design.children(n);
        for (int k = 0; k < tabs.size(); k++) {
            Map<String, Object> t = tabs.get(k);
            String pane = paneId(n, t);
            String linkId = Json.str(t, "link_id", pane + "-tab");
            String icon = Json.str(t, "icon", "");
            String link = "<" + linkTag + " class=\"" + (linkClass + (k == 0 ? " active" : "")).strip() + "\" id=\"" + linkId
                    + "\" " + toggleAttr + "=\"" + toggle + "\" " + (linkTag.equals("a") ? "href=\"#" + pane + "\""
                    : "type=\"button\" " + toggleAttr.replace("toggle", "target") + "=\"#" + pane + "\"") + ">"
                    + (icon.isEmpty() ? "" : "\n    " + icon + "\n    ") + text(Json.str(t, "title", "Tab " + (k + 1)))
                    + (icon.isEmpty() ? "" : "\n") + "</" + linkTag + ">";
            if (!Json.str(t, "nav_before", "").isEmpty()) {
                b.append(indent(Json.str(t, "nav_before", ""), 4));
            }
            if (liClass.isEmpty() && !(tag.equals("ul") || tag.equals("ol"))) {
                b.append(indent(link, 4));
            } else {
                b.append("    <li").append(Ui.cls(liClass)).append(">\n").append(indent(link, 8)).append("    </li>\n");
            }
            if (!Json.str(t, "nav_after", "").isEmpty()) {
                b.append(indent(Json.str(t, "nav_after", ""), 4));
            }
        }
        return b.append("</").append(tag).append(">\n").toString();
    }

    private String pagePanes(Map<String, Object> n) {
        String open = Json.str(n, "content_open", "<div class=\"tab-content\">");
        String paneClass = Json.str(n, "pane_class", "tab-pane fade");
        StringBuilder b = new StringBuilder(open).append("\n");
        List<Map<String, Object>> tabs = Design.children(n);
        for (int k = 0; k < tabs.size(); k++) {
            Map<String, Object> t = tabs.get(k);
            if (!Json.str(t, "pane_before", "").isEmpty()) {
                b.append(indent(Json.str(t, "pane_before", ""), 4));
            }
            b.append("    <div class=\"").append((paneClass + (k == 0 ? " show active" : "")).strip()).append("\" id=\"")
                    .append(paneId(n, t)).append("\">\n").append(indent(nodes(Design.children(t)), 8)).append("    </div>\n");
            if (!Json.str(t, "pane_after", "").isEmpty()) {
                b.append(indent(Json.str(t, "pane_after", ""), 4));
            }
        }
        return b.append("</div>\n").toString();
    }

    private String tabs(Map<String, Object> n) {
        if (pageTabs(n) && lw == 0) {
            return (Json.str(n, "nav", "").equals("separate") ? "" : tabNav(n)) + pagePanes(n);
        }
        List<Map<String, Object>> tabs = Design.children(n);
        String id = Json.str(n, "id", "tabs");
        StringBuilder b = new StringBuilder();
        if (css.equals("bootstrap")) {
            b.append("<ul class=\"nav nav-tabs\" role=\"tablist\">\n");
            for (int k = 0; k < tabs.size(); k++) {
                String tid = id + "-" + Json.str(tabs.get(k), "id", "t" + k);
                b.append("    <li class=\"nav-item\" role=\"presentation\">\n        <button class=\"nav-link")
                        .append(k == 0 ? " active" : "").append("\" type=\"button\" data-bs-toggle=\"tab\" data-bs-target=\"#")
                        .append(tid).append("\" role=\"tab\">").append(text(Json.str(tabs.get(k), "title", "Tab " + (k + 1))))
                        .append("</button>\n    </li>\n");
            }
            b.append("</ul>\n<div class=\"tab-content border border-top-0 p-3 mb-3\">\n");
            for (int k = 0; k < tabs.size(); k++) {
                String tid = id + "-" + Json.str(tabs.get(k), "id", "t" + k);
                b.append("    <div class=\"tab-pane fade").append(k == 0 ? " show active" : "").append("\" id=\"")
                        .append(tid).append("\" role=\"tabpanel\">\n").append(indent(nodes(Design.children(tabs.get(k))), 8))
                        .append("    </div>\n");
            }
            return b.append("</div>\n").toString();
        }
        tabsScript = true;
        boolean tw = css.equals("tailwind");
        b.append("<div data-jr-tabs>\n    <div").append(Ui.cls(tw ? "flex gap-2 border-b border-gray-200" : ""))
                .append(" role=\"tablist\">\n");
        for (int k = 0; k < tabs.size(); k++) {
            b.append("        <button type=\"button\" role=\"tab\" data-jr-tab=\"").append(k).append("\" aria-selected=\"")
                    .append(k == 0).append("\"").append(Ui.cls(tw ? "-mb-px border-b-2 border-transparent px-4 py-2 text-sm "
                    + "font-medium text-gray-600 aria-selected:border-indigo-600 aria-selected:text-indigo-600" : ""))
                    .append(">").append(text(Json.str(tabs.get(k), "title", "Tab " + (k + 1)))).append("</button>\n");
        }
        b.append("    </div>\n");
        for (int k = 0; k < tabs.size(); k++) {
            b.append("    <div role=\"tabpanel\" data-jr-pane=\"").append(k).append("\"").append(k == 0 ? "" : " hidden")
                    .append(Ui.cls(tw ? "space-y-4 pt-4" : "")).append(">\n")
                    .append(indent(nodes(Design.children(tabs.get(k))), 8)).append("    </div>\n");
        }
        return b.append("</div>\n").toString();
    }

    private static final String TABS_SCRIPT = "<script>\n"
            + "    document.querySelectorAll('[data-jr-tabs]').forEach(function (box) {\n"
            + "        box.querySelectorAll('[data-jr-tab]').forEach(function (tab) {\n"
            + "            tab.addEventListener('click', function () {\n"
            + "                box.querySelectorAll('[data-jr-tab]').forEach(function (t) {\n"
            + "                    t.setAttribute('aria-selected', t === tab ? 'true' : 'false');\n"
            + "                });\n"
            + "                box.querySelectorAll('[data-jr-pane]').forEach(function (pane) {\n"
            + "                    pane.hidden = pane.getAttribute('data-jr-pane') !== tab.getAttribute('data-jr-tab');\n"
            + "                });\n"
            + "            });\n"
            + "        });\n"
            + "    });\n"
            + "</script>\n";

    private String alertClass(String style) {
        if (css.equals("bootstrap")) {
            return "alert alert-" + style;
        }
        if (css.equals("tailwind")) {
            String c = style.equals("success") ? "green" : style.equals("warning") ? "yellow" : style.equals("danger")
                    ? "red" : "blue";
            return "rounded-md border border-" + c + "-200 bg-" + c + "-50 px-4 py-3 text-sm text-" + c + "-800";
        }
        return "";
    }

    private String buttonClass(String style) {
        switch (style) {
            case "primary": return ui.primary;
            case "danger": return css.equals("bootstrap") ? "btn btn-danger" : css.equals("tailwind")
                    ? "inline-flex items-center rounded-md bg-red-600 px-4 py-2 text-sm font-medium text-white "
                    + "hover:bg-red-500" : "";
            case "link": return css.equals("bootstrap") ? "btn btn-link" : ui.link;
            default: return ui.secondary;
        }
    }

    private String button(Map<String, Object> n) {
        String c = Ui.cls(buttonClass(Json.str(n, "style", "secondary")));
        String label = text(Json.str(n, "text", "Button"));
        if (Design.type(n).equals("submit")) {
            return "<button type=\"submit\"" + c + ">" + label + "</button>";
        }
        String action = Json.str(n, "action", "button");
        String route = Json.str(n, "route", "").strip();
        String href = Json.str(n, "href", "").strip();
        if (!route.isEmpty() && route.matches("[A-Za-z0-9_.\\-]+")) {
            return "<a href=\"{{ route('" + route + "') }}\"" + c + ">" + label + "</a>";
        }
        if (action.equals("link") || !href.isEmpty()) {
            String url = href.isEmpty() ? "#" : href.matches("(?i)https?://.*|#.*") ? attr(href)
                    : "{{ url('" + php(href) + "') }}";
            return "<a href=\"" + url + "\"" + c + ">" + label + "</a>";
        }
        return "<button type=\"" + (action.equals("reset") ? "reset" : "button") + "\"" + c + ">" + label + "</button>";
    }

    // ---------------------------------------------------------------- fields

    private String field(Map<String, Object> f) {
        String t = Design.type(f);
        String name = Json.str(f, "name", "field");
        String label = text(Json.str(f, "label", name));
        boolean req = Json.bool(f, "required", false);
        String star = req ? (css.equals("tailwind") ? " <span class=\"text-red-600\">*</span>" : css.equals("bootstrap")
                ? " <span class=\"text-danger\">*</span>" : " *") : "";
        String help = Json.str(f, "help", "").strip();
        String helpLine = help.isEmpty() ? "" : "    <p" + Ui.cls(css.equals("bootstrap") ? "form-text" : css.equals(
                "tailwind") ? "mt-1 text-sm text-gray-500" : "") + ">" + text(help) + "</p>\n";
        String error = "    @error('" + name + "')\n        <p" + Ui.cls(css.equals("bootstrap") ? "invalid-feedback d-block"
                : ui.error) + ">{{ $message }}</p>\n    @enderror\n";
        String def = Json.str(f, "default", "");
        String old = valueExpr(f, name, def);
        String attrs = (req ? " required" : "") + extra(f, t);
        String open = "<div" + Ui.cls(css.equals("bootstrap") ? "mb-3" : "") + ">\n";
        String labelTag = "    <label for=\"" + name + "\"" + Ui.cls(ui.label) + ">" + label + star + "</label>\n";
        switch (t) {
            case "hidden":
                return "<input type=\"hidden\" name=\"" + name + "\" value=\"{{ " + old + " }}\">\n";
            case "textarea":
            case "notes":
                return open + labelTag + "    <textarea id=\"" + name + "\" name=\"" + name + "\" rows=\""
                        + Json.num(f, "rows", 3) + "\"" + ui.inputClass(ui.textarea, name) + attrs + ">{{ " + old
                        + " }}</textarea>\n" + error + helpLine + "</div>\n";
            case "select":
            case "multiselect": {
                boolean many = t.equals("multiselect");
                StringBuilder b = new StringBuilder(open + labelTag);
                b.append("    <select id=\"").append(name).append("\" name=\"").append(name).append(many ? "[]" : "")
                        .append("\"").append(ui.inputClass(css.equals("bootstrap") ? "form-select" : ui.select, name))
                        .append(attrs).append(many ? " multiple" : "").append(">\n");
                if (!many) {
                    b.append("        <option value=\"\">").append(text(Json.str(f, "placeholder", "").isBlank()
                            ? "Choose..." : Json.str(f, "placeholder", ""))).append("</option>\n");
                }
                b.append(optionTags(f, name, def, many, "        "));
                return b.append("    </select>\n").append(error).append(helpLine).append("</div>\n").toString();
            }
            case "checkbox":
            case "toggle": {
                boolean on = def.matches("(?i)1|true|yes|on");
                String row = css.equals("bootstrap") ? (t.equals("toggle") ? "form-check form-switch mb-3" : "form-check mb-3")
                        : ui.checkRow;
                return "<div" + Ui.cls(row) + ">\n    <input type=\"hidden\" name=\"" + name + "\" value=\"0\">\n"
                        + "    <input type=\"checkbox\" id=\"" + name + "\" name=\"" + name + "\" value=\"1\""
                        + ui.inputClass(ui.checkbox, name) + (t.equals("toggle") ? " role=\"switch\"" : "")
                        + (req ? " required" : "") + " " + checked(boolExpr(f, name, on))
                        + ">\n    <label for=\"" + name + "\"" + Ui.cls(css.equals("bootstrap") ? "form-check-label"
                        : ui.label) + ">" + label + star + "</label>\n" + error + helpLine + "</div>\n";
            }
            case "checkboxes":
            case "radio": {
                boolean radio = t.equals("radio");
                StringBuilder b = new StringBuilder(open);
                b.append("    <div").append(Ui.cls(ui.label)).append(">").append(label).append(star).append("</div>\n");
                List<Map<String, Object>> opts = Design.options(f);
                Map<String, Object> src = Design.source(f);
                if (src != null) {
                    String var = optionsVar(src);
                    b.append("    @foreach ($").append(var).append(" as $value => $text)\n");
                    b.append(choice(radio, name, "{{ $value }}", "{{ $text }}", "'" + name + "_' . $value", radio
                            ? "(string) " + old + " === (string) $value" : "in_array($value, " + listExpr(name) + ")",
                            req && radio, "        "));
                    b.append("    @endforeach\n");
                } else {
                    for (Map<String, Object> o : opts) {
                        String v = Json.str(o, "value", "");
                        String cond = radio ? old + " == '" + php(v) + "'" : "in_array('" + php(v) + "', "
                                + listExpr(name) + ")";
                        b.append(choice(radio, name, attr(v), text(Json.str(o, "label", v)), null, cond, req && radio,
                                "    ").replace("@@ID@@", name + "_" + Design.slug(v, "_")));
                    }
                }
                return b.append(error).append(helpLine).append("</div>\n").toString();
            }
            case "file": {
                boolean multiple = Json.bool(f, "multiple", false);
                String accept = Json.str(f, "accept", "").strip();
                return open + labelTag + "    <input type=\"file\" id=\"" + name + "\" name=\"" + name + (multiple ? "[]"
                        : "") + "\"" + ui.inputClass(ui.input, name) + (req ? " required" : "") + (multiple ? " multiple"
                        : "") + (accept.isEmpty() ? "" : " accept=\"" + attr(accept) + "\"") + ">\n" + error + helpLine
                        + "</div>\n";
            }
            default: {
                String type = t.equals("datetime") ? "datetime-local" : t;
                String cls = t.equals("color") && css.equals("bootstrap") ? "form-control form-control-color" : ui.input;
                return open + labelTag + "    <input type=\"" + type + "\" id=\"" + name + "\" name=\"" + name
                        + "\" value=\"{{ " + old + " }}\"" + ui.inputClass(cls, name) + attrs + ">\n" + error + helpLine
                        + "</div>\n";
            }
        }
    }

    private String choice(boolean radio, String name, String value, String label, String idExpr, String cond,
            boolean req, String pad) {
        String id = idExpr == null ? "@@ID@@" : "{{ " + idExpr + " }}";
        String row = css.equals("bootstrap") ? "form-check" : ui.checkRow;
        return pad + "<div" + Ui.cls(row) + ">\n" + pad + "    <input type=\"" + (radio ? "radio" : "checkbox") + "\" id=\""
                + id + "\" name=\"" + name + (radio ? "" : "[]") + "\" value=\"" + value + "\"" + Ui.cls(ui.checkbox)
                + (req ? " required" : "") + " " + checked(cond) + ">\n" + pad + "    <label for=\"" + id + "\""
                + Ui.cls(css.equals("bootstrap") ? "form-check-label" : "") + ">" + label + "</label>\n" + pad + "</div>\n";
    }

    private String optionTags(Map<String, Object> f, String name, String def, boolean many, String pad) {
        Map<String, Object> src = Design.source(f);
        String old = valueExpr(f, name, def);
        if (src != null) {
            String var = optionsVar(src);
            String item = Json.str(src, "item", "");
            String value = item.isEmpty() ? "$value" : "$" + item + "->" + Json.str(src, "value", "id");
            String label = item.isEmpty() ? "$text" : "$" + item + "->" + Json.str(src, "label", "name");
            String cond = many ? "in_array(" + value + ", " + listExpr(name) + ")" : "(string) " + old
                    + " === (string) " + value;
            return pad + "@foreach ($" + var + " as " + (item.isEmpty() ? "$value => $text" : "$" + item) + ")\n" + pad
                    + "    <option value=\"{{ " + value + " }}\" " + selected(cond) + ">{{ " + label + " }}</option>\n" + pad
                    + "@endforeach\n";
        }
        StringBuilder b = new StringBuilder();
        for (Map<String, Object> o : Design.options(f)) {
            String v = Json.str(o, "value", "");
            String cond = many ? "in_array('" + php(v) + "', " + listExpr(name) + ")" : old + " == '" + php(v) + "'";
            b.append(pad).append("<option value=\"").append(attr(v)).append("\" ").append(selected(cond)).append(">")
                    .append(text(Json.str(o, "label", v))).append("</option>\n");
        }
        return b.toString();
    }

    /** The variable with the options of a model: Category -> $categoryOptions. */
    private String optionsVar(Map<String, Object> src) {
        if (!Json.str(src, "var", "").isEmpty()) {
            return Json.str(src, "var", ""); // the page's own variable (read from a hand-written page)
        }
        String model = Json.str(src, "model", "");
        String label = Json.str(src, "label", "name");
        String value = Json.str(src, "value", "id");
        String var = Inflector.camel(Inflector.snake(model)) + "Options";
        String expr = model + "::query()->orderBy('" + label + "')->pluck('" + label + "', '" + value + "')";
        String[] old = data.get(var);
        if (old != null && !old[0].equals(expr)) {
            var = Inflector.camel(Inflector.snake(model)) + Inflector.studly(label) + "Options";
        }
        data.put(var, new String[] {expr, model});
        return var;
    }

    private String table(Map<String, Object> n) {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> cols = (List<Map<String, Object>>) (List<?>) (n.get("columns") instanceof List
                ? n.get("columns") : List.of());
        String model = Json.str(n, "model", "");
        int perPage = Json.num(n, "per_page", 15);
        String title = Json.str(n, "title", "").strip();
        StringBuilder b = new StringBuilder();
        if (!title.isEmpty()) {
            b.append("<h2").append(Ui.cls(css.equals("tailwind") ? "text-lg font-semibold text-gray-900" : css.equals(
                    "bootstrap") ? "h5 mt-3" : "")).append(">").append(text(title)).append("</h2>\n");
        }
        b.append("<div").append(Ui.cls(ui.tableWrap)).append(">\n    <table").append(Ui.cls(ui.table)).append(">\n")
                .append("        <thead>\n            <tr>\n");
        for (Map<String, Object> c : cols) {
            b.append("                <th").append(Ui.cls(ui.th)).append(">").append(text(Json.str(c, "label", "")))
                    .append("</th>\n");
        }
        b.append("            </tr>\n        </thead>\n        <tbody>\n");
        int span = Math.max(1, cols.size());
        if (!model.isEmpty()) {
            String var = Inflector.camel(Inflector.snake(model)) + "Rows";
            for (int k = 2; data.containsKey(var); k++) {
                var = Inflector.camel(Inflector.snake(model)) + "Rows" + k;
            }
            data.put(var, new String[] {model + "::query()->" + (perPage > 0 ? "paginate(" + perPage + ")" : "get()"),
                model});
            b.append("            @forelse ($").append(var).append(" as $row)\n                <tr>\n");
            for (Map<String, Object> c : cols) {
                b.append("                    <td").append(Ui.cls(ui.td)).append(">{{ $row->")
                        .append(Json.str(c, "field", "id")).append(" }}</td>\n");
            }
            b.append("                </tr>\n            @empty\n                <tr>\n                    <td colspan=\"")
                    .append(span).append("\"").append(Ui.cls((ui.td + " " + ui.muted).strip())).append(">No records yet."
                    + "</td>\n                </tr>\n            @endforelse\n        </tbody>\n    </table>\n</div>\n");
            if (perPage > 0) {
                b.append("{{ $").append(var).append("->links(").append(ui.pagination).append(") }}\n");
            }
            return b.toString();
        }
        Object rows = n.get("rows");
        if (rows instanceof List) {
            for (Object r : (List<?>) rows) {
                b.append("            <tr>\n");
                List<?> cells = r instanceof List ? (List<?>) r : List.of(String.valueOf(r));
                for (int k = 0; k < span; k++) {
                    b.append("                <td").append(Ui.cls(ui.td)).append(">")
                            .append(k < cells.size() ? text(String.valueOf(cells.get(k))) : "").append("</td>\n");
                }
                b.append("            </tr>\n");
            }
        }
        return b.append("        </tbody>\n    </table>\n</div>\n").toString();
    }

    /** min, max, step, maxlength, placeholder, readonly. */
    private static String extra(Map<String, Object> f, String t) {
        StringBuilder b = new StringBuilder();
        for (String k : new String[] {"min", "max", "step"}) {
            String v = Json.str(f, k, "").strip();
            if (!v.isEmpty() && (t.equals("number") || t.startsWith("date") || t.equals("time")) && v.matches(
                    "[0-9.:\\-T]+")) {
                b.append(' ').append(k).append("=\"").append(v).append('"');
            }
        }
        int max = Json.num(f, "maxlength", 0);
        if (max > 0 && Set.of("text", "email", "password", "tel", "url", "textarea", "notes").contains(t)) {
            b.append(" maxlength=\"").append(max).append('"');
        }
        String ph = Json.str(f, "placeholder", "").strip();
        if (!ph.isEmpty() && !Design.CHOICE.contains(t)) {
            b.append(" placeholder=\"").append(attr(ph)).append('"');
        }
        if (Json.bool(f, "readonly", false)) {
            b.append(" readonly");
        }
        return b.toString();
    }

    private String selected(String cond) {
        return p.major == 0 || p.major >= 9 ? "@selected(" + cond + ")" : "{{ " + cond + " ? 'selected' : '' }}";
    }

    private String checked(String cond) {
        return p.major == 0 || p.major >= 9 ? "@checked(" + cond + ")" : "{{ " + cond + " ? 'checked' : '' }}";
    }

    // ---------------------------------------------------------------- escaping

    /** Text for the page: HTML escaped, and Blade's {{ and @directives kept as text. */
    static String text(String s) {
        return blade(s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"));
    }

    /** An attribute value. */
    static String attr(String s) {
        return blade(s.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;"));
    }

    private static String blade(String s) {
        return s.replace("{{", "@{{").replace("{!!", "@{!!").replaceAll("(?<![\\w@])@(?=[A-Za-z])", "@@");
    }

    /** Inside a PHP single-quoted string. */
    static String php(String s) {
        return s.replace("\\", "\\\\").replace("'", "\\'");
    }

    static String indent(String text, int n) {
        String pad = " ".repeat(n);
        StringBuilder b = new StringBuilder();
        for (String l : text.split("\n", -1)) {
            b.append(l.isBlank() ? "" : pad + l).append('\n');
        }
        return b.toString().replaceAll("\\n+$", "\n");
    }

}
