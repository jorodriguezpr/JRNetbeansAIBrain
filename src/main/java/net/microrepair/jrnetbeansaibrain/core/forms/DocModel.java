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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What was read from a PDF or DOCX form, in reading order: headings, text, fields (fillable fields,
 * content controls, blank lines, check boxes) and tables. It is the input of the draft form schema and
 * of the outline the AI sees.
 */
public final class DocModel {

    public enum Kind { HEADING, TEXT, FIELD, TABLE }

    /** A field found in the document. */
    public static final class Field {
        public String label = "";
        /** text, textarea, email, tel, number, date, time, select, radio, checkbox, checkboxes, signature. */
        public String type = "text";
        public final List<String> options = new ArrayList<>();
        public String name = "";
        public int maxLength;
        public boolean required;
        public String defaultValue = "";
        public String help = "";
        /** Where it came from: acroform, docx-field, docx-control, blank, box, table. */
        public String source = "";
        public int page;
        /**
         * Where the field is on the document ("Same as the document" layout): the key of its place (PDF) or of
         * its slot in the HTML copy (Word). Choices add ":o" + option index; table cells use "t1:row:col".
         */
        public String anchor = "";
        /** While reading: the field's spans in the line text (choices: one per option). */
        public final List<int[]> spans = new ArrayList<>();

        public Field() {
        }

        public Field(String label, String type, String source) {
            this.label = label == null ? "" : label;
            this.type = type == null ? "text" : type;
            this.source = source == null ? "" : source;
        }

        @Override
        public String toString() {
            return type + " \"" + label + "\"" + (options.isEmpty() ? "" : " " + options);
        }
    }

    /** One item of the document. */
    public static final class Block {
        public final Kind kind;
        public String text = "";
        public int level;
        public Field field;
        /** TABLE: the cell texts. */
        public final List<List<String>> rows = new ArrayList<>();
        /** TABLE: the fields found in each cell (same shape as rows; empty lists when none). */
        public final List<List<List<Field>>> cellFields = new ArrayList<>();
        public int page;
        /** TABLE: its anchor ("t1"); cells are "t1:row:col". */
        public String anchor = "";

        public Block(Kind kind) {
            this.kind = kind;
        }

        static Block heading(String text, int level) {
            Block b = new Block(Kind.HEADING);
            b.text = text;
            b.level = level;
            return b;
        }

        static Block text(String text) {
            Block b = new Block(Kind.TEXT);
            b.text = text;
            return b;
        }

        static Block field(Field f) {
            Block b = new Block(Kind.FIELD);
            b.field = f;
            b.text = f.label;
            return b;
        }
    }

    public String fileName = "";
    /** pdf or docx. */
    public String format = "";
    public String title = "";
    public int pages;
    public final List<Block> blocks = new ArrayList<>();
    public final List<String> warnings = new ArrayList<>();

    /** A box on a PDF page (points, from the top left) and how the original field looked. */
    public static final class Place {
        public int page;
        public float x;
        public float y;
        public float w;
        public float h;
        /** Font size of the original field (0 = automatic). */
        public float fontSize;
        /** Colors as #rrggbb ("" = none), border width in points. */
        public String background = "";
        public String border = "";
        public float borderWidth;
        /** left, center, right. */
        public String align = "";
        /** circle (radio buttons), square, line (a printed blank), box (a printed check box). */
        public String shape = "";
        /** Number of character boxes of a "comb" field (0 = none). */
        public int comb;

        public Place() {
        }

        public Place(int page, float x, float y, float w, float h) {
            this.page = page;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
        }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("page", page);
            m.put("x", r(x));
            m.put("y", r(y));
            m.put("w", r(w));
            m.put("h", r(h));
            if (fontSize > 0) {
                m.put("font", r(fontSize));
            }
            if (!background.isEmpty()) {
                m.put("bg", background);
            }
            if (!border.isEmpty() && borderWidth > 0) {
                m.put("border", border);
                m.put("bw", r(borderWidth));
            }
            if (!align.isEmpty() && !"left".equals(align)) {
                m.put("align", align);
            }
            if (!shape.isEmpty()) {
                m.put("shape", shape);
            }
            if (comb > 0) {
                m.put("comb", comb);
            }
            return m;
        }

        private static Object r(float v) {
            float k = Math.round(v * 10) / 10f;
            return k == Math.rint(k) ? (Object) (int) k : (Object) k;
        }

        /** The smallest box around this one and another. */
        public Place union(Place o) {
            Place u = new Place(page, Math.min(x, o.x), Math.min(y, o.y), 0, 0);
            u.w = Math.max(x + w, o.x + o.w) - u.x;
            u.h = Math.max(y + h, o.y + o.h) - u.y;
            u.fontSize = fontSize;
            u.background = background;
            u.border = border;
            u.borderWidth = borderWidth;
            u.shape = shape;
            return u;
        }
    }

    /** PDF: the size of each page in points (width, height). */
    public final List<float[]> pageSizes = new ArrayList<>();
    /** PDF: where each anchor is on the pages. */
    public final Map<String, Place> places = new LinkedHashMap<>();
    /** Word: the document as HTML with empty slots ({@code <span class="df-slot" data-df-slot="f1">}). */
    public String html = "";
    private int anchors;
    private int tables;

    /** Give the field the next anchor (f1, f2, ...) when it has none. */
    public String anchor(Field f) {
        if (f.anchor.isEmpty()) {
            f.anchor = "f" + (++anchors);
        }
        return f.anchor;
    }

    /** The next table anchor (t1, t2, ...). */
    public String tableAnchor() {
        return "t" + (++tables);
    }

    /** The anchor of every place of a field: the field itself, or one per option for choices. */
    public static List<String> slotKeys(Field f) {
        List<String> out = new ArrayList<>();
        boolean choice = ("radio".equals(f.type) || "checkboxes".equals(f.type)) && f.spans.size() > 1;
        if (choice) {
            for (int i = 0; i < f.spans.size(); i++) {
                out.add(f.anchor + ":o" + i);
            }
        } else {
            out.add(f.anchor);
        }
        return out;
    }

    /** All fields, including those inside tables. */
    public List<Field> fields() {
        List<Field> out = new ArrayList<>();
        for (Block b : blocks) {
            if (b.field != null) {
                out.add(b.field);
            }
            for (List<List<Field>> row : b.cellFields) {
                for (List<Field> cell : row) {
                    out.addAll(cell);
                }
            }
        }
        return out;
    }

    /**
     * The document as plain lines for the AI (and the read_document tool): headings with #, fields in
     * [brackets] with their type and options, tables with | separators. At most {@code maxChars}.
     */
    public String outline(int maxChars) {
        StringBuilder b = new StringBuilder();
        b.append("Document: ").append(fileName).append(" (").append(format.toUpperCase(java.util.Locale.ROOT));
        if (pages > 0) {
            b.append(", ").append(pages).append(" page").append(pages == 1 ? "" : "s");
        }
        b.append(")\n");
        int page = -1;
        for (Block bl : blocks) {
            if (bl.page > 0 && bl.page != page && pages > 1) {
                page = bl.page;
                b.append("\n--- page ").append(page).append(" ---\n");
            }
            switch (bl.kind) {
                case HEADING:
                    b.append("\n").append("#".repeat(Math.max(1, Math.min(4, bl.level)))).append(' ')
                            .append(bl.text).append('\n');
                    break;
                case TEXT:
                    b.append(bl.text).append('\n');
                    break;
                case FIELD:
                    b.append(describe(bl.field)).append('\n');
                    break;
                case TABLE:
                    b.append("TABLE (").append(bl.rows.size()).append(" rows):\n");
                    for (int r = 0; r < bl.rows.size(); r++) {
                        List<String> row = bl.rows.get(r);
                        StringBuilder line = new StringBuilder("|");
                        for (int c = 0; c < row.size(); c++) {
                            String cell = row.get(c).replace('\n', ' ').trim();
                            List<Field> fs = r < bl.cellFields.size() && c < bl.cellFields.get(r).size()
                                    ? bl.cellFields.get(r).get(c) : List.of();
                            if (cell.isEmpty() && fs.isEmpty()) {
                                cell = "(empty)";
                            }
                            for (Field f : fs) {
                                cell += " " + describe(f);
                            }
                            line.append(' ').append(cell.trim()).append(" |");
                        }
                        b.append(line).append('\n');
                    }
                    break;
                default:
                    break;
            }
            if (b.length() > maxChars) {
                b.setLength(maxChars);
                b.append("\n[... the rest of the document was cut]\n");
                break;
            }
        }
        return b.toString();
    }

    static String describe(Field f) {
        StringBuilder s = new StringBuilder("[FIELD ").append(f.type).append(": ").append(f.label.isEmpty()
                ? "(no label)" : f.label);
        if (!f.options.isEmpty()) {
            s.append(" | options: ").append(String.join(" / ", f.options));
        }
        if (f.maxLength > 0) {
            s.append(" | max ").append(f.maxLength);
        }
        if (f.required) {
            s.append(" | required");
        }
        return s.append(']').toString();
    }
}
