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

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.microrepair.jrnetbeansaibrain.core.Json;
import net.microrepair.jrnetbeansaibrain.core.expert.Change;
import net.microrepair.jrnetbeansaibrain.core.expert.CrudGenerator;
import net.microrepair.jrnetbeansaibrain.core.expert.EntitySpec;
import net.microrepair.jrnetbeansaibrain.core.expert.Inflector;
import net.microrepair.jrnetbeansaibrain.core.expert.LaravelProfile;

/**
 * The JSON API of a design: the CRUD generator's API files (controller in Api/, JsonResource, form requests,
 * routes/api.php, a feature test) for the design's model and fields, and an OpenAPI 3 description of it
 * (docs/openapi/NAME.yaml). No AI.
 */
public final class ApiWriter {

    /** What the API gives. */
    public static final class Result {
        public final List<Change> changes = new ArrayList<>();
        public final List<String> notes = new ArrayList<>();
    }

    private final LaravelProfile p;
    private LocalDateTime clock = LocalDateTime.now();

    public ApiWriter(LaravelProfile p) {
        this.p = p;
    }

    public ApiWriter at(LocalDateTime t) {
        this.clock = t;
        return this;
    }

    /** The design asks for an API: kind "api", or a module with "api": true. */
    public static boolean wanted(Map<String, Object> d) {
        String k = Design.kind(d);
        return k.equals("api") || k.equals("module") && Json.bool(d, "api", false);
    }

    public static String openApiPath(Map<String, Object> d) {
        return "docs/openapi/" + Json.str(d, "name", "api") + ".yaml";
    }

    /** The URL path under /api: the last part of the design's address. */
    static String resource(Map<String, Object> d) {
        String r = Json.str(d, "route", "/").replaceAll("/+$", "");
        String last = r.substring(r.lastIndexOf('/') + 1);
        return last.isEmpty() ? Inflector.kebab(Inflector.table(Json.str(d, "model", "record"))) : last;
    }

    private EntitySpec spec(Map<String, Object> d) {
        EntitySpec s = PageWriter.spec(d);
        s.api = true;
        s.existing = Json.str(d, "save", "").equals("model");
        s.routeBase = resource(d);
        return s;
    }

    /** The API files (creates and the routes/api.php edit). */
    public Result build(Map<String, Object> d) {
        Result r = new Result();
        EntitySpec s = spec(d);
        String m = s.model;
        if (m.isEmpty()) {
            r.notes.add("The API needs a model: choose one in the Page tab.");
            return r;
        }
        if (p.exists("app/Http/Controllers/Api/" + m + "Controller.php")) {
            r.notes.add("app/Http/Controllers/Api/" + m + "Controller.php already exists: the API files were not made.");
            return r;
        }
        CrudGenerator g = new CrudGenerator(p, s).at(clock);
        for (Change c : g.generate()) {
            if (c.path.startsWith("app/Http/Controllers/Api/") || c.path.startsWith("app/Http/Resources/")
                    || c.path.startsWith("app/Http/Requests/") || c.path.equals("routes/api.php")
                    || c.path.equals("tests/Feature/" + m + "ApiTest.php")) {
                if (c.create && p.exists(c.path)) {
                    r.notes.add(c.path + " already exists and was not changed.");
                    continue;
                }
                r.changes.add(c);
            }
        }
        for (String n : g.notes) {
            if (n.toLowerCase(Locale.ROOT).contains("api")) {
                r.notes.add(n);
            }
        }
        r.changes.add(Change.create(openApiPath(d), openApi(d, s), "The API described in OpenAPI 3 (for Swagger UI, "
                + "Postman, Insomnia ...)"));
        for (Map<String, Object> f : Design.fields(d)) {
            if (Design.type(f).equals(Design.REPEATER) && !Json.str(f, "model", "").isEmpty()) {
                r.notes.add("The line items '" + Json.str(f, "name", "") + "' are not part of the API: add them to "
                        + m + "Resource and the controller if you need them.");
            }
        }
        return r;
    }

    /** OpenAPI 3.0 YAML for the resource. */
    String openApi(Map<String, Object> d, EntitySpec s) {
        String path = "/api/" + s.routeName();
        String m = s.model;
        String one = Inflector.label(Inflector.snake(m)).toLowerCase(Locale.ROOT);
        StringBuilder props = new StringBuilder();
        List<String> required = new ArrayList<>();
        List<Map<String, Object>> forms = Design.forms(d);
        for (Map<String, Object> f : Design.fields(forms.isEmpty() ? d : forms.get(0))) {
            String t = Design.type(f);
            String n = Json.str(f, "name", "");
            if (t.equals(Design.REPEATER) && !Json.str(f, "model", "").isEmpty()) {
                continue;
            }
            props.append("        ").append(n).append(":\n").append(schema(f, "          "));
            String label = Json.str(f, "label", "");
            if (!label.isEmpty()) {
                props.append("          description: ").append(yaml(label)).append("\n");
            }
            if (Json.bool(f, "required", false) && !t.equals("checkbox") && !t.equals("toggle")) {
                required.add(n);
            }
        }
        StringBuilder y = new StringBuilder();
        y.append("# Made with the Visual Builder (").append(BladeWriter.MARK).append(Json.str(d, "name", ""))
                .append("): building the page again replaces this file.\n");
        y.append("openapi: 3.0.3\ninfo:\n  title: ").append(yaml(Json.str(d, "title", m) + " API")).append("\n  version: 1.0.0\n");
        y.append("servers:\n  - url: http://localhost:8000\n");
        y.append("paths:\n  ").append(path).append(":\n");
        y.append("    get:\n      summary: ").append(yaml("List " + Inflector.label(Inflector.table(m)).toLowerCase(Locale.ROOT)))
                .append("\n      parameters:\n        - name: page\n          in: query\n          schema:\n            type: integer\n")
                .append("      responses:\n        '200':\n          description: A page of records\n          content:\n")
                .append("            application/json:\n              schema:\n                type: object\n")
                .append("                properties:\n                  data:\n                    type: array\n")
                .append("                    items:\n                      $ref: '#/components/schemas/").append(m).append("'\n")
                .append("                  links:\n                    type: object\n                  meta:\n                    type: object\n");
        y.append("    post:\n      summary: ").append(yaml("Add a " + one)).append("\n      requestBody:\n        required: true\n")
                .append("        content:\n          application/json:\n            schema:\n              $ref: '#/components/schemas/")
                .append(m).append("Input'\n      responses:\n        '201':\n          description: Created\n").append(one(m))
                .append("        '422':\n          description: The data is not valid\n");
        y.append("  ").append(path).append("/{id}:\n    parameters:\n      - name: id\n        in: path\n        required: true\n")
                .append("        schema:\n          type: string\n");
        y.append("    get:\n      summary: ").append(yaml("Show a " + one)).append("\n      responses:\n        '200':\n")
                .append("          description: The record\n").append(one(m)).append("        '404':\n          description: Not found\n");
        y.append("    put:\n      summary: ").append(yaml("Change a " + one)).append("\n      requestBody:\n        required: true\n")
                .append("        content:\n          application/json:\n            schema:\n              $ref: '#/components/schemas/")
                .append(m).append("Input'\n      responses:\n        '200':\n          description: Changed\n").append(one(m))
                .append("        '422':\n          description: The data is not valid\n");
        y.append("    delete:\n      summary: ").append(yaml("Delete a " + one)).append("\n      responses:\n        '204':\n")
                .append("          description: Deleted\n");
        y.append("components:\n  schemas:\n    ").append(m).append("Input:\n      type: object\n");
        if (!required.isEmpty()) {
            y.append("      required:\n");
            for (String n : required) {
                y.append("        - ").append(n).append("\n");
            }
        }
        y.append("      properties:\n").append(props.length() == 0 ? "        {}\n" : props);
        y.append("    ").append(m).append(":\n      allOf:\n        - type: object\n          properties:\n")
                .append("            ").append(s.primaryKey).append(":\n              type: ").append(s.incrementing
                ? "integer" : "string").append("\n            created_at:\n              type: string\n              format: date-time\n")
                .append("            updated_at:\n              type: string\n              format: date-time\n")
                .append("        - $ref: '#/components/schemas/").append(m).append("Input'\n");
        return y.toString();
    }

    private static String one(String m) {
        return "          content:\n            application/json:\n              schema:\n                type: object\n"
                + "                properties:\n                  data:\n                    $ref: '#/components/schemas/" + m + "'\n";
    }

    private static String schema(Map<String, Object> f, String pad) {
        String t = Design.type(f);
        StringBuilder b = new StringBuilder();
        switch (t) {
            case "number":
                b.append(pad).append("type: ").append(Json.str(f, "step", "").contains(".") ? "number" : "integer").append("\n");
                break;
            case "checkbox": case "toggle":
                b.append(pad).append("type: boolean\n");
                break;
            case "email":
                b.append(pad).append("type: string\n").append(pad).append("format: email\n");
                break;
            case "url":
                b.append(pad).append("type: string\n").append(pad).append("format: uri\n");
                break;
            case "date":
                b.append(pad).append("type: string\n").append(pad).append("format: date\n");
                break;
            case "datetime":
                b.append(pad).append("type: string\n").append(pad).append("format: date-time\n");
                break;
            case "multiselect": case "checkboxes":
                b.append(pad).append("type: array\n").append(pad).append("items:\n").append(pad).append("  type: string\n");
                break;
            case Design.REPEATER:
                b.append(pad).append("type: array\n").append(pad).append("items:\n").append(pad).append("  type: object\n");
                break;
            case "file":
                b.append(pad).append("type: string\n").append(pad).append("description: The stored path\n");
                break;
            default:
                b.append(pad).append("type: string\n");
        }
        if (Design.source(f) != null) {
            b.setLength(0);
            b.append(pad).append("type: integer\n");
        }
        List<Map<String, Object>> opts = Design.options(f);
        if (!opts.isEmpty() && (t.equals("select") || t.equals("radio")) && Design.source(f) == null) {
            b.append(pad).append("enum:\n");
            for (Map<String, Object> o : opts) {
                b.append(pad).append("  - ").append(yaml(Json.str(o, "value", ""))).append("\n");
            }
        }
        int max = Json.num(f, "maxlength", 0);
        if (max > 0) {
            b.append(pad).append("maxLength: ").append(max).append("\n");
        }
        return b.toString();
    }

    /** A YAML scalar, quoted when needed. */
    static String yaml(String s) {
        if (s.matches("[A-Za-z][A-Za-z0-9 _.\\-]*") && !s.matches("(?i)true|false|yes|no|null|on|off")) {
            return s;
        }
        return "'" + s.replace("'", "''") + "'";
    }
}
