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
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * The look of a Word document as CSS: styles (with docDefaults and basedOn chains), theme fonts, numbering,
 * table borders and shading, images from word/media. Used by {@link DocxExtractor} to write the HTML copy of
 * the document for the "Same as the document" layout.
 */
final class DocxHtml {

    static final String W = DocxExtractor.W;
    static final String R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    static final String A = "http://schemas.openxmlformats.org/drawingml/2006/main";
    static final String WP = "http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing";
    static final String REL = "http://schemas.openxmlformats.org/package/2006/relationships";

    private final Map<String, Element> styles = new HashMap<>();
    private String defaultParagraphStyle = "";
    private Element defRPr;
    private Element defPPr;
    String minorFont = "Calibri";
    String majorFont = "Calibri Light";
    /** numId -> abstract levels (ilvl -> lvl element), and start overrides. */
    private final Map<String, Map<Integer, Element>> numLevels = new HashMap<>();
    private final Map<String, Map<Integer, Integer>> numStart = new HashMap<>();
    private final Map<String, int[]> counters = new HashMap<>();
    private final ZipFile zip;
    private long imageBytes;

    /** Base CSS of the document (font, size, color), so runs only write what differs. */
    String baseFont = "";
    float baseSize = 11;
    String baseColor = "";

    DocxHtml(ZipFile zip) {
        this.zip = zip;
    }

    // ---------------------------------------------------------------- loading

    void readStyles(org.w3c.dom.Document d) {
        org.w3c.dom.NodeList l = d.getElementsByTagNameNS(W, "style");
        for (int k = 0; k < l.getLength(); k++) {
            Element s = (Element) l.item(k);
            styles.put(s.getAttributeNS(W, "styleId"), s);
            if ("paragraph".equals(s.getAttributeNS(W, "type")) && on(s.getAttributeNS(W, "default"))) {
                defaultParagraphStyle = s.getAttributeNS(W, "styleId");
            }
        }
        Element dd = DocxExtractor.first(d.getDocumentElement(), "docDefaults");
        if (dd != null) {
            Element rd = DocxExtractor.first(dd, "rPrDefault");
            Element pd = DocxExtractor.first(dd, "pPrDefault");
            defRPr = rd == null ? null : DocxExtractor.first(rd, "rPr");
            defPPr = pd == null ? null : DocxExtractor.first(pd, "pPr");
        }
    }

    void readTheme(org.w3c.dom.Document d) {
        Element minor = firstDeep(d.getDocumentElement(), A, "minorFont");
        Element major = firstDeep(d.getDocumentElement(), A, "majorFont");
        Element ml = minor == null ? null : DocxExtractor.firstNs(minor, A, "latin");
        Element jl = major == null ? null : DocxExtractor.firstNs(major, A, "latin");
        if (ml != null && !ml.getAttribute("typeface").isBlank()) {
            minorFont = ml.getAttribute("typeface");
        }
        if (jl != null && !jl.getAttribute("typeface").isBlank()) {
            majorFont = jl.getAttribute("typeface");
        }
    }

    void readNumbering(org.w3c.dom.Document d) {
        Map<String, Map<Integer, Element>> abstracts = new HashMap<>();
        org.w3c.dom.NodeList an = d.getElementsByTagNameNS(W, "abstractNum");
        for (int k = 0; k < an.getLength(); k++) {
            Element a = (Element) an.item(k);
            Map<Integer, Element> lv = new HashMap<>();
            for (Element lvl : children(a, "lvl")) {
                lv.put(intAttr(lvl, "ilvl", 0), lvl);
            }
            abstracts.put(a.getAttributeNS(W, "abstractNumId"), lv);
        }
        org.w3c.dom.NodeList nl = d.getElementsByTagNameNS(W, "num");
        for (int k = 0; k < nl.getLength(); k++) {
            Element n = (Element) nl.item(k);
            Element aid = DocxExtractor.first(n, "abstractNumId");
            if (aid == null) {
                continue;
            }
            String id = n.getAttributeNS(W, "numId");
            numLevels.put(id, abstracts.getOrDefault(aid.getAttributeNS(W, "val"), Map.of()));
            Map<Integer, Integer> starts = new HashMap<>();
            for (Element o : children(n, "lvlOverride")) {
                Element so = DocxExtractor.first(o, "startOverride");
                if (so != null) {
                    starts.put(intAttr(o, "ilvl", 0), intAttr(so, "val", 1));
                }
            }
            numStart.put(id, starts);
        }
    }

    /** The document's own base look, from docDefaults and the Normal style. */
    void computeBase() {
        Map<String, String> p = runProps(null, defaultParagraphStyle, null, null);
        baseFont = p.getOrDefault("font", minorFont);
        baseSize = Float.parseFloat(p.getOrDefault("size", "11"));
        baseColor = p.getOrDefault("color", "");
    }

    String baseCss() {
        return "font-family:" + fontStack(baseFont) + ";font-size:" + fmt(baseSize) + "pt"
                + (baseColor.isEmpty() ? "" : ";color:" + baseColor);
    }

    // ---------------------------------------------------------------- styles

    /** The style and its basedOn parents, the base first. */
    private List<Element> chain(String styleId) {
        List<Element> out = new ArrayList<>();
        String id = styleId;
        for (int guard = 0; id != null && !id.isEmpty() && guard < 20; guard++) {
            Element s = styles.get(id);
            if (s == null) {
                break;
            }
            out.add(0, s);
            Element b = DocxExtractor.first(s, "basedOn");
            id = b == null ? null : b.getAttributeNS(W, "val");
        }
        return out;
    }

    String paragraphStyle(Element pPr) {
        Element ps = pPr == null ? null : DocxExtractor.first(pPr, "pStyle");
        return ps == null ? defaultParagraphStyle : ps.getAttributeNS(W, "val");
    }

    /** Resolved run properties: font, size (pt), color, bold, italic, underline, strike, caps, highlight, va. */
    Map<String, String> runProps(Element rPr, String pStyle, String tblStyle, Element extraRPr) {
        List<Element> levels = new ArrayList<>();
        levels.add(defRPr);
        if (tblStyle != null) {
            for (Element s : chain(tblStyle)) {
                levels.add(DocxExtractor.first(s, "rPr"));
            }
        }
        for (Element s : chain(pStyle)) {
            levels.add(DocxExtractor.first(s, "rPr"));
        }
        levels.add(extraRPr);
        if (rPr != null) {
            Element rs = DocxExtractor.first(rPr, "rStyle");
            if (rs != null) {
                for (Element s : chain(rs.getAttributeNS(W, "val"))) {
                    levels.add(DocxExtractor.first(s, "rPr"));
                }
            }
        }
        levels.add(rPr);
        Map<String, String> p = new HashMap<>();
        for (Element e : levels) {
            if (e == null) {
                continue;
            }
            Element f = DocxExtractor.first(e, "rFonts");
            if (f != null) {
                String a = f.getAttributeNS(W, "ascii");
                String t = f.getAttributeNS(W, "asciiTheme");
                if (!a.isEmpty()) {
                    p.put("font", a);
                } else if (!t.isEmpty()) {
                    p.put("font", t.startsWith("major") ? majorFont : minorFont);
                }
            }
            Element sz = DocxExtractor.first(e, "sz");
            if (sz != null && !sz.getAttributeNS(W, "val").isEmpty()) {
                try {
                    p.put("size", fmt(Integer.parseInt(sz.getAttributeNS(W, "val")) / 2f));
                } catch (NumberFormatException ignored) {
                    // keep
                }
            }
            Element c = DocxExtractor.first(e, "color");
            if (c != null) {
                String v = c.getAttributeNS(W, "val");
                p.put("color", v.isEmpty() || "auto".equalsIgnoreCase(v) ? "" : "#" + v.toLowerCase(Locale.ROOT));
            }
            toggle(e, "b", "bold", p);
            toggle(e, "i", "italic", p);
            toggle(e, "strike", "strike", p);
            toggle(e, "caps", "caps", p);
            toggle(e, "smallCaps", "smallcaps", p);
            toggle(e, "vanish", "hidden", p);
            Element u = DocxExtractor.first(e, "u");
            if (u != null) {
                String v = u.getAttributeNS(W, "val");
                p.put("underline", v.isEmpty() || !"none".equals(v) ? "1" : "");
            }
            Element h = DocxExtractor.first(e, "highlight");
            if (h != null) {
                p.put("highlight", highlight(h.getAttributeNS(W, "val")));
            }
            Element shd = DocxExtractor.first(e, "shd");
            if (shd != null && fill(shd) != null) {
                p.put("shade", fill(shd));
            }
            Element va = DocxExtractor.first(e, "vertAlign");
            if (va != null) {
                p.put("va", va.getAttributeNS(W, "val"));
            }
        }
        return p;
    }

    private static void toggle(Element e, String tag, String key, Map<String, String> p) {
        Element t = DocxExtractor.first(e, tag);
        if (t != null) {
            String v = t.getAttributeNS(W, "val");
            p.put(key, v.isEmpty() || on(v) ? "1" : "");
        }
    }

    static boolean on(String v) {
        return "1".equals(v) || "true".equalsIgnoreCase(v) || "on".equalsIgnoreCase(v);
    }

    /** CSS of a run (only what differs from the document's base). */
    String runCss(Map<String, String> p) {
        StringBuilder b = new StringBuilder();
        String font = p.getOrDefault("font", baseFont);
        if (!font.equals(baseFont)) {
            b.append("font-family:").append(fontStack(font)).append(';');
        }
        float size = Float.parseFloat(p.getOrDefault("size", fmt(baseSize)));
        if ("superscript".equals(p.get("va")) || "subscript".equals(p.get("va"))) {
            b.append("vertical-align:").append("superscript".equals(p.get("va")) ? "super" : "sub").append(';');
            size *= 0.7f;
        }
        if (Math.abs(size - baseSize) > 0.01) {
            b.append("font-size:").append(fmt(size)).append("pt;");
        }
        String color = p.getOrDefault("color", "");
        if (!color.equals(baseColor)) {
            b.append("color:").append(color.isEmpty() ? "#000" : color).append(';');
        }
        if ("1".equals(p.get("bold"))) {
            b.append("font-weight:700;");
        }
        if ("1".equals(p.get("italic"))) {
            b.append("font-style:italic;");
        }
        String deco = ("1".equals(p.get("underline")) ? "underline " : "") + ("1".equals(p.get("strike")) ? "line-through" : "");
        if (!deco.isBlank()) {
            b.append("text-decoration:").append(deco.trim()).append(';');
        }
        if ("1".equals(p.get("caps"))) {
            b.append("text-transform:uppercase;");
        }
        if ("1".equals(p.get("smallcaps"))) {
            b.append("font-variant:small-caps;");
        }
        String bg = p.getOrDefault("highlight", "");
        if (bg.isEmpty()) {
            bg = p.getOrDefault("shade", "");
        }
        if (!bg.isEmpty()) {
            b.append("background:").append(bg).append(';');
        }
        if ("1".equals(p.get("hidden"))) {
            b.append("display:none;");
        }
        return b.toString();
    }

    /** CSS of a paragraph: alignment, spacing, indents, shading and borders. */
    String paragraphCss(Element pPr, String pStyle, String tblStyle, boolean inCell) {
        List<Element> levels = new ArrayList<>();
        levels.add(defPPr);
        if (tblStyle != null) {
            for (Element s : chain(tblStyle)) {
                levels.add(DocxExtractor.first(s, "pPr"));
            }
        }
        for (Element s : chain(pStyle)) {
            levels.add(DocxExtractor.first(s, "pPr"));
        }
        levels.add(pPr);
        String jc = "";
        float before = 0;
        float after = inCell ? 0 : 8;
        String line = "";
        float left = 0;
        float right = 0;
        float first = 0;
        String shade = "";
        Map<String, String> borders = new LinkedHashMap<>();
        boolean contextual = false;
        for (Element e : levels) {
            if (e == null) {
                continue;
            }
            Element j = DocxExtractor.first(e, "jc");
            if (j != null) {
                String v = j.getAttributeNS(W, "val");
                jc = "center".equals(v) ? "center" : "right".equals(v) || "end".equals(v) ? "right"
                        : "both".equals(v) || "distribute".equals(v) ? "justify" : "left";
            }
            Element sp = DocxExtractor.first(e, "spacing");
            if (sp != null) {
                if (!sp.getAttributeNS(W, "before").isEmpty()) {
                    before = twip(sp.getAttributeNS(W, "before"));
                }
                if (!sp.getAttributeNS(W, "after").isEmpty()) {
                    after = twip(sp.getAttributeNS(W, "after"));
                }
                String ln = sp.getAttributeNS(W, "line");
                if (!ln.isEmpty()) {
                    String rule = sp.getAttributeNS(W, "lineRule");
                    try {
                        int v = Integer.parseInt(ln);
                        line = rule.isEmpty() || "auto".equals(rule) ? fmt(Math.max(0.8f, v / 240f) * 1.15f)
                                : fmt(v / 20f) + "pt";
                    } catch (NumberFormatException ignored) {
                        // keep
                    }
                }
            }
            if (DocxExtractor.first(e, "contextualSpacing") != null) {
                contextual = true;
            }
            Element ind = DocxExtractor.first(e, "ind");
            if (ind != null) {
                String l = ind.getAttributeNS(W, "left").isEmpty() ? ind.getAttributeNS(W, "start") : ind.getAttributeNS(W, "left");
                String r = ind.getAttributeNS(W, "right").isEmpty() ? ind.getAttributeNS(W, "end") : ind.getAttributeNS(W, "right");
                if (!l.isEmpty()) {
                    left = twip(l);
                }
                if (!r.isEmpty()) {
                    right = twip(r);
                }
                if (!ind.getAttributeNS(W, "firstLine").isEmpty()) {
                    first = twip(ind.getAttributeNS(W, "firstLine"));
                }
                if (!ind.getAttributeNS(W, "hanging").isEmpty()) {
                    first = -twip(ind.getAttributeNS(W, "hanging"));
                }
            }
            Element shd = DocxExtractor.first(e, "shd");
            if (shd != null) {
                String f = fill(shd);
                shade = f == null ? "" : f;
            }
            Element bdr = DocxExtractor.first(e, "pBdr");
            if (bdr != null) {
                for (String side : new String[] {"top", "bottom", "left", "right"}) {
                    Element s = DocxExtractor.first(bdr, side);
                    if (s != null) {
                        borders.put(side, border(s));
                    }
                }
            }
        }
        StringBuilder b = new StringBuilder();
        if (!jc.isEmpty() && !"left".equals(jc)) {
            b.append("text-align:").append(jc).append(';');
        }
        b.append("margin:").append(fmt(contextual ? 0 : before)).append("pt ").append(fmt(right)).append("pt ")
                .append(fmt(contextual ? 0 : after)).append("pt ").append(fmt(left)).append("pt;");
        if (first != 0) {
            b.append("text-indent:").append(fmt(first)).append("pt;");
        }
        if (!line.isEmpty()) {
            b.append("line-height:").append(line).append(';');
        }
        if (!shade.isEmpty()) {
            b.append("background:").append(shade).append(';');
        }
        for (Map.Entry<String, String> e : borders.entrySet()) {
            if (!e.getValue().isEmpty()) {
                b.append("border-").append(e.getKey()).append(':').append(e.getValue()).append(";padding-")
                        .append(e.getKey()).append(":2pt;");
            }
        }
        return b.toString();
    }

    /** The list number or bullet of a paragraph ("" when it is not in a list). */
    String listPrefix(Element pPr, String pStyle) {
        Element numPr = pPr == null ? null : DocxExtractor.first(pPr, "numPr");
        if (numPr == null) {
            for (Element s : chain(pStyle)) {
                Element sp = DocxExtractor.first(s, "pPr");
                Element np = sp == null ? null : DocxExtractor.first(sp, "numPr");
                if (np != null) {
                    numPr = np;
                }
            }
        }
        if (numPr == null) {
            return "";
        }
        Element ni = DocxExtractor.first(numPr, "numId");
        Element il = DocxExtractor.first(numPr, "ilvl");
        String numId = ni == null ? "" : ni.getAttributeNS(W, "val");
        int ilvl = il == null ? 0 : intAttr(il, "val", 0);
        Map<Integer, Element> levels = numLevels.get(numId);
        if (levels == null || "0".equals(numId)) {
            return "";
        }
        int[] c = counters.computeIfAbsent(numId, k -> new int[9]);
        Element lvl = levels.get(ilvl);
        if (lvl == null || ilvl > 8) {
            return "";
        }
        int start = numStart.getOrDefault(numId, Map.of()).getOrDefault(ilvl, intAttr(DocxExtractor.first(lvl, "start"),
                "val", 1));
        c[ilvl] = c[ilvl] == 0 ? start : c[ilvl] + 1;
        for (int k = ilvl + 1; k < 9; k++) {
            c[k] = 0;
        }
        Element fmtE = DocxExtractor.first(lvl, "numFmt");
        Element textE = DocxExtractor.first(lvl, "lvlText");
        String numFmt = fmtE == null ? "decimal" : fmtE.getAttributeNS(W, "val");
        String text = textE == null ? "%1." : textE.getAttributeNS(W, "val");
        if ("bullet".equals(numFmt)) {
            String ch = text.isEmpty() ? "•" : text;
            char k = ch.charAt(0);
            if (k >= 0xF000 || k == '·' || k == 'o' && ch.length() == 1) {
                ch = k == 'o' ? "◦" : k == 0xF0A7 || k == 0xF06E ? "▪" : "•";
            }
            return ch;
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch == '%' && i + 1 < text.length() && Character.isDigit(text.charAt(i + 1))) {
                int lv = text.charAt(i + 1) - '1';
                Element l2 = levels.get(lv);
                Element f2 = l2 == null ? null : DocxExtractor.first(l2, "numFmt");
                int v = lv >= 0 && lv < 9 ? Math.max(c[lv], 1) : 1;
                out.append(number(v, f2 == null ? numFmt : f2.getAttributeNS(W, "val")));
                i++;
            } else {
                out.append(ch);
            }
        }
        return out.toString();
    }

    private static String number(int v, String f) {
        switch (f) {
            case "lowerLetter":
                return letters(v).toLowerCase(Locale.ROOT);
            case "upperLetter":
                return letters(v);
            case "lowerRoman":
                return roman(v).toLowerCase(Locale.ROOT);
            case "upperRoman":
                return roman(v);
            case "none":
                return "";
            default:
                return String.valueOf(v);
        }
    }

    private static String letters(int v) {
        StringBuilder b = new StringBuilder();
        int n = Math.max(1, v);
        while (n > 0) {
            n--;
            b.insert(0, (char) ('A' + n % 26));
            n /= 26;
        }
        return b.toString();
    }

    private static String roman(int v) {
        int[] n = {1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1};
        String[] s = {"M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I"};
        StringBuilder b = new StringBuilder();
        int x = Math.max(1, Math.min(3999, v));
        for (int i = 0; i < n.length; i++) {
            while (x >= n[i]) {
                b.append(s[i]);
                x -= n[i];
            }
        }
        return b.toString();
    }

    // ---------------------------------------------------------------- tables

    /** Table-level look: style id, borders (top, left, bottom, right, insideH, insideV), cell margins, width. */
    static final class TableLook {
        String style;
        final Map<String, String> borders = new HashMap<>();
        float padLeft = 5.4f;
        float padRight = 5.4f;
        float padTop;
        float padBottom;
        String align = "";
        float indent;
        String width = "";
        Element firstRowTcPr;
        Element firstRowRPr;
        boolean firstRow = true;
    }

    TableLook tableLook(Element tbl) {
        TableLook t = new TableLook();
        Element pr = DocxExtractor.first(tbl, "tblPr");
        Element ts = pr == null ? null : DocxExtractor.first(pr, "tblStyle");
        t.style = ts == null ? null : ts.getAttributeNS(W, "val");
        List<Element> levels = new ArrayList<>();
        if (t.style != null) {
            for (Element s : chain(t.style)) {
                levels.add(DocxExtractor.first(s, "tblPr"));
                for (Element c : children(s, "tblStylePr")) {
                    if ("firstRow".equals(c.getAttributeNS(W, "type"))) {
                        Element tc = DocxExtractor.first(c, "tcPr");
                        Element rp = DocxExtractor.first(c, "rPr");
                        if (tc != null) {
                            t.firstRowTcPr = tc;
                        }
                        if (rp != null) {
                            t.firstRowRPr = rp;
                        }
                    }
                }
            }
        }
        levels.add(pr);
        for (Element e : levels) {
            if (e == null) {
                continue;
            }
            Element b = DocxExtractor.first(e, "tblBorders");
            if (b != null) {
                for (String side : new String[] {"top", "left", "bottom", "right", "insideH", "insideV", "start", "end"}) {
                    Element s = DocxExtractor.first(b, side);
                    if (s != null) {
                        String key = "start".equals(side) ? "left" : "end".equals(side) ? "right" : side;
                        t.borders.put(key, border(s));
                    }
                }
            }
            Element mar = DocxExtractor.first(e, "tblCellMar");
            if (mar != null) {
                t.padLeft = margin(mar, "left", "start", t.padLeft);
                t.padRight = margin(mar, "right", "end", t.padRight);
                t.padTop = margin(mar, "top", "top", t.padTop);
                t.padBottom = margin(mar, "bottom", "bottom", t.padBottom);
            }
            Element jc = DocxExtractor.first(e, "jc");
            if (jc != null) {
                t.align = jc.getAttributeNS(W, "val");
            }
            Element ind = DocxExtractor.first(e, "tblInd");
            if (ind != null && "dxa".equals(ind.getAttributeNS(W, "type"))) {
                t.indent = twip(ind.getAttributeNS(W, "w"));
            }
            Element w = DocxExtractor.first(e, "tblW");
            if (w != null) {
                String type = w.getAttributeNS(W, "type");
                String v = w.getAttributeNS(W, "w");
                if ("dxa".equals(type) && !v.isEmpty() && !"0".equals(v)) {
                    t.width = fmt(twip(v)) + "pt";
                } else if ("pct".equals(type) && !v.isEmpty()) {
                    try {
                        float pct = v.endsWith("%") ? Float.parseFloat(v.replace("%", "")) : Integer.parseInt(v) / 50f;
                        t.width = fmt(pct) + "%";
                    } catch (NumberFormatException ignored) {
                        // auto
                    }
                }
            }
            Element look = DocxExtractor.first(e, "tblLook");
            if (look != null) {
                String fr = look.getAttributeNS(W, "firstRow");
                String val = look.getAttributeNS(W, "val");
                if (!fr.isEmpty()) {
                    t.firstRow = on(fr);
                } else if (!val.isEmpty()) {
                    try {
                        t.firstRow = (Integer.parseInt(val, 16) & 0x20) != 0;
                    } catch (NumberFormatException ignored) {
                        // keep
                    }
                }
            }
        }
        return t;
    }

    private static float margin(Element mar, String a, String b, float def) {
        Element e = DocxExtractor.first(mar, a);
        if (e == null) {
            e = DocxExtractor.first(mar, b);
        }
        if (e == null || !"dxa".equals(e.getAttributeNS(W, "type")) && !e.getAttributeNS(W, "type").isEmpty()) {
            return def;
        }
        return twip(e.getAttributeNS(W, "w"));
    }

    /** CSS of one cell: borders (cell, else table edge or inside lines), shading, vertical alignment, padding. */
    String cellCss(TableLook t, Element tcPr, boolean top, boolean bottom, boolean left, boolean right, boolean firstRow) {
        Map<String, String> cell = new HashMap<>();
        String shade = "";
        String valign = "";
        List<Element> levels = new ArrayList<>();
        if (firstRow && t.firstRow && t.firstRowTcPr != null) {
            levels.add(t.firstRowTcPr);
        }
        levels.add(tcPr);
        for (Element e : levels) {
            if (e == null) {
                continue;
            }
            Element b = DocxExtractor.first(e, "tcBorders");
            if (b != null) {
                for (String side : new String[] {"top", "left", "bottom", "right", "start", "end"}) {
                    Element s = DocxExtractor.first(b, side);
                    if (s != null) {
                        cell.put("start".equals(side) ? "left" : "end".equals(side) ? "right" : side, border(s));
                    }
                }
            }
            Element shd = DocxExtractor.first(e, "shd");
            if (shd != null && fill(shd) != null) {
                shade = fill(shd);
            }
            Element va = DocxExtractor.first(e, "vAlign");
            if (va != null) {
                String v = va.getAttributeNS(W, "val");
                valign = "center".equals(v) ? "middle" : "bottom".equals(v) ? "bottom" : "top";
            }
        }
        StringBuilder b = new StringBuilder();
        String[][] sides = {{"top", top ? "top" : "insideH"}, {"bottom", bottom ? "bottom" : "insideH"},
            {"left", left ? "left" : "insideV"}, {"right", right ? "right" : "insideV"}};
        for (String[] s : sides) {
            String v = cell.containsKey(s[0]) ? cell.get(s[0]) : t.borders.getOrDefault(s[1], "");
            b.append("border-").append(s[0]).append(':').append(v.isEmpty() ? "0" : v).append(';');
        }
        if (!shade.isEmpty()) {
            b.append("background:").append(shade).append(';');
        }
        b.append("vertical-align:").append(valign.isEmpty() ? "top" : valign).append(';');
        b.append("padding:").append(fmt(t.padTop)).append("pt ").append(fmt(t.padRight)).append("pt ")
                .append(fmt(t.padBottom)).append("pt ").append(fmt(t.padLeft)).append("pt;");
        return b.toString();
    }

    /** "0.5pt solid #000000", or "" for none. */
    static String border(Element s) {
        String val = s.getAttributeNS(W, "val");
        if (val.isEmpty() || "nil".equals(val) || "none".equals(val)) {
            return "";
        }
        float w = 0.5f;
        try {
            if (!s.getAttributeNS(W, "sz").isEmpty()) {
                w = Math.max(0.25f, Integer.parseInt(s.getAttributeNS(W, "sz")) / 8f);
            }
        } catch (NumberFormatException ignored) {
            // default width
        }
        String color = s.getAttributeNS(W, "color");
        color = color.isEmpty() || "auto".equalsIgnoreCase(color) ? "#000" : "#" + color.toLowerCase(Locale.ROOT);
        String style = val.startsWith("double") ? "double" : val.startsWith("dash") ? "dashed"
                : val.startsWith("dot") ? "dotted" : "solid";
        if ("double".equals(style)) {
            w = Math.max(w * 3, 2.25f);
        }
        return fmt(w) + "pt " + style + " " + color;
    }

    /** A shading fill (#rrggbb), or null when there is none. */
    static String fill(Element shd) {
        String f = shd.getAttributeNS(W, "fill");
        if (f.isEmpty() || "auto".equalsIgnoreCase(f)) {
            return null;
        }
        return "#" + f.toLowerCase(Locale.ROOT);
    }

    private static String highlight(String v) {
        switch (v) {
            case "yellow": return "#ffff00";
            case "green": return "#00ff00";
            case "cyan": return "#00ffff";
            case "magenta": return "#ff00ff";
            case "blue": return "#0000ff";
            case "red": return "#ff0000";
            case "darkBlue": return "#000080";
            case "darkCyan": return "#008080";
            case "darkGreen": return "#008000";
            case "darkMagenta": return "#800080";
            case "darkRed": return "#800000";
            case "darkYellow": return "#808000";
            case "darkGray": return "#808080";
            case "lightGray": return "#c0c0c0";
            case "black": return "#000000";
            default: return "";
        }
    }

    // ---------------------------------------------------------------- images

    /** Relationship id -> target, for document.xml or a header/footer part. */
    Map<String, String> rels(String part) {
        Map<String, String> out = new HashMap<>();
        int slash = part.lastIndexOf('/');
        String relPath = part.substring(0, slash + 1) + "_rels/" + part.substring(slash + 1) + ".rels";
        ZipEntry e = zip.getEntry(relPath);
        if (e == null) {
            return out;
        }
        try (InputStream in = zip.getInputStream(e)) {
            org.w3c.dom.NodeList l = DocxExtractor.parseXml(in).getElementsByTagNameNS(REL, "Relationship");
            for (int k = 0; k < l.getLength(); k++) {
                Element r = (Element) l.item(k);
                if ("External".equals(r.getAttribute("TargetMode"))) {
                    continue;
                }
                String target = r.getAttribute("Target");
                String full = target.startsWith("/") ? target.substring(1) : normalize(part.substring(0, slash + 1) + target);
                out.put(r.getAttribute("Id"), full);
            }
        } catch (IOException ex) {
            // no images
        }
        return out;
    }

    private static String normalize(String path) {
        List<String> parts = new ArrayList<>();
        for (String p : path.split("/")) {
            if ("..".equals(p)) {
                if (!parts.isEmpty()) {
                    parts.remove(parts.size() - 1);
                }
            } else if (!p.isEmpty() && !".".equals(p)) {
                parts.add(p);
            }
        }
        return String.join("/", parts);
    }

    /** An image of a w:drawing as an &lt;img&gt; with a data URL ("" when it cannot be shown). */
    String drawing(Element drawing, Map<String, String> rels) {
        Element inline = DocxExtractor.firstNs(drawing, WP, "inline");
        Element anchor = DocxExtractor.firstNs(drawing, WP, "anchor");
        Element box = inline != null ? inline : anchor;
        if (box == null) {
            return "";
        }
        Element extent = DocxExtractor.firstNs(box, WP, "extent");
        Element blip = firstDeep(box, A, "blip");
        if (extent == null || blip == null) {
            return "";
        }
        String id = blip.getAttributeNS(R, "embed");
        String target = rels.get(id);
        if (target == null) {
            return "";
        }
        ZipEntry e = zip.getEntry(target);
        if (e == null || e.getSize() > 3_000_000 || imageBytes > 12_000_000) {
            return "";
        }
        String ext = target.substring(target.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        String mime = switch (ext) {
            case "png" -> "image/png";
            case "jpg", "jpeg" -> "image/jpeg";
            case "gif" -> "image/gif";
            case "bmp" -> "image/bmp";
            case "svg" -> "image/svg+xml";
            case "webp" -> "image/webp";
            default -> "";
        };
        if (mime.isEmpty()) {
            return "";
        }
        try (InputStream in = zip.getInputStream(e)) {
            byte[] data = in.readAllBytes();
            imageBytes += data.length;
            float w = emu(extent.getAttribute("cx"));
            float h = emu(extent.getAttribute("cy"));
            String style = "width:" + fmt(w) + "pt;height:" + fmt(h) + "pt;max-width:100%;object-fit:contain;";
            if (anchor != null) {
                Element ph = DocxExtractor.firstNs(anchor, WP, "positionH");
                Element al = ph == null ? null : DocxExtractor.firstNs(ph, WP, "align");
                String side = al == null ? "" : al.getTextContent().trim();
                if ("right".equals(side)) {
                    style += "float:right;margin:0 0 6pt 9pt;";
                } else if ("center".equals(side)) {
                    style += "display:block;margin:0 auto 6pt;";
                } else {
                    style += "float:left;margin:0 9pt 6pt 0;";
                }
            } else {
                style += "vertical-align:bottom;";
            }
            return "<img class=\"df-doc-img\" alt=\"\" src=\"data:" + mime + ";base64,"
                    + Base64.getEncoder().encodeToString(data) + "\" style=\"" + style + "\">";
        } catch (IOException ex) {
            return "";
        }
    }

    // ---------------------------------------------------------------- helpers

    static List<Element> children(Element parent, String local) {
        List<Element> out = new ArrayList<>();
        if (parent == null) {
            return out;
        }
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element && local.equals(n.getLocalName()) && W.equals(n.getNamespaceURI())) {
                out.add((Element) n);
            }
        }
        return out;
    }

    static Element firstDeep(Element parent, String ns, String local) {
        if (parent == null) {
            return null;
        }
        org.w3c.dom.NodeList l = parent.getElementsByTagNameNS(ns, local);
        return l.getLength() == 0 ? null : (Element) l.item(0);
    }

    static int intAttr(Element e, String attr, int def) {
        if (e == null) {
            return def;
        }
        try {
            return Integer.parseInt(e.getAttributeNS(W, attr));
        } catch (NumberFormatException ex) {
            return def;
        }
    }

    static float twip(String v) {
        try {
            return Integer.parseInt(v.trim()) / 20f;
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    static float emu(String v) {
        try {
            return Long.parseLong(v.trim()) / 12700f;
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    static String fmt(float v) {
        float r = Math.round(v * 100) / 100f;
        return r == Math.rint(r) ? String.valueOf((int) r) : String.valueOf(r);
    }

    static String fontStack(String font) {
        String f = font == null || font.isBlank() ? "Calibri" : font.trim();
        String l = f.toLowerCase(Locale.ROOT);
        String alt = switch (l) {
            case "calibri" -> "'Carlito', ";
            case "cambria" -> "'Caladea', ";
            case "arial" -> "'Liberation Sans', 'Helvetica Neue', Helvetica, ";
            case "times new roman" -> "'Liberation Serif', Times, ";
            case "courier new" -> "'Liberation Mono', Courier, ";
            default -> "";
        };
        boolean serif = l.matches(".*(times|cambria|georgia|garamond|book antiqua|palatino|serif|century).*")
                && !l.contains("sans");
        boolean mono = l.matches(".*(courier|consolas|mono).*");
        return "'" + f.replace("'", "") + "', " + alt + (mono ? "monospace" : serif ? "serif" : "sans-serif");
    }

    static String esc(String s) {
        StringBuilder b = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '<': b.append("&lt;"); break;
                case '>': b.append("&gt;"); break;
                case '&': b.append("&amp;"); break;
                case '"': b.append("&quot;"); break;
                case '\'': b.append("&#39;"); break;
                default: b.append(c);
            }
        }
        return b.toString();
    }
}
