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

import java.util.ArrayList;
import java.util.List;

/** A model with its table and fields, as the developer asked for it. */
public final class EntitySpec {

    /** One column. */
    public static final class Field {
        public String name = "";
        /**
         * string, text, integer, bigInteger, decimal, float, boolean, date, datetime, timestamp, time, json, email,
         * url, uuid, foreign, enum.
         */
        public String type = "";
        public boolean nullable;
        public boolean required;
        public boolean unique;
        /** The default value as the developer wrote it ("normal", "0", "true"), or null. */
        public String defaultValue;
        public final List<String> options = new ArrayList<>();
        /** For "foreign": the table it points to. */
        public String references = "";
        /** True when the type was guessed from the name. */
        public boolean guessed;
        /** The column's size in an existing table (varchar(50) = 50); 0 = not known. */
        public int length;
        /** Digits after the point of a decimal column in an existing table; -1 = not known (2 is used). */
        public int scale = -1;
        /** For "foreign": the column it points to in the other table. */
        public String refColumn = "id";

        public boolean isForeign() {
            return type.equals("foreign");
        }

        /** The model class of the other table when it is known (existing tables); "" = from the table name. */
        public String refModel = "";

        /** The model of the table a foreign key points to: category_id -> Category. */
        public String relatedModel() {
            if (!refModel.isEmpty()) {
                return refModel;
            }
            return Inflector.model(references.isEmpty() ? base(name) : references.replaceFirst("^.*\\.", ""));
        }

        /** The relation method name: category_id -> category, CategoryID -> category. */
        public String relationName() {
            return Inflector.camel(base(name));
        }

        /** The column name without its key ending: category_id, CategoryID, categoryId -> category. */
        static String base(String column) {
            if (column.endsWith("_id")) {
                return column.substring(0, column.length() - 3);
            }
            if (column.matches(".*[a-z](ID|Id)")) {
                return column.substring(0, column.length() - 2);
            }
            return column;
        }

        /** Not required in a form: nullable, or with a default value (checked only when sent). */
        public boolean optional() {
            return nullable || defaultValue != null || type.equals("boolean");
        }

        @Override
        public String toString() {
            return name + " " + type + (options.isEmpty() ? "" : " " + options) + (nullable ? " nullable" : "")
                    + (unique ? " unique" : "") + (defaultValue != null ? " default " + defaultValue : "")
                    + (references.isEmpty() ? "" : " -> " + references);
        }
    }

    public String model = "";
    public String table = "";
    public final List<Field> fields = new ArrayList<>();
    /** A JSON API (controller in Api/, JsonResource, routes/api.php) instead of Blade pages. */
    public boolean api;
    /** Words the parser could not use, to tell the developer. */
    public final List<String> ignored = new ArrayList<>();

    // ---- a table that already exists in the database (generate from a database table)

    /** The table is already in the database: no migration, the model follows the table, no tests that reset it. */
    public boolean existing;
    public String primaryKey = "id";
    /** The primary key is an integer that the database numbers itself. */
    public boolean incrementing = true;
    /** "int" or "string". */
    public String keyType = "int";
    /** The table has created_at and updated_at. */
    public boolean timestamps = true;
    /** The table has deleted_at: the model uses SoftDeletes. */
    public boolean softDeletes;
    /** A database connection other than the default one; "" = the default. */
    public String connection = "";
    /** The name in URLs, route names and the view folder when it differs from the table ("" = the table). */
    public String routeBase = "";

    /** Laravel's table name for the model differs from the one asked for: the model needs $table. */
    public boolean customTable() {
        return !Inflector.table(model).equals(table);
    }

    public String variable() {
        return Inflector.camel(model);
    }

    public String variables() {
        return Inflector.camel(Inflector.plural(Inflector.snake(model)));
    }

    /** The route name prefix and URL: "order-items". */
    public String routeName() {
        return Inflector.kebab(routeBase.isEmpty() ? table : routeBase);
    }

    /** The view folder: "order_items" -> "order-items". */
    public String viewFolder() {
        return Inflector.kebab(routeBase.isEmpty() ? table : routeBase);
    }

    /** The table name for labels: the table without its schema. */
    public String tableLabel() {
        return routeBase.isEmpty() ? table.replaceFirst("^.*\\.", "") : routeBase;
    }

    /** The first text column, used as the title of a record in lists and selects. */
    public Field titleField() {
        for (String n : new String[] {"name", "title", "nombre", "titulo", "label", "subject", "code", "sku", "email"}) {
            for (Field f : fields) {
                if (f.name.equalsIgnoreCase(n)) {
                    return f;
                }
            }
        }
        for (Field f : fields) {
            if ((f.type.equals("string") || f.type.equals("email")) && !f.unique) {
                return f;
            }
        }
        for (Field f : fields) {
            if (f.type.equals("string") || f.type.equals("email")) {
                return f;
            }
        }
        return fields.isEmpty() ? null : fields.get(0);
    }

    public Field field(String name) {
        for (Field f : fields) {
            if (f.name.equals(name)) {
                return f;
            }
        }
        return null;
    }

    @Override
    public String toString() {
        return model + " (" + table + "): " + fields;
    }
}
