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
package net.microrepair.jrnetbeansaibrain.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class PrivacyGuardTest {

    @Test
    void dataFilesAreLeftOutCodeStays() {
        assertTrue(PrivacyGuard.isDataFile(".env"));
        assertTrue(PrivacyGuard.isDataFile("config/.env.production"));
        assertFalse(PrivacyGuard.isDataFile(".env.example"));
        assertTrue(PrivacyGuard.isDataFile("storage/app/patients.json"));
        assertTrue(PrivacyGuard.isDataFile("storage/logs/laravel.log"));
        assertTrue(PrivacyGuard.isDataFile("exports/members.csv"));
        assertTrue(PrivacyGuard.isDataFile("backup/db.sql"));
        assertTrue(PrivacyGuard.isDataFile("claims/batch.837"));
        assertTrue(PrivacyGuard.isDataFile("data/patients.xlsx"));
        assertTrue(PrivacyGuard.isDataFile("notes.txt"));
        assertFalse(PrivacyGuard.isDataFile("database/migrations/2024_01_01_create_users_table.php"));
        assertFalse(PrivacyGuard.isDataFile("database/migrations/schema.sql"));
        assertFalse(PrivacyGuard.isDataFile("app/Data/PatientData.php"));
        assertFalse(PrivacyGuard.isDataFile("app/Http/Controllers/SecretController.php"));
        assertFalse(PrivacyGuard.isDataFile("resources/views/patients/index.blade.php"));
        assertFalse(PrivacyGuard.isDataFile("composer.json"));
        assertFalse(PrivacyGuard.isDataFile("routes/web.php"));
    }

    @Test
    void fileSectionsOfDataFilesAreDropped() {
        String prompt = "PROJECT: x\n\n=== FILE: app/Models/User.php  (the file I am working on) ===\n```php\n<?php class User {}\n```\n\n"
                + "=== FILE: storage/app/export.csv  (named by me) ===\n```\nname,ssn\nMaria,123-45-6789\n```\n\n"
                + "MY REQUEST:\nfix it";
        PrivacyGuard.Result r = PrivacyGuard.scrub(prompt, new PrivacyGuard.Vault(), List.of());
        assertTrue(r.text.contains("class User"));
        assertFalse(r.text.contains("Maria"));
        assertFalse(r.text.contains("123-45-6789"));
        assertTrue(r.text.contains("=== FILE: storage/app/export.csv === (not sent"));
        assertEquals(List.of("storage/app/export.csv"), r.droppedFiles);
        assertTrue(r.text.endsWith("MY REQUEST:\nfix it"));
    }

    @Test
    void privateValuesAreReplacedAndRestored() {
        String code = String.join("\n",
                "<?php",
                "$patient = ['first_name' => 'Maria', 'last_name' => 'Rivera', 'date_of_birth' => '1980-02-03',",
                "    'mrn' => 'A123456', 'email' => 'maria.rivera@gmail.com', 'phone' => '787-555-1234'];",
                "$ssn = '123-45-6789';",
                "$card = '4111 1111 1111 1111';",
                "$mbi = '1EG4TE5MK73';",
                "$server = '203.0.113.45'; $local = '127.0.0.1'; $lan = '192.168.1.10';",
                "$apiKey = 'sk-proj-AbCdEf1234567890XyZaBcDeF';",
                "'password' => 'S3cr3tPassw0rd!',",
                "$dsn = 'mysql://root:hunter2pw@db.internal/app';",
                "'api_token' => 'Zq8vT3nW9mK4bZ7cY1pR', 'stripe_secret' => 'sk_" + "live_51HxQ2pR8vT3nW9mK4bZ7cY1',",
                "// contact: Dr. Smithson",
                "$fhir = ['given' => 'Lucia', 'family' => 'Ortega', 'city' => 'Ponce', 'record_number' => 'MRN-7781'];",
                "");
        PrivacyGuard.Vault v = new PrivacyGuard.Vault();
        PrivacyGuard.Result r = PrivacyGuard.scrub(code, v, List.of("Smithson"));
        for (String secret : List.of("Maria", "Rivera", "1980-02-03", "A123456", "maria.rivera@gmail.com", "787-555-1234",
                "123-45-6789", "4111 1111 1111 1111", "1EG4TE5MK73", "203.0.113.45", "sk-proj-AbCdEf1234567890XyZaBcDeF",
                "S3cr3tPassw0rd!", "hunter2pw", "Zq8vT3nW9mK4bZ7cY1pR", "sk_" + "live_51HxQ2pR8vT3nW9mK4bZ7cY1", "Smithson", "Lucia", "Ortega", "Ponce", "MRN-7781")) {
            assertFalse(r.text.contains(secret), "still in the text: " + secret);
        }
        assertTrue(r.text.contains("'127.0.0.1'"), "loopback kept");
        assertTrue(r.text.contains("'192.168.1.10'"), "private LAN address kept");
        assertTrue(r.text.contains("__PRIVATE_1__"));
        assertTrue(r.text.contains("<?php"));
        // the answer comes back with the placeholders: the real values are put back
        assertEquals(code, PrivacyGuard.restore(r.text, v));
        // same value, same placeholder
        PrivacyGuard.Result again = PrivacyGuard.scrub("mail maria.rivera@gmail.com", v, List.of());
        assertTrue(again.text.contains(v.token("EMAIL", "maria.rivera@gmail.com")));
        assertTrue(r.summary().contains("e-mail"));
    }

    @Test
    void ordinaryCodeIsNotTouched() {
        String code = String.join("\n",
                "<?php",
                "$request->validate(['first_name' => 'required|string|max:255', 'email' => 'required|email',",
                "    'password' => 'required|confirmed|min:8', 'phone' => 'nullable|string']);",
                "$table->string('first_name');",
                "$labels = ['first_name' => 'First name', 'address' => 'Address'];",
                "$x = config('services.mail.password');",
                "'password' => env('DB_PASSWORD'),",
                "$token = 'DB_PASSWORD';",
                "Mail::to('noreply@example.com');",
                "$v = '1.2.3'; $date = '2024-01-15'; $n = 1234567890; $port = 11435;",
                "<input name=\"first_name\" value=\"{{ old('first_name') }}\">",
                "'auth.password' => 'Illuminate\\\\Auth\\\\Passwords\\\\PasswordResetServiceProvider',",
                "\"url\": \"git@github.com:owner/repo.git\"",
                "body { font-family: 'Inter Display'; } .x { font-family: \"Segoe UI\" }",
                "public const NPI = 'http://hl7.org/fhir/sid/us-npi';",
                "throw ValidationException::withMessages(['npi' => 'This provider already has this NPI.']);",
                "value: /Address=\"([^\"]*)\"/i.exec(h),",
                "");
        PrivacyGuard.Result r = PrivacyGuard.scrub(code, new PrivacyGuard.Vault(), List.of());
        assertEquals(code, r.text, "changed: " + r.summary());
        assertFalse(r.changed());
    }
}
