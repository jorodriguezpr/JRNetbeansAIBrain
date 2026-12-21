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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Keeps personal data, PHI and secrets out of what is sent to the AI, so that only code goes out.
 * <ul>
 * <li>Files that hold data rather than code (CSV, SQL dumps, logs, spreadsheets, X12/HL7, .env, storage/,
 * backups...) are left out of the question.</li>
 * <li>Values that look private (e-mails, phone numbers, SSNs, card numbers, Medicare ids, public IPs, keys and
 * passwords, values of fields such as date_of_birth, mrn, patient_id, first_name, address..., and your own
 * list of private words) are replaced by placeholders like {@code __EMAIL_1__}.</li>
 * <li>The placeholders in the answer are put back locally ({@link #restore}), so the files written to the
 * project keep the real values. The real values never leave the PC.</li>
 * </ul>
 * Pattern based: it lowers the risk, it is not a guarantee (a patient's name in free text is not detected
 * unless it is in the private words list). No NetBeans API here (unit tested).
 */
public final class PrivacyGuard {

    private PrivacyGuard() {
    }

    /** The placeholders of one chat: the same value always gets the same placeholder. Kept only on this PC. */
    public static final class Vault {
        private final Map<String, String> toToken = new HashMap<>();
        private final Map<String, String> toValue = new HashMap<>();
        private final Map<String, Integer> counters = new HashMap<>();

        synchronized String token(String kind, String value) {
            String t = toToken.get(kind + "\u0000" + value);
            if (t != null) {
                return t;
            }
            int n = counters.merge(kind, 1, Integer::sum);
            t = "__" + kind + "_" + n + "__";
            toToken.put(kind + "\u0000" + value, t);
            toValue.put(t, value);
            return t;
        }

        synchronized String value(String token) {
            return toValue.get(token);
        }

        public synchronized int size() {
            return toValue.size();
        }

        /** kind -> how many different values got a placeholder so far. */
        public synchronized Map<String, Integer> counts() {
            return new LinkedHashMap<>(counters);
        }

        public synchronized void clear() {
            toToken.clear();
            toValue.clear();
            counters.clear();
        }
    }

    /** What {@link #scrub} did. */
    public static final class Result {
        public final String text;
        /** kind -> how many values were replaced (e.g. EMAIL -> 3). */
        public final Map<String, Integer> found;
        /** Project files left out because they hold data, not code. */
        public final List<String> droppedFiles;

        Result(String text, Map<String, Integer> found, List<String> droppedFiles) {
            this.text = text;
            this.found = found;
            this.droppedFiles = droppedFiles;
        }

        public boolean changed() {
            return !found.isEmpty() || !droppedFiles.isEmpty();
        }

        /** "3 e-mails, 1 phone number; 2 data files left out: a.csv, b.sql" - never the values. */
        public String summary() {
            List<String> parts = new ArrayList<>();
            for (Map.Entry<String, Integer> e : found.entrySet()) {
                parts.add(e.getValue() + " " + label(e.getKey(), e.getValue()));
            }
            String s = parts.isEmpty() ? "" : "replaced " + String.join(", ", parts);
            if (!droppedFiles.isEmpty()) {
                s += (s.isEmpty() ? "" : "; ") + droppedFiles.size() + " data file" + (droppedFiles.size() == 1 ? "" : "s")
                        + " left out: " + String.join(", ", droppedFiles);
            }
            return s;
        }
    }

    /** "2 e-mail addresses, 1 phone number" for kind -> count (never the values). */
    public static String describe(Map<String, Integer> counts) {
        List<String> parts = new ArrayList<>();
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            if (e.getValue() > 0) {
                parts.add(e.getValue() + " " + label(e.getKey(), e.getValue()));
            }
        }
        return String.join(", ", parts);
    }

    private static String label(String kind, int n) {
        String one;
        switch (kind) {
            case "EMAIL": one = "e-mail address"; break;
            case "PHONE": one = "phone number"; break;
            case "SSN": one = "social security number"; break;
            case "CARD": one = "card number"; break;
            case "MEDICARE": one = "Medicare id"; break;
            case "IP": one = "IP address"; break;
            case "SECRET": one = "password/key"; break;
            case "PHI": one = "personal/health field value"; break;
            case "PRIVATE": one = "private word"; break;
            default: one = kind.toLowerCase(Locale.ROOT);
        }
        return n == 1 ? one : one + (one.endsWith("s") ? "es" : "s");
    }

    // ------------------------------------------------------------------ files

    private static final Set<String> DATA_EXT = Set.of(
            "csv", "tsv", "xls", "xlsx", "xlsm", "ods", "numbers", "sqlite", "sqlite3", "db", "mdb", "accdb", "dbf",
            "log", "bak", "dump", "dmp", "old", "orig", "tmp", "txt", "dat", "ndjson", "jsonl", "parquet", "avro",
            "pdf", "doc", "docx", "rtf", "odt", "eml", "msg", "mbox", "vcf", "ics",
            "hl7", "x12", "edi", "834", "835", "837", "270", "271", "276", "277", "278", "999",
            "pem", "key", "crt", "cer", "p12", "pfx", "jks", "keystore", "kdbx", "gpg", "asc",
            "zip", "gz", "tgz", "7z", "rar", "tar",
            "png", "jpg", "jpeg", "gif", "bmp", "tif", "tiff", "webp", "heic", "dcm", "mp3", "mp4", "wav");
    /** Code file types: only left out when they sit in a storage/log/backup folder. */
    private static final Set<String> CODE_EXT = Set.of(
            "php", "phtml", "js", "mjs", "cjs", "ts", "tsx", "jsx", "vue", "svelte", "css", "scss", "sass", "less",
            "html", "htm", "twig", "java", "kt", "py", "rb", "go", "rs", "cs", "c", "cpp", "h", "hpp", "swift",
            "xml", "yml", "yaml", "neon", "md", "sh", "ps1", "bat", "cmd", "gradle", "properties", "toml", "ini");
    /** Always data, whatever the file type. */
    private static final Pattern STRONG_DIR = Pattern.compile(
            "(?i)(^|/)(storage|logs?|backups?|dumps?|database/(data|dumps?|backups?|seed-data)|\\.git|\\.ssh)/");
    /** Data folders for non-code files (app/Data/*.php classes are code and still go). */
    private static final Pattern WEAK_DIR = Pattern.compile(
            "(?i)(^|/)(exports?|imports?|uploads?|private|secrets?|data|datasets?|fixtures)/");

    /** True when the file holds data (or secrets) rather than code and must not be sent. */
    public static boolean isDataFile(String path) {
        if (path == null) {
            return false;
        }
        String p = path.replace('\\', '/').trim();
        String name = p.substring(p.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
        int dot = name.lastIndexOf('.');
        String ext = dot < 0 ? "" : name.substring(dot + 1);
        boolean code = CODE_EXT.contains(ext) || name.endsWith(".blade.php");
        if (name.equals(".env") || name.startsWith(".env.") || name.endsWith(".env") || name.startsWith("id_rsa")
                || name.startsWith("id_ed25519") || name.equals(".npmrc") || name.equals(".pgpass") || name.equals("auth.json")
                || name.equals("credentials.json") || (!code && name.contains("secret"))) {
            return !name.equals(".env.example");
        }
        if (STRONG_DIR.matcher(p).find()) {
            return true;
        }
        if (code) {
            return false;
        }
        if (WEAK_DIR.matcher(p).find()) {
            return true;
        }
        if (ext.equals("sql")) {
            return !p.toLowerCase(Locale.ROOT).contains("migration"); // a dump, not a migration
        }
        if (ext.equals("txt")) {
            return !(name.equals("robots.txt") || name.equals("requirements.txt") || name.equals("cmakelists.txt"));
        }
        return DATA_EXT.contains(ext);
    }

    /** A file section of a prompt, as a prompt may hold it: "=== FILE: path ... ===" + a fenced block. */
    private static final Pattern FILE_SECTION = Pattern.compile(
            "(?m)^=== FILE: (\\S+)[^\\n]*===\\n(```|~~~~)[^\\n]*\\n[\\s\\S]*?\\n\\2\\n\\n?");

    // ------------------------------------------------------------------ values

    private static final class Rule {
        final String kind;
        final Pattern pattern;
        final int group; // the group holding the private value

        Rule(String kind, String regex, int group) {
            this.kind = kind;
            this.pattern = Pattern.compile(regex);
            this.group = group;
        }
    }

    private static final String FIELDS = "dob|date_?of_?birth|birth_?date|birth_?day|fecha_?nac(?:imiento)?|ssn|social_?security(?:_?number)?"
            + "|mrn|medical_?record(?:_?(?:number|no))?|patient_?(?:id|name|number)|member_?(?:id|number)|subscriber_?(?:id|number)"
            + "|policy_?(?:number|no)|insurance_?(?:id|number)|medicaid_?(?:id|number)|medicare_?(?:id|number)|mbi|npi"
            + "|diagnosis|icd_?10|first_?name|last_?name|middle_?name|full_?name|maiden_?name|nombre|apellidos?|given|family"
            + "|record_?(?:number|no)|address(?:_?line)?[12]?|street(?:_?address)?|direccion|city|ciudad|zip(?:_?code)?|postal_?code|phone(?:_?number)?"
            + "|mobile|cell(?:_?phone)?|telefono|driver_?licen[cs]e|passport(?:_?number)?|tax_?id|ein|account_?number|routing_?number";

    private static final List<Rule> RULES = List.of(
            new Rule("SECRET", "-----BEGIN [A-Z ]*PRIVATE KEY-----[\\s\\S]*?-----END [A-Z ]*PRIVATE KEY-----", 0),
            new Rule("SECRET", "\\b(sk-ant-[A-Za-z0-9_-]{20,}|sk-(?:proj-)?[A-Za-z0-9_-]{20,}|gh[pousr]_[A-Za-z0-9]{30,}"
                    + "|github_pat_[A-Za-z0-9_]{30,}|AKIA[0-9A-Z]{16}|AIza[0-9A-Za-z_-]{35}|xox[abprs]-[A-Za-z0-9-]{10,}"
                    + "|(?:sk|rk|pk)_(?:live|test)_[A-Za-z0-9]{16,}|eyJ[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}|base64:[A-Za-z0-9+/]{30,}={0,2})", 1),
            // password = 'x', 'api_key' => "x", token: "x", 'stripe_secret' => 'x' (values that look like secrets, not
            // rules like 'required|min:8')
            new Rule("SECRET", "(?i)(?<![A-Za-z0-9])(?:[A-Za-z0-9]*_)?(?:password|passwd|pwd|pass|secret|api_?key|access_?key|access_?token|auth_?token|bearer"
                    + "|client_?secret|private_?key|token|app_?key|db_?password)['\"]?\\s*(?:=>|=|:)\\s*['\"]([^'\"\\s|]{6,})['\"]", 1),
            // URLs with a password: scheme://user:pass@host
            new Rule("SECRET", "[a-zA-Z][a-zA-Z0-9+.-]*://[^\\s:/@'\"]+:([^\\s@'\"]+)@", 1),
            // 'date_of_birth' => '1980-02-03', "mrn": "12345", first_name = 'Maria'
            new Rule("PHI", "(?i)(?<![-\\w.])(?:" + FIELDS + ")['\"]?\\s*(?:=>|=|:)\\s*['\"]([^'\"\\n]{1,120})['\"]", 1),
            // <input name="first_name" value="Maria">
            new Rule("PHI", "(?i)name=['\"](?:" + FIELDS + ")['\"][^>]*?\\bvalue=['\"]([^'\"{}$<]{1,120})['\"]", 1),
            new Rule("EMAIL", "(?<![A-Za-z0-9._%+-])([A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,})(?![A-Za-z0-9-])", 1),
            new Rule("SSN", "(?<![\\w-])((?!000|666|9\\d\\d)\\d{3}-(?!00)\\d{2}-(?!0000)\\d{4})(?![\\w-])", 1),
            new Rule("CARD", "(?<![\\w-])((?:3[47]\\d{2}|4\\d{3}|5[1-5]\\d{2}|6(?:011|5\\d{2}))[ -]?\\d{4}[ -]?\\d{4}[ -]?\\d{1,4})(?![\\w-])", 1),
            new Rule("MEDICARE", "\\b([1-9][AC-HJKMNP-RT-Y][AC-HJKMNP-RT-Y0-9]\\d-?[AC-HJKMNP-RT-Y][AC-HJKMNP-RT-Y0-9]\\d-?"
                    + "[AC-HJKMNP-RT-Y]{2}\\d{2})\\b", 1),
            new Rule("PHONE", "(?<![\\w.+-])((?:\\+?1[ .-]?)?\\(?[2-9]\\d{2}\\)?[ .-]\\d{3}[ .-]\\d{4})(?![\\w.-])", 1),
            new Rule("IP", "(?<![\\w.])((?:\\d{1,3}\\.){3}\\d{1,3})(?![\\w.])", 1));

    private static final Pattern RULE_WORDS = Pattern.compile(
            "(?i)^(required|nullable|sometimes|string|integer|numeric|email|date|boolean|confirmed|text|hidden|password|"
            + "varchar|int|bigint|enum|tel|number|true|false|null|none|yes|no|n/a|\\*+|x+|\\.\\.\\.|"
            + "(?:max|min|size|between|digits|regex|unique|exists|in|before|after|date_format):.*)$");

    private static final Pattern TOKEN = Pattern.compile("__([A-Z]+)_(\\d+)__");

    private static boolean skip(String kind, String value, String key) {
        String v = value.strip();
        if (v.isEmpty() || TOKEN.matcher(v).find() || v.startsWith("$") || v.startsWith("{{") || v.contains("{{")
                || v.startsWith("{!!") || v.startsWith("@") || v.contains("::") || v.contains("->")) {
            return true;
        }
        switch (kind) {
            case "EMAIL": {
                String d = v.substring(v.indexOf('@') + 1).toLowerCase(Locale.ROOT);
                if (v.toLowerCase(Locale.ROOT).startsWith("git@")) {
                    return true; // git@github.com:owner/repo.git is an ssh address, not a person
                }
                // examples, test domains and package-style addresses like vendor@1.2 never reach here (TLD letters)
                return d.matches("(.*\\.)?(example\\.(com|org|net)|example|test|invalid|localhost|local)")
                        || v.toLowerCase(Locale.ROOT).matches("(noreply|no-reply|user|test|admin|someone|john\\.doe|jane\\.doe)@example\\..*");
            }
            case "IP": {
                String[] o = v.split("\\.");
                int[] n = new int[4];
                for (int k = 0; k < 4; k++) {
                    n[k] = Integer.parseInt(o[k]);
                    if (n[k] > 255) {
                        return true;
                    }
                }
                return n[0] == 127 || n[0] == 0 || n[0] == 10 || n[0] >= 224 || (n[0] == 192 && n[1] == 168)
                        || (n[0] == 172 && n[1] >= 16 && n[1] <= 31) || (n[0] == 169 && n[1] == 254);
            }
            case "CARD":
                return !luhn(v.replaceAll("[ -]", ""));
            case "SECRET":
                // placeholders and obvious non-secrets
                return RULE_WORDS.matcher(v).matches() || v.matches("(?i)(your[-_ ].*|change[-_ ]?me.*|example.*|x{3,}|<.*>|\\*+)")
                        || v.contains("\\") // a class name: 'auth.password' => 'Illuminate\\Auth\\...'
                        || v.matches("[A-Z0-9_]+") && v.contains("_") // an env NAME, e.g. 'DB_PASSWORD'
                        || v.matches("[a-z_.]+"); // a key / translation id
            case "PHI": {
                if (RULE_WORDS.matcher(v).matches() || v.contains("|")) {
                    return true; // validation rules, column types
                }
                if (!value.equals(v)) {
                    return true; // a piece of a message joined with code: 'npi' => 'A '.$type.' already...'
                }
                if (v.matches("(?s).*[()\\[\\]{}^*\\\\<>;].*")) {
                    return true; // code or a regex, not a value: /Address="([^"]*)"/
                }
                if (v.matches("(?i)(https?|urn|oid):.*")) {
                    return true; // code system URLs: 'npi' => 'http://hl7.org/fhir/sid/us-npi'
                }
                if (v.split("\\s+").length >= 4
                        && v.matches("(?i).*\\b(the|is|are|has|have|must|already|please|this|that|with|for|not|of|to)\\b.*")) {
                    return true; // a message: 'npi' => 'This provider already has this NPI.'
                }
                // labels like 'first_name' => 'First name'
                String a = v.replaceAll("[\\s_-]", "").toLowerCase(Locale.ROOT);
                String b = key.replaceAll("[\\s_'\"-]", "").toLowerCase(Locale.ROOT);
                return a.equals(b) || b.startsWith(a) || v.matches("[a-z_.]+") || v.matches("(?i)(enter|your|e\\.g\\.|ej\\.|ex:).*");
            }
            default:
                return false;
        }
    }

    private static boolean luhn(String digits) {
        int sum = 0;
        boolean dbl = false;
        for (int i = digits.length() - 1; i >= 0; i--) {
            int d = digits.charAt(i) - '0';
            if (d < 0 || d > 9) {
                return false;
            }
            if (dbl) {
                d *= 2;
                if (d > 9) {
                    d -= 9;
                }
            }
            sum += d;
            dbl = !dbl;
        }
        return digits.length() >= 13 && sum % 10 == 0;
    }

    /**
     * Remove data files and private values from {@code prompt}.
     *
     * @param privateWords extra words/names that are always private (case-insensitive, may be empty)
     */
    public static Result scrub(String prompt, Vault vault, List<String> privateWords) {
        Map<String, Integer> found = new LinkedHashMap<>();
        List<String> dropped = new ArrayList<>();
        String t = prompt == null ? "" : prompt;

        // 1. data files out
        Matcher fm = FILE_SECTION.matcher(t);
        StringBuilder sb = new StringBuilder();
        while (fm.find()) {
            String path = fm.group(1);
            if (isDataFile(path)) {
                dropped.add(path);
                fm.appendReplacement(sb, Matcher.quoteReplacement("=== FILE: " + path
                        + " === (not sent: it holds data, not code - privacy filter)\n\n"));
            } else {
                fm.appendReplacement(sb, Matcher.quoteReplacement(fm.group()));
            }
        }
        fm.appendTail(sb);
        t = sb.toString();

        // 2. the user's private words
        if (privateWords != null) {
            for (String w : privateWords) {
                String word = w == null ? "" : w.strip();
                if (word.length() < 3 || word.startsWith("#")) {
                    continue;
                }
                Pattern p = Pattern.compile("(?i)(?<![\\w])" + Pattern.quote(word) + "(?![\\w])");
                t = replace(t, p, 0, "PRIVATE", vault, found, null);
            }
        }

        // 3. patterns
        for (Rule r : RULES) {
            t = replace(t, r.pattern, r.group, r.kind, vault, found, r);
        }
        return new Result(t, found, dropped);
    }

    private static String replace(String t, Pattern p, int group, String kind, Vault vault, Map<String, Integer> found, Rule rule) {
        Matcher m = p.matcher(t);
        StringBuilder out = new StringBuilder();
        int last = 0;
        while (m.find()) {
            int s = m.start(group);
            int e = m.end(group);
            if (s < 0) {
                continue;
            }
            String value = t.substring(s, e);
            String key = rule == null ? "" : t.substring(m.start(), s);
            if (TOKEN.matcher(value).find() || (rule != null && skip(kind, value, key))) {
                continue;
            }
            if (s < last) {
                continue;
            }
            out.append(t, last, s).append(vault.token(kind, value));
            found.merge(kind, 1, Integer::sum);
            last = e;
        }
        out.append(t.substring(last));
        return out.toString();
    }

    /** Put the real values back in place of the placeholders (answer text and code). */
    public static String restore(String text, Vault vault) {
        if (text == null || text.isEmpty() || vault.size() == 0) {
            return text;
        }
        String cur = text;
        for (int round = 0; round < 3; round++) { // a value may hold another placeholder
            Matcher m = TOKEN.matcher(cur);
            StringBuilder out = new StringBuilder();
            boolean any = false;
            while (m.find()) {
                String v = vault.value(m.group());
                any |= v != null;
                m.appendReplacement(out, Matcher.quoteReplacement(v == null ? m.group() : v));
            }
            m.appendTail(out);
            cur = out.toString();
            if (!any) {
                break;
            }
        }
        return cur;
    }

    /** Note added in front of a question when something was replaced. */
    public static String placeholderNote() {
        return "NOTE: private values in this message were replaced by placeholders such as __EMAIL_1__ or __PHI_2__."
                + " Keep every placeholder exactly as written in your answer and in the code.";
    }
}
