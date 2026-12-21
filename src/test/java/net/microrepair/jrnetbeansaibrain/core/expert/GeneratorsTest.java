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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 0.8.0: relationship, list tools, policy, factory + seeder and controller tests for an existing model. */
class GeneratorsTest {

    @TempDir
    Path dir;
    TestProject tp;

    /** Writes the changes to the project folder. */
    private void apply(List<Change> changes) throws Exception {
        for (Change c : changes) {
            Path f = dir.resolve(c.path);
            Files.createDirectories(f.getParent());
            Files.writeString(f, c.after, StandardCharsets.UTF_8);
        }
    }

    /** php -l on every changed PHP file (skipped when PHP is not installed). */
    private void lint(List<Change> changes) throws Exception {
        List<String> bad = new ArrayList<>();
        for (Change c : changes) {
            if (!c.path.endsWith(".php") || c.path.endsWith(".blade.php")) {
                continue;
            }
            Process pr;
            try {
                pr = new ProcessBuilder("php", "-l", dir.resolve(c.path).toString()).redirectErrorStream(true).start();
            } catch (java.io.IOException noPhp) {
                return;
            }
            String out = new String(pr.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            pr.waitFor(30, TimeUnit.SECONDS);
            if (pr.exitValue() != 0) {
                bad.add(c.path + ": " + out.strip());
            }
        }
        assertTrue(bad.isEmpty(), String.join("\n", bad));
    }

    @BeforeEach
    void project() throws Exception {
        tp = new TestProject(dir).laravel(12);
        tp.file("database/seeders/DatabaseSeeder.php", "<?php\n\nnamespace Database\\Seeders;\n\nuse Illuminate\\Database\\Seeder;\n\n"
                + "class DatabaseSeeder extends Seeder\n{\n    public function run(): void\n    {\n        //\n    }\n}\n");
        EntitySpec s = SpecParser.crud("Create a CRUD for products with name, sku unique, price, active, notes text", tp.profile());
        apply(new CrudGenerator(tp.profile(), s).at(LocalDateTime.of(2026, 1, 1, 9, 0)).generate());
    }

    @Test
    void aRelationshipOnBothSides() throws Exception {
        Generators g = new Generators(tp.profile()).at(LocalDateTime.of(2026, 12, 21, 11, 0));
        assertArrayEquals(new String[] {"Product", "Category"}, g.relationIn("a product belongs to a category"));
        assertArrayEquals(new String[] {"Product", "Category"}, g.relationIn("Category has many products"));
        assertArrayEquals(new String[] {"Product", "Category"}, g.relationIn("el product pertenece a una category"));
        assertNull(g.relationIn("a product belongs to a spaceship"));
        Generators.Result r = g.relationship("Product", "Category");
        Map<String, Change> c = TestProject.byPath(r.changes);
        assertTrue(r.migration);
        String mig = c.keySet().stream().filter(k -> k.startsWith("database/migrations/")).findFirst().orElseThrow();
        assertTrue(c.get(mig).after.contains("foreignId('category_id')->nullable()->constrained('categories')"), c.get(mig).after);
        assertTrue(c.get("app/Models/Product.php").after.contains("public function category(): BelongsTo"));
        String cat = c.get("app/Models/Category.php").after;
        assertTrue(cat.contains("public function products(): HasMany") && cat.contains("use Illuminate\\Database\\Eloquent\\Relations\\HasMany;"), cat);
        assertTrue(c.get("resources/views/products/_form.blade.php").after.contains("category_id"));
        apply(r.changes);
        lint(r.changes);
    }

    @Test
    void searchFiltersSortingAndExport() throws Exception {
        Generators.Result r = new Generators(tp.profile()).listTools("Product");
        Map<String, Change> c = TestProject.byPath(r.changes);
        String model = c.get("app/Models/Product.php").after;
        assertTrue(model.contains("public function scopeSearch(Builder $query, ?string $term): Builder"), model);
        assertTrue(model.contains("$q->where('name', 'like', '%'.$term.'%');") && model.contains("$q->orWhere('sku'"), model);
        assertTrue(model.contains("foreach (['active'] as $column)"), model);
        String ctl = c.get("app/Http/Controllers/ProductController.php").after;
        assertTrue(ctl.contains("public function index(Request $request): View"), ctl);
        assertTrue(ctl.contains("->search($request->query('q'))"), ctl);
        assertTrue(ctl.contains("->paginate(15)->withQueryString()"), ctl);
        assertFalse(ctl.contains("->latest()\n            ->paginate"), "sort() orders the rows now");
        assertTrue(ctl.contains("public function export(Request $request): StreamedResponse"), ctl);
        String routes = c.get("routes/web.php").after;
        assertTrue(routes.indexOf("products/export") < routes.indexOf("Route::resource('products'"), routes);
        String view = c.get("resources/views/products/index.blade.php").after;
        assertTrue(view.contains("name=\"q\"") && view.contains("route('products.export', request()->query())"), view);
        assertTrue(view.contains("'sort' => 'name'"), view);
        apply(r.changes);
        lint(r.changes);
        assertTrue(new Generators(tp.profile()).listTools("Product").changes.isEmpty(), "a second time adds nothing");
    }

    @Test
    void policyFactorySeederAndTests() throws Exception {
        Generators g = new Generators(tp.profile());
        Generators.Result pol = g.policy("Product");
        Map<String, Change> c = TestProject.byPath(pol.changes);
        assertTrue(c.get("app/Policies/ProductPolicy.php").after.contains("public function update(User $user, Product $product): bool"));
        String ctl = c.get("app/Http/Controllers/ProductController.php").after;
        assertTrue(ctl.contains("Gate::authorize('viewAny', Product::class);"), ctl);
        assertTrue(ctl.contains("Gate::authorize('update', $product);"), ctl);
        assertTrue(ctl.contains("use Illuminate\\Support\\Facades\\Gate;"), ctl);
        apply(pol.changes);
        lint(pol.changes);
        // with Spatie: permissions
        tp.file("composer.json", tp.read("composer.json").replace("\"laravel/framework\"", "\"spatie/laravel-permission\": \"^6.0\", \"laravel/framework\""));
        Generators.Result sp = new Generators(tp.profile()).policy("Category");
        Map<String, Change> s = TestProject.byPath(sp.changes);
        assertTrue(s.get("app/Policies/CategoryPolicy.php").after.contains("$user->can('edit categories')"));
        assertTrue(s.get("database/seeders/CategoryPermissionSeeder.php").after.contains("Permission::firstOrCreate"));
        apply(sp.changes);
        lint(sp.changes);

        Generators.Result fs = new Generators(tp.profile()).factoryAndSeeder("Category", 25);
        Map<String, Change> f = TestProject.byPath(fs.changes);
        assertTrue(f.get("database/factories/CategoryFactory.php").after.contains("'name' =>"));
        assertTrue(f.get("app/Models/Category.php").after.contains("use HasFactory;"));
        assertTrue(f.get("database/seeders/CategorySeeder.php").after.contains("Category::factory()->count(25)->create();"));
        assertTrue(f.get("database/seeders/DatabaseSeeder.php").after.contains("$this->call(CategorySeeder::class);"));
        apply(fs.changes);
        lint(fs.changes);

        // tests for a controller the generator did not write: delete the CRUD's own tests first
        Files.deleteIfExists(dir.resolve("tests/Feature/ProductCrudTest.php"));
        Generators.Result t = new Generators(tp.profile()).controllerTests("Product");
        String test = t.changes.get(0).after;
        assertEquals("tests/Feature/ProductControllerTest.php", t.changes.get(0).path);
        assertTrue(test.contains("public function test_opens_products_index(): void"), test);
        assertTrue(test.contains("->assertSessionHasErrors(['name', 'sku', 'price', 'notes'])"), test);
        assertTrue(test.indexOf("test_opens_products_index") < test.indexOf("test_opens_products_create")
                && test.indexOf("test_updates_a_product") < test.indexOf("test_deletes_a_product"), "the resource's order");
        assertTrue(test.contains("$this->assertModelMissing($product);"), test);
        apply(t.changes);
        lint(t.changes);
    }
}
