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
package net.microrepair.jrnetbeansaibrain.core.forms;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.microrepair.jrnetbeansaibrain.core.ChatClient;
import net.microrepair.jrnetbeansaibrain.core.Json;
import net.microrepair.jrnetbeansaibrain.core.PrivacyGuard;

/**
 * Asks the AI to turn the draft schema and the document outline into a clean form: sections, field
 * types, required fields, options, repeating groups and show-if conditions. The answer is checked with
 * {@link FormSchema#normalize}; one retry with the problems; the draft is kept when the AI fails or drops
 * too many fields. With a privacy vault, what is sent is scrubbed and the answer restored.
 */
public final class FormRefiner {

    /** Result of a refinement. */
    public static final class Result {
        public Map<String, Object> form;
        public boolean refined;
        public final List<String> warnings = new ArrayList<>();
        public String privacy = "";
    }

    private FormRefiner() {
    }

    static final String SYSTEM = "You convert paper and PDF/Word forms into a JSON form definition for a web "
            + "application (Laravel). Answer with ONE JSON object only, no explanation, no code fences.\n\n"
            + "FORMAT (schema \"" + FormSchema.VERSION + "\"):\n"
            + "{\"schema\":\"" + FormSchema.VERSION + "\",\"id\":\"kebab-case-id\",\"title\":\"...\",\"description\":\"...\","
            + "\"submit_label\":\"Submit\",\"source\":{...keep as given...},\"sections\":[{\"id\":\"kebab-id\","
            + "\"title\":\"...\",\"description\":\"\",\"fields\":[FIELD,...]}]}\n"
            + "FIELD: {\"name\":\"snake_case\",\"label\":\"...\",\"type\":TYPE,\"required\":true|false,"
            + "\"width\":\"full\"|\"half\"|\"third\", optional: \"help\",\"placeholder\",\"default\",\"maxlength\",\"min\","
            + "\"max\",\"step\",\"rows\",\"pattern\" (JS/PHP regex without slashes),\"accept\" (file types),"
            + "\"options\":[{\"value\":\"snake_value\",\"label\":\"Shown text\"}] (select/radio/checkboxes),"
            + "\"show_if\":{\"field\":\"other_field_name\",\"equals\":\"value\"} (or \"not_equals\", \"in\":[...], "
            + "\"filled\":true, \"checked\":true), repeater: \"min_rows\",\"max_rows\",\"initial_rows\",\"fields\":[FIELD...]}\n"
            + "TYPE: text, textarea, email, tel, number, date, time, select, radio, checkbox (one yes/no box), "
            + "checkboxes (several choices), signature, file, repeater (a table or list the user fills row by row), "
            + "heading, paragraph ({\"type\":\"paragraph\",\"text\":\"instructions\"}).\n\n"
            + "RULES:\n"
            + "- Keep EVERY question of the document, in the same order and grouped in the document's sections. "
            + "Do not invent questions. Use the document's wording for labels (shorten only obvious leaders like "
            + "'Please write your').\n"
            + "- Choose the right type: dates -> date, e-mail -> email, phone/fax -> tel, amounts/ages/weights -> number, "
            + "long answers -> textarea, 'Yes / No' -> radio, one choice of 4+ -> select or radio, 'check all that "
            + "apply' -> checkboxes, signature lines -> signature, a 'Date' next to a signature -> date.\n"
            + "- Tables with a header and empty rows (medications, family members, previous employers...) -> repeater "
            + "with one column field per header.\n"
            + "- Several blank answer lines under one question are ONE textarea, never extra fields.\n"
            + "- Repeaters: min_rows 0 (people may have nothing to list) unless the document requires at least one "
            + "row; mark the main column required so a started row is complete.\n"
            + "- Single-choice questions (sex, marital status, yes/no, 'select one', ratings) are radio (or select for 6+ "
            + "options) even when the draft says checkboxes; checkboxes only when several answers make sense "
            + "('check all that apply', symptoms, conditions).\n"
            + "- 'If yes, explain' / 'If other, specify' -> a field with show_if on the question it depends on.\n"
            + "- required: set it on purpose. true for the person's name, date of birth, the main contact field, "
            + "signatures, the date next to a signature, consent boxes, and anything the document marks with * or "
            + "'required'; false for optional details. Most real forms have several required fields.\n"
            + "- Keep short instructions and legal text as paragraph items where they appear.\n"
            + "- Names are unique snake_case in English, derived from the label (first_name, date_of_birth).\n"
            + "- Placeholders such as __EMAIL_1__ or __PHI_2__ are private values: keep them exactly as written.";

    /**
     * @param vault privacy vault (null = send as is)
     * @param words private words for the filter
     * @param status progress messages
     */
    public static Result refine(ChatClient client, DocModel doc, Map<String, Object> draft, PrivacyGuard.Vault vault,
            List<String> words, Consumer<String> status) throws IOException {
        Result res = new Result();
        res.form = draft;
        int draftFields = FormSchema.fieldCount(draft);
        boolean document = DocumentLayout.isDocument(draft);
        Map<String, Object> sent = draft;
        if (document) { // the places stay here; the AI only sees the slots
            sent = new java.util.LinkedHashMap<>(draft);
            sent.remove("document");
            sent.remove("layout");
        }
        String outline = doc.outline(60_000);
        String user = "DOCUMENT OUTLINE (read from " + doc.fileName + "; [FIELD ...] marks a fill-in place that was "
                + "detected, TABLE rows show cells):\n" + outline + "\n\nDRAFT JSON made by rules (improve it; it may "
                + (document ? "have wrong types and labels):\n" : "miss fields that are only visible in the text, or have "
                + "wrong types and labels):\n") + Json.write(sent) + "\n\nReturn the complete improved JSON object.";
        Map<String, Integer> before = vault == null ? Map.of() : vault.counts();
        if (vault != null) {
            user = PrivacyGuard.scrub(user, vault, words).text;
        }
        List<Map<String, Object>> messages = new ArrayList<>();
        messages.add(Json.obj("role", "system", "content", document ? SYSTEM + DocumentLayout.AI_RULES : SYSTEM));
        messages.add(Json.obj("role", "user", "content", user));
        for (int attempt = 1; attempt <= 2; attempt++) {
            status.accept(attempt == 1 ? "The AI is designing the form ..." : "The AI is fixing its JSON ...");
            int[] chars = {0};
            ChatClient.Reply r = client.chat(messages, null, new ChatClient.Stream() {
                @Override
                public void content(String text) {
                    chars[0] += text.length();
                    if (chars[0] % 2000 < text.length()) {
                        status.accept("The AI is writing the form JSON (" + chars[0] / 1000 + "k characters) ...");
                    }
                }
            });
            String answer = r.content.toString();
            if (vault != null) {
                answer = PrivacyGuard.restore(answer, vault);
            }
            Map<String, Object> parsed = parseJson(answer);
            List<String> problems = new ArrayList<>();
            List<String> warnings = new ArrayList<>();
            if (parsed == null) {
                problems.add("The answer was not one valid JSON object" + ("length".equals(r.doneReason)
                        ? " (it was cut by the output limit: raise \"Max answer tokens\" in the settings)" : "") + ".");
            } else {
                parsed.put("source", draft.get("source"));
                if (Json.str(parsed, "id", "").isBlank()) {
                    parsed.put("id", draft.get("id"));
                }
                problems.addAll(FormSchema.normalize(parsed, warnings));
                int n = FormSchema.fieldCount(parsed);
                if (problems.isEmpty() && draftFields >= 5 && n < draftFields * 0.6) {
                    problems.add("It has only " + n + " fields, but the document has about " + draftFields
                            + ". Keep every question.");
                }
            }
            if (problems.isEmpty()) {
                parsed.put("id", draft.get("id"));
                if (document) {
                    parsed = DocumentLayout.merge(draft, parsed, warnings);
                    FormSchema.normalize(parsed, warnings);
                }
                res.form = parsed;
                res.refined = true;
                res.warnings.addAll(warnings);
                break;
            }
            if (attempt == 2) {
                res.warnings.add("The AI's form could not be used (" + String.join(" ", problems)
                        + "); the form made by rules is kept.");
                break;
            }
            messages.add(Json.obj("role", "assistant", "content", r.content.toString()));
            messages.add(Json.obj("role", "user", "content", "Problems: " + String.join(" ", problems)
                    + " Answer again with the complete corrected JSON object only."));
        }
        if (vault != null) {
            Map<String, Integer> added = new java.util.LinkedHashMap<>();
            vault.counts().forEach((k, v) -> {
                int was = before.getOrDefault(k, 0);
                if (v > was) {
                    added.put(k, v - was);
                }
            });
            res.privacy = PrivacyGuard.describe(added);
        }
        return res;
    }

    /** The JSON object in an answer (code fences and text around it are ignored). */
    static Map<String, Object> parseJson(String answer) {
        if (answer == null) {
            return null;
        }
        String t = answer.trim();
        java.util.regex.Matcher fence = java.util.regex.Pattern.compile("```(?:json)?\\s*(\\{.*\\})\\s*```",
                java.util.regex.Pattern.DOTALL).matcher(t);
        if (fence.find()) {
            t = fence.group(1);
        }
        int a = t.indexOf('{');
        int z = t.lastIndexOf('}');
        if (a < 0 || z <= a) {
            return null;
        }
        Map<String, Object> m = Json.parseObjectOrNull(t.substring(a, z + 1));
        return m != null && m.get("sections") instanceof List ? m : null;
    }
}
