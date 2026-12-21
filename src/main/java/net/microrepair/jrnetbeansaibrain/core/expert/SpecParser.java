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

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a request written in English or Spanish ("a CRUD for products with name, price decimal, stock integer
 * default 0, category belongs to categories, status (draft, published; default draft)") into an {@link EntitySpec}
 * without any AI. Types that are not written are guessed from the names (price -> decimal, is_active -> boolean,
 * category_id -> foreign key).
 */
public final class SpecParser {

    private SpecParser() {
    }

    static final Map<String, String> TYPES = Map.ofEntries(
            Map.entry("string", "string"), Map.entry("str", "string"), Map.entry("varchar", "string"),
            Map.entry("char", "string"), Map.entry("cadena", "string"), Map.entry("texto_corto", "string"),
            Map.entry("text", "text"), Map.entry("longtext", "text"), Map.entry("mediumtext", "text"),
            Map.entry("texto", "text"), Map.entry("textarea", "text"),
            Map.entry("integer", "integer"), Map.entry("int", "integer"), Map.entry("entero", "integer"),
            Map.entry("number", "integer"), Map.entry("numero", "integer"), Map.entry("smallint", "integer"),
            Map.entry("tinyint", "integer"), Map.entry("unsignedinteger", "integer"),
            Map.entry("bigint", "bigInteger"), Map.entry("biginteger", "bigInteger"),
            Map.entry("decimal", "decimal"), Map.entry("money", "decimal"), Map.entry("currency", "decimal"),
            Map.entry("dinero", "decimal"), Map.entry("moneda", "decimal"),
            Map.entry("float", "float"), Map.entry("double", "float"), Map.entry("real", "float"),
            Map.entry("boolean", "boolean"), Map.entry("bool", "boolean"), Map.entry("booleano", "boolean"),
            Map.entry("checkbox", "boolean"), Map.entry("flag", "boolean"), Map.entry("si_no", "boolean"),
            Map.entry("date", "date"), Map.entry("fecha", "date"),
            Map.entry("datetime", "datetime"), Map.entry("fecha_hora", "datetime"),
            Map.entry("timestamp", "timestamp"), Map.entry("time", "time"), Map.entry("hora", "time"),
            Map.entry("json", "json"), Map.entry("array", "json"),
            Map.entry("email", "email"), Map.entry("correo", "email"), Map.entry("mail", "email"),
            Map.entry("url", "url"), Map.entry("link", "url"), Map.entry("enlace", "url"),
            Map.entry("uuid", "uuid"), Map.entry("enum", "enum"), Map.entry("select", "enum"),
            Map.entry("foreign", "foreign"), Map.entry("foreignid", "foreign"), Map.entry("fk", "foreign"));
    private static final Set<String> NULLABLE = Set.of("nullable", "optional", "opcional", "null", "nulo", "nulable");
    private static final Set<String> REQUIRED = Set.of("required", "requerido", "requerida", "obligatorio",
            "obligatoria", "req", "mandatory", "not_null");
    private static final Set<String> UNIQUE = Set.of("unique", "unico", "unica", "distinct");
    private static final Set<String> FILLER = Set.of("a", "an", "the", "el", "la", "los", "las", "un", "una", "de",
            "del", "type", "tipo", "as", "como", "field", "campo", "column", "columna", "is", "es", "and", "y", "of",
            "with", "con", "que", "sea", "must", "be", "debe", "ser");
    /** Words of the head of a request that are not the entity's name. */
    private static final Set<String> NOT_ENTITY = Set.copyOf(List.of("crud", "module", "modulo", "table", "tabla", "model",
            "modelo", "resource", "recurso", "entity", "entidad", "scaffold", "page", "pages", "pagina", "paginas",
            "section", "seccion", "management", "gestion", "admin", "administracion", "mantenimiento", "abm", "abc",
            "for", "of", "de", "para", "el", "la", "los", "las", "a", "an", "the", "new", "nuevo", "nueva", "create",
            "make", "generate", "build", "add", "crea", "crear", "genera", "generar", "haz", "hacer", "construye",
            "agrega", "anade", "un", "una", "laravel", "complete", "full", "completo", "completa", "simple", "basic",
            "basico", "api", "rest", "json", "please", "por", "favor", "me", "i", "want", "need", "quiero",
            "necesito", "called", "named", "llamado", "llamada", "list", "listing", "lista", "screens", "pantallas",
            "views", "vistas", "controller", "controlador", "migration", "migracion", "system", "sistema", "app",
            "application", "aplicacion", "feature", "functionality", "funcionalidad", "registro", "registros",
            "records", "record", "catalog", "catalogo", "with", "con", "and", "y", "en", "in", "to", "al", "que", "manage",
            "managing", "administer", "handle", "gestionar", "administrar", "manejar", "maneja", "gestiona",
            "administra", "control", "controlar", "keep", "track", "llevar", "my", "our", "mis", "nuestros", "nuestras",
            "all", "todos", "todas", "list", "listado", "simple", "small", "pequeno", "this", "esta", "este", "its"));
    private static final Pattern SPLIT_HEAD = Pattern.compile(
            "(?i)\\s(?:with|con|having|including|que\\s+tenga[n]?|que\\s+tiene[n]?|fields?|campos?|columns?|columnas?)"
            + "\\b|:\\s|\\n");

    /** The CRUD spec of a request, or null when no entity name is found. Fields may be empty. */
    public static EntitySpec crud(String request, LaravelProfile p) {
        String q = plain(request).strip();
        Matcher sep = SPLIT_HEAD.matcher(q);
        String head = q;
        String tail = "";
        if (sep.find()) {
            head = q.substring(0, sep.start());
            tail = q.substring(sep.end());
        }
        // the entity: the first plural noun ("manage the suppliers of the shop" -> suppliers), else the last word
        String entity = "";
        String plural = "";
        for (String w : head.split("[^\\p{L}\\p{N}_]+")) {
            String l = w.toLowerCase(Locale.ROOT);
            if (!l.isEmpty() && !NOT_ENTITY.contains(l) && l.matches("[a-z][a-z0-9_]*")) {
                entity = l;
                if (plural.isEmpty() && Inflector.isPlural(l) && l.length() > 3) {
                    plural = l;
                }
            }
        }
        if (!plural.isEmpty()) {
            entity = plural;
        }
        if (entity.isEmpty()) {
            return null;
        }
        EntitySpec s = new EntitySpec();
        s.api = Pattern.compile("(?i)\\b(api|rest|json)\\b").matcher(head).find();
        named(s, entity);
        for (EntitySpec.Field f : fields(tail, s.ignored)) {
            add(s, f, p);
        }
        return s;
    }

    /** Model and table from the word the developer used ("productos", "Product", "order_items"). */
    static void named(EntitySpec s, String word) {
        String w = Inflector.snake(word);
        if (Inflector.isPlural(w.substring(w.lastIndexOf('_') + 1))) {
            s.table = w;
            s.model = Inflector.studly(Inflector.singular(w));
        } else {
            s.model = Inflector.studly(w);
            s.table = Inflector.plural(w);
        }
    }

    static void add(EntitySpec s, EntitySpec.Field f, LaravelProfile p) {
        if (f.name.isEmpty() || f.name.equals("id") || f.name.equals("created_at") || f.name.equals("updated_at")
                || s.field(f.name) != null) {
            return;
        }
        complete(f, p, s.table);
        s.fields.add(f);
    }

    /** Fields of a list such as "name, price decimal, active boolean default true". */
    public static List<EntitySpec.Field> fields(String text, List<String> ignored) {
        List<EntitySpec.Field> out = new ArrayList<>();
        for (String part : parts(text)) {
            EntitySpec.Field f = field(part, ignored);
            if (f != null) {
                out.add(f);
            }
        }
        return out;
    }

    /** The list split at commas, semicolons, new lines, " and " and " y ", but not inside parentheses. */
    static List<String> parts(String text) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        int depth = 0;
        String t = text.replaceAll("(?i)\\s+(?:and|y|&)\\s+", ", ");
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c == '(' || c == '[') {
                depth++;
            } else if ((c == ')' || c == ']') && depth > 0) {
                depth--;
            }
            if (depth == 0 && (c == ',' || c == ';' || c == '\n')) {
                out.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        out.add(cur.toString());
        out.removeIf(x -> x.isBlank());
        return out;
    }

    private static final Pattern DEFAULT = Pattern.compile(
            "(?i)\\b(?:default|por\\s+defecto|predeterminad[oa]|default\\s+value|valor\\s+por\\s+defecto)\\s*[:=]?\\s*"
            + "['\"]?([\\w.\\-]+)['\"]?");
    private static final Pattern RELATION = Pattern.compile(
            "(?i)\\b(?:belongs\\s*to|belongsto|pertenece\\s+a|references?|referencia\\s+a|relacionad[oa]\\s+con|"
            + "relacion\\s+con|foreign(?:\\s+key)?\\s+(?:to|a)?|fk\\s+(?:to|a)?|linked\\s+to)\\s+(?:the\\s+|la\\s+|el\\s+|"
            + "los\\s+|las\\s+)?([a-z_][\\w]*)");
    private static final Pattern MAX = Pattern.compile("(?i)\\bmax(?:imo)?\\s*[:=]?\\s*(\\d+)");

    /** One field from "price decimal", "name:string:unique", "status (draft, done; default draft)". */
    static EntitySpec.Field field(String part, List<String> ignored) {
        String p = plain(part).strip().replaceAll("^[-*•]\\s*", "");
        EntitySpec.Field f = new EntitySpec.Field();
        // parentheses: options "(low, normal, high)" or modifiers "(decimal, nullable)"
        Matcher par = Pattern.compile("[(\\[]([^)\\]]*)[)\\]]").matcher(p);
        StringBuilder rest = new StringBuilder();
        int last = 0;
        while (par.find()) {
            rest.append(p, last, par.start()).append(' ');
            last = par.end();
            List<String> items = new ArrayList<>();
            for (String it : par.group(1).split("[,;/|]")) {
                if (!it.isBlank()) {
                    items.add(it.strip());
                }
            }
            boolean modifiers = !items.isEmpty() && items.stream().allMatch(SpecParser::isModifierWords);
            for (String it : items) {
                if (modifiers || isModifierWords(it)) {
                    rest.append(' ').append(it).append(' ');
                } else {
                    f.options.add(it.replaceAll("^['\"]|['\"]$", ""));
                }
            }
        }
        rest.append(p.substring(last));
        String r = rest.toString();
        Matcher rel = RELATION.matcher(r);
        if (rel.find()) {
            f.type = "foreign";
            f.references = Inflector.plural(Inflector.snake(rel.group(1)));
            r = r.substring(0, rel.start()) + " " + r.substring(rel.end());
        }
        Matcher d = DEFAULT.matcher(r);
        if (d.find()) {
            f.defaultValue = d.group(1);
            r = r.substring(0, d.start()) + " " + r.substring(d.end());
        }
        Matcher mx = MAX.matcher(r);
        if (mx.find()) {
            r = r.substring(0, mx.start()) + " " + r.substring(mx.end());
        }
        // "a|b|c" or "a/b/c" after the name: options
        Matcher alt = Pattern.compile("\\b([\\w]+(?:\\s*[/|]\\s*[\\w]+)+)\\b").matcher(r);
        if (f.options.isEmpty() && alt.find()) {
            for (String o : alt.group(1).split("[/|]")) {
                f.options.add(o.strip());
            }
            r = r.substring(0, alt.start()) + " " + r.substring(alt.end());
        }
        Matcher one = Pattern.compile("(?i)\\b(?:one\\s+of|options?|values?|opciones|valores|uno\\s+de)\\s*:?\\s*(.+)$")
                .matcher(r);
        if (f.options.isEmpty() && one.find()) {
            for (String o : one.group(1).split("[\\s/|]+")) {
                if (!o.isBlank() && !FILLER.contains(o.toLowerCase(Locale.ROOT))) {
                    f.options.add(o.strip());
                }
            }
            r = r.substring(0, one.start());
        }
        List<String> name = new ArrayList<>();
        boolean named = false;
        String firstWord = null;
        int types = 0;
        String lastType = "";
        for (String tok : r.split("[\\s:=`'\"]+")) {
            String t = tok.toLowerCase(Locale.ROOT).replaceAll("[^\\w]", "");
            if (t.isEmpty()) {
                continue;
            }
            if (firstWord == null && !FILLER.contains(t)) {
                firstWord = t;
            }
            if (TYPES.containsKey(t)) {
                types++;
                lastType = TYPES.get(t);
                if (f.type.isEmpty() || f.type.equals("enum") && !t.equals("enum")) {
                    f.type = TYPES.get(t);
                }
                named = true;
            } else if (NULLABLE.contains(t)) {
                f.nullable = true;
                named = true;
            } else if (REQUIRED.contains(t)) {
                f.required = true;
                named = true;
            } else if (UNIQUE.contains(t)) {
                f.unique = true;
                named = true;
            } else if (!named && !FILLER.contains(t) && name.size() < 4) {
                name.add(t);
            } else if (!FILLER.contains(t)) {
                ignored.add(tok);
            }
        }
        if (name.isEmpty() && f.isForeign()) {
            name.add(Inflector.singular(f.references) + "_id");
        }
        // a field named with a type word: "correo unico", "number unique", "email": the word is the name, and its
        // type is guessed from the name (unless another type word follows: "number string")
        if (name.isEmpty() && firstWord != null && TYPES.containsKey(firstWord)) {
            name.add(firstWord);
            f.type = types == 1 ? "" : lastType;
        }
        if (name.isEmpty()) {
            return null;
        }
        f.name = Inflector.snake(String.join("_", name)).replaceAll("[^a-z0-9_]", "");
        if (f.name.isEmpty() || !f.name.matches("[a-z].*")) {
            return null;
        }
        if (!f.options.isEmpty() && (f.type.isEmpty() || f.type.equals("string"))) {
            f.type = "enum";
        }
        if (f.required) {
            f.nullable = false;
        }
        return f;
    }

    private static boolean isModifierWords(String item) {
        String l = item.toLowerCase(Locale.ROOT).strip();
        if (l.matches("(?:default|por defecto|predeterminad[oa]|max|maximo)\\b.*") || RELATION.matcher(l).find()) {
            return true;
        }
        for (String w : l.split("[\\s:]+")) {
            String t = w.replaceAll("[^\\w]", "");
            if (!t.isEmpty() && !TYPES.containsKey(t) && !NULLABLE.contains(t) && !REQUIRED.contains(t)
                    && !UNIQUE.contains(t) && !t.matches("\\d+")) {
                return false;
            }
        }
        return true;
    }

    /**
     * Fills the type when it was not written (from the name and the project's tables) and the usual defaults:
     * a "category" field becomes category_id when there is a categories table.
     */
    /** The type a column name suggests ("price" -> decimal, "due_date" -> date), "string" when nothing fits. */
    public static String guessType(String column) {
        EntitySpec.Field f = new EntitySpec.Field();
        f.name = column;
        complete(f, null, "");
        return f.type.isEmpty() ? "string" : f.type;
    }

    static void complete(EntitySpec.Field f, LaravelProfile p, String ownTable) {
        String n = f.name;
        Map<String, Map<String, String>> tables = p == null ? Map.of() : p.tables;
        if (f.type.isEmpty() && !n.endsWith("_id") && !n.equals(Inflector.singular(ownTable))
                && tables.containsKey(Inflector.plural(n))) {
            f.type = "foreign";
            f.references = Inflector.plural(n);
            f.name = n + "_id";
            n = f.name;
        }
        if (f.isForeign()) {
            if (!n.endsWith("_id")) {
                f.name = n + "_id";
            }
            if (f.references.isEmpty()) {
                f.references = Inflector.plural(f.name.replaceFirst("_id$", ""));
            }
            return;
        }
        if (!f.type.isEmpty()) {
            if (f.type.equals("boolean") && f.defaultValue == null) {
                f.defaultValue = "false";
            }
            return;
        }
        f.guessed = true;
        if (n.endsWith("_id")) {
            f.type = "foreign";
            f.references = Inflector.plural(n.substring(0, n.length() - 3));
        } else if (n.equals("email") || n.endsWith("_email") || n.equals("correo")) {
            f.type = "email";
        } else if (n.equals("url") || n.equals("website") || n.endsWith("_url") || n.equals("link") || n.equals("web")
                || n.equals("sitio_web")) {
            f.type = "url";
        } else if (n.matches("(?:.*_)?(?:price|cost|amount|total|subtotal|salary|balance|tax|discount|fee|precio|costo|"
                + "monto|importe|saldo|salario|descuento|impuesto)")) {
            f.type = "decimal";
        } else if (n.matches("(?:.*_)?(?:quantity|qty|stock|count|age|position|sort_order|rating|score|cantidad|edad|"
                + "existencia|existencias|minimum|minimo|maximum|maximo|level|nivel|year|ano|order)")) {
            f.type = "integer";
        } else if (n.matches("(?:is|has|can)_.+") || n.matches("active|enabled|done|completed|published|visible|"
                + "featured|activo|activa|habilitado|completado|publicado|visible|destacado|paid|pagado|available|"
                + "disponible")) {
            f.type = "boolean";
            if (f.defaultValue == null) {
                f.defaultValue = n.matches("active|enabled|visible|activo|activa|habilitado|available|disponible")
                        ? "true" : "false";
            }
        } else if (n.endsWith("_at")) {
            f.type = "datetime";
            f.nullable = !f.required;
        } else if (n.equals("date") || n.endsWith("_date") || n.startsWith("fecha") || n.equals("birthday")
                || n.equals("dob") || n.endsWith("_on")) {
            f.type = "date";
        } else if (n.endsWith("_time") || n.equals("time")) {
            f.type = "time";
        } else if (n.matches("(?:.*_)?(?:description|notes|note|body|content|comments|comment|bio|details|summary|"
                + "observations|descripcion|notas|nota|observaciones|contenido|comentarios|comentario|detalles|resumen|"
                + "address|direccion|message|mensaje)")) {
            f.type = "text";
            if (!f.required && !n.matches("(?:.*_)?(?:body|content|message|contenido|mensaje)")) {
                f.nullable = true; // usually optional
            }
        } else if (n.matches("(?:data|meta|metadata|settings|options|attributes|datos|ajustes)")) {
            f.type = "json";
            f.nullable = !f.required;
        } else if (n.equals("uuid")) {
            f.type = "uuid";
        } else {
            f.type = "string";
        }
    }

    /** Spec from the JSON the local model wrote when the words could not be read: {"entity":..,"fields":[..]}. */
    @SuppressWarnings("unchecked")
    public static EntitySpec fromJson(Map<String, Object> m, LaravelProfile p) {
        Object e = m.get("entity");
        if (!(e instanceof String) || ((String) e).isBlank()) {
            return null;
        }
        EntitySpec s = new EntitySpec();
        named(s, plain((String) e).replaceAll("[^\\w\\s]", "").strip());
        s.api = Boolean.TRUE.equals(m.get("api"));
        Object fs = m.get("fields");
        if (fs instanceof List) {
            for (Object o : (List<Object>) fs) {
                if (!(o instanceof Map)) {
                    continue;
                }
                Map<String, Object> x = (Map<String, Object>) o;
                EntitySpec.Field f = new EntitySpec.Field();
                f.name = Inflector.snake(plain(String.valueOf(x.getOrDefault("name", "")))).replaceAll("[^a-z0-9_]", "");
                String t = String.valueOf(x.getOrDefault("type", "")).toLowerCase(Locale.ROOT);
                f.type = TYPES.getOrDefault(t.replace(" ", ""), "");
                f.nullable = Boolean.TRUE.equals(x.get("nullable"));
                f.unique = Boolean.TRUE.equals(x.get("unique"));
                Object d = x.get("default");
                f.defaultValue = d == null || String.valueOf(d).isBlank() ? null : String.valueOf(d);
                if (x.get("options") instanceof List) {
                    for (Object op : (List<Object>) x.get("options")) {
                        if (op != null && !String.valueOf(op).isBlank()) {
                            f.options.add(String.valueOf(op));
                        }
                    }
                }
                Object ref = x.get("references");
                if (ref instanceof String && !((String) ref).isBlank()) {
                    f.type = "foreign";
                    f.references = Inflector.plural(Inflector.snake((String) ref));
                }
                if (!f.options.isEmpty() && (f.type.isEmpty() || f.type.equals("string"))) {
                    f.type = "enum";
                }
                if (f.name.matches("[a-z][a-z0-9_]*")) {
                    add(s, f, p);
                }
            }
        }
        return s;
    }

    /** Without accents ("dirección" -> "direccion", "ñ" -> "n"), for names. */
    static String plain(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
    }
}
