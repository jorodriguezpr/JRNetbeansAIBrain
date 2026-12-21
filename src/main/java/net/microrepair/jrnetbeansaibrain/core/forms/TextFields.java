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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds the fields written into a line of form text: blank lines ("Name: ________"), check boxes
 * ("Sex: ☐ Male ☐ Female"), and fields already found by the extractor (DOCX form fields and content
 * controls), which the extractor marks in the text as {@code \u0001n\u0001} (n = index in its list).
 */
public final class TextFields {

    private TextFields() {
    }

    /** Characters and patterns that stand for an empty check box (or a ticked one in a blank form). */
    static final String BOX_CHARS = "☐☑☒□■▢◻◼⬜❏❐❑❒○◯●";
    private static final String BOX = "[" + BOX_CHARS + "]|\\[\\s?[xX]?\\s?\\](?!\\()|\\(\\s\\)";
    private static final String BLANK = "_{3,}|\\.{6,}|…{2,}|-{8,}";
    private static final Pattern TOKENS = Pattern.compile("(\u0001(\\d+)\u0001)|(" + BOX + ")|(" + BLANK + ")");

    /** What one line holds: its fields, and its text when it is not just labels for them. */
    public static final class Line {
        public final List<DocModel.Field> fields = new ArrayList<>();
        public String text = "";
    }

    /**
     * Read one line (paragraph or table cell).
     *
     * @param inline fields the extractor found inside the text (markers refer to them)
     */
    public static Line parse(String raw, List<DocModel.Field> inline, String source) {
        Line out = new Line();
        String text = raw == null ? "" : raw.replace('\t', ' ').replace(' ', ' ');
        Matcher m = TOKENS.matcher(text);
        List<int[]> spans = new ArrayList<>(); // start, end, kind (0 marker, 1 box, 2 blank), index
        while (m.find()) {
            if (m.group(1) != null) {
                int idx = Integer.parseInt(m.group(2));
                DocModel.Field f = idx < inline.size() ? inline.get(idx) : null;
                boolean box = f != null && "checkbox".equals(f.type) && f.label.isEmpty();
                spans.add(new int[] {m.start(), m.end(), box ? 1 : 0, idx});
            } else if (m.group(3) != null) {
                spans.add(new int[] {m.start(), m.end(), 1, -1});
            } else {
                spans.add(new int[] {m.start(), m.end(), 2, -1});
            }
        }
        String plain = TOKENS.matcher(text).replaceAll(" ").replaceAll("\\s+", " ").trim();
        if (spans.isEmpty()) {
            out.text = plain;
            return out;
        }
        boolean anyBox = spans.stream().anyMatch(s -> s[2] == 1);
        if (anyBox) {
            boxes(text, spans, inline, source, out);
            return out;
        }
        // blanks and fields: the text before each one is its label
        int last = 0;
        List<DocModel.Field> made = new ArrayList<>();
        for (int[] s : spans) {
            String before = clean(text.substring(last, s[0]));
            DocModel.Field f;
            if (s[2] == 0) {
                f = inline.get(s[3]);
                if (f.label.isEmpty()) {
                    f.label = before;
                } else if (!before.isEmpty() && !before.equalsIgnoreCase(f.label) && before.length() <= 80) {
                    f.help = f.help.isEmpty() ? f.label : f.help;
                    f.label = before;
                }
            } else {
                f = new DocModel.Field(before, "", source);
            }
            f.spans.add(new int[] {s[0], s[1]});
            made.add(f);
            last = s[1];
        }
        String after = clean(text.substring(last));
        if (!after.isEmpty()) {
            if (made.size() == 1 && made.get(0).label.isEmpty()) {
                made.get(0).label = after; // "____________ Signature"
            } else if (after.length() <= 40 && !made.isEmpty() && after.matches("(?i)\\(?[a-z/ .]{1,30}\\)?")) {
                DocModel.Field lastF = made.get(made.size() - 1);
                lastF.help = after.replaceAll("^\\(|\\)$", ""); // "___ (mm/dd/yyyy)"
            } else {
                out.text = after;
            }
        }
        for (DocModel.Field f : made) {
            if (f.type.isEmpty() || "text".equals(f.type)) {
                f.type = guessType(f.label, "text");
            }
            out.fields.add(f);
        }
        return out;
    }

    /** "Label: ☐ A ☐ B" -> one radio/checkboxes field; "☐ I agree" -> one checkbox. */
    private static void boxes(String text, List<int[]> spans, List<DocModel.Field> inline, String source, Line out) {
        int first = -1;
        for (int k = 0; k < spans.size(); k++) {
            if (spans.get(k)[2] == 1) {
                first = k;
                break;
            }
        }
        // fields before the first box keep their own labels ("Name: ____  Sex: ☐ M ☐ F")
        int last = 0;
        for (int k = 0; k < first; k++) {
            int[] s = spans.get(k);
            String before = clean(text.substring(last, s[0]));
            DocModel.Field f = s[2] == 0 ? inline.get(s[3]) : new DocModel.Field(before, "", source);
            if (f.label.isEmpty()) {
                f.label = before;
            }
            if (f.type.isEmpty()) {
                f.type = guessType(f.label, "text");
            }
            f.spans.add(new int[] {s[0], s[1]});
            out.fields.add(f);
            last = s[1];
        }
        String prefix = clean(text.substring(last, spans.get(first)[0]));
        List<String> options = new ArrayList<>();
        List<int[]> optionSpans = new ArrayList<>();
        DocModel.Field other = null;
        for (int k = first; k < spans.size(); k++) {
            int[] s = spans.get(k);
            if (s[2] != 1) {
                continue;
            }
            int end = text.length();
            for (int j = k + 1; j < spans.size(); j++) {
                if (spans.get(j)[2] == 1) {
                    end = spans.get(j)[0];
                    break;
                }
            }
            String seg = text.substring(s[1], end);
            boolean blankAfter = seg.matches("(?s).*(" + BLANK + ").*") || seg.contains("\u0001");
            String opt = clean(TOKENS.matcher(seg).replaceAll(" ")).replaceAll("[,;]+$", "").trim();
            if (opt.isEmpty()) {
                continue;
            }
            options.add(opt);
            optionSpans.add(new int[] {s[0], s[1]});
            if (blankAfter) {
                other = new DocModel.Field((prefix.isEmpty() ? "" : prefix + " - ") + opt + " (specify)", "text",
                        source);
                for (int j = k + 1; j < spans.size() && spans.get(j)[2] != 1; j++) {
                    if (spans.get(j)[2] != 1) {
                        other.spans.add(new int[] {spans.get(j)[0], spans.get(j)[1]});
                        break;
                    }
                }
            }
        }
        if (options.isEmpty()) {
            if (!prefix.isEmpty()) {
                DocModel.Field box = new DocModel.Field(prefix, "checkbox", source);
                box.spans.add(new int[] {spans.get(first)[0], spans.get(first)[1]});
                out.fields.add(box);
            }
            return;
        }
        DocModel.Field f;
        if (options.size() == 1 && prefix.isEmpty()) {
            f = new DocModel.Field(options.get(0), "checkbox", source);
        } else {
            f = new DocModel.Field(prefix, choiceType(prefix, options), source);
            f.options.addAll(options);
        }
        f.spans.addAll(optionSpans);
        out.fields.add(f);
        if (other != null) {
            out.fields.add(other);
        }
    }

    static String choiceType(String label, List<String> options) {
        String l = label.toLowerCase(Locale.ROOT);
        if (l.matches(".*(all that apply|check all|select all|mark all|todos los que|todas las que).*")) {
            return "checkboxes";
        }
        if (l.matches(".*(select one|check one|choose one|circle one|marque uno|seleccione uno).*")) {
            return "radio";
        }
        String all = String.join(" ", options).toLowerCase(Locale.ROOT);
        if (options.size() <= 3 || all.matches(".*\\b(yes|no|si|sí|male|female|masculino|femenino)\\b.*")) {
            return "radio";
        }
        return "checkboxes";
    }

    /** Label text without leaders, colons and marker leftovers. */
    static String clean(String s) {
        String t = s.replaceAll("\u0001\\d+\u0001", " ").replaceAll("(" + BLANK + ")", " ")
                .replaceAll("[" + BOX_CHARS + "]", " ").replace('\t', ' ').replaceAll("\\s+", " ").trim();
        t = t.replaceAll("^[,;|]+|[,;|]+$", "").trim();
        t = t.replaceAll("\\s*[:：]\\s*$", "").replaceAll("^\\d+[.)]\\s+(?=\\p{L})", "$0").trim();
        return t;
    }

    private static final Pattern W = Pattern.compile("[\\p{L}\\p{N}$#]+");

    /** The input type a label suggests (email, tel, date, signature...), else {@code def}. */
    public static String guessType(String label, String def) {
        String l = " " + label.toLowerCase(Locale.ROOT).replace('-', ' ') + " ";
        if (l.matches(".*\\b(e ?mail|correo)\\b.*")) {
            return "email";
        }
        if (l.matches(".*\\b(signature|sign here|firma)\\b.*")) {
            return "signature";
        }
        if (l.matches(".*\\b(phone|telephone|tel|fax|cell|mobile|celular|tel[eé]fono)\\b.*")) {
            return "tel";
        }
        if (l.matches(".*\\b(date|dob|d\\.o\\.b|birth ?date|born|fecha|nacimiento)\\b.*")
                || l.contains("mm/dd") || l.contains("dd/mm")) {
            return "date";
        }
        if (l.matches(".*\\b(time|hora)\\b.*") && !l.matches(".*\\b(times|full time|part time|how long)\\b.*")) {
            return "time";
        }
        if (l.matches(".*\\b(age|edad|weight|height|peso|estatura|amount|quantity|qty|number of|how many|cantidad"
                + "|monto|total|years|a[nñ]os)\\b.*") || l.contains("# of") || l.contains("$")) {
            return "number";
        }
        if (l.matches(".*\\b(comments?|explain|describe|description|notes?|reason|history|details|other information"
                + "|comentarios|explique|describa|notas|motivo|historial)\\b.*")) {
            return "textarea";
        }
        return def;
    }

    /** A line that is only a blank (an answer line under a question). */
    public static boolean onlyBlank(String raw) {
        return raw != null && raw.replaceAll("(" + BLANK + ")", "").replaceAll("[\\s:]", "").isEmpty()
                && Pattern.compile(BLANK).matcher(raw).find();
    }

    /** Words of a label (for names). */
    static List<String> words(String s) {
        List<String> out = new ArrayList<>();
        Matcher m = W.matcher(s);
        while (m.find()) {
            out.add(m.group());
        }
        return out;
    }
}
