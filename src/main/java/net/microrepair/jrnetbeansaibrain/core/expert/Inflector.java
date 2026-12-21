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

import java.util.Locale;
import java.util.Map;

/** Laravel-style names: plural and singular (English, and the common Spanish endings), StudlyCase, snake_case. */
public final class Inflector {

    private Inflector() {
    }

    private static final Map<String, String> IRREGULAR = Map.ofEntries(Map.entry("person", "people"),
            Map.entry("child", "children"), Map.entry("man", "men"), Map.entry("woman", "women"),
            Map.entry("mouse", "mice"), Map.entry("goose", "geese"), Map.entry("tooth", "teeth"),
            Map.entry("foot", "feet"), Map.entry("datum", "data"), Map.entry("medium", "media"),
            Map.entry("analysis", "analyses"), Map.entry("criterion", "criteria"));
    private static final java.util.Set<String> SAME = java.util.Set.of("equipment", "information", "news", "series",
            "species", "data", "media", "feedback", "staff", "inventory_data", "metadata");

    /**
     * The plural the way Laravel's own (English) inflector makes it, so the table name matches the model:
     * "category" -> "categories", "box" -> "boxes", "shelf" -> "shelves", "producto" -> "productos". A Spanish word
     * such as "proveedor" becomes "proveedors" here too; the generators then give the model its real table name.
     */
    public static String plural(String word) {
        String w = word.toLowerCase(Locale.ROOT);
        int us = w.lastIndexOf('_');
        if (us >= 0) {
            return w.substring(0, us + 1) + plural(w.substring(us + 1));
        }
        if (w.isEmpty() || SAME.contains(w)) {
            return w;
        }
        if (IRREGULAR.containsKey(w)) {
            return IRREGULAR.get(w);
        }
        if (IRREGULAR.containsValue(w)) {
            return w;
        }
        if (w.endsWith("y") && w.length() > 1 && "aeiou".indexOf(w.charAt(w.length() - 2)) < 0) {
            return w.substring(0, w.length() - 1) + "ies";
        }
        if (w.endsWith("quiz")) {
            return w + "zes";
        }
        if (w.endsWith("s") || w.endsWith("x") || w.endsWith("z") || w.endsWith("ch") || w.endsWith("sh")) {
            // "status" -> "statuses"; a word that is already plural ("products") stays
            return isPlural(w) ? w : w + "es";
        }
        if (w.matches(".*[lr]f") || w.endsWith("fe") && !w.endsWith("ffe")) {
            return w.substring(0, w.length() - (w.endsWith("fe") ? 2 : 1)) + "ves"; // "shelf", "knife"
        }
        if (w.matches(".*(?:buffal|her|potat|tomat|volcan)o")) {
            return w + "es";
        }
        return w + "s";
    }

    /** True for "products", "categories", "statuses"; false for "status", "class", "address". */
    static boolean isPlural(String w) {
        if (IRREGULAR.containsValue(w) || SAME.contains(w)) {
            return true;
        }
        if (w.endsWith("ss") || w.endsWith("us") || w.endsWith("is") || w.endsWith("os") && w.length() <= 3) {
            return false;
        }
        return w.endsWith("s");
    }

    /** "categories" -> "category", "boxes" -> "box", "productos" -> "producto", "clientes" -> "cliente". */
    public static String singular(String word) {
        String w = word.toLowerCase(Locale.ROOT);
        int us = w.lastIndexOf('_');
        if (us >= 0) {
            return w.substring(0, us + 1) + singular(w.substring(us + 1));
        }
        if (SAME.contains(w)) {
            return w;
        }
        for (Map.Entry<String, String> e : IRREGULAR.entrySet()) {
            if (e.getValue().equals(w)) {
                return e.getKey();
            }
        }
        if (IRREGULAR.containsKey(w) || !isPlural(w)) {
            return w;
        }
        if (w.endsWith("ies") && w.length() > 4) {
            return w.substring(0, w.length() - 3) + "y";
        }
        if (w.endsWith("iones")) {
            return w.substring(0, w.length() - 5) + "ion";
        }
        if (w.endsWith("sses") || w.endsWith("shes") || w.endsWith("ches") || w.endsWith("xes") || w.endsWith("zzes")
                || w.matches(".*(?:tus|nus|pus|rus|bus|alias)es")) {
            return w.substring(0, w.length() - (w.endsWith("zzes") ? 3 : 2));
        }
        if (w.matches(".*[lr]ves")) {
            return w.substring(0, w.length() - 3) + "f"; // "shelves" -> "shelf"
        }
        if (w.matches(".*(?:buffal|her|potat|tomat|volcan)oes")) {
            return w.substring(0, w.length() - 2);
        }
        if (w.endsWith("ores") || w.endsWith("dades") || w.endsWith("tades") || w.endsWith("ales") && w.length() > 7) {
            return w.substring(0, w.length() - 2); // "proveedores" -> "proveedor"
        }
        return w.substring(0, w.length() - 1);
    }

    /** "order_items", "order item", "order-items" -> "OrderItems". */
    public static String studly(String s) {
        StringBuilder b = new StringBuilder();
        for (String part : s.split("[_\\-\\s]+")) {
            if (!part.isEmpty()) {
                b.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
            }
        }
        return b.toString();
    }

    /** "OrderItem" -> "order_item", "birth date" -> "birth_date". */
    public static String snake(String s) {
        String t = s.trim().replaceAll("([a-z0-9])([A-Z])", "$1_$2").replaceAll("[\\s\\-]+", "_");
        return t.toLowerCase(Locale.ROOT).replaceAll("_+", "_");
    }

    /** "order_item" -> "orderItem". */
    public static String camel(String s) {
        String st = studly(s);
        return st.isEmpty() ? st : Character.toLowerCase(st.charAt(0)) + st.substring(1);
    }

    /** "order_items" -> "order-items" (URLs and view folders). */
    public static String kebab(String s) {
        return snake(s).replace('_', '-');
    }

    private static final java.util.Set<String> ACRONYMS = java.util.Set.of("sku", "url", "ip", "vat", "iva", "rfc",
            "nit", "dni", "api", "uuid", "id", "pdf", "sms", "faq", "seo", "isbn", "upc", "ean", "cpu", "gpu", "os");

    /** "due_date" -> "Due date", "category_id" -> "Category", "sku" -> "SKU". */
    public static String label(String column) {
        String c = column.endsWith("_id") ? column.substring(0, column.length() - 3) : column;
        StringBuilder b = new StringBuilder();
        for (String w : c.split("_")) {
            if (w.isEmpty()) {
                continue;
            }
            b.append(b.length() == 0 ? "" : " ").append(ACRONYMS.contains(w) ? w.toUpperCase(Locale.ROOT) : w);
        }
        String t = b.toString();
        return t.isEmpty() ? t : Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    /** "Product" -> "products" (Laravel's table name for a model). */
    public static String table(String model) {
        return plural(snake(model));
    }

    /** "products" -> "Product". */
    public static String model(String tableOrWord) {
        return studly(singular(snake(tableOrWord)));
    }
}
