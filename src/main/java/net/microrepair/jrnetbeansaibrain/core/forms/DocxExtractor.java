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
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.SAXException;

/**
 * Reads a Word .docx form with the JDK only (it is a zip of XML files): headings (by style or bold short
 * lines), paragraphs, tables, legacy form fields (text, check box, drop-down), content controls (text,
 * date, drop-down, combo box, check box), blank lines and check box characters. It also writes an HTML copy
 * of the document (fonts, colors, spacing, lists, tables, images, header and footer) where every fill-in place
 * is an empty slot, for the "Same as the document" layout.
 */
public final class DocxExtractor {

    static final String W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    static final String W14 = "http://schemas.microsoft.com/office/word/2010/wordml";

    private final Map<String, String> styleNames = new HashMap<>();
    private final DocModel model = new DocModel();
    private DocxHtml look;
    private StringBuilder html = new StringBuilder();
    /** Header and footer: HTML only, nothing goes into the model. */
    private boolean htmlOnly;
    private Map<String, String> rels = Map.of();
    /** Style of the table whose cells are being read (its run and paragraph properties apply). */
    private String tblStyle;

    private DocxExtractor() {
    }

    public static DocModel read(Path file) throws IOException {
        DocxExtractor x = new DocxExtractor();
        x.model.fileName = file.getFileName().toString();
        x.model.format = "docx";
        try (ZipFile zip = new ZipFile(file.toFile())) {
            ZipEntry doc = zip.getEntry("word/document.xml");
            if (doc == null) {
                throw new IOException("Not a Word document (no word/document.xml): " + file.getFileName());
            }
            x.look = new DocxHtml(zip);
            ZipEntry theme = zip.getEntry("word/theme/theme1.xml");
            if (theme != null) {
                try (InputStream in = zip.getInputStream(theme)) {
                    x.look.readTheme(parseXml(in));
                }
            }
            ZipEntry styles = zip.getEntry("word/styles.xml");
            if (styles != null) {
                try (InputStream in = zip.getInputStream(styles)) {
                    org.w3c.dom.Document sd = parseXml(in);
                    x.readStyles(sd);
                    x.look.readStyles(sd);
                }
            }
            ZipEntry numbering = zip.getEntry("word/numbering.xml");
            if (numbering != null) {
                try (InputStream in = zip.getInputStream(numbering)) {
                    x.look.readNumbering(parseXml(in));
                }
            }
            x.look.computeBase();
            ZipEntry core = zip.getEntry("docProps/core.xml");
            if (core != null) {
                try (InputStream in = zip.getInputStream(core)) {
                    org.w3c.dom.NodeList t = parseXml(in).getElementsByTagNameNS("http://purl.org/dc/elements/1.1/",
                            "title");
                    if (t.getLength() > 0) {
                        x.model.title = t.item(0).getTextContent().trim();
                    }
                }
            }
            Element body;
            try (InputStream in = zip.getInputStream(doc)) {
                body = first(parseXml(in).getDocumentElement(), "body");
            }
            if (body != null) {
                x.rels = x.look.rels("word/document.xml");
                x.blocks(body);
                x.page(zip, body);
            }
        }
        if (x.model.fields().isEmpty()) {
            x.model.warnings.add("No form fields, blank lines or check boxes were found; the AI builds the fields "
                    + "from the text.");
        }
        return x.model;
    }

    /** Wrap the body HTML in a page of the document's size and margins, with its header and footer. */
    private void page(ZipFile zip, Element body) {
        Element sect = null;
        for (Node n = body.getLastChild(); n != null; n = n.getPreviousSibling()) {
            if (n instanceof Element && "sectPr".equals(n.getLocalName())) {
                sect = (Element) n;
                break;
            }
        }
        float pw = 612;
        float top = 72;
        float right = 72;
        float bottom = 72;
        float left = 72;
        float headerAt = 36;
        float footerAt = 36;
        Element pgSz = sect == null ? null : first(sect, "pgSz");
        Element pgMar = sect == null ? null : first(sect, "pgMar");
        if (pgSz != null && !pgSz.getAttributeNS(W, "w").isEmpty()) {
            pw = DocxHtml.twip(pgSz.getAttributeNS(W, "w"));
        }
        if (pgMar != null) {
            top = Math.abs(DocxHtml.twip(pgMar.getAttributeNS(W, "top")));
            right = DocxHtml.twip(pgMar.getAttributeNS(W, "right"));
            bottom = Math.abs(DocxHtml.twip(pgMar.getAttributeNS(W, "bottom")));
            left = DocxHtml.twip(pgMar.getAttributeNS(W, "left"));
            if (!pgMar.getAttributeNS(W, "header").isEmpty()) {
                headerAt = DocxHtml.twip(pgMar.getAttributeNS(W, "header"));
            }
            if (!pgMar.getAttributeNS(W, "footer").isEmpty()) {
                footerAt = DocxHtml.twip(pgMar.getAttributeNS(W, "footer"));
            }
        }
        String header = part(zip, sect, "headerReference");
        String footer = part(zip, sect, "footerReference");
        String content = html.toString();
        StringBuilder b = new StringBuilder();
        b.append("<div class=\"df-docx\" style=\"--df-page-w:").append(DocxHtml.fmt(pw)).append("pt\">\n");
        b.append("<div class=\"df-docx-page\" style=\"width:").append(DocxHtml.fmt(pw)).append("pt;padding:")
                .append(DocxHtml.fmt(header.isEmpty() ? top : headerAt)).append("pt ").append(DocxHtml.fmt(right))
                .append("pt ").append(DocxHtml.fmt(footer.isEmpty() ? bottom : footerAt)).append("pt ")
                .append(DocxHtml.fmt(left)).append("pt;").append(look.baseCss()).append("\">\n");
        if (!header.isEmpty()) {
            b.append("<div class=\"df-docx-header\" style=\"min-height:").append(DocxHtml.fmt(Math.max(0, top - headerAt)))
                    .append("pt\">").append(header).append("</div>\n");
        }
        b.append("<div class=\"df-docx-body\">\n").append(content).append("</div>\n");
        if (!footer.isEmpty()) {
            b.append("<div class=\"df-docx-footer\" style=\"padding-top:")
                    .append(DocxHtml.fmt(Math.max(0, bottom - footerAt))).append("pt\">").append(footer).append("</div>\n");
        }
        b.append("</div>\n</div>\n");
        model.html = b.toString();
    }

    /** The HTML of the default header or footer ("" when there is none). */
    private String part(ZipFile zip, Element sect, String ref) {
        if (sect == null) {
            return "";
        }
        String id = null;
        for (Element r : DocxHtml.children(sect, ref)) {
            String type = r.getAttributeNS(W, "type");
            if (id == null || "default".equals(type)) {
                id = r.getAttributeNS(DocxHtml.R, "id");
            }
        }
        String target = id == null ? null : rels.get(id);
        ZipEntry e = target == null ? null : zip.getEntry(target);
        if (e == null) {
            return "";
        }
        StringBuilder saved = html;
        Map<String, String> savedRels = rels;
        html = new StringBuilder();
        htmlOnly = true;
        try (InputStream in = zip.getInputStream(e)) {
            rels = look.rels(target);
            blocks(parseXml(in).getDocumentElement());
            return html.toString();
        } catch (IOException ex) {
            return "";
        } finally {
            html = saved;
            rels = savedRels;
            htmlOnly = false;
        }
    }

    static org.w3c.dom.Document parseXml(InputStream in) throws IOException {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            f.setExpandEntityReferences(false);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setXIncludeAware(false);
            DocumentBuilder b = f.newDocumentBuilder();
            return b.parse(in);
        } catch (ParserConfigurationException | SAXException ex) {
            throw new IOException("The document XML cannot be read: " + ex.getMessage(), ex);
        }
    }

    private void readStyles(org.w3c.dom.Document d) {
        org.w3c.dom.NodeList l = d.getElementsByTagNameNS(W, "style");
        for (int k = 0; k < l.getLength(); k++) {
            Element s = (Element) l.item(k);
            Element name = first(s, "name");
            if (name != null) {
                styleNames.put(s.getAttributeNS(W, "styleId"), name.getAttributeNS(W, "val").toLowerCase(Locale.ROOT));
            }
        }
    }

    // ---------------------------------------------------------------- body

    private void blocks(Element parent) {
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (!(n instanceof Element) || !W.equals(n.getNamespaceURI())) {
                continue;
            }
            Element e = (Element) n;
            switch (e.getLocalName()) {
                case "p":
                    paragraph(e);
                    break;
                case "tbl":
                    table(e);
                    break;
                case "sdt": {
                    DocModel.Field f = htmlOnly ? null : control(e);
                    Element content = first(e, "sdtContent");
                    if (f != null) {
                        if (f.label.isEmpty() && content != null) {
                            f.label = TextFields.clean(textOf(content));
                        }
                        addField(f);
                        model.anchor(f);
                        html.append("<p class=\"df-p\">").append(slot(f.anchor, "field", "20em", "")).append("</p>\n");
                    } else if (content != null) {
                        blocks(content);
                    }
                    break;
                }
                default:
                    break;
            }
        }
    }

    private void addField(DocModel.Field f) {
        if (f.type.equals("text")) {
            f.type = TextFields.guessType(f.label, "text");
        }
        model.blocks.add(DocModel.Block.field(f));
    }

    /** A piece of a paragraph's text: its run style, a line break, a tab, a paragraph start, an image, a marker. */
    private static final class Seg {
        static final int TEXT = 0;
        static final int BREAK = 1;
        static final int PARA = 2;
        static final int IMAGE = 3;
        static final int MARK = 4;
        final int kind;
        final int at;
        final int end;
        final String value;
        final String extra;

        Seg(int kind, int at, int end, String value, String extra) {
            this.kind = kind;
            this.at = at;
            this.end = end;
            this.value = value;
            this.extra = extra;
        }
    }

    /** One paragraph (or table cell) as text with field markers, and the pieces for its HTML. */
    private static final class Para {
        final StringBuilder text = new StringBuilder();
        final List<DocModel.Field> fields = new ArrayList<>();
        final List<Seg> segs = new ArrayList<>();
        boolean allBold = true;
        boolean anyText;
        String pStyle = "";
        Element extraRPr;
        // legacy form field state
        DocModel.Field pending;
        boolean inResult;
        boolean inInstr;
    }

    private void startParagraph(Element p, Para para, boolean inCell) {
        Element ppr = first(p, "pPr");
        para.pStyle = look.paragraphStyle(ppr);
        para.segs.add(new Seg(Seg.PARA, para.text.length(), 0, look.paragraphCss(ppr, para.pStyle, tblStyle, inCell),
                look.listPrefix(ppr, para.pStyle)));
    }

    private void paragraph(Element p) {
        Para para = new Para();
        startParagraph(p, para, false);
        inline(p, para);
        String raw = para.text.toString();
        String style = "";
        Element ppr = first(p, "pPr");
        if (ppr != null) {
            Element ps = first(ppr, "pStyle");
            if (ps != null) {
                String id = ps.getAttributeNS(W, "val");
                style = styleNames.getOrDefault(id, id.toLowerCase(Locale.ROOT));
            }
        }
        if (raw.isBlank() && para.fields.isEmpty()) {
            html.append(render(para, raw, List.of())).append('\n');
            return;
        }
        TextFields.Line line = TextFields.parse(raw, para.fields, "docx");
        String plain = line.text;
        boolean noFields = line.fields.isEmpty();
        int level = headingLevel(style);
        if (htmlOnly) {
            html.append(render(para, raw, List.of())).append('\n');
            return;
        }
        if (noFields && level > 0 && !plain.isEmpty()) {
            if (level == 1 && model.title.isEmpty()) {
                model.title = plain;
            }
            model.blocks.add(DocModel.Block.heading(plain, level));
            html.append(render(para, raw, List.of())).append('\n');
            return;
        }
        if (noFields && !plain.isEmpty() && plain.length() <= 80 && !plain.endsWith(":") && !plain.endsWith("?")
                && (para.allBold && para.anyText || isCaps(plain))) {
            model.blocks.add(DocModel.Block.heading(plain, 2));
            html.append(render(para, raw, List.of())).append('\n');
            return;
        }
        for (DocModel.Field f : line.fields) {
            addField(f);
            model.anchor(f);
        }
        if (!plain.isEmpty()) {
            model.blocks.add(DocModel.Block.text(plain));
        }
        html.append(render(para, raw, line.fields)).append('\n');
    }

    static boolean isCaps(String s) {
        String letters = s.replaceAll("[^\\p{L}]", "");
        return letters.length() >= 4 && letters.equals(letters.toUpperCase(Locale.ROOT)) && s.length() <= 60;
    }

    private static int headingLevel(String style) {
        if (style.startsWith("title")) {
            return 1;
        }
        if (style.startsWith("heading")) {
            String d = style.replaceAll("\\D", "");
            try {
                return d.isEmpty() ? 2 : Math.min(4, Math.max(1, Integer.parseInt(d)));
            } catch (NumberFormatException ex) {
                return 2;
            }
        }
        if (style.startsWith("subtitle")) {
            return 2;
        }
        return 0;
    }

    /** Walk runs, content controls and legacy fields of a paragraph in order. */
    private void inline(Element parent, Para para) {
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (!(n instanceof Element)) {
                continue;
            }
            Element e = (Element) n;
            if (!W.equals(e.getNamespaceURI())) {
                // mc:AlternateContent etc.: look inside
                if ("AlternateContent".equals(e.getLocalName())) {
                    Element fb = firstAny(e, "Fallback");
                    if (fb != null) {
                        inline(fb, para);
                    }
                }
                continue;
            }
            switch (e.getLocalName()) {
                case "pPr":
                case "rPr":
                case "del":
                case "proofErr":
                case "bookmarkStart":
                case "bookmarkEnd":
                    break;
                case "r":
                    run(e, para);
                    break;
                case "sdt": {
                    DocModel.Field f = control(e);
                    Element content = first(e, "sdtContent");
                    if (f == null) {
                        if (content != null) {
                            inline(content, para);
                        }
                    } else {
                        marker(para, f);
                    }
                    break;
                }
                case "fldSimple": {
                    String instr = e.getAttributeNS(W, "instr").trim().toUpperCase(Locale.ROOT);
                    if (!instr.startsWith("FORM")) {
                        inline(e, para);
                    }
                    break;
                }
                default:
                    inline(e, para); // hyperlink, smartTag, ins, customXml...
            }
        }
    }

    private void run(Element r, Para para) {
        boolean bold = isBold(r);
        String css = null;
        for (Node n = r.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (!(n instanceof Element)) {
                continue;
            }
            Element e = (Element) n;
            if (!W.equals(e.getNamespaceURI())) {
                if ("AlternateContent".equals(e.getLocalName())) {
                    Element ch = firstAny(e, "Choice");
                    Element dr = ch == null ? null : first(ch, "drawing");
                    if (dr != null && !para.inResult) {
                        para.segs.add(new Seg(Seg.IMAGE, para.text.length(), 0, look.drawing(dr, rels), null));
                    }
                }
                continue;
            }
            switch (e.getLocalName()) {
                case "fldChar": {
                    String t = e.getAttributeNS(W, "fldCharType");
                    if ("begin".equals(t)) {
                        Element ff = first(e, "ffData");
                        para.pending = ff == null ? null : legacy(ff);
                        para.inInstr = true;
                    } else if ("separate".equals(t)) {
                        para.inInstr = false;
                        para.inResult = para.pending != null;
                    } else if ("end".equals(t)) {
                        if (para.pending != null) {
                            marker(para, para.pending);
                        }
                        para.pending = null;
                        para.inResult = false;
                        para.inInstr = false;
                    }
                    break;
                }
                case "instrText":
                    break;
                case "t": {
                    if (para.inResult || para.inInstr && para.pending != null) {
                        break;
                    }
                    String txt = e.getTextContent();
                    if (css == null) {
                        css = look.runCss(look.runProps(first(r, "rPr"), para.pStyle, tblStyle, para.extraRPr));
                    }
                    int at = para.text.length();
                    para.text.append(txt);
                    para.segs.add(new Seg(Seg.TEXT, at, para.text.length(), css, null));
                    if (!txt.isBlank()) {
                        para.anyText = true;
                        para.allBold &= bold;
                    }
                    break;
                }
                case "tab":
                case "ptab":
                    if (!para.inResult) {
                        para.text.append('\t');
                    }
                    break;
                case "br":
                case "cr":
                    if (!para.inResult) {
                        para.segs.add(new Seg(Seg.BREAK, para.text.length(), 0, null, null));
                        para.text.append(' ');
                    }
                    break;
                case "sym": {
                    String ch = e.getAttributeNS(W, "char").toUpperCase(Locale.ROOT);
                    // Wingdings boxes: F06F, F0A8, F071, F072, F0FE (ticked), F078
                    if (ch.matches("F0(6F|A8|71|72|FE|78|A1|6E)")) {
                        if (css == null) {
                            css = look.runCss(look.runProps(first(r, "rPr"), para.pStyle, tblStyle, para.extraRPr));
                        }
                        int at = para.text.length();
                        para.text.append(" ☐ ");
                        para.segs.add(new Seg(Seg.TEXT, at, para.text.length(), css, null));
                    }
                    break;
                }
                case "drawing":
                    if (!para.inResult) {
                        para.segs.add(new Seg(Seg.IMAGE, para.text.length(), 0, look.drawing(e, rels), null));
                    }
                    break;
                default:
                    break;
            }
        }
    }

    private static boolean isBold(Element r) {
        Element rpr = first(r, "rPr");
        Element b = rpr == null ? null : first(rpr, "b");
        if (b == null) {
            return false;
        }
        String v = b.getAttributeNS(W, "val");
        return v.isEmpty() || !(v.equals("0") || v.equals("false") || v.equals("off"));
    }

    private static void marker(Para para, DocModel.Field f) {
        int at = para.text.length();
        para.text.append(" \u0001").append(para.fields.size()).append("\u0001 ");
        para.segs.add(new Seg(Seg.MARK, at, para.text.length(), null, null));
        para.fields.add(f);
    }

    // ---------------------------------------------------------------- HTML

    /** An empty slot the form fills with an input; {@code fallback} is shown when no field uses it. */
    static String slot(String key, String kind, String width, String fallback) {
        return "<span class=\"df-slot\" data-df-slot=\"" + DocxHtml.esc(key) + "\" data-df-kind=\"" + kind + "\""
                + (width.isEmpty() ? "" : " style=\"width:" + width + "\"")
                + (fallback.isEmpty() ? "" : " data-df-fallback=\"" + DocxHtml.esc(fallback) + "\"") + "></span>";
    }

    /** The HTML of a paragraph (or of the paragraphs of a cell), with the fields' places as slots. */
    private String render(Para para, String raw, List<DocModel.Field> fields) {
        int n = raw.length();
        String[] cssAt = new String[n];
        boolean[] hide = new boolean[n];
        boolean[] brk = new boolean[n];
        Map<Integer, List<Seg>> starts = new HashMap<>();
        for (Seg s : para.segs) {
            switch (s.kind) {
                case Seg.TEXT:
                    for (int i = s.at; i < s.end && i < n; i++) {
                        cssAt[i] = s.value;
                    }
                    break;
                case Seg.MARK:
                    for (int i = s.at; i < s.end && i < n; i++) {
                        hide[i] = true;
                    }
                    break;
                case Seg.BREAK:
                    if (s.at < n) {
                        brk[s.at] = true;
                    }
                    break;
                default:
                    starts.computeIfAbsent(s.at, k -> new ArrayList<>()).add(s);
            }
        }
        Map<Integer, String[]> slots = new HashMap<>();
        for (DocModel.Field f : fields) {
            if (f.anchor.isEmpty()) {
                continue;
            }
            List<String> keys = DocModel.slotKeys(f);
            boolean choice = "radio".equals(f.type) || "checkboxes".equals(f.type) || "checkbox".equals(f.type);
            for (int k = 0; k < keys.size() && k < f.spans.size(); k++) {
                int[] sp = f.spans.get(k);
                if (sp[0] >= n) {
                    continue;
                }
                String token = raw.substring(sp[0], Math.min(sp[1], n));
                boolean mark = token.indexOf('\u0001') >= 0;
                String t = token.trim();
                boolean box = choice && (mark || t.length() <= 4);
                String width;
                if (box) {
                    width = "1.15em";
                } else if (mark) {
                    width = f.maxLength > 0 ? DocxHtml.fmt(Math.max(3, Math.min(30, f.maxLength * 0.6f))) + "em"
                            : "date".equals(f.type) ? "8em" : "12em";
                } else if (t.startsWith(".") || t.startsWith("…")) {
                    width = DocxHtml.fmt(Math.max(2, t.length() * 0.28f)) + "em";
                } else {
                    width = DocxHtml.fmt(Math.max(2, t.length() * 0.5f)) + "em";
                }
                if (!box && ("date".equals(f.type) || "time".equals(f.type))
                        && Float.parseFloat(width.replace("em", "")) < 8.8f) {
                    width = "8.8em"; // room for the browser's date input
                }
                slots.put(sp[0], new String[] {keys.get(k), String.valueOf(sp[1]), box ? "box" : "line", width,
                    mark ? "" : t});
            }
        }
        StringBuilder out = new StringBuilder();
        boolean pOpen = false;
        String open = null;
        for (int i = 0; i <= n; i++) {
            List<Seg> here = starts.get(i);
            if (here != null) {
                for (Seg s : here) {
                    if (open != null) {
                        out.append("</span>");
                        open = null;
                    }
                    if (s.kind == Seg.PARA) {
                        if (pOpen) {
                            out.append("</p>");
                        }
                        out.append("<p class=\"df-p\" style=\"").append(s.value).append("\">");
                        if (s.extra != null && !s.extra.isEmpty()) {
                            out.append("<span class=\"df-num\">").append(DocxHtml.esc(s.extra)).append("</span>");
                        }
                        pOpen = true;
                    } else if (s.kind == Seg.IMAGE && s.value != null) {
                        out.append(s.value);
                    }
                }
            }
            if (i == n) {
                break;
            }
            String[] sl = slots.get(i);
            if (sl != null) {
                if (open != null) {
                    out.append("</span>");
                    open = null;
                }
                out.append(slot(sl[0], sl[2], sl[3], sl[4]));
                i = Math.max(i, Integer.parseInt(sl[1]) - 1);
                continue;
            }
            char c = raw.charAt(i);
            if (hide[i] || c == '\n') {
                continue;
            }
            if (brk[i]) {
                if (open != null) {
                    out.append("</span>");
                    open = null;
                }
                out.append("<br>");
                continue;
            }
            if (c == '\t') {
                if (open != null) {
                    out.append("</span>");
                    open = null;
                }
                out.append("<span class=\"df-tab\"></span>");
                continue;
            }
            String css = cssAt[i] == null ? "" : cssAt[i];
            if (!css.equals(open == null ? "" : open)) {
                if (open != null) {
                    out.append("</span>");
                    open = null;
                }
                if (!css.isEmpty()) {
                    out.append("<span style=\"").append(css).append("\">");
                    open = css;
                }
            }
            out.append(DocxHtml.esc(String.valueOf(c)));
        }
        if (open != null) {
            out.append("</span>");
        }
        if (pOpen) {
            out.append("</p>");
        }
        return out.toString();
    }

    /** A legacy form field (FORMTEXT, FORMCHECKBOX, FORMDROPDOWN). */
    private static DocModel.Field legacy(Element ff) {
        DocModel.Field f = new DocModel.Field("", "text", "docx-field");
        Element name = first(ff, "name");
        if (name != null) {
            f.name = name.getAttributeNS(W, "val");
        }
        Element help = first(ff, "statusText");
        if (help != null) {
            f.help = help.getAttributeNS(W, "val");
        }
        Element text = first(ff, "textInput");
        Element check = first(ff, "checkBox");
        Element dd = first(ff, "ddList");
        if (check != null) {
            f.type = "checkbox";
        } else if (dd != null) {
            f.type = "select";
            for (Node n = dd.getFirstChild(); n != null; n = n.getNextSibling()) {
                if (n instanceof Element && "listEntry".equals(n.getLocalName())) {
                    f.options.add(((Element) n).getAttributeNS(W, "val"));
                }
            }
        } else if (text != null) {
            Element type = first(text, "type");
            String t = type == null ? "" : type.getAttributeNS(W, "val");
            f.type = "date".equals(t) || "currentDate".equals(t) ? "date" : "number".equals(t) ? "number" : "text";
            Element max = first(text, "maxLength");
            if (max != null) {
                try {
                    f.maxLength = Integer.parseInt(max.getAttributeNS(W, "val"));
                } catch (NumberFormatException ignored) {
                    // no limit
                }
            }
            Element def = first(text, "default");
            if (def != null) {
                f.defaultValue = def.getAttributeNS(W, "val");
            }
        }
        return f;
    }

    /** A content control with a field type, or null for a plain (rich text) wrapper. */
    private static DocModel.Field control(Element sdt) {
        Element pr = first(sdt, "sdtPr");
        if (pr == null) {
            return null;
        }
        DocModel.Field f = new DocModel.Field("", "", "docx-control");
        Element alias = first(pr, "alias");
        Element tag = first(pr, "tag");
        if (alias != null) {
            f.label = alias.getAttributeNS(W, "val");
        }
        if (tag != null) {
            f.name = tag.getAttributeNS(W, "val");
        }
        if (first(pr, "date") != null) {
            f.type = "date";
        } else if (first(pr, "dropDownList") != null || first(pr, "comboBox") != null) {
            Element list = first(pr, "dropDownList") != null ? first(pr, "dropDownList") : first(pr, "comboBox");
            f.type = "select";
            for (Node n = list.getFirstChild(); n != null; n = n.getNextSibling()) {
                if (n instanceof Element && "listItem".equals(n.getLocalName())) {
                    Element li = (Element) n;
                    String d = li.getAttributeNS(W, "displayText");
                    String v = li.getAttributeNS(W, "value");
                    String opt = d.isEmpty() ? v : d;
                    if (!opt.isBlank() && !opt.toLowerCase(Locale.ROOT).startsWith("choose an item")
                            && !opt.toLowerCase(Locale.ROOT).startsWith("elija un elemento")) {
                        f.options.add(opt);
                    }
                }
            }
        } else if (firstNs(pr, W14, "checkbox") != null) {
            f.type = "checkbox";
        } else if (first(pr, "text") != null) {
            f.type = "text";
        } else if (first(pr, "picture") != null) {
            return null;
        } else if (first(pr, "showingPlcHdr") != null || first(pr, "placeholder") != null) {
            f.type = "text"; // rich text control with "Click here to enter text"
        } else {
            return null;
        }
        return f;
    }

    // ---------------------------------------------------------------- tables

    private void table(Element tbl) {
        DocModel.Block b = htmlOnly ? null : new DocModel.Block(DocModel.Kind.TABLE);
        html.append(tableHtml(tbl, b)).append('\n');
        if (b != null && !b.rows.isEmpty()) {
            model.blocks.add(b);
        }
    }

    /** One cell of the table grid. */
    private static final class Cell {
        Element tc;
        int col;
        int span = 1;
        String vMerge = "";
        int rowspan = 1;
    }

    /** The table as HTML; with a block, its cells and fields go into the model too. */
    private String tableHtml(Element tbl, DocModel.Block b) {
        DocxHtml.TableLook t = look.tableLook(tbl);
        String savedStyle = tblStyle;
        tblStyle = t.style;
        if (b != null) {
            b.anchor = model.tableAnchor();
        }
        List<Float> grid = new ArrayList<>();
        Element tg = first(tbl, "tblGrid");
        for (Element gc : DocxHtml.children(tg, "gridCol")) {
            grid.add(DocxHtml.twip(gc.getAttributeNS(W, "w")));
        }
        // rows of cells, with grid columns and vertical merges
        List<Element> trs = new ArrayList<>();
        List<List<Cell>> rows = new ArrayList<>();
        for (Node rn = tbl.getFirstChild(); rn != null; rn = rn.getNextSibling()) {
            if (!(rn instanceof Element) || !"tr".equals(rn.getLocalName())) {
                continue;
            }
            Element tr = (Element) rn;
            trs.add(tr);
            List<Cell> cells = new ArrayList<>();
            Element trPr = first(tr, "trPr");
            int col = DocxHtml.intAttr(trPr == null ? null : first(trPr, "gridBefore"), "val", 0);
            for (Node cn = tr.getFirstChild(); cn != null; cn = cn.getNextSibling()) {
                if (!(cn instanceof Element)) {
                    continue;
                }
                Element c = (Element) cn;
                if ("sdt".equals(c.getLocalName())) { // a content control around a cell
                    Element content = first(c, "sdtContent");
                    Element tc = content == null ? null : first(content, "tc");
                    if (tc == null) {
                        continue;
                    }
                    c = tc;
                }
                if (!"tc".equals(c.getLocalName())) {
                    continue;
                }
                Cell cell = new Cell();
                cell.tc = c;
                cell.col = col;
                Element tcPr = first(c, "tcPr");
                cell.span = Math.max(1, DocxHtml.intAttr(tcPr == null ? null : first(tcPr, "gridSpan"), "val", 1));
                Element vm = tcPr == null ? null : first(tcPr, "vMerge");
                if (vm != null) {
                    cell.vMerge = "restart".equals(vm.getAttributeNS(W, "val")) ? "restart" : "continue";
                }
                cells.add(cell);
                col += cell.span;
            }
            rows.add(cells);
        }
        int gridCount = grid.size();
        for (List<Cell> r : rows) {
            for (Cell c : r) {
                gridCount = Math.max(gridCount, c.col + c.span);
            }
        }
        for (int r = 0; r < rows.size(); r++) {
            for (Cell c : rows.get(r)) {
                if (!"restart".equals(c.vMerge)) {
                    continue;
                }
                for (int k = r + 1; k < rows.size(); k++) {
                    Cell below = null;
                    for (Cell x : rows.get(k)) {
                        if (x.col == c.col) {
                            below = x;
                        }
                    }
                    if (below == null || !"continue".equals(below.vMerge)) {
                        break;
                    }
                    c.rowspan++;
                }
            }
        }
        StringBuilder o = new StringBuilder();
        String margin = "center".equals(t.align) ? "margin:0 auto 0;" : "right".equals(t.align) || "end".equals(t.align)
                ? "margin:0 0 0 auto;" : t.indent != 0 ? "margin-left:" + DocxHtml.fmt(t.indent) + "pt;" : "";
        float total = 0;
        for (float g : grid) {
            total += g;
        }
        String width = !t.width.isEmpty() ? t.width : total > 0 ? DocxHtml.fmt(total) + "pt" : "100%";
        o.append("<div class=\"df-doc-tablewrap\"><table class=\"df-doc-table\" style=\"width:").append(width).append(';')
                .append(margin).append("\">");
        if (!grid.isEmpty()) {
            o.append("<colgroup>");
            for (float g : grid) {
                o.append("<col style=\"width:").append(DocxHtml.fmt(g)).append("pt\">");
            }
            o.append("</colgroup>");
        }
        for (int r = 0; r < rows.size(); r++) {
            Element trPr = first(trs.get(r), "trPr");
            Element trH = trPr == null ? null : first(trPr, "trHeight");
            o.append("<tr").append(trH == null ? "" : " style=\"height:" + DocxHtml.fmt(DocxHtml.twip(trH.getAttributeNS(W,
                    "val"))) + "pt\"").append('>');
            List<String> texts = new ArrayList<>();
            List<List<DocModel.Field>> fields = new ArrayList<>();
            List<Cell> cells = rows.get(r);
            if (!cells.isEmpty() && cells.get(0).col > 0) {
                o.append("<td colspan=\"").append(cells.get(0).col).append("\" style=\"border:0\"></td>");
            }
            for (int ci = 0; ci < cells.size(); ci++) {
                Cell cell = cells.get(ci);
                Para para = new Para();
                para.extraRPr = r == 0 && t.firstRow ? t.firstRowRPr : null;
                cellText(cell.tc, para);
                String raw = para.text.toString();
                TextFields.Line line = TextFields.parse(raw, para.fields, "table");
                texts.add(line.text);
                fields.add(line.fields);
                if ("continue".equals(cell.vMerge)) {
                    continue;
                }
                if (b != null) {
                    for (DocModel.Field f : line.fields) {
                        model.anchor(f);
                    }
                }
                String inner = render(para, raw, b == null ? List.of() : line.fields);
                if (b != null && line.text.isBlank() && line.fields.isEmpty()) {
                    String cellSlot = slot(b.anchor + ":" + r + ":" + ci, "cell", "", "");
                    int open = inner.startsWith("<p") ? inner.indexOf('>') : -1;
                    inner = open > 0 ? inner.substring(0, open + 1) + cellSlot + inner.substring(open + 1) : cellSlot + inner;
                }
                boolean lastRow = r + cell.rowspan >= rows.size();
                o.append("<td").append(cell.span > 1 ? " colspan=\"" + cell.span + "\"" : "")
                        .append(cell.rowspan > 1 ? " rowspan=\"" + cell.rowspan + "\"" : "")
                        .append(" style=\"").append(look.cellCss(t, first(cell.tc, "tcPr"), r == 0, lastRow, cell.col == 0,
                        cell.col + cell.span >= gridCount, r == 0)).append("\">").append(inner).append("</td>");
            }
            o.append("</tr>");
            if (b != null) {
                b.rows.add(texts);
                b.cellFields.add(fields);
            }
        }
        o.append("</table></div>");
        tblStyle = savedStyle;
        return o.toString();
    }

    private void cellText(Element cell, Para para) {
        for (Node n = cell.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (!(n instanceof Element)) {
                continue;
            }
            Element e = (Element) n;
            if ("p".equals(e.getLocalName())) {
                if (para.text.length() > 0) {
                    para.text.append('\n');
                }
                startParagraph(e, para, true);
                inline(e, para);
            } else if ("tbl".equals(e.getLocalName())) {
                boolean saved = htmlOnly;
                htmlOnly = true;
                String nested = tableHtml(e, null);
                htmlOnly = saved;
                para.segs.add(new Seg(Seg.IMAGE, para.text.length(), 0, nested, null));
                para.text.append('\n').append(textOf(e));
                int at = para.text.length() - textOf(e).length();
                para.segs.add(new Seg(Seg.MARK, at, para.text.length(), null, null));
            } else if ("sdt".equals(e.getLocalName())) {
                DocModel.Field f = control(e);
                if (f != null) {
                    marker(para, f);
                } else {
                    Element content = first(e, "sdtContent");
                    if (content != null) {
                        cellText(content, para);
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- DOM helpers

    static Element first(Element parent, String local) {
        return firstNs(parent, W, local);
    }

    static Element firstNs(Element parent, String ns, String local) {
        if (parent == null) {
            return null;
        }
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element && local.equals(n.getLocalName()) && ns.equals(n.getNamespaceURI())) {
                return (Element) n;
            }
        }
        return null;
    }

    static Element firstAny(Element parent, String local) {
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element && local.equals(n.getLocalName())) {
                return (Element) n;
            }
        }
        return null;
    }

    /** All w:t text below an element. */
    static String textOf(Element e) {
        StringBuilder b = new StringBuilder();
        org.w3c.dom.NodeList ts = e.getElementsByTagNameNS(W, "t");
        for (int k = 0; k < ts.getLength(); k++) {
            b.append(ts.item(k).getTextContent());
        }
        return b.toString();
    }
}
