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
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget;
import org.apache.pdfbox.pdmodel.interactive.form.PDAcroForm;
import org.apache.pdfbox.pdmodel.interactive.form.PDCheckBox;
import org.apache.pdfbox.pdmodel.interactive.form.PDChoice;
import org.apache.pdfbox.pdmodel.interactive.form.PDComboBox;
import org.apache.pdfbox.pdmodel.interactive.form.PDField;
import org.apache.pdfbox.pdmodel.interactive.form.PDPushButton;
import org.apache.pdfbox.pdmodel.interactive.form.PDRadioButton;
import org.apache.pdfbox.pdmodel.interactive.form.PDSignatureField;
import org.apache.pdfbox.pdmodel.interactive.form.PDTextField;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

/**
 * Reads a PDF form with PDFBox: the fillable (AcroForm) fields with their types, options and positions,
 * and the text lines of every page with their positions and sizes. Labels for fillable fields come from
 * their tooltip, else from the text just left of or above them. Printed (not fillable) forms are read from
 * the text: blank lines and check box characters. Scanned PDFs (images only) have no text to read.
 */
public final class PdfExtractor {

    private PdfExtractor() {
    }

    /** A text line on a page (top-based coordinates). */
    static final class TextLine {
        String text;
        float x;
        float right;
        float top;
        float bottom;
        float size;
        boolean bold;
        int page;
        boolean used;
        /** Left and right edge of each character of {@link #text}. */
        float[] xs = new float[0];
        float[] xe = new float[0];

        /** Left edge of the character at {@code i} (or the end of the line). */
        float left(int i) {
            return i < xs.length ? xs[i] : right;
        }

        float rightOf(int i) {
            return i >= 0 && i < xe.length ? xe[i] : right;
        }
    }

    /** A fillable field's widget on a page. */
    static final class Widget {
        DocModel.Field field;
        float x;
        float top;
        float bottom;
        float right;
        int page;
        String partial = "";
    }

    /** Fillable text boxes laid out as a table (rows of the same columns): read as one table. */
    static final class Grid {
        int page;
        float top;
        float x;
        DocModel.Block block;
    }

    public static DocModel read(Path file) throws IOException {
        DocModel model = new DocModel();
        model.fileName = file.getFileName().toString();
        model.format = "pdf";
        try (PDDocument doc = Loader.loadPDF(file.toFile())) {
            model.pages = doc.getNumberOfPages();
            String title = doc.getDocumentInformation() == null ? null : doc.getDocumentInformation().getTitle();
            if (title != null && !title.isBlank()) {
                model.title = title.trim();
            }
            for (PDPage pg : doc.getPages()) {
                PDRectangle box = pg.getCropBox() != null ? pg.getCropBox() : pg.getMediaBox();
                model.pageSizes.add(new float[] {box.getWidth(), box.getHeight()});
            }
            List<TextLine> words = lines(doc);
            List<Widget> widgets = widgets(doc, model);
            List<TextLine> lines = widgets.isEmpty() ? join(words, false) : join(words, true);
            List<Grid> grids = grids(widgets, lines, model);
            int chars = 0;
            for (TextLine l : lines) {
                chars += l.text.length();
            }
            if (chars < 20 && widgets.isEmpty()) {
                model.warnings.add("This PDF has no text (it is probably a scanned image). Text recognition (OCR) "
                        + "is not supported: export it from the original Word file, or run OCR first.");
                return model;
            }
            build(model, lines, widgets, grids);
            if (widgets.isEmpty()) {
                model.warnings.add("The PDF has no fillable fields; the fields come from blank lines and check boxes "
                        + "in the text, and boxes drawn as lines are not seen (the AI fills the gaps from the text).");
            }
        }
        return model;
    }

    // ---------------------------------------------------------------- text

    private static List<TextLine> lines(PDDocument doc) throws IOException {
        List<TextLine> out = new ArrayList<>();
        PDFTextStripper s = new PDFTextStripper() {
            @Override
            protected void writeString(String text, List<TextPosition> pos) throws IOException {
                if (pos.isEmpty() || text.isBlank()) {
                    return;
                }
                TextLine l = new TextLine();
                l.text = text;
                TextPosition a = pos.get(0);
                TextPosition z = pos.get(pos.size() - 1);
                l.x = a.getXDirAdj();
                l.right = z.getXDirAdj() + z.getWidthDirAdj();
                float h = 0;
                float size = 0;
                int bold = 0;
                for (TextPosition p : pos) {
                    h = Math.max(h, p.getHeightDir());
                    size = Math.max(size, p.getFontSizeInPt());
                    String fn = p.getFont() == null || p.getFont().getName() == null ? ""
                            : p.getFont().getName().toLowerCase(Locale.ROOT);
                    if (fn.contains("bold") || fn.contains("black") || fn.contains("heavy")) {
                        bold++;
                    }
                }
                int n = text.length();
                l.xs = new float[n];
                l.xe = new float[n];
                if (n == pos.size()) {
                    for (int i = 0; i < n; i++) {
                        l.xs[i] = pos.get(i).getXDirAdj();
                        l.xe[i] = l.xs[i] + pos.get(i).getWidthDirAdj();
                    }
                } else {
                    float step = (l.right - l.x) / Math.max(1, n);
                    for (int i = 0; i < n; i++) {
                        l.xs[i] = l.x + i * step;
                        l.xe[i] = l.xs[i] + step;
                    }
                }
                l.bottom = a.getYDirAdj();
                l.top = l.bottom - Math.max(h, 4);
                l.size = size;
                l.bold = bold * 2 > pos.size();
                l.page = getCurrentPageNo();
                out.add(l);
            }
        };
        s.setSortByPosition(true);
        s.setShouldSeparateByBeads(false);
        s.setStartPage(1);
        s.setEndPage(doc.getNumberOfPages());
        s.getText(doc);
        return out;
    }

    /**
     * PDFBox reports words: put them back together per row. With {@code segments}, a row is split where
     * there is a wide gap (columns, or a fillable field between a label and the next label).
     */
    static List<TextLine> join(List<TextLine> words, boolean segments) {
        List<TextLine> sorted = new ArrayList<>(words);
        sorted.sort((a, b) -> a.page != b.page ? Integer.compare(a.page, b.page)
                : Math.abs(a.bottom - b.bottom) > 2.5f ? Float.compare(a.bottom, b.bottom) : Float.compare(a.x, b.x));
        List<TextLine> out = new ArrayList<>();
        TextLine cur = null;
        int boldWords = 0;
        int count = 0;
        for (TextLine w : sorted) {
            boolean sameRow = cur != null && cur.page == w.page && Math.abs(cur.bottom - w.bottom) <= 2.5f;
            float gap = cur == null ? 0 : w.x - cur.right;
            boolean split = !sameRow || segments && gap > Math.max(12f, 1.5f * w.size);
            if (split) {
                if (cur != null) {
                    cur.bold = boldWords * 2 > count;
                    out.add(cur);
                }
                cur = new TextLine();
                cur.text = w.text;
                cur.xs = w.xs;
                cur.xe = w.xe;
                cur.x = w.x;
                cur.right = w.right;
                cur.top = w.top;
                cur.bottom = w.bottom;
                cur.size = w.size;
                cur.page = w.page;
                boldWords = w.bold ? 1 : 0;
                count = 1;
            } else {
                String sep = gap > Math.max(12f, 1.5f * w.size) ? "   " : " ";
                float[] xs = new float[cur.xs.length + sep.length() + w.xs.length];
                float[] xe = new float[xs.length];
                System.arraycopy(cur.xs, 0, xs, 0, cur.xs.length);
                System.arraycopy(cur.xe, 0, xe, 0, cur.xe.length);
                float step = Math.max(0, w.x - cur.right) / sep.length();
                for (int i = 0; i < sep.length(); i++) {
                    xs[cur.xs.length + i] = cur.right + i * step;
                    xe[cur.xs.length + i] = cur.right + (i + 1) * step;
                }
                System.arraycopy(w.xs, 0, xs, cur.xs.length + sep.length(), w.xs.length);
                System.arraycopy(w.xe, 0, xe, cur.xs.length + sep.length(), w.xe.length);
                cur.xs = xs;
                cur.xe = xe;
                cur.text += sep + w.text;
                cur.right = Math.max(cur.right, w.right);
                cur.top = Math.min(cur.top, w.top);
                cur.size = Math.max(cur.size, w.size);
                boldWords += w.bold ? 1 : 0;
                count++;
            }
        }
        if (cur != null) {
            cur.bold = boldWords * 2 > count;
            out.add(cur);
        }
        return out;
    }

    // ---------------------------------------------------------------- fillable fields

    private static List<Widget> widgets(PDDocument doc, DocModel model) throws IOException {
        List<Widget> out = new ArrayList<>();
        PDAcroForm form = doc.getDocumentCatalog().getAcroForm(null);
        if (form == null) {
            return out;
        }
        Set<String> seen = new HashSet<>();
        for (PDField f : form.getFieldTree()) {
            if (f.getWidgets() == null || f.getWidgets().isEmpty() || f instanceof PDPushButton
                    || !isTerminal(f) || !seen.add(f.getFullyQualifiedName())) {
                continue;
            }
            DocModel.Field df = new DocModel.Field("", "text", "acroform");
            df.name = f.getPartialName() == null ? "" : f.getPartialName();
            String tip = f.getAlternateFieldName();
            if (tip != null && !tip.isBlank()) {
                df.label = TextFields.clean(tip);
            }
            df.required = f.isRequired();
            if (f instanceof PDCheckBox) {
                df.type = "checkbox";
            } else if (f instanceof PDRadioButton) {
                df.type = "radio";
                for (String v : ((PDRadioButton) f).getOnValues()) {
                    if (!df.options.contains(v)) {
                        df.options.add(humanize(v));
                    }
                }
            } else if (f instanceof PDChoice) {
                PDChoice c = (PDChoice) f;
                df.type = f instanceof PDComboBox || !c.isMultiSelect() ? "select" : "checkboxes";
                List<String> shown = c.getOptionsDisplayValues();
                for (String v : shown.isEmpty() ? c.getOptions() : shown) {
                    if (v != null && !v.isBlank() && !df.options.contains(v.trim())) {
                        df.options.add(v.trim());
                    }
                }
            } else if (f instanceof PDSignatureField) {
                df.type = "signature";
            } else if (f instanceof PDTextField) {
                PDTextField t = (PDTextField) f;
                df.type = t.isMultiline() ? "textarea" : "text";
                if (t.getMaxLen() > 0) {
                    df.maxLength = t.getMaxLen();
                }
                String v = t.getValue();
                if (v != null && !v.isBlank() && v.length() < 200) {
                    df.defaultValue = v;
                }
            }
            // the first widget gives the position (radio groups: the first button)
            PDAnnotationWidget w = f.getWidgets().get(0);
            int pageNo = pageOf(doc, w);
            PDRectangle r = w.getRectangle();
            float pageH = doc.getPage(pageNo - 1).getMediaBox().getHeight();
            model.anchor(df);
            if (f instanceof PDRadioButton) {
                int k = 0;
                for (PDAnnotationWidget rw : f.getWidgets()) {
                    String on = onValue(rw);
                    int idx = on == null ? -1 : df.options.indexOf(humanize(on));
                    DocModel.Place pl = place(doc, rw, f, "circle");
                    if (pl != null) {
                        model.places.put(df.anchor + ":o" + (idx >= 0 ? idx : k), pl);
                    }
                    k++;
                }
            } else {
                DocModel.Place pl = place(doc, w, f, f instanceof PDCheckBox ? "square" : "");
                if (pl != null) {
                    model.places.put(df.anchor, pl);
                }
            }
            Widget wd = new Widget();
            wd.field = df;
            wd.page = pageNo;
            if (r != null) {
                wd.x = r.getLowerLeftX();
                wd.right = r.getUpperRightX();
                wd.top = pageH - r.getUpperRightY();
                wd.bottom = pageH - r.getLowerLeftY();
            }
            wd.partial = df.name;
            df.page = pageNo;
            out.add(wd);
        }
        return out;
    }

    private static int pageOf(PDDocument doc, PDAnnotationWidget w) {
        PDPage page = w.getPage();
        int pageNo = page == null ? 0 : doc.getPages().indexOf(page) + 1;
        if (pageNo <= 0) {
            pageNo = 1;
            for (int k = 0; k < doc.getNumberOfPages(); k++) {
                try {
                    if (doc.getPage(k).getAnnotations().stream().anyMatch(a -> a.getCOSObject() == w.getCOSObject())) {
                        pageNo = k + 1;
                        break;
                    }
                } catch (IOException ex) {
                    // keep looking
                }
            }
        }
        return pageNo;
    }

    /** The "on" state name of a check box or radio button widget. */
    private static String onValue(PDAnnotationWidget w) {
        org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceDictionary ap = w.getAppearance();
        if (ap == null || ap.getNormalAppearance() == null || !ap.getNormalAppearance().isSubDictionary()) {
            return null;
        }
        for (org.apache.pdfbox.cos.COSName n : ap.getNormalAppearance().getSubDictionary().keySet()) {
            if (!"Off".equals(n.getName())) {
                return n.getName();
            }
        }
        return null;
    }

    /** A widget's box on its page (from the top left) and how it looks (colors, border, font size, alignment). */
    private static DocModel.Place place(PDDocument doc, PDAnnotationWidget w, PDField f, String shape) {
        PDRectangle r = w.getRectangle();
        if (r == null) {
            return null;
        }
        int pageNo = pageOf(doc, w);
        PDPage page = doc.getPage(pageNo - 1);
        PDRectangle box = page.getCropBox() != null ? page.getCropBox() : page.getMediaBox();
        DocModel.Place p = new DocModel.Place(pageNo, r.getLowerLeftX() - box.getLowerLeftX(),
                box.getUpperRightY() - r.getUpperRightY(), r.getWidth(), r.getHeight());
        p.shape = shape;
        org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceCharacteristicsDictionary mk =
                w.getAppearanceCharacteristics();
        if (mk != null) {
            p.background = hex(mk.getBackground());
            p.border = hex(mk.getBorderColour());
        }
        org.apache.pdfbox.pdmodel.interactive.annotation.PDBorderStyleDictionary bs = w.getBorderStyle();
        p.borderWidth = p.border.isEmpty() ? 0 : bs != null ? bs.getWidth() : 1;
        if (f instanceof org.apache.pdfbox.pdmodel.interactive.form.PDVariableText) {
            org.apache.pdfbox.pdmodel.interactive.form.PDVariableText vt =
                    (org.apache.pdfbox.pdmodel.interactive.form.PDVariableText) f;
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("([\\d.]+)\\s+Tf")
                    .matcher(vt.getDefaultAppearance() == null ? "" : vt.getDefaultAppearance());
            if (m.find()) {
                try {
                    p.fontSize = Float.parseFloat(m.group(1));
                } catch (NumberFormatException ignored) {
                    // automatic size
                }
            }
            int q = vt.getQ();
            p.align = q == 1 ? "center" : q == 2 ? "right" : "";
        }
        if (f instanceof PDTextField && ((PDTextField) f).isComb() && ((PDTextField) f).getMaxLen() > 0) {
            p.comb = ((PDTextField) f).getMaxLen();
        }
        return p;
    }

    private static String hex(org.apache.pdfbox.pdmodel.graphics.color.PDColor c) {
        if (c == null) {
            return "";
        }
        try {
            float[] v = c.getComponents();
            if (v.length == 0) {
                return "";
            }
            int rr;
            int gg;
            int bb;
            if (v.length == 1) {
                rr = gg = bb = Math.round(v[0] * 255);
            } else if (v.length == 4) {
                rr = Math.round(255 * (1 - v[0]) * (1 - v[3]));
                gg = Math.round(255 * (1 - v[1]) * (1 - v[3]));
                bb = Math.round(255 * (1 - v[2]) * (1 - v[3]));
            } else {
                rr = Math.round(v[0] * 255);
                gg = Math.round(v[1] * 255);
                bb = Math.round(v[2] * 255);
            }
            return String.format("#%02x%02x%02x", clamp(rr), clamp(gg), clamp(bb));
        } catch (RuntimeException ex) {
            return "";
        }
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(255, v));
    }

    // ---------------------------------------------------------------- tables of fillable boxes

    private static final Set<String> CELL_TYPES = Set.of("text", "tel", "email", "date", "number", "time");

    /**
     * Rows of text boxes with the same columns, one under the other (a medication list, a schedule): one table
     * block with the header texts above it, read as a repeating group. Its boxes leave {@code widgets}.
     */
    static List<Grid> grids(List<Widget> widgets, List<TextLine> lines, DocModel model) {
        List<Grid> out = new ArrayList<>();
        List<Widget> cells = new ArrayList<>();
        for (Widget w : widgets) {
            if (CELL_TYPES.contains(w.field.type) && w.bottom - w.top > 4) {
                cells.add(w);
            }
        }
        cells.sort((a, b) -> a.page != b.page ? Integer.compare(a.page, b.page)
                : Math.abs(a.top - b.top) > 2 ? Float.compare(a.top, b.top) : Float.compare(a.x, b.x));
        // rows: same page, same top and height
        List<List<Widget>> rows = new ArrayList<>();
        for (Widget w : cells) {
            List<Widget> row = rows.isEmpty() ? null : rows.get(rows.size() - 1);
            if (row != null && row.get(0).page == w.page && Math.abs(row.get(0).top - w.top) <= 2
                    && Math.abs((row.get(0).bottom - row.get(0).top) - (w.bottom - w.top)) <= 2) {
                row.add(w);
            } else {
                row = new ArrayList<>();
                row.add(w);
                rows.add(row);
            }
        }
        Set<Widget> taken = new HashSet<>();
        for (int i = 0; i < rows.size(); i++) {
            List<Widget> first = rows.get(i);
            if (first.size() < 2) {
                continue;
            }
            int j = i + 1;
            while (j < rows.size() && sameColumns(rows.get(j - 1), rows.get(j))) {
                j++;
            }
            if (j - i < 2) {
                continue;
            }
            List<List<Widget>> run = rows.subList(i, j);
            Grid g = new Grid();
            g.page = first.get(0).page;
            g.top = first.get(0).top;
            g.x = first.get(0).x;
            DocModel.Block b = new DocModel.Block(DocModel.Kind.TABLE);
            b.page = g.page;
            b.anchor = model.tableAnchor();
            List<String> head = new ArrayList<>();
            for (Widget w : first) {
                StringBuilder h = new StringBuilder();
                for (TextLine l : lines) {
                    float mid = (l.x + l.right) / 2;
                    if (l.page == w.page && !l.used && l.bottom <= w.top + 1 && w.top - l.bottom < 22
                            && mid >= w.x - 2 && mid <= w.right + 2) {
                        h.append(h.length() == 0 ? "" : " ").append(TextFields.clean(l.text));
                        l.used = true;
                    }
                }
                String label = h.toString().trim();
                if (label.isEmpty()) {
                    label = w.field.label.replaceAll("\\b\\d+\\b", " ").replaceAll(".*\\s-\\s", "")
                            .replaceAll("\\s+", " ").trim();
                    label = label.isEmpty() ? "Column " + (head.size() + 1)
                            : Character.toUpperCase(label.charAt(0)) + label.substring(1);
                }
                head.add(label);
            }
            b.rows.add(head);
            b.cellFields.add(emptyCells(head.size()));
            for (int r = 0; r < run.size(); r++) {
                List<String> blank = new ArrayList<>();
                for (int c = 0; c < head.size(); c++) {
                    blank.add("");
                }
                b.rows.add(blank);
                b.cellFields.add(emptyCells(head.size()));
                for (int c = 0; c < run.get(r).size(); c++) {
                    Widget w = run.get(r).get(c);
                    DocModel.Place pl = model.places.remove(w.field.anchor);
                    if (pl != null) {
                        model.places.put(b.anchor + ":" + (r + 1) + ":" + c, pl);
                    }
                    taken.add(w);
                }
            }
            g.block = b;
            out.add(g);
            i = j - 1;
        }
        widgets.removeAll(taken);
        return out;
    }

    private static List<List<DocModel.Field>> emptyCells(int n) {
        List<List<DocModel.Field>> l = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            l.add(new ArrayList<>());
        }
        return l;
    }

    private static boolean sameColumns(List<Widget> a, List<Widget> b) {
        if (a.size() != b.size() || a.get(0).page != b.get(0).page) {
            return false;
        }
        float h = a.get(0).bottom - a.get(0).top;
        float gap = b.get(0).top - a.get(0).bottom;
        if (gap < -1 || gap > Math.max(4, h * 0.5f)) {
            return false;
        }
        for (int k = 0; k < a.size(); k++) {
            if (Math.abs(a.get(k).x - b.get(k).x) > 2 || Math.abs(a.get(k).right - b.get(k).right) > 2) {
                return false;
            }
        }
        return true;
    }

    private static boolean isTerminal(PDField f) {
        return !(f instanceof org.apache.pdfbox.pdmodel.interactive.form.PDNonTerminalField);
    }

    /** "first_name" / "FirstName" / "Text1" -> "First name" (or "" for generic names like Text1). */
    static String humanize(String name) {
        String n = name == null ? "" : name.replaceAll("\\[\\d+\\]$", "");
        int dot = n.lastIndexOf('.');
        if (dot >= 0) {
            n = n.substring(dot + 1);
        }
        n = n.replaceAll("([a-z])([A-Z])", "$1 $2").replaceAll("[_\\-.]+", " ").trim();
        if (n.matches("(?i)(text|check ?box|radio|field|dropdown|combo|list|button|undefined|untitled)\\s*\\d*")) {
            return "";
        }
        return n.isEmpty() ? "" : Character.toUpperCase(n.charAt(0)) + n.substring(1).toLowerCase(Locale.ROOT);
    }

    // ---------------------------------------------------------------- reading order

    private static void build(DocModel model, List<TextLine> lines, List<Widget> widgets, List<Grid> grids) {
        // labels for fields without a tooltip: text on the same line to the left, else just above
        // the texts next to radio buttons are their options, never another field's label
        java.util.Map<Integer, Set<String>> optionText = new java.util.HashMap<>();
        for (Widget w : widgets) {
            if ("radio".equals(w.field.type)) {
                for (String o : w.field.options) {
                    optionText.computeIfAbsent(w.page, k -> new HashSet<>()).add(o.toLowerCase(Locale.ROOT));
                }
            }
        }
        for (Widget w : widgets) {
            Set<String> options = optionText.getOrDefault(w.page, Set.of());
            TextLine best = null;
            float bestScore = Float.MAX_VALUE;
            for (TextLine l : lines) {
                if (l.page != w.page || options.contains(TextFields.clean(l.text).toLowerCase(Locale.ROOT))) {
                    continue;
                }
                float midL = (l.top + l.bottom) / 2;
                boolean sameRow = midL >= w.top - 3 && midL <= w.bottom + 3 && l.right <= w.x + 6;
                boolean above = l.bottom <= w.top + 2 && w.top - l.bottom < 16 && l.x <= w.right && l.right >= w.x - 4;
                boolean rightOfBox = "checkbox".equals(w.field.type)
                        && midL >= w.top - 3 && midL <= w.bottom + 3 && l.x >= w.right - 2 && l.x - w.right < 30;
                float score;
                if (sameRow) {
                    // far to the left is more likely another question on the row than this field's label
                    score = w.x - l.right > 120 ? 100 + (w.x - l.right) : w.x - l.right;
                } else if (rightOfBox) {
                    score = 5 + (l.x - w.right);
                } else if (above) {
                    score = 40 + (w.top - l.bottom);
                } else {
                    continue;
                }
                if (score < bestScore) {
                    bestScore = score;
                    best = l;
                }
            }
            if (best != null && !w.field.label.isEmpty()) {
                if (TextFields.clean(best.text).equalsIgnoreCase(w.field.label)) {
                    best.used = true;
                }
            } else if (best != null) {
                String t = TextFields.clean(best.text);
                // a row like "Name: [field]  Date: [field]" -> the label part closest to the field
                String[] parts = t.split("\\s{2,}|(?<=:)\\s+");
                w.field.label = parts.length > 1 && best.right <= w.x + 6 ? TextFields.clean(parts[parts.length - 1]) : t;
                if (TextFields.clean(best.text).equals(w.field.label)) {
                    best.used = true;
                }
            }
            if (w.field.label.isEmpty()) {
                w.field.label = humanize(w.partial);
            }
            if ("text".equals(w.field.type)) {
                w.field.type = TextFields.guessType(w.field.label, "text");
            }
        }
        for (Widget w : widgets) {
            if ("text".equals(w.field.type) && !w.field.label.isEmpty()) {
                w.field.type = TextFields.guessType(w.field.label, "text");
            }
        }

        // body font size, for headings
        List<Float> sizes = new ArrayList<>();
        for (TextLine l : lines) {
            sizes.add(l.size);
        }
        Collections.sort(sizes);
        float body = sizes.isEmpty() ? 10 : sizes.get(sizes.size() / 2);

        // merge lines and widgets per page, top to bottom
        List<Object> items = new ArrayList<>();
        items.addAll(lines);
        items.addAll(widgets);
        items.addAll(grids);
        items.sort((a, b) -> {
            int pa = a instanceof TextLine ? ((TextLine) a).page : a instanceof Widget ? ((Widget) a).page : ((Grid) a).page;
            int pb = b instanceof TextLine ? ((TextLine) b).page : b instanceof Widget ? ((Widget) b).page : ((Grid) b).page;
            if (pa != pb) {
                return Integer.compare(pa, pb);
            }
            float ya = a instanceof TextLine ? ((TextLine) a).bottom : a instanceof Widget ? ((Widget) a).bottom : ((Grid) a).top;
            float yb = b instanceof TextLine ? ((TextLine) b).bottom : b instanceof Widget ? ((Widget) b).bottom : ((Grid) b).top;
            if (Math.abs(ya - yb) > 4) {
                return Float.compare(ya, yb);
            }
            float xa = a instanceof TextLine ? ((TextLine) a).x : a instanceof Widget ? ((Widget) a).x : ((Grid) a).x;
            float xb = b instanceof TextLine ? ((TextLine) b).x : b instanceof Widget ? ((Widget) b).x : ((Grid) b).x;
            return Float.compare(xa, xb);
        });
        boolean fillable = !widgets.isEmpty() || !grids.isEmpty();
        for (Object o : items) {
            if (o instanceof Grid) {
                model.blocks.add(((Grid) o).block);
                continue;
            }
            if (o instanceof Widget) {
                DocModel.Block b = DocModel.Block.field(((Widget) o).field);
                b.page = ((Widget) o).page;
                model.blocks.add(b);
                continue;
            }
            TextLine l = (TextLine) o;
            if (l.used) {
                continue;
            }
            String clean = l.text.replaceAll("\\s+", " ").trim();
            if (optionText.getOrDefault(l.page, Set.of()).contains(TextFields.clean(clean).toLowerCase(Locale.ROOT))) {
                continue;
            }
            if (clean.isEmpty() || clean.matches("(?i)page \\d+( of \\d+)?|\\d+")) {
                continue;
            }
            boolean heading = clean.length() <= 90 && !clean.endsWith(":")
                    && (l.size >= body * 1.25f || l.bold && clean.length() <= 70 || DocxExtractor.isCaps(clean))
                    && !TextFields.onlyBlank(clean) && !clean.matches(".*(_{3,}|[" + TextFields.BOX_CHARS + "]).*");
            if (heading) {
                int level = l.size >= body * 1.6f ? 1 : 2;
                if (level == 1 && model.title.isEmpty()) {
                    model.title = clean;
                }
                DocModel.Block b = DocModel.Block.heading(clean, level);
                b.page = l.page;
                model.blocks.add(b);
                continue;
            }
            if (fillable) {
                DocModel.Block b = DocModel.Block.text(clean);
                b.page = l.page;
                model.blocks.add(b);
                continue;
            }
            TextFields.Line parsed = TextFields.parse(l.text, List.of(), "pdf-text");
            for (DocModel.Field f : parsed.fields) {
                f.page = l.page;
                printedPlaces(model, l, f);
                DocModel.Block b = DocModel.Block.field(f);
                b.page = l.page;
                model.blocks.add(b);
            }
            if (!parsed.text.isEmpty()) {
                DocModel.Block b = DocModel.Block.text(parsed.text);
                b.page = l.page;
                model.blocks.add(b);
            }
        }
    }

    /** Where a field found in printed text is: over its blank line or check box(es). */
    private static void printedPlaces(DocModel model, TextLine l, DocModel.Field f) {
        if (f.spans.isEmpty()) {
            return;
        }
        model.anchor(f);
        float size = l.size > 0 ? l.size : 10;
        List<String> keys = DocModel.slotKeys(f);
        for (int k = 0; k < keys.size() && k < f.spans.size(); k++) {
            int[] sp = f.spans.get(k);
            String token = l.text.substring(sp[0], Math.min(sp[1], l.text.length())).trim();
            float x0 = l.left(sp[0]);
            float x1 = l.rightOf(sp[1] - 1);
            boolean box = token.length() <= 4 && !token.matches("[_.…-]+");
            DocModel.Place p;
            if (box) {
                float side = Math.max(size * 0.85f, Math.min(x1 - x0, size * 1.2f));
                p = new DocModel.Place(l.page, x0, l.bottom - side * 0.9f, Math.max(side, x1 - x0), side);
                p.shape = "box";
            } else {
                p = new DocModel.Place(l.page, x0, l.bottom - size * 1.15f, Math.max(8, x1 - x0), size * 1.35f);
                p.shape = "line";
                p.fontSize = Math.round(size * 0.9f * 10) / 10f;
            }
            model.places.put(keys.get(k), p);
        }
    }
}
