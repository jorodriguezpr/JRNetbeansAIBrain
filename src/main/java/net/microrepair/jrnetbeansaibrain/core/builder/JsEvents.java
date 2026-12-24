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

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.microrepair.jrnetbeansaibrain.core.Json;

/**
 * A new JavaScript function for one event of a part, tied to the part by its id (or, for radio buttons and
 * checkboxes, by their name), written the way {@link JsLinks} finds it again (no AI).
 */
final class JsEvents {

    private static final List<String> BUTTON = List.of("click", "dblclick", "mouseenter", "mouseleave", "focus", "blur", "keydown");
    private static final List<String> FORM = List.of("submit", "reset", "input", "change");
    private static final List<String> TYPING = List.of("input", "change", "keyup", "keydown", "focus", "blur", "click");
    private static final List<String> PICKING = List.of("change", "click", "focus", "blur");

    private JsEvents() {
    }

    /** The events a part of this type has; the first is the usual one. Empty when it has none. */
    static List<String> events(String type) {
        switch (type) {
            case "button":
            case "submit":
                return BUTTON;
            case "form":
                return FORM;
            case "hidden":
                return List.of();
            case "select":
            case "multiselect":
            case "checkbox":
            case "toggle":
            case "checkboxes":
            case "radio":
            case "file":
            case "color":
            case "date":
            case "time":
            case "datetime":
                return PICKING;
            default:
                return Design.FIELDS.contains(type) ? TYPING : List.of();
        }
    }

    /** What the event means, for the comment over the function. */
    static String when(String event) {
        switch (event) {
            case "click": return "is clicked";
            case "dblclick": return "is double-clicked";
            case "mouseenter": return "gets the mouse over it";
            case "mouseleave": return "loses the mouse";
            case "focus": return "gets the focus";
            case "blur": return "loses the focus";
            case "keydown": return "has a key pressed";
            case "keyup": return "has a key released";
            case "input": return "is typed in";
            case "change": return "changes";
            case "submit": return "is sent";
            case "reset": return "is cleared";
            default: return "has the " + event + " event";
        }
    }

    /** A function name from the part's id and the event (saveButtonClick), not one of {@code taken}. */
    static String functionName(String key, String event, Collection<String> taken) {
        StringBuilder b = new StringBuilder();
        for (String w : key.split("[^A-Za-z0-9]+")) {
            if (w.isEmpty()) {
                continue;
            }
            b.append(b.length() == 0 ? w.substring(0, 1).toLowerCase(Locale.ROOT) : w.substring(0, 1).toUpperCase(Locale.ROOT))
                    .append(w.substring(1));
        }
        if (b.length() == 0 || Character.isDigit(b.charAt(0))) {
            b.insert(0, "part");
        }
        String ev = event.replaceAll("[^A-Za-z0-9]", "");
        String base = b + (ev.isEmpty() ? "" : ev.substring(0, 1).toUpperCase(Locale.ROOT) + ev.substring(1));
        String name = base;
        for (int k = 2; taken != null && taken.contains(name); k++) {
            name = base + k;
        }
        return name;
    }

    /**
     * The code: the function, and the line that ties it to the part when the page has loaded.
     * {@code n} is the part (type, label or text, name), {@code id} its HTML id.
     */
    static String code(Map<String, Object> n, String id, String event, String fn) {
        String t = Design.type(n);
        String name = Json.str(n, "name", "");
        String ev = event.replaceAll("[^A-Za-z0-9:_-]", "");
        if (ev.isEmpty()) {
            throw new IllegalArgumentException("Choose an event.");
        }
        if (!fn.matches("[A-Za-z_$][\\w$]*")) {
            throw new IllegalArgumentException("The function name is not a JavaScript name: " + fn);
        }
        boolean group = (t.equals("radio") || t.equals("checkboxes")) && !name.isEmpty();
        if (!group && !id.matches("[\\w\\-:.]+")) {
            throw new IllegalArgumentException("The part needs an id (letters, digits, - and _) to tie the function to it.");
        }
        if (group && !name.matches("[\\w\\-]+")) {
            throw new IllegalArgumentException("The name of the part is not usable in a selector: " + name);
        }
        String nameSel = group ? "[name=\"" + name + (t.equals("checkboxes") ? "[]" : "") + "\"]" : "";
        String title = "";
        for (String k : new String[] {"label", "text", "title"}) {
            if (title.isBlank()) {
                title = Json.str(n, k, "");
            }
        }
        String what = (Design.FIELDS.contains(t) ? "field" : t.equals("form") ? "form" : "button");
        String who = (title.isBlank() ? "the " + what : "the \u201c" + title.replace("*/", "* /").strip() + "\u201d " + what)
                + (group ? " (" + nameSel + ")" : " (#" + id + ")");
        StringBuilder b = new StringBuilder();
        b.append("/**\n * Runs when ").append(who).append(' ').append(when(ev)).append(".\n */\n");
        b.append("function ").append(fn).append("(event) {\n");
        b.append(body(t, ev, nameSel));
        b.append("}\n\n");
        b.append("document.addEventListener('DOMContentLoaded', function () {\n");
        if (group) {
            b.append("    document.querySelectorAll('").append(nameSel).append("').forEach((el) => el.addEventListener('")
                    .append(ev).append("', ").append(fn).append("));\n");
        } else {
            String v = functionName(id, "", null) + "El";
            b.append("    const ").append(v).append(" = document.getElementById('").append(id).append("');\n");
            b.append("    if (").append(v).append(") {\n");
            b.append("        ").append(v).append(".addEventListener('").append(ev).append("', ").append(fn).append(");\n");
            b.append("    }\n");
        }
        b.append("});\n");
        return b.toString();
    }

    private static String body(String t, String ev, String nameSel) {
        String here = "    // Your code here.\n";
        if (ev.equals("keydown") || ev.equals("keyup")) {
            return "    if (event.key === 'Enter') {\n        // Your code here.\n    }\n";
        }
        if (t.equals("form")) {
            if (ev.equals("submit")) {
                return "    const form = event.currentTarget;\n    const data = new FormData(form);\n"
                        + "    // event.preventDefault(); stops the form from being sent (for example to send it with fetch()).\n" + here;
            }
            return "    const form = event.currentTarget;\n" + (ev.equals("reset") ? "" : "    const field = event.target;\n") + here;
        }
        if (t.equals("button") || t.equals("submit")) {
            return "    const button = event.currentTarget;\n" + (t.equals("submit") && ev.equals("click")
                    ? "    // event.preventDefault(); stops the form from being sent.\n" : "") + here;
        }
        if (ev.equals("change") || ev.equals("input")) {
            switch (t) {
                case "checkbox":
                case "toggle":
                    return "    const checked = event.currentTarget.checked;\n" + here;
                case "checkboxes":
                    return "    const values = [...document.querySelectorAll('" + nameSel + ":checked')].map((el) => el.value);\n" + here;
                case "multiselect":
                    return "    const values = [...event.currentTarget.selectedOptions].map((option) => option.value);\n" + here;
                case "file":
                    return "    const files = event.currentTarget.files;\n" + here;
                default:
                    return "    const value = event.currentTarget.value;\n" + here;
            }
        }
        return "    const field = event.currentTarget;\n" + here;
    }
}
