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

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import net.microrepair.jrnetbeansaibrain.core.ChangeJournal;
import net.microrepair.jrnetbeansaibrain.core.Ide;
import net.microrepair.jrnetbeansaibrain.core.Json;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

/**
 * The "Same as the document" layout: the form keeps the look of the original. A PDF is shown as its pages
 * (images without the fill-in boxes) with the inputs placed exactly where the boxes were; a Word document is
 * shown as an HTML copy (fonts, colors, tables, images) with the inputs in its blanks. The form JSON gets
 * {@code "layout": "document"} and a {@code "document"} block; each field's {@code "slot"} says where it goes.
 */
public final class DocumentLayout {

    public static final String LAYOUT = "document";
    /** Resolution of the page images. */
    static final int DPI = 150;

    private DocumentLayout() {
    }

    public static boolean isDocument(Map<String, Object> form) {
        return LAYOUT.equals(form.get("layout")) && form.get("document") instanceof Map;
    }

    /** Add the layout and the document block (pages and places, or the HTML file) to a drafted form. */
    public static void attach(Map<String, Object> form, DocModel doc) {
        String id = Json.str(form, "id", "form");
        Map<String, Object> d = new LinkedHashMap<>();
        if ("pdf".equals(doc.format)) {
            d.put("type", "pages");
            List<Map<String, Object>> pages = new ArrayList<>();
            for (int k = 0; k < doc.pageSizes.size(); k++) {
                float[] sz = doc.pageSizes.get(k);
                pages.add(Json.obj("image", "form-pages/" + id + "/page-" + (k + 1) + ".png", "width", round(sz[0]),
                        "height", round(sz[1])));
            }
            d.put("pages", pages);
            Set<String> used = usedSlots(form);
            Map<String, Object> places = new LinkedHashMap<>();
            for (Map.Entry<String, DocModel.Place> e : doc.places.entrySet()) {
                if (used(used, e.getKey())) {
                    places.put(e.getKey(), e.getValue().toJson());
                }
            }
            d.put("places", places);
        } else {
            d.put("type", "html");
            d.put("file", id + ".html");
        }
        form.put("layout", LAYOUT);
        form.put("document", d);
    }

    private static Object round(float v) {
        float r = Math.round(v * 10) / 10f;
        return r == Math.rint(r) ? (Object) (int) r : (Object) r;
    }

    private static boolean used(Set<String> used, String key) {
        if (used.contains(key)) {
            return true;
        }
        int colon = key.indexOf(':');
        return colon > 0 && used.contains(key.substring(0, colon));
    }

    /** The slots of the form's fields. */
    @SuppressWarnings("unchecked")
    static Set<String> usedSlots(Map<String, Object> form) {
        Set<String> out = new HashSet<>();
        Object so = form.get("sections");
        if (so instanceof List) {
            for (Object s : (List<Object>) so) {
                if (s instanceof Map) {
                    for (Map<String, Object> f : FormSchema.list((Map<String, Object>) s)) {
                        String slot = Json.str(f, "slot", "");
                        if (!slot.isEmpty()) {
                            out.add(slot);
                        }
                    }
                }
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- AI refinement

    static final String AI_RULES = "\n\nTHIS FORM KEEPS THE LOOK OF THE DOCUMENT: every field has a \"slot\" (its place on "
            + "the page). Keep EVERY field that has a slot, with its slot unchanged, in the same section. Do not merge, "
            + "split, add or remove fields, and do not turn fields into repeaters (a repeater with a slot stays a "
            + "repeater with the same columns). You may improve: name, label, type (text, textarea, email, tel, number, "
            + "date, time, signature among themselves; radio and checkboxes between themselves), required, option "
            + "labels, help, show_if, the title, description and section titles. A single check box keeps its own label "
            + "(the option written next to it, such as 'Diabetes'), never the question written above a group of boxes.";

    /**
     * Put what the AI improved onto the drafted form without moving anything: fields are matched by slot;
     * names, labels, compatible types, required, options, help and conditions are taken; the structure stays.
     */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> merge(Map<String, Object> draft, Map<String, Object> refined, List<String> warnings) {
        Map<String, Object> out = Json.parseObjectOrNull(Json.write(draft));
        Map<String, Map<String, Object>> bySlot = new LinkedHashMap<>();
        int noSlot = 0;
        Object rs = refined.get("sections");
        List<Object> rsecs = rs instanceof List ? (List<Object>) rs : List.of();
        for (Object s : rsecs) {
            if (!(s instanceof Map)) {
                continue;
            }
            for (Map<String, Object> f : FormSchema.list((Map<String, Object>) s)) {
                String slot = Json.str(f, "slot", "");
                String type = Json.str(f, "type", "");
                if (!slot.isEmpty()) {
                    bySlot.putIfAbsent(slot, f);
                } else if (!FormSchema.LAYOUT.contains(type)) {
                    noSlot++;
                }
            }
        }
        for (String k : new String[] {"title", "description", "submit_label"}) {
            if (!Json.str(refined, k, "").isBlank()) {
                out.put(k, refined.get(k));
            }
        }
        List<Object> secs = (List<Object>) out.get("sections");
        if (secs.size() == rsecs.size()) {
            for (int k = 0; k < secs.size(); k++) {
                if (rsecs.get(k) instanceof Map && !Json.str((Map<String, Object>) rsecs.get(k), "title", "").isBlank()) {
                    ((Map<String, Object>) secs.get(k)).put("title", ((Map<String, Object>) rsecs.get(k)).get("title"));
                }
            }
        }
        int matched = 0;
        for (Object s : secs) {
            for (Map<String, Object> f : FormSchema.list((Map<String, Object>) s)) {
                Map<String, Object> r = bySlot.get(Json.str(f, "slot", ""));
                if (r != null) {
                    take(f, r);
                    matched++;
                }
            }
        }
        if (noSlot > 0) {
            warnings.add("The AI suggested " + noSlot + " field" + (noSlot == 1 ? "" : "s") + " that have no place on the "
                    + "document; they were left out (choose the web layout to keep them).");
        }
        if (matched == 0 && !bySlot.isEmpty()) {
            warnings.add("The AI's fields did not match the document's places; the form made by rules is kept.");
        }
        return out;
    }

    private static final Set<String> TEXTLIKE = Set.of("text", "textarea", "email", "tel", "number", "date", "time",
            "signature");

    private static boolean compatible(String from, String to) {
        return from.equals(to) || TEXTLIKE.contains(from) && TEXTLIKE.contains(to)
                || Set.of("radio", "checkboxes").contains(from) && Set.of("radio", "checkboxes").contains(to);
    }

    @SuppressWarnings("unchecked")
    private static void take(Map<String, Object> f, Map<String, Object> r) {
        // a single check box is labeled by the option next to it on the page; the AI tends to give it the question
        // above a group of boxes, so its label (and the name made from it) is kept
        String label = Json.str(f, "label", "");
        boolean keepLabel = "checkbox".equals(Json.str(f, "type", "")) && !label.isBlank()
                && !label.matches("Field \\d+") && !label.equalsIgnoreCase(Json.str(r, "label", "").replaceAll("\\s*\\*+$", ""));
        for (String k : new String[] {"name", "label", "required", "help", "placeholder", "show_if", "maxlength", "min",
            "max", "step", "pattern", "rows"}) {
            if (r.containsKey(k) && !(keepLabel && ("label".equals(k) || "name".equals(k)))) {
                f.put(k, r.get(k));
            }
        }
        String type = Json.str(f, "type", "text");
        String rtype = Json.str(r, "type", type);
        if (compatible(type, rtype)) {
            f.put("type", rtype);
        }
        if (f.get("options") instanceof List && r.get("options") instanceof List
                && ((List<?>) f.get("options")).size() == ((List<?>) r.get("options")).size()) {
            f.put("options", r.get("options"));
        }
        if ("repeater".equals(type) && "repeater".equals(rtype)) {
            List<Map<String, Object>> cols = FormSchema.list(f);
            List<Map<String, Object>> rcols = FormSchema.list(r);
            if (cols.size() == rcols.size()) {
                for (int k = 0; k < cols.size(); k++) {
                    Map<String, Object> c = cols.get(k);
                    Map<String, Object> rc = rcols.get(k);
                    for (String key : new String[] {"name", "label", "required", "help", "placeholder", "maxlength"}) {
                        if (rc.containsKey(key)) {
                            c.put(key, rc.get(key));
                        }
                    }
                    if (compatible(Json.str(c, "type", "text"), Json.str(rc, "type", "text"))) {
                        c.put("type", rc.get("type"));
                    }
                }
            }
            if (r.containsKey("min_rows")) {
                f.put("min_rows", Math.min(Json.num(r, "min_rows", 0), Json.num(f, "max_rows", 1)));
            }
        }
    }

    // ---------------------------------------------------------------- files in the project

    /**
     * Write what the page needs: the page images (public/form-pages/&lt;id&gt;/page-N.png, without the original fill-in
     * boxes) or the HTML copy (resources/forms/&lt;id&gt;.html). Returns the project-relative paths written.
     */
    @SuppressWarnings("unchecked")
    public static List<String> writeAssets(Path root, Map<String, Object> form, DocModel doc, Path source,
            ChangeJournal journal, Ide ide) throws IOException {
        List<String> out = new ArrayList<>();
        if (!isDocument(form)) {
            return out;
        }
        String id = Json.str(form, "id", "form");
        Map<String, Object> d = (Map<String, Object>) form.get("document");
        if ("html".equals(Json.str(d, "type", ""))) {
            String rel = "resources/forms/" + id + ".html";
            String text = "<!-- Generated by JR NetBeans AI Brain from " + DocxHtml.esc(doc.fileName) + ": the look of the "
                    + "document for resources/forms/" + id + ".json. Each <span class=\"df-slot\"> is where a field "
                    + "goes (its \"slot\"). -->\n" + doc.html;
            LaravelFormKit.writeBytes(root, root.resolve(rel), text.getBytes(StandardCharsets.UTF_8), journal, ide);
            out.add(rel);
            return out;
        }
        List<Map<String, Object>> pages = (List<Map<String, Object>>) d.get("pages");
        try (PDDocument pdf = Loader.loadPDF(source.toFile())) {
            PDFRenderer renderer = new PDFRenderer(pdf);
            renderer.setAnnotationsFilter(a -> !(a instanceof PDAnnotationWidget));
            for (int k = 0; k < pdf.getNumberOfPages() && k < pages.size(); k++) {
                BufferedImage img = renderer.renderImageWithDPI(k, DPI, ImageType.RGB);
                byte[] png = encode(img, "png");
                String ext = "png";
                if (png.length > 1_500_000) {
                    png = encode(img, "jpg"); // a scanned or photo page
                    ext = "jpg";
                }
                String rel = "public/form-pages/" + id + "/page-" + (k + 1) + "." + ext;
                pages.get(k).put("image", "form-pages/" + id + "/page-" + (k + 1) + "." + ext);
                LaravelFormKit.writeBytes(root, root.resolve(rel), png, journal, ide);
                out.add(rel);
            }
        }
        return out;
    }

    private static byte[] encode(BufferedImage img, String format) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        if ("jpg".equals(format)) {
            ImageWriter w = ImageIO.getImageWritersByFormatName("jpeg").next();
            ImageWriteParam p = w.getDefaultWriteParam();
            p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            p.setCompressionQuality(0.85f);
            try (ImageOutputStream out = ImageIO.createImageOutputStream(bytes)) {
                w.setOutput(out);
                w.write(null, new IIOImage(img, null, null), p);
            } finally {
                w.dispose();
            }
        } else {
            ImageIO.write(img, "png", bytes);
        }
        return bytes.toByteArray();
    }
}
