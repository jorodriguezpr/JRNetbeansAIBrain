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
import net.microrepair.jrnetbeansaibrain.core.expert.Inflector;

/**
 * Laravel Aire (glhd/aire) forms: reading {@code {{ Aire::input('name', 'Label')->required() }}} calls and
 * {@code <x-aire::input name="name" label="Label" />} components into builder parts, and writing parts back as Aire.
 * Modifiers the builder does not model are kept word for word. No AI.
 */
public final class Aire {

    private Aire() {
    }

    /** One method call: its name and its arguments as PHP source. */
    public static final class Call {
        public final String name;
        public final List<String> args;

        Call(String name, List<String> args) {
            this.name = name;
            this.args = args;
        }

        String source() {
            return "->" + name + "(" + String.join(", ", args) + ")";
        }
    }

    /** {@code Aire::factory(args)->mod(args)->...}. */
    public static final class Chain {
        public String factory = "";
        public List<String> args = new ArrayList<>();
        public final List<Call> mods = new ArrayList<>();
    }

    /** True when the project uses Aire (glhd/aire in composer.json). */
    public static boolean installed(String composerJson) {
        return composerJson != null && composerJson.contains("\"glhd/aire\"");
    }

    // ---------------------------------------------------------------- reading PHP

    /** The chain of an expression such as {@code Aire::input('a', 'A')->required()}, or null. */
    public static Chain parse(String expr) {
        String s = expr.strip();
        Matcher m = Pattern.compile("^\\\\?Aire::([A-Za-z_]\\w*)\\s*\\(").matcher(s);
        if (!m.find()) {
            return null;
        }
        Chain c = new Chain();
        c.factory = m.group(1);
        int[] end = new int[1];
        List<String> args = args(s, m.end() - 1, end);
        if (args == null) {
            return null;
        }
        c.args = args;
        int i = end[0];
        while (true) {
            while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
                i++;
            }
            if (i >= s.length()) {
                return c;
            }
            if (!s.startsWith("->", i)) {
                return null;
            }
            i += 2;
            int k = i;
            while (k < s.length() && (Character.isLetterOrDigit(s.charAt(k)) || s.charAt(k) == '_')) {
                k++;
            }
            String name = s.substring(i, k);
            while (k < s.length() && Character.isWhitespace(s.charAt(k))) {
                k++;
            }
            if (name.isEmpty() || k >= s.length() || s.charAt(k) != '(') {
                return null;
            }
            List<String> a = args(s, k, end);
            if (a == null) {
                return null;
            }
            c.mods.add(new Call(name, a));
            i = end[0];
        }
    }

    /** The arguments of the call whose "(" is at {@code open}; {@code end[0]} gets the place after ")". */
    static List<String> args(String s, int open, int[] end) {
        int depth = 0;
        char quote = 0;
        int start = open + 1;
        List<String> out = new ArrayList<>();
        for (int k = open; k < s.length(); k++) {
            char c = s.charAt(k);
            if (quote != 0) {
                if (c == '\\') {
                    k++;
                } else if (c == quote) {
                    quote = 0;
                }
                continue;
            }
            if (c == '\'' || c == '"') {
                quote = c;
            } else if (c == '(' || c == '[' || c == '{') {
                depth++;
            } else if (c == ')' || c == ']' || c == '}') {
                depth--;
                if (depth == 0) {
                    String last = s.substring(start, k).strip();
                    if (!last.isEmpty() || !out.isEmpty()) {
                        out.add(last);
                    }
                    end[0] = k + 1;
                    return out;
                }
            } else if (c == ',' && depth == 1) {
                out.add(s.substring(start, k).strip());
                start = k + 1;
            }
        }
        return null;
    }

    /** A PHP string literal's value, or null when the argument is not a plain literal. */
    public static String str(String arg) {
        if (arg == null) {
            return null;
        }
        String a = arg.strip();
        if (a.length() >= 2 && a.startsWith("'") && a.endsWith("'") && !a.substring(1, a.length() - 1).matches(".*(?<!\\\\)'.*")) {
            return a.substring(1, a.length() - 1).replace("\\'", "'").replace("\\\\", "\\");
        }
        if (a.length() >= 2 && a.startsWith("\"") && a.endsWith("\"") && !a.contains("$")) {
            return a.substring(1, a.length() - 1).replace("\\\"", "\"").replace("\\\\", "\\");
        }
        if (a.matches("-?\\d+(\\.\\d+)?")) {
            return a;
        }
        return null;
    }

    /** {@code __('Name')} or {@code 'Name'}: the text; null otherwise. */
    static String text(String arg) {
        String t = str(arg);
        if (t != null) {
            return t;
        }
        Matcher m = Pattern.compile("^(?:__|trans)\\(\\s*('[^']*'|\"[^\"]*\")\\s*\\)$").matcher(arg == null ? "" : arg.strip());
        return m.find() ? str(m.group(1)) : null;
    }

    /** A literal PHP array of options (['a' => 'A'] or ['A', 'B']) as value -> label, or null. */
    static Map<String, String> array(String arg) {
        String a = arg == null ? "" : arg.strip();
        if (!(a.startsWith("[") && a.endsWith("]")) && !(a.startsWith("array(") && a.endsWith(")"))) {
            return null;
        }
        int[] end = new int[1];
        List<String> items = args(a.startsWith("[") ? "(" + a.substring(1, a.length() - 1) + ")" : a.substring(5), 0, end);
        if (items == null) {
            return null;
        }
        Map<String, String> out = new LinkedHashMap<>();
        for (String it : items) {
            if (it.isEmpty()) {
                continue;
            }
            int arrow = topArrow(it);
            if (arrow < 0) {
                String v = text(it);
                if (v == null) {
                    return null;
                }
                out.put(v, v);
            } else {
                String k = str(it.substring(0, arrow));
                String v = text(it.substring(arrow + 2));
                if (k == null || v == null) {
                    return null;
                }
                out.put(k, v);
            }
        }
        return out;
    }

    private static int topArrow(String s) {
        char quote = 0;
        for (int k = 0; k + 1 < s.length(); k++) {
            char c = s.charAt(k);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
            } else if (c == '\'' || c == '"') {
                quote = c;
            } else if (c == '=' && s.charAt(k + 1) == '>') {
                return k;
            }
        }
        return -1;
    }

    // ---------------------------------------------------------------- Aire -> parts

    private static final Map<String, String> TYPES = Map.ofEntries(Map.entry("input", "text"), Map.entry("email", "email"),
            Map.entry("password", "password"), Map.entry("number", "number"), Map.entry("tel", "tel"), Map.entry("url", "url"),
            Map.entry("date", "date"), Map.entry("time", "time"), Map.entry("dateTimeLocal", "datetime"),
            Map.entry("dateTime", "datetime"), Map.entry("color", "color"), Map.entry("file", "file"),
            Map.entry("hidden", "hidden"), Map.entry("textArea", "textarea"), Map.entry("textarea", "textarea"),
            Map.entry("select", "select"), Map.entry("checkbox", "checkbox"), Map.entry("checkboxGroup", "checkboxes"),
            Map.entry("radioGroup", "radio"), Map.entry("submit", "submit"), Map.entry("button", "button"));

    /** The part of an element call (null: keep it as Blade code). The form calls (open/close) are not elements. */
    public static Map<String, Object> part(Chain c) {
        String type = TYPES.get(c.factory);
        if (type == null) {
            return null;
        }
        Map<String, Object> f = new LinkedHashMap<>();
        Map<String, Object> attrs = new LinkedHashMap<>();
        List<String> extra = new ArrayList<>();
        f.put("aire", "facade");
        if (type.equals("submit") || type.equals("button")) {
            String label = c.args.isEmpty() ? (type.equals("submit") ? "Submit" : "Button") : text(c.args.get(0));
            if (label == null) {
                return null;
            }
            f.put("type", type);
            f.put("text", label);
            if (type.equals("submit")) {
                f.put("style", "primary");
            }
        } else {
            boolean choice = type.equals("select") || type.equals("checkboxes") || type.equals("radio");
            int at = choice ? 1 : 0;
            String name = c.args.size() > at ? str(c.args.get(at)) : null;
            if (name == null || !name.replace("[]", "").matches("[A-Za-z_][A-Za-z0-9_]*")) {
                return null;
            }
            f.put("type", type);
            f.put("name", name.replace("[]", ""));
            if (type.equals("hidden")) {
                if (c.args.size() > 1) {
                    String v = str(c.args.get(1));
                    if (v != null) {
                        f.put("default", v);
                    } else {
                        f.put("value_expr", c.args.get(1));
                    }
                }
            } else if (c.args.size() > at + 1) {
                String label = text(c.args.get(at + 1));
                if (label == null) {
                    return null;
                }
                f.put("label", label);
            }
            if (choice) {
                String opts = c.args.isEmpty() ? "[]" : c.args.get(0);
                Map<String, String> lit = array(opts);
                if (lit != null) {
                    List<Object> list = new ArrayList<>();
                    lit.forEach((v, l) -> list.add(Json.obj("value", v, "label", l)));
                    f.put("options", list);
                } else {
                    f.put("options", new ArrayList<>());
                    f.put("options_expr", opts);
                }
            }
        }
        for (Call m : c.mods) {
            String a0 = m.args.isEmpty() ? null : m.args.get(0);
            String v = str(a0);
            switch (m.name) {
                case "required":
                    if (m.args.isEmpty() || "true".equals(a0)) {
                        f.put("required", true);
                        continue;
                    }
                    break;
                case "placeholder": if (v != null) {
                        f.put("placeholder", v);
                        continue;
                    }
                    break;
                case "helpText": if (text(a0) != null) {
                        f.put("help", text(a0));
                        continue;
                    }
                    break;
                case "label": if (text(a0) != null) {
                        f.put("label", text(a0));
                        continue;
                    }
                    break;
                case "id": if (v != null) {
                        attrs.put("id", v);
                        continue;
                    }
                    break;
                case "addClass": if (v != null) {
                        String old = Json.str(attrs, "class", "");
                        attrs.put("class", (old + " " + v).strip());
                        continue;
                    }
                    break;
                case "type": if (v != null && TYPES.containsKey(v)) {
                        f.put("type", TYPES.get(v));
                        continue;
                    } else if (v != null && v.equals("text")) {
                        continue;
                    }
                    break;
                case "min": case "max": case "step": if (v != null) {
                        f.put(m.name, v);
                        continue;
                    }
                    break;
                case "maxLength": if (v != null && v.matches("\\d+")) {
                        f.put("maxlength", Integer.parseInt(v));
                        continue;
                    }
                    break;
                case "rows": if (v != null && v.matches("\\d+")) {
                        f.put("rows", Integer.parseInt(v));
                        if (Integer.parseInt(v) >= 5 && f.get("type").equals("textarea")) {
                            f.put("type", "notes");
                        }
                        continue;
                    }
                    break;
                case "readOnly":
                    if (m.args.isEmpty()) {
                        f.put("readonly", true);
                        continue;
                    }
                    break;
                case "multiple":
                    if (m.args.isEmpty()) {
                        if (f.get("type").equals("select")) {
                            f.put("type", "multiselect");
                        } else {
                            f.put("multiple", true);
                        }
                        continue;
                    }
                    break;
                case "defaultChecked":
                    if (m.args.isEmpty()) {
                        f.put("default", "true");
                        continue;
                    }
                    break;
                case "defaultValue":
                    if (v != null) {
                        f.put("default", v);
                    } else {
                        f.put("value_expr", "old('" + Json.str(f, "name", "") + "', " + a0 + ")");
                    }
                    continue;
                case "setAttribute":
                    if (m.args.size() == 2 && str(m.args.get(0)) != null) {
                        String av = str(m.args.get(1));
                        attrs.put(str(m.args.get(0)), av != null ? av : "{{ " + m.args.get(1) + " }}");
                        continue;
                    }
                    break;
                default:
            }
            extra.add(m.source());
        }
        if (!attrs.isEmpty()) {
            f.put("attrs", attrs);
        }
        if (!extra.isEmpty()) {
            f.put("aire_chain", String.join("", extra));
        }
        return f;
    }

    /** The form part of an Aire::open() chain (its children are added by the reader). */
    public static Map<String, Object> form(Chain c) {
        Map<String, Object> f = new LinkedHashMap<>();
        Map<String, Object> attrs = new LinkedHashMap<>();
        List<String> keep = new ArrayList<>();
        f.put("type", "form");
        f.put("aire", "facade");
        for (Call m : c.mods) {
            String v = str(m.args.isEmpty() ? null : m.args.get(0));
            if (m.name.equals("id") && v != null) {
                attrs.put("id", v);
            } else if (m.name.equals("addClass") && v != null) {
                attrs.put("class", (Json.str(attrs, "class", "") + " " + v).strip());
            } else if (m.name.equals("setAttribute") && m.args.size() == 2 && str(m.args.get(0)) != null
                    && str(m.args.get(1)) != null) {
                attrs.put(str(m.args.get(0)), str(m.args.get(1)));
            } else {
                keep.add(m.source());
            }
        }
        String args = String.join(", ", c.args);
        f.put("aire_open", (args.isEmpty() ? "" : "(" + args + ")") + String.join("", keep));
        if (!attrs.isEmpty()) {
            f.put("attrs", attrs);
        }
        return f;
    }

    /** A part from an {@code <x-aire::...>} component's attributes, or null. */
    public static Map<String, Object> component(String tag, Map<String, String> a) {
        String kind = tag.substring("x-aire::".length());
        String factory = kind.replace("-", "").toLowerCase(Locale.ROOT);
        Map<String, String> byLower = new LinkedHashMap<>();
        TYPES.keySet().forEach(k -> byLower.put(k.toLowerCase(Locale.ROOT), k));
        String type = byLower.containsKey(factory) ? TYPES.get(byLower.get(factory)) : null;
        if (type == null) {
            return null;
        }
        Map<String, Object> f = new LinkedHashMap<>();
        Map<String, Object> attrs = new LinkedHashMap<>();
        StringBuilder rest = new StringBuilder();
        f.put("type", type);
        f.put("aire", "component");
        for (Map.Entry<String, String> e : a.entrySet()) {
            String k = e.getKey();
            String v = e.getValue();
            switch (k) {
                case "name": f.put("name", v.replace("[]", "")); break;
                case "label": if (type.equals("submit") || type.equals("button")) {
                        f.put("text", v);
                    } else {
                        f.put("label", v);
                    }
                    break;
                case "required": f.put("required", true); break;
                case "placeholder": f.put("placeholder", v); break;
                case "help-text": f.put("help", v); break;
                case "id": case "class": attrs.put(k, v); break;
                case "rows": if (v.matches("\\d+")) {
                        f.put("rows", Integer.parseInt(v));
                    }
                    break;
                case "min": case "max": case "step": f.put(k, v); break;
                case ":options": f.put("options", new ArrayList<>()); f.put("options_expr", v); break;
                default:
                    rest.append(' ').append(k).append(v.isEmpty() && !k.startsWith(":") ? "" : "=\"" + v + "\"");
            }
        }
        if (!type.equals("submit") && !type.equals("button") && Json.str(f, "name", "").isEmpty()) {
            return null;
        }
        if (type.equals("submit") && !f.containsKey("text")) {
            f.put("text", "Submit");
        }
        if (!attrs.isEmpty()) {
            f.put("attrs", attrs);
        }
        if (rest.length() > 0) {
            f.put("aire_attrs", rest.toString().strip());
        }
        return f;
    }

    // ---------------------------------------------------------------- parts -> Aire

    static String q(String s) {
        return "'" + s.replace("\\", "\\\\").replace("'", "\\'") + "'";
    }

    private static final Map<String, String> FACTORY = Map.ofEntries(Map.entry("text", "input"), Map.entry("email", "email"),
            Map.entry("password", "password"), Map.entry("number", "number"), Map.entry("tel", "tel"), Map.entry("url", "url"),
            Map.entry("date", "date"), Map.entry("time", "time"), Map.entry("datetime", "dateTimeLocal"),
            Map.entry("color", "color"), Map.entry("file", "file"), Map.entry("hidden", "hidden"),
            Map.entry("textarea", "textArea"), Map.entry("notes", "textArea"), Map.entry("select", "select"),
            Map.entry("multiselect", "select"), Map.entry("checkbox", "checkbox"), Map.entry("toggle", "checkbox"),
            Map.entry("checkboxes", "checkboxGroup"), Map.entry("radio", "radioGroup"));

    /** Parts Aire can write. */
    public static boolean writes(String type) {
        return FACTORY.containsKey(type) || type.equals("submit") || type.equals("button");
    }

    /** {@code Aire::...} for a field (without the {{ }}); {@code options} is the PHP of the options when needed. */
    static String field(Map<String, Object> f, String options) {
        String t = Design.type(f);
        String name = Json.str(f, "name", "field");
        String label = Json.str(f, "label", "");
        StringBuilder b = new StringBuilder("Aire::").append(FACTORY.get(t)).append("(");
        if (t.equals("hidden")) {
            b.append(q(name));
            String def = Json.str(f, "default", "");
            if (!def.isEmpty()) {
                b.append(", ").append(q(def));
            }
        } else if (Design.CHOICE.contains(t)) {
            b.append(options).append(", ").append(q(name)).append(", ").append(q(label));
        } else {
            b.append(q(name)).append(", ").append(q(label));
        }
        b.append(")");
        if (t.equals("multiselect")) {
            b.append("->multiple()");
        }
        if (Json.bool(f, "required", false) && !t.equals("hidden")) {
            b.append("->required()");
        }
        String ph = Json.str(f, "placeholder", "");
        if (!ph.isEmpty() && !Design.CHOICE.contains(t) && !t.equals("checkbox") && !t.equals("toggle")) {
            b.append("->placeholder(").append(q(ph)).append(")");
        }
        String help = Json.str(f, "help", "");
        if (!help.isEmpty()) {
            b.append("->helpText(").append(q(help)).append(")");
        }
        for (String k : new String[] {"min", "max", "step"}) {
            String v = Json.str(f, k, "");
            if (!v.isEmpty() && v.matches("[0-9.:\\-T]+")) {
                b.append("->").append(k).append("(").append(v.matches("-?\\d+(\\.\\d+)?") ? v : q(v)).append(")");
            }
        }
        int max = Json.num(f, "maxlength", 0);
        if (max > 0) {
            b.append("->maxLength(").append(max).append(")");
        }
        if (t.equals("textarea") || t.equals("notes")) {
            b.append("->rows(").append(Json.num(f, "rows", t.equals("notes") ? 6 : 3)).append(")");
        }
        if (Json.bool(f, "readonly", false)) {
            b.append("->readOnly()");
        }
        if (t.equals("file") && Json.bool(f, "multiple", false)) {
            b.append("->multiple()");
        }
        String accept = Json.str(f, "accept", "");
        if (!accept.isEmpty()) {
            b.append("->setAttribute('accept', ").append(q(accept)).append(")");
        }
        String def = Json.str(f, "default", "");
        String expr = Json.str(f, "value_expr", "");
        if ((t.equals("checkbox") || t.equals("toggle")) && def.matches("(?i)1|true|yes|on")) {
            b.append("->defaultChecked()");
        } else if (!expr.isEmpty() && !t.equals("hidden")) {
            Matcher m = Pattern.compile("^old\\(\\s*'[^']*'\\s*,\\s*(.+)\\)$").matcher(expr.strip());
            b.append("->defaultValue(").append(m.find() ? m.group(1) : expr).append(")");
        } else if (!def.isEmpty() && !t.equals("hidden") && !t.equals("checkbox") && !t.equals("toggle")) {
            b.append("->defaultValue(").append(q(def)).append(")");
        }
        b.append(attrs(f));
        b.append(Json.str(f, "aire_chain", ""));
        return b.toString();
    }

    /** {@code ->id()->addClass()->setAttribute()} for the part's own HTML attributes. */
    static String attrs(Map<String, Object> n) {
        StringBuilder b = new StringBuilder();
        Object a = n.get("attrs");
        if (!(a instanceof Map)) {
            return "";
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> m = (Map<String, Object>) a;
        for (Map.Entry<String, Object> e : m.entrySet()) {
            String k = e.getKey();
            String v = String.valueOf(e.getValue());
            if (k.startsWith("{{") || k.startsWith("@") && v.isEmpty()) {
                continue;
            }
            String val = v.matches("\\{\\{\\s*.+?\\s*\\}\\}") ? v.replaceAll("^\\{\\{\\s*|\\s*\\}\\}$", "") : q(v);
            if (k.equals("id")) {
                b.append("->id(").append(val).append(")");
            } else if (k.equals("class")) {
                b.append("->addClass(").append(val).append(")");
            } else {
                b.append("->setAttribute(").append(q(k)).append(", ").append(val).append(")");
            }
        }
        return b.toString();
    }

    /** {@code <x-aire::input ... />} for a field read from a component (or new in a component page). */
    static String componentTag(Map<String, Object> f, String options) {
        String t = Design.type(f);
        String tag = t.equals("submit") ? "submit" : t.equals("button") ? "button" : FACTORY.get(t);
        tag = tag.replaceAll("([a-z])([A-Z])", "$1-$2").toLowerCase(Locale.ROOT);
        StringBuilder b = new StringBuilder("<x-aire::" + tag);
        if (t.equals("submit") || t.equals("button")) {
            b.append(" label=\"").append(BladeWriter.attr(Json.str(f, "text", ""))).append("\"");
        } else {
            b.append(" name=\"").append(Json.str(f, "name", "")).append("\"");
            if (!t.equals("hidden")) {
                b.append(" label=\"").append(BladeWriter.attr(Json.str(f, "label", ""))).append("\"");
            }
            if (Design.CHOICE.contains(t)) {
                b.append(" :options=\"").append(options.replace("\"", "'")).append("\"");
            }
            if (Json.bool(f, "required", false)) {
                b.append(" required");
            }
            String ph = Json.str(f, "placeholder", "");
            if (!ph.isEmpty()) {
                b.append(" placeholder=\"").append(BladeWriter.attr(ph)).append("\"");
            }
            String help = Json.str(f, "help", "");
            if (!help.isEmpty()) {
                b.append(" help-text=\"").append(BladeWriter.attr(help)).append("\"");
            }
            for (String k : new String[] {"min", "max", "step"}) {
                if (!Json.str(f, k, "").isEmpty()) {
                    b.append(' ').append(k).append("=\"").append(BladeWriter.attr(Json.str(f, k, ""))).append("\"");
                }
            }
            if (t.equals("textarea") || t.equals("notes")) {
                b.append(" rows=\"").append(Json.num(f, "rows", 3)).append("\"");
            }
        }
        Object a = f.get("attrs");
        if (a instanceof Map) {
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) a;
            m.forEach((k, v) -> {
                if (!k.startsWith("{{")) {
                    b.append(' ').append(k).append("=\"").append(v).append("\"");
                }
            });
        }
        String rest = Json.str(f, "aire_attrs", "");
        if (!rest.isEmpty()) {
            b.append(' ').append(rest);
        }
        return b.append(" />").toString();
    }

    /** The options of a choice part as PHP for Aire (an array). */
    static String options(Map<String, Object> f, String dataVar) {
        String expr = Json.str(f, "options_expr", "");
        if (!expr.isEmpty()) {
            return expr;
        }
        if (dataVar != null) {
            return "$" + dataVar + "->all()";
        }
        StringBuilder b = new StringBuilder("[");
        for (Map<String, Object> o : Design.options(f)) {
            b.append(b.length() == 1 ? "" : ", ").append(q(Json.str(o, "value", ""))).append(" => ")
                    .append(q(Json.str(o, "label", "")));
        }
        return b.append("]").toString();
    }

    static final Set<String> MODELED_ATTRS = Set.of("type", "name", "value", "required", "placeholder", "min", "max", "step",
            "maxlength", "rows", "multiple", "accept", "readonly", "checked", "for", "method", "action", "enctype");

    /** The label of a field without a label: from its name. */
    static String label(String name) {
        return Inflector.label(name);
    }
}
