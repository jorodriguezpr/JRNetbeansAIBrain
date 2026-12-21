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
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Generate from a database table: turns a table that already exists in the real database (often one made outside
 * Laravel, with its own names, keys and no created_at) into the description the CRUD generator uses. The model then
 * follows the table ($table, $primaryKey, $timestamps, $keyType, $connection), the form and the rules follow the
 * columns (types, sizes, required or not, unique, defaults) and the foreign keys become relations and selects.
 */
public final class TableImporter {

    private final LaravelProfile p;
    private final DbSchema db;
    /** What the developer should know about the table. */
    public final List<String> notes = new ArrayList<>();

    public TableImporter(LaravelProfile p, DbSchema db) {
        this.p = p;
        this.db = db;
    }

    private static final Pattern PREFIX = Pattern.compile("(?i)^(tbl_?|tb_|t_|tab_)(?=[A-Za-z])");
    private static final Pattern PHP_NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    /** The model name for a table: orders -> Order, tblProviders -> Provider, Order_Items -> OrderItem. */
    public String modelFor(DbSchema.Table t) {
        String own = existingModel(t);
        if (!own.isEmpty()) {
            return own;
        }
        return suggestedModel(t.name);
    }

    static String suggestedModel(String table) {
        // only letters, digits and _ make a PHP class name: "1.Red Data Q2" -> Table1RedDataQ2
        String n = PREFIX.matcher(table).replaceFirst("").replaceAll("[^A-Za-z0-9_]+", "_").replaceAll("^_+|_+$", "");
        String m = Inflector.model(Inflector.snake(n)).replaceAll("[^A-Za-z0-9]", "");
        if (m.isEmpty()) {
            return "Record";
        }
        return Character.isDigit(m.charAt(0)) ? "Table" + m : m;
    }

    /** A model of the project that already uses this table ($table = '...' or Laravel's own name), or "". */
    public String existingModel(DbSchema.Table t) {
        Path dir = p.root.resolve("app/Models");
        if (!Files.isDirectory(dir)) {
            return "";
        }
        Pattern own = Pattern.compile("protected\\s+\\$table\\s*=\\s*['\"](?:\\w+\\.)?" + Pattern.quote(t.name) + "['\"]",
                Pattern.CASE_INSENSITIVE);
        try (Stream<Path> s = Files.list(dir)) {
            for (Path f : (Iterable<Path>) s.filter(x -> x.toString().endsWith(".php"))::iterator) {
                String text = Files.readString(f);
                String cls = f.getFileName().toString().replaceFirst("\\.php$", "");
                if (own.matcher(text).find()) {
                    return cls;
                }
                if (!text.contains("$table") && Inflector.table(cls).equalsIgnoreCase(t.name)) {
                    return cls;
                }
            }
        } catch (IOException | RuntimeException ex) {
            return "";
        }
        return "";
    }

    /**
     * The description of the table for the generator.
     *
     * @param model the model class ("" = the suggested one)
     */
    public EntitySpec spec(DbSchema.Table t, String model, boolean api) {
        EntitySpec s = new EntitySpec();
        s.existing = true;
        s.api = api;
        s.model = model == null || model.isBlank() ? modelFor(t) : model.strip();
        s.table = t.qualified();
        s.routeBase = Inflector.table(s.model);
        if (db != null && !db.connection.isEmpty() && !db.connection.equals(db.defaultConnection)) {
            s.connection = db.connection;
        }
        if (t.name.contains(".") || t.name.contains(" ")) {
            notes.add("The table name '" + t.name + "' has " + (t.name.contains(".") ? "a dot" : "spaces")
                    + (t.name.contains(".") ? ": Laravel reads the part before the dot as a schema name, so Eloquent may "
                    + "not find the table. Rename the table or use a database view with a plain name." : "; check that "
                    + "the queries work (Laravel quotes the name)."));
        }
        // keys
        DbSchema.Column pk = null;
        if (t.primary.size() == 1) {
            pk = t.column(t.primary.get(0));
        } else if (t.primary.size() > 1) {
            notes.add("The table's primary key has " + t.primary.size() + " columns (" + String.join(", ", t.primary)
                    + "); Eloquent works with one key column, so " + t.primary.get(0) + " is used. Showing, editing and "
                    + "deleting one row may need a key of its own.");
            pk = t.column(t.primary.get(0));
        } else {
            for (DbSchema.Column c : t.columns) {
                if (c.autoIncrement) {
                    pk = c;
                }
            }
            if (pk == null) {
                notes.add("The table has no primary key, so a row cannot be opened, changed or deleted by its key. Add a "
                        + "primary key to the table, or use the list page only.");
            }
        }
        if (pk != null) {
            s.primaryKey = pk.name;
            String lt = pk.laravelType();
            s.keyType = lt.equals("integer") || lt.equals("bigInteger") ? "int" : "string";
            s.incrementing = pk.autoIncrement;
        }
        s.timestamps = t.column("created_at") != null && t.column("updated_at") != null;
        s.softDeletes = t.column("deleted_at") != null;
        // columns
        List<String> skipped = new ArrayList<>();
        for (DbSchema.Column c : t.columns) {
            String n = c.name;
            boolean isKey = pk != null && c == pk;
            if (isKey && pk.autoIncrement || c.autoIncrement) {
                continue; // the database numbers it
            }
            if (n.equals("created_at") || n.equals("updated_at") || n.equals("deleted_at") || n.equals("remember_token")) {
                continue;
            }
            if (!PHP_NAME.matcher(n).matches()) {
                skipped.add(n + " (the name is not a valid PHP name)");
                continue;
            }
            String lt = c.laravelType();
            if (lt.equals("binary")) {
                skipped.add(n + " (" + c.dataType + ")");
                continue;
            }
            EntitySpec.Field f = new EntitySpec.Field();
            f.name = n;
            f.nullable = c.nullable;
            f.defaultValue = c.defaultValue();
            f.unique = isKey || t.uniqueColumn(n);
            f.required = !c.nullable && f.defaultValue == null;
            DbSchema.ForeignKey fk = t.foreignOf(n);
            if (fk != null) {
                f.type = "foreign";
                f.references = fk.schema.isEmpty() ? fk.table : fk.schema + "." + fk.table;
                f.refColumn = fk.refColumns.isEmpty() ? "id" : fk.refColumns.get(0);
                DbSchema.Table other = db == null ? null : db.table(f.references);
                f.refModel = other == null ? suggestedModel(fk.table) : modelFor(other);
                if (!lt.equals("integer") && !lt.equals("bigInteger")) {
                    f.length = Math.max(1, c.length);
                }
                s.fields.add(f);
                continue;
            }
            switch (lt) {
                case "text": f.type = "text"; break;
                case "integer": f.type = "integer"; break;
                case "bigInteger": f.type = "bigInteger"; break;
                case "decimal": f.type = "decimal"; f.scale = c.scale; break;
                case "float": f.type = "float"; break;
                case "boolean": f.type = "boolean"; break;
                case "date": f.type = "date"; break;
                case "dateTime": f.type = "datetime"; break;
                case "time": f.type = "time"; break;
                case "json": f.type = "json"; break;
                case "uuid": f.type = "uuid"; break;
                case "enum":
                    f.type = "enum";
                    f.options.addAll(DbSchema.enumOptions(c.type));
                    break;
                default:
                    String low = n.toLowerCase(Locale.ROOT);
                    f.type = low.matches("(?:.*_)?e?mail(?:_address)?|correo(?:_electronico)?") ? "email"
                            : low.matches("(?:.*_)?(?:url|website|web_site|sitio_web)") ? "url" : "string";
                    if (c.length > 0) {
                        f.length = c.length;
                    }
            }
            if (f.type.equals("boolean") && f.defaultValue != null) {
                f.defaultValue = f.defaultValue.matches("(?i)1|true|b'1'") ? "true" : "false";
            }
            s.fields.add(f);
        }
        if (!skipped.isEmpty()) {
            notes.add("Left out of the form: " + String.join(", ", skipped) + ".");
        }
        if (pk != null && !pk.autoIncrement) {
            notes.add("The key " + pk.name + " is not numbered by the database, so it is a field of the form (it must be "
                    + "unique).");
        }
        if (!s.timestamps) {
            notes.add("The table has no created_at / updated_at, so the model has $timestamps = false and the list shows "
                    + "the newest " + s.primaryKey + " first.");
        }
        return s;
    }

    /** "the tables 'orders', 'clients'": the table names a request names that the database has. */
    public static List<DbSchema.Table> named(String request, DbSchema db) {
        List<DbSchema.Table> out = new ArrayList<>();
        if (db == null) {
            return out;
        }
        Matcher m = Pattern.compile("[\\w.]+").matcher(request);
        while (m.find()) {
            String w = m.group().replaceAll("^\\.+|\\.+$", "");
            if (w.length() < 2) {
                continue;
            }
            DbSchema.Table t = db.table(w);
            if (t != null && !out.contains(t)) {
                out.add(t);
            }
        }
        return out;
    }
}
