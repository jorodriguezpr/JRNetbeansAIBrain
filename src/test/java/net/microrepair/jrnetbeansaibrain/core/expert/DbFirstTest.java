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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 0.8.0: generate pages from a table that already exists in the database (made outside Laravel). */
class DbFirstTest {

    @TempDir
    Path dir;

    /** What dbschema.php prints for an invented SQL Server database. */
    static final String SCHEMA = "{\"driver\":\"sqlsrv\",\"connection\":\"sqlsrv\",\"default\":\"sqlsrv\","
            + "\"connections\":[\"sqlite\",\"sqlsrv\"],\"defaultSchema\":\"dbo\",\"tables\":["
            + "{\"schema\":\"dbo\",\"name\":\"tblRegions\",\"columns\":["
            + "{\"name\":\"Code\",\"type\":\"char(3)\",\"dataType\":\"char\",\"nullable\":false,\"default\":null,\"length\":3,"
            + "\"precision\":null,\"scale\":null,\"autoIncrement\":false},"
            + "{\"name\":\"Name\",\"type\":\"nvarchar(60)\",\"dataType\":\"nvarchar\",\"nullable\":false,\"default\":null,"
            + "\"length\":60,\"precision\":null,\"scale\":null,\"autoIncrement\":false}],"
            + "\"primary\":[\"Code\"],\"unique\":[],\"foreign\":[]},"
            + "{\"schema\":\"dbo\",\"name\":\"tblCustomers\",\"columns\":["
            + "{\"name\":\"CustomerID\",\"type\":\"int\",\"dataType\":\"int\",\"nullable\":false,\"default\":null,\"length\":null,"
            + "\"precision\":10,\"scale\":0,\"autoIncrement\":true},"
            + "{\"name\":\"FullName\",\"type\":\"nvarchar(80)\",\"dataType\":\"nvarchar\",\"nullable\":false,\"default\":null,"
            + "\"length\":80,\"precision\":null,\"scale\":null,\"autoIncrement\":false},"
            + "{\"name\":\"Email\",\"type\":\"varchar(120)\",\"dataType\":\"varchar\",\"nullable\":true,\"default\":null,"
            + "\"length\":120,\"precision\":null,\"scale\":null,\"autoIncrement\":false},"
            + "{\"name\":\"IsActive\",\"type\":\"bit\",\"dataType\":\"bit\",\"nullable\":false,\"default\":\"((1))\",\"length\":null,"
            + "\"precision\":null,\"scale\":null,\"autoIncrement\":false},"
            + "{\"name\":\"Balance\",\"type\":\"decimal(12,4)\",\"dataType\":\"decimal\",\"nullable\":false,\"default\":\"((0))\","
            + "\"length\":null,\"precision\":12,\"scale\":4,\"autoIncrement\":false},"
            + "{\"name\":\"Notes\",\"type\":\"nvarchar(-1)\",\"dataType\":\"nvarchar\",\"nullable\":true,\"default\":null,"
            + "\"length\":-1,\"precision\":null,\"scale\":null,\"autoIncrement\":false},"
            + "{\"name\":\"RegionCode\",\"type\":\"char(3)\",\"dataType\":\"char\",\"nullable\":false,\"default\":null,\"length\":3,"
            + "\"precision\":null,\"scale\":null,\"autoIncrement\":false},"
            + "{\"name\":\"Photo\",\"type\":\"varbinary(-1)\",\"dataType\":\"varbinary\",\"nullable\":true,\"default\":null,"
            + "\"length\":-1,\"precision\":null,\"scale\":null,\"autoIncrement\":false},"
            + "{\"name\":\"Due Date\",\"type\":\"datetime\",\"dataType\":\"datetime\",\"nullable\":true,\"default\":null,"
            + "\"length\":null,\"precision\":null,\"scale\":null,\"autoIncrement\":false},"
            + "{\"name\":\"SignupDate\",\"type\":\"datetime\",\"dataType\":\"datetime\",\"nullable\":true,\"default\":\"(getdate())\","
            + "\"length\":null,\"precision\":null,\"scale\":null,\"autoIncrement\":false}],"
            + "\"primary\":[],\"unique\":[[\"Email\"]],\"foreign\":[{\"columns\":[\"RegionCode\"],\"schema\":\"dbo\","
            + "\"table\":\"tblRegions\",\"refColumns\":[\"Code\"]}]},"
            + "{\"schema\":\"sales\",\"name\":\"Orders\",\"columns\":["
            + "{\"name\":\"id\",\"type\":\"bigint\",\"dataType\":\"bigint\",\"nullable\":false,\"default\":null,\"length\":null,"
            + "\"precision\":19,\"scale\":0,\"autoIncrement\":true},"
            + "{\"name\":\"customer_id\",\"type\":\"int\",\"dataType\":\"int\",\"nullable\":false,\"default\":null,\"length\":null,"
            + "\"precision\":10,\"scale\":0,\"autoIncrement\":false},"
            + "{\"name\":\"total\",\"type\":\"decimal(10,2)\",\"dataType\":\"decimal\",\"nullable\":false,\"default\":null,"
            + "\"length\":null,\"precision\":10,\"scale\":2,\"autoIncrement\":false},"
            + "{\"name\":\"created_at\",\"type\":\"datetime\",\"dataType\":\"datetime\",\"nullable\":true,\"default\":null,"
            + "\"length\":null,\"precision\":null,\"scale\":null,\"autoIncrement\":false},"
            + "{\"name\":\"updated_at\",\"type\":\"datetime\",\"dataType\":\"datetime\",\"nullable\":true,\"default\":null,"
            + "\"length\":null,\"precision\":null,\"scale\":null,\"autoIncrement\":false}],"
            + "\"primary\":[\"id\"],\"unique\":[],\"foreign\":[{\"columns\":[\"customer_id\"],\"schema\":\"dbo\","
            + "\"table\":\"tblCustomers\",\"refColumns\":[\"CustomerID\"]}]}]}";

    @Test
    void readsTheScriptOutput() throws Exception {
        DbSchema db = DbSchema.parse(SCHEMA, 1);
        assertEquals("sqlsrv", db.driver);
        assertEquals(3, db.tables.size());
        assertEquals("tblCustomers", db.table("tblcustomers").qualified());
        assertEquals("sales.Orders", db.table("Orders").qualified());
        assertEquals("sales.Orders", db.table("sales.orders").qualified());
        DbSchema.Table c = db.table("tblCustomers");
        assertTrue(c.uniqueColumn("email"));
        assertEquals("Code", c.foreignOf("RegionCode").refColumns.get(0));
        assertEquals(List.of(db.table("sales.Orders")), db.children(c));
        Map<String, Map<String, String>> lt = db.asLaravelTables();
        assertEquals("boolean", lt.get("tblCustomers").get("IsActive"));
        assertEquals("text", lt.get("tblCustomers").get("Notes"));
        assertEquals("binary", lt.get("tblCustomers").get("Photo"));
        IOException e = assertThrows(IOException.class, () -> DbSchema.parse("{\"error\":\"PDOException: no driver\"}", 1));
        assertTrue(e.getMessage().contains("no driver"));
    }

    @Test
    void defaultsAndTypesOfEveryDriver() {
        assertEquals("1", DbSchema.cleanDefault("((1))"));
        assertEquals("abc", DbSchema.cleanDefault("(N'abc')"));
        assertEquals("it's", DbSchema.cleanDefault("('it''s')"));
        assertNull(DbSchema.cleanDefault("(getdate())"));
        assertNull(DbSchema.cleanDefault("CURRENT_TIMESTAMP"));
        assertNull(DbSchema.cleanDefault("nextval('orders_id_seq'::regclass)"));
        assertEquals("draft", DbSchema.cleanDefault("'draft'::character varying"));
        assertEquals("1", DbSchema.cleanDefault("b'1'"));
        assertEquals("0.00", DbSchema.cleanDefault("0.00"));
        assertEquals("boolean", DbSchema.laravelType("tinyint", "tinyint(1)", 0));
        assertEquals("integer", DbSchema.laravelType("tinyint", "tinyint(4)", 0));
        assertEquals("text", DbSchema.laravelType("nvarchar", "nvarchar(max)", -1));
        assertEquals("string", DbSchema.laravelType("character varying", "character varying(40)", 40));
        assertEquals("dateTime", DbSchema.laravelType("timestamp without time zone", "", 0));
        assertEquals("uuid", DbSchema.laravelType("uniqueidentifier", "", 0));
        assertEquals(List.of("low", "it's"), DbSchema.enumOptions("enum('low','it''s')"));
    }

    @Test
    void aLegacyTableBecomesAnEntity() throws Exception {
        TestProject tp = new TestProject(dir).laravel(12);
        DbSchema db = DbSchema.parse(SCHEMA, 1);
        LaravelProfile p = tp.profile().withDatabase(db);
        TableImporter imp = new TableImporter(p, db);
        EntitySpec s = imp.spec(db.table("tblCustomers"), "", false);
        assertEquals("Customer", s.model);
        assertEquals("tblCustomers", s.table);
        assertEquals("customers", s.routeName());
        assertTrue(s.existing);
        assertEquals("CustomerID", s.primaryKey);
        assertTrue(s.incrementing);
        assertFalse(s.timestamps);
        assertNull(s.field("CustomerID"), "the identity column is not a form field");
        assertEquals(80, s.field("FullName").length);
        assertEquals("email", s.field("Email").type);
        assertTrue(s.field("Email").unique);
        assertEquals("boolean", s.field("IsActive").type);
        assertEquals("true", s.field("IsActive").defaultValue);
        assertEquals(4, s.field("Balance").scale);
        assertEquals("text", s.field("Notes").type);
        EntitySpec.Field r = s.field("RegionCode");
        assertEquals("foreign", r.type);
        assertEquals("tblRegions", r.references);
        assertEquals("Code", r.refColumn);
        assertEquals("Region", r.relatedModel());
        assertEquals("regionCode", r.relationName());
        assertNull(s.field("Photo"));
        assertNull(s.field("Due Date"));
        assertNull(s.field("SignupDate").defaultValue, "getdate() is not a fixed default");
        assertTrue(String.join(" ", imp.notes).contains("Photo"));
        assertTrue(String.join(" ", imp.notes).contains("$timestamps = false"));

        EntitySpec o = imp.spec(db.table("sales.Orders"), "", true);
        assertEquals("Order", o.model);
        assertEquals("sales.Orders", o.table);
        assertTrue(o.timestamps);
        assertEquals("Customer", o.field("customer_id").relatedModel());
        assertEquals("customer", o.field("customer_id").relationName());
        assertEquals("CustomerID", o.field("customer_id").refColumn);

        EntitySpec reg = imp.spec(db.table("tblRegions"), "", false);
        assertEquals("Code", reg.primaryKey);
        assertFalse(reg.incrementing);
        assertEquals("string", reg.keyType);
        assertTrue(reg.field("Code").unique, "a key the database does not number is a unique form field");
    }

    @Test
    void thePagesFollowTheTable() throws Exception {
        TestProject tp = new TestProject(dir).laravel(12);
        DbSchema db = DbSchema.parse(SCHEMA, 1);
        LaravelProfile p = tp.profile().withDatabase(db);
        TableImporter imp = new TableImporter(p, db);
        CrudGenerator g = new CrudGenerator(p, imp.spec(db.table("tblCustomers"), "", false));
        Map<String, Change> c = TestProject.byPath(g.generate());
        assertTrue(c.keySet().stream().noneMatch(k -> k.startsWith("database/migrations/")), c.keySet().toString());
        assertTrue(c.keySet().stream().noneMatch(k -> k.startsWith("tests/")), "no tests that reset a real database");
        assertTrue(String.join(" ", g.notes).contains("RefreshDatabase"));
        String model = c.get("app/Models/Customer.php").after;
        assertTrue(model.contains("protected $table = 'tblCustomers';"), model);
        assertTrue(model.contains("protected $primaryKey = 'CustomerID';"), model);
        assertTrue(model.contains("public $timestamps = false;"), model);
        assertFalse(model.contains("$incrementing"), model);
        assertTrue(model.contains("'Balance' => 'decimal:4'"), model);
        assertTrue(model.contains("return $this->belongsTo(Region::class, 'RegionCode', 'Code');"), model);
        String store = c.get("app/Http/Requests/StoreCustomerRequest.php").after;
        assertTrue(store.contains("'FullName' => ['required', 'string', 'max:80']"), store);
        assertTrue(store.contains("'RegionCode' => ['required', 'exists:tblRegions,Code']"), store);
        assertTrue(store.contains("'Email' => ['nullable', 'email', 'max:120', 'unique:tblCustomers,Email']"), store);
        String update = c.get("app/Http/Requests/UpdateCustomerRequest.php").after;
        assertTrue(update.contains("->ignore($this->route('customer'), 'CustomerID')"), update);
        String ctl = c.get("app/Http/Controllers/CustomerController.php").after;
        assertTrue(ctl.contains("->orderByDesc('CustomerID')"), ctl);
        assertFalse(ctl.contains("latest()"), ctl);
        assertTrue(ctl.contains("Region::query()->orderBy('Name')->pluck('Name', 'Code')"), ctl);
        String routes = c.get("routes/web.php").after;
        assertTrue(routes.contains("Route::resource('customers', CustomerController::class);"), routes);
        assertNotNull(c.get("resources/views/customers/index.blade.php"));
        assertTrue(c.get("resources/views/customers/_form.blade.php").after.contains("RegionCode"));

        // a key the database does not number: the model says so
        Map<String, Change> r = TestProject.byPath(new CrudGenerator(p, imp.spec(db.table("tblRegions"), "", false))
                .generate());
        String rm = r.get("app/Models/Region.php").after;
        assertTrue(rm.contains("public $incrementing = false;") && rm.contains("protected $keyType = 'string';"), rm);
        assertTrue(r.get("app/Http/Requests/StoreRegionRequest.php").after.contains("'unique:tblRegions,Code'"));
    }

    @Test
    void anExistingModelIsReused() throws Exception {
        TestProject tp = new TestProject(dir).laravel(11);
        tp.file("app/Models/Client.php", "<?php\n\nnamespace App\\Models;\n\nclass Client extends Model\n{\n"
                + "    protected $table = 'dbo.tblCustomers';\n}\n");
        DbSchema db = DbSchema.parse(SCHEMA, 1);
        LaravelProfile p = tp.profile().withDatabase(db);
        TableImporter imp = new TableImporter(p, db);
        assertEquals("Client", imp.modelFor(db.table("tblCustomers")));
        assertEquals("Client", imp.spec(db.table("sales.Orders"), "", false).field("customer_id").relatedModel());
        assertEquals(List.of(db.table("tblCustomers")), TableImporter.named("pages for the table tblCustomers please", db));
        assertEquals("Provider", TableImporter.suggestedModel("tblProviders"));
        assertEquals("OrderItem", TableImporter.suggestedModel("Order_Items"));
        assertEquals("Table1RedDataQ2", TableImporter.suggestedModel("1.Red Data Q2"), "a valid PHP class name");
        assertEquals("CustomerAddress", TableImporter.suggestedModel("customer addresses"));
    }
}
