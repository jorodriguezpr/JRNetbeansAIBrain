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
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.microrepair.jrnetbeansaibrain.core.CommandRunner;
import net.microrepair.jrnetbeansaibrain.core.Json;

/**
 * The structure of a Laravel project's real database: tables, columns, primary keys, unique keys and foreign keys.
 * It is read by a small PHP script that starts the project with its own connection settings (so every driver the
 * project uses works: MySQL/MariaDB, PostgreSQL, SQL Server, SQLite) and prints only the structure: no rows, no
 * settings, no passwords. The result is kept in memory and in a cache file until the developer reads it again.
 */
public final class DbSchema {

    /** One column. */
    public static final class Column {
        public final String name;
        /** The full type: "nvarchar(50)", "decimal(10,2)", "enum('a','b')". */
        public final String type;
        /** The base type, lower case: "nvarchar", "decimal", "enum". */
        public final String dataType;
        public final boolean nullable;
        /** The default as the database gives it ("((0))", "'abc'::character varying"), or null. */
        public final String rawDefault;
        /** Characters of a text column; -1 = max / unlimited; 0 = not a sized column. */
        public final int length;
        public final int scale;
        public final boolean autoIncrement;

        Column(String name, String type, String dataType, boolean nullable, String rawDefault, int length, int scale,
                boolean autoIncrement) {
            this.name = name;
            this.type = type;
            this.dataType = dataType;
            this.nullable = nullable;
            this.rawDefault = rawDefault;
            this.length = length;
            this.scale = scale;
            this.autoIncrement = autoIncrement;
        }

        /** The Blueprint method the column would have in a migration (string, integer, decimal ...). */
        public String laravelType() {
            return DbSchema.laravelType(dataType, type, length);
        }

        /** The default value without the database's quoting, or null for none or a function (getdate()). */
        public String defaultValue() {
            return DbSchema.cleanDefault(rawDefault);
        }
    }

    /** One foreign key: columns of this table that point to columns of another table. */
    public static final class ForeignKey {
        public final List<String> columns;
        public final String schema;
        public final String table;
        public final List<String> refColumns;

        ForeignKey(List<String> columns, String schema, String table, List<String> refColumns) {
            this.columns = columns;
            this.schema = schema;
            this.table = table;
            this.refColumns = refColumns;
        }
    }

    /** One table. */
    public static final class Table {
        /** "" for the default schema (dbo, public) or databases without schemas. */
        public final String schema;
        public final String name;
        public final List<Column> columns = new ArrayList<>();
        public final List<String> primary = new ArrayList<>();
        public final List<List<String>> unique = new ArrayList<>();
        public final List<ForeignKey> foreign = new ArrayList<>();

        Table(String schema, String name) {
            this.schema = schema;
            this.name = name;
        }

        /** The name Laravel uses for the table: "orders", or "sales.orders" outside the default schema. */
        public String qualified() {
            return schema.isEmpty() ? name : schema + "." + name;
        }

        public Column column(String n) {
            for (Column c : columns) {
                if (c.name.equalsIgnoreCase(n)) {
                    return c;
                }
            }
            return null;
        }

        public ForeignKey foreignOf(String col) {
            for (ForeignKey f : foreign) {
                if (f.columns.size() == 1 && f.columns.get(0).equalsIgnoreCase(col)) {
                    return f;
                }
            }
            return null;
        }

        public boolean uniqueColumn(String col) {
            for (List<String> u : unique) {
                if (u.size() == 1 && u.get(0).equalsIgnoreCase(col)) {
                    return true;
                }
            }
            return false;
        }
    }

    public final String driver;
    public final String connection;
    public final String defaultConnection;
    public final List<String> connections;
    public final List<Table> tables;
    /** When it was read (ms). */
    public final long readAt;

    private DbSchema(String driver, String connection, String defaultConnection, List<String> connections,
            List<Table> tables, long readAt) {
        this.driver = driver;
        this.connection = connection;
        this.defaultConnection = defaultConnection;
        this.connections = connections;
        this.tables = tables;
        this.readAt = readAt;
    }

    public Table table(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        for (Table t : tables) {
            if (t.qualified().toLowerCase(Locale.ROOT).equals(n)) {
                return t;
            }
        }
        for (Table t : tables) {
            if (t.name.toLowerCase(Locale.ROOT).equals(n)) {
                return t;
            }
        }
        return null;
    }

    /** The tables whose foreign keys point to this one (for hasMany relations). */
    public List<Table> children(Table parent) {
        List<Table> out = new ArrayList<>();
        for (Table t : tables) {
            for (ForeignKey f : t.foreign) {
                if (f.table.equalsIgnoreCase(parent.name) && (f.schema.isEmpty() || parent.schema.isEmpty()
                        || f.schema.equalsIgnoreCase(parent.schema)) && !out.contains(t)) {
                    out.add(t);
                }
            }
        }
        return out;
    }

    /** Table -> columns (name -> Blueprint type), the same shape as the tables read from the migrations. */
    public Map<String, Map<String, String>> asLaravelTables() {
        Map<String, Map<String, String>> out = new LinkedHashMap<>();
        for (Table t : tables) {
            Map<String, String> cols = new LinkedHashMap<>();
            for (Column c : t.columns) {
                cols.put(c.name, c.laravelType());
            }
            out.put(t.qualified(), cols);
        }
        return out;
    }

    // ---------------------------------------------------------------- reading

    private static final Map<String, DbSchema> CACHE = new ConcurrentHashMap<>();
    public static final String MARK = "@@JRSCHEMA@@";

    /** The schema read last for this project and connection (memory, then the cache file), or null. */
    public static DbSchema cached(Path root, String connection, Path cacheDir) {
        DbSchema s = CACHE.get(key(root, connection));
        if (s != null) {
            return s;
        }
        if (cacheDir != null) {
            Path f = cacheDir.resolve(cacheName(root, connection));
            try {
                if (Files.isRegularFile(f)) {
                    s = parse(Files.readString(f, StandardCharsets.UTF_8), Files.getLastModifiedTime(f).toMillis());
                    CACHE.put(key(root, connection), s);
                    return s;
                }
            } catch (IOException | RuntimeException ex) {
                return null;
            }
        }
        return null;
    }

    /**
     * Reads the structure now with {@code php} (the project's own settings) and keeps it.
     *
     * @param php the PHP command ("php" or a full path)
     * @param connection "" = the project's default connection
     */
    public static DbSchema read(Path root, String connection, String php, Path cacheDir, CommandRunner runner,
            int timeoutSeconds) throws IOException {
        if (!Files.isRegularFile(root.resolve("artisan")) || !Files.isRegularFile(root.resolve("vendor/autoload.php"))) {
            throw new IOException("This is not a Laravel project with its packages installed (artisan and "
                    + "vendor/autoload.php are needed; run composer install).");
        }
        Path script = Files.createTempFile("jrbrain-dbschema-", ".php");
        try (InputStream in = DbSchema.class.getResourceAsStream("/net/microrepair/jrnetbeansaibrain/laravel/dbschema.php")) {
            if (in == null) {
                throw new IOException("dbschema.php is missing from the plugin");
            }
            Files.write(script, in.readAllBytes());
            String cmd = quoteArg(php == null || php.isBlank() ? "php" : php) + " " + quoteArg(script.toString()) + " "
                    + quoteArg(root.toString()) + (connection == null || connection.isEmpty() ? "" : " "
                    + quoteArg(connection));
            CommandRunner.Result r = runner.run(cmd, root, timeoutSeconds, line -> {
            });
            String out = r.output.toString();
            int at = out.lastIndexOf(MARK);
            if (at < 0) {
                String tail = out.strip();
                throw new IOException("The database could not be read" + (tail.isEmpty() ? " (PHP printed nothing; is "
                        + "php on the PATH?)" : ": " + tail.substring(Math.max(0, tail.length() - 500))));
            }
            String json = out.substring(at + MARK.length()).strip();
            DbSchema s = parse(json, System.currentTimeMillis());
            CACHE.put(key(root, connection), s);
            if (cacheDir != null) {
                Files.createDirectories(cacheDir);
                Files.writeString(cacheDir.resolve(cacheName(root, connection)), json, StandardCharsets.UTF_8);
            }
            return s;
        } finally {
            Files.deleteIfExists(script);
        }
    }

    /** For tests and the dialog: drops what was read for a project. */
    public static void forget(Path root) {
        CACHE.keySet().removeIf(k -> k.startsWith(root.toAbsolutePath().normalize() + "|"));
    }

    private static String key(Path root, String connection) {
        return root.toAbsolutePath().normalize() + "|" + (connection == null ? "" : connection);
    }

    private static String cacheName(Path root, String connection) {
        return "schema-" + Integer.toHexString(key(root, connection).toLowerCase(Locale.ROOT).hashCode()) + ".json";
    }

    static String quoteArg(String s) {
        return s.matches("[\\w./:\\\\-]+") ? s : "\"" + s.replace("\"", "\\\"") + "\"";
    }

    /** The script's JSON. Throws when the script reported an error. */
    @SuppressWarnings("unchecked")
    public static DbSchema parse(String json, long readAt) throws IOException {
        Object v = Json.parse(json);
        if (!(v instanceof Map)) {
            throw new IOException("The database structure could not be read (no JSON).");
        }
        Map<String, Object> m = (Map<String, Object>) v;
        if (m.get("error") instanceof String) {
            throw new IOException("The database could not be read: " + m.get("error"));
        }
        List<String> conns = new ArrayList<>();
        if (m.get("connections") instanceof List) {
            for (Object o : (List<Object>) m.get("connections")) {
                conns.add(String.valueOf(o));
            }
        }
        String defSchema = Json.str(m, "defaultSchema", "");
        List<Table> tables = new ArrayList<>();
        if (m.get("tables") instanceof List) {
            for (Object o : (List<Object>) m.get("tables")) {
                if (!(o instanceof Map)) {
                    continue;
                }
                Map<String, Object> t = (Map<String, Object>) o;
                String schema = Json.str(t, "schema", "");
                if (schema.equalsIgnoreCase(defSchema)) {
                    schema = "";
                }
                Table tb = new Table(schema, Json.str(t, "name", ""));
                for (Object co : list(t.get("columns"))) {
                    Map<String, Object> c = (Map<String, Object>) co;
                    tb.columns.add(new Column(Json.str(c, "name", ""), Json.str(c, "type", ""),
                            Json.str(c, "dataType", "").toLowerCase(Locale.ROOT), Boolean.TRUE.equals(c.get("nullable")),
                            c.get("default") == null ? null : String.valueOf(c.get("default")), num(c.get("length")),
                            c.get("scale") == null ? -1 : num(c.get("scale")), Boolean.TRUE.equals(c.get("autoIncrement"))));
                }
                for (Object p : list(t.get("primary"))) {
                    tb.primary.add(String.valueOf(p));
                }
                for (Object u : list(t.get("unique"))) {
                    List<String> cols = new ArrayList<>();
                    for (Object x : list(u)) {
                        cols.add(String.valueOf(x));
                    }
                    tb.unique.add(cols);
                }
                for (Object fo : list(t.get("foreign"))) {
                    Map<String, Object> f = (Map<String, Object>) fo;
                    List<String> cols = new ArrayList<>();
                    list(f.get("columns")).forEach(x -> cols.add(String.valueOf(x)));
                    List<String> refs = new ArrayList<>();
                    list(f.get("refColumns")).forEach(x -> refs.add(String.valueOf(x)));
                    String fs = Json.str(f, "schema", "");
                    tb.foreign.add(new ForeignKey(cols, fs.equalsIgnoreCase(defSchema) ? "" : fs, Json.str(f, "table", ""),
                            refs));
                }
                tables.add(tb);
            }
        }
        return new DbSchema(Json.str(m, "driver", ""), Json.str(m, "connection", ""), Json.str(m, "default", ""),
                Collections.unmodifiableList(conns), Collections.unmodifiableList(tables), readAt);
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Object o) {
        return o instanceof List ? (List<Object>) o : List.of();
    }

    private static int num(Object o) {
        if (o instanceof Number) {
            return ((Number) o).intValue();
        }
        try {
            return o == null ? 0 : Integer.parseInt(String.valueOf(o).trim());
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    // ---------------------------------------------------------------- types and defaults

    static String laravelType(String dataType, String fullType, int length) {
        String d = dataType == null ? "" : dataType.toLowerCase(Locale.ROOT);
        String full = fullType == null ? "" : fullType.toLowerCase(Locale.ROOT);
        if (full.startsWith("tinyint(1)") || d.equals("bit") || d.equals("boolean") || d.equals("bool")) {
            return "boolean";
        }
        switch (d) {
            case "bigint": case "int8": case "bigserial":
                return "bigInteger";
            case "int": case "integer": case "int4": case "mediumint": case "smallint": case "int2": case "tinyint":
            case "serial": case "smallserial": case "year":
                return "integer";
            case "decimal": case "numeric": case "money": case "smallmoney":
                return "decimal";
            case "float": case "double": case "real": case "double precision": case "float4": case "float8":
                return "float";
            case "text": case "ntext": case "mediumtext": case "longtext": case "tinytext": case "clob":
                return "text";
            case "date":
                return "date";
            case "datetime": case "datetime2": case "smalldatetime": case "datetimeoffset": case "timestamp":
            case "timestamp without time zone": case "timestamp with time zone": case "timestamptz":
                return "dateTime";
            case "time": case "time without time zone":
                return "time";
            case "json": case "jsonb":
                return "json";
            case "uniqueidentifier": case "uuid":
                return "uuid";
            case "enum":
                return "enum";
            case "binary": case "varbinary": case "blob": case "longblob": case "mediumblob": case "tinyblob":
            case "image": case "bytea": case "rowversion": case "geometry": case "geography": case "hierarchyid":
            case "sql_variant": case "xml":
                return "binary";
            default:
                if (d.contains("char") || d.equals("citext") || d.equals("string") || d.isEmpty()) {
                    return length < 0 || length > 4000 ? "text" : "string";
                }
                return "string";
        }
    }

    private static final Pattern WRAPPED = Pattern.compile("^\\((.*)\\)$", Pattern.DOTALL);

    /** "((0))" -> "0", "(N'abc')" -> "abc", "'abc'::character varying" -> "abc", "getdate()" -> null. */
    static String cleanDefault(String raw) {
        if (raw == null) {
            return null;
        }
        String v = raw.strip();
        Matcher m = WRAPPED.matcher(v);
        while (m.matches()) {
            v = m.group(1).strip();
            m = WRAPPED.matcher(v);
        }
        v = v.replaceFirst("::[\\w\\s]+(\\[\\])?$", "");
        if (v.equalsIgnoreCase("null") || v.isEmpty()) {
            return null;
        }
        if (v.matches("(?s)N?'.*'")) {
            String inner = v.substring(v.indexOf('\'') + 1, v.length() - 1).replace("''", "'");
            return inner;
        }
        if (v.matches("b'[01]'")) {
            return v.substring(2, 3);
        }
        if (v.matches("-?\\d+(\\.\\d+)?") || v.equalsIgnoreCase("true") || v.equalsIgnoreCase("false")) {
            return v;
        }
        // a function or expression (getdate(), CURRENT_TIMESTAMP, nextval(...), newid()): no fixed default
        return null;
    }

    /** The options of a MySQL enum column type: enum('a','b') -> [a, b]. */
    public static List<String> enumOptions(String fullType) {
        List<String> out = new ArrayList<>();
        Matcher m = Pattern.compile("'((?:[^']|'')*)'").matcher(fullType == null ? "" : fullType);
        while (m.find()) {
            out.add(m.group(1).replace("''", "'"));
        }
        return out;
    }
}
