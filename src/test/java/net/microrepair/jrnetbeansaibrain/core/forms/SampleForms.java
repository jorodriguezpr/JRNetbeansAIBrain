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
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget;
import org.apache.pdfbox.pdmodel.interactive.form.PDAcroForm;
import org.apache.pdfbox.pdmodel.interactive.form.PDCheckBox;
import org.apache.pdfbox.pdmodel.interactive.form.PDComboBox;
import org.apache.pdfbox.pdmodel.interactive.form.PDRadioButton;
import org.apache.pdfbox.pdmodel.interactive.form.PDTextField;

/** Test documents: a Word intake form and PDF forms (fillable and printed), with fake data only. */
final class SampleForms {

    private SampleForms() {
    }

    // ---------------------------------------------------------------- DOCX

    static String p(String text) {
        return "<w:p><w:r><w:t xml:space=\"preserve\">" + esc(text) + "</w:t></w:r></w:p>";
    }

    static String styled(String style, String text) {
        return "<w:p><w:pPr><w:pStyle w:val=\"" + style + "\"/></w:pPr><w:r><w:t xml:space=\"preserve\">" + esc(text)
                + "</w:t></w:r></w:p>";
    }

    static String bold(String text) {
        return "<w:p><w:r><w:rPr><w:b/></w:rPr><w:t xml:space=\"preserve\">" + esc(text) + "</w:t></w:r></w:p>";
    }

    static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    static String cell(String text) {
        return "<w:tc>" + (text.isEmpty() ? "<w:p/>" : p(text)) + "</w:tc>";
    }

    static String row(String... cells) {
        StringBuilder b = new StringBuilder("<w:tr>");
        for (String c : cells) {
            b.append(cell(c));
        }
        return b.append("</w:tr>").toString();
    }

    /** A patient intake form with most kinds of Word fields. */
    static Path intakeDocx(Path dir) throws IOException {
        String legacyText = "<w:p><w:r><w:t xml:space=\"preserve\">Insurance member ID: </w:t></w:r>"
                + "<w:r><w:fldChar w:fldCharType=\"begin\"><w:ffData><w:name w:val=\"MemberId\"/><w:enabled/>"
                + "<w:textInput><w:maxLength w:val=\"20\"/></w:textInput></w:ffData></w:fldChar></w:r>"
                + "<w:r><w:instrText xml:space=\"preserve\"> FORMTEXT </w:instrText></w:r>"
                + "<w:r><w:fldChar w:fldCharType=\"separate\"/></w:r><w:r><w:t>     </w:t></w:r>"
                + "<w:r><w:fldChar w:fldCharType=\"end\"/></w:r></w:p>";
        String dropdown = "<w:p><w:r><w:t xml:space=\"preserve\">Preferred language: </w:t></w:r>"
                + "<w:sdt><w:sdtPr><w:alias w:val=\"Preferred language\"/><w:tag w:val=\"language\"/><w:dropDownList>"
                + "<w:listItem w:displayText=\"Choose an item.\" w:value=\"\"/><w:listItem w:displayText=\"English\" "
                + "w:value=\"en\"/><w:listItem w:displayText=\"Spanish\" w:value=\"es\"/></w:dropDownList></w:sdtPr>"
                + "<w:sdtContent><w:r><w:t>Choose an item.</w:t></w:r></w:sdtContent></w:sdt></w:p>";
        String check = "<w:p><w:sdt><w:sdtPr><w14:checkbox><w14:checked w14:val=\"0\"/></w14:checkbox></w:sdtPr>"
                + "<w:sdtContent><w:r><w:t>☐</w:t></w:r></w:sdtContent></w:sdt><w:r><w:t xml:space=\"preserve\"> I have "
                + "read the privacy notice</w:t></w:r></w:p>";
        String dateCtl = "<w:p><w:r><w:t xml:space=\"preserve\">Date of last visit: </w:t></w:r><w:sdt><w:sdtPr>"
                + "<w:date><w:dateFormat w:val=\"M/d/yyyy\"/></w:date><w:showingPlcHdr/></w:sdtPr><w:sdtContent><w:r>"
                + "<w:t>Click to enter a date.</w:t></w:r></w:sdtContent></w:sdt></w:p>";
        String body = styled("Title", "Patient Intake Form")
                + p("Please complete all sections before your appointment.")
                + styled("Heading1", "Patient Information")
                + p("First name: ______________   Last name: ______________")
                + p("Date of birth: ___________   Phone: ______________")
                + p("Email: ________________________")
                + p("Sex: ☐ Male ☐ Female")
                + p("Marital status: ☐ Single ☐ Married ☐ Divorced ☐ Widowed ☐ Other: ________")
                + legacyText + dropdown + dateCtl
                + bold("MEDICAL HISTORY")
                + p("Do you have any allergies? ☐ Yes ☐ No")
                + p("If yes, please explain:")
                + p("________________________________________________")
                + p("________________________________________________")
                + p("Conditions (check all that apply): ☐ Diabetes ☐ Asthma ☐ Hypertension ☐ Heart disease")
                + p("Current medications:")
                + "<w:tbl>" + row("Medication", "Dose", "How often") + row("", "", "") + row("", "", "") + row("", "", "")
                + "</w:tbl>"
                + styled("Heading1", "Emergency Contact")
                + "<w:tbl>" + row("Contact name", "", "Relationship", "") + row("Contact phone", "", "", "") + "</w:tbl>"
                + check
                + p("Patient signature: ____________________   Date: ____________");
        String doc = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><w:document "
                + "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\" "
                + "xmlns:w14=\"http://schemas.microsoft.com/office/word/2010/wordml\"><w:body>" + body
                + "<w:sectPr/></w:body></w:document>";
        String styles = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><w:styles "
                + "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">"
                + "<w:style w:type=\"paragraph\" w:styleId=\"Title\"><w:name w:val=\"Title\"/></w:style>"
                + "<w:style w:type=\"paragraph\" w:styleId=\"Heading1\"><w:name w:val=\"heading 1\"/></w:style>"
                + "</w:styles>";
        Path f = dir.resolve("patient-intake.docx");
        try (OutputStream os = Files.newOutputStream(f); ZipOutputStream z = new ZipOutputStream(os)) {
            put(z, "[Content_Types].xml", "<?xml version=\"1.0\" encoding=\"UTF-8\"?><Types xmlns=\"http://schemas."
                    + "openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/"
                    + "vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/"
                    + "xml\"/><Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-"
                    + "officedocument.wordprocessingml.document.main+xml\"/></Types>");
            put(z, "_rels/.rels", "<?xml version=\"1.0\" encoding=\"UTF-8\"?><Relationships xmlns=\"http://schemas."
                    + "openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas."
                    + "openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>"
                    + "</Relationships>");
            put(z, "word/document.xml", doc);
            put(z, "word/styles.xml", styles);
        }
        return f;
    }

    private static void put(ZipOutputStream z, String name, String text) throws IOException {
        z.putNextEntry(new ZipEntry(name));
        z.write(text.getBytes(StandardCharsets.UTF_8));
        z.closeEntry();
    }

    // ---------------------------------------------------------------- PDF

    static void text(PDPageContentStream cs, PDType1Font font, float size, float x, float y, String t) throws IOException {
        cs.beginText();
        cs.setFont(font, size);
        cs.newLineAtOffset(x, y);
        cs.showText(t);
        cs.endText();
    }

    /** A fillable PDF (AcroForm): text fields, a check box, radio buttons and a drop-down. */
    static Path fillablePdf(Path dir) throws IOException {
        Path f = dir.resolve("new-patient.pdf");
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.LETTER);
            doc.addPage(page);
            PDType1Font helv = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            PDType1Font bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            PDAcroForm form = new PDAcroForm(doc);
            doc.getDocumentCatalog().setAcroForm(form);
            PDResources res = new PDResources();
            res.put(org.apache.pdfbox.cos.COSName.getPDFName("Helv"), helv);
            form.setDefaultResources(res);
            form.setDefaultAppearance("/Helv 10 Tf 0 g");
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                text(cs, bold, 18, 50, 740, "New Patient Registration");
                text(cs, bold, 12, 50, 705, "Patient details");
                text(cs, helv, 10, 50, 680, "Full name:");
                text(cs, helv, 10, 50, 655, "Date of birth:");
                text(cs, helv, 10, 300, 655, "Phone:");
                text(cs, helv, 10, 50, 630, "Insurance:");
                text(cs, helv, 10, 50, 605, "Smoker:");
                text(cs, helv, 10, 130, 605, "Yes");
                text(cs, helv, 10, 190, 605, "No");
                text(cs, helv, 8, 260, 621, "Marital status");
                text(cs, helv, 10, 70, 580, "I consent to treatment");
                text(cs, helv, 10, 50, 555, "Reason for visit:");
            }
            addText(form, page, "full_name", null, 130, 675, 300, 18, false);
            addText(form, page, "dob", "Date of birth", 130, 650, 120, 18, false);
            addText(form, page, "Text3", null, 340, 650, 150, 18, false);
            PDComboBox combo = new PDComboBox(form);
            combo.setPartialName("insurance");
            combo.setOptions(java.util.List.of("Medicare", "Medicaid", "Private", "None"));
            widget(combo, page, 130, 625, 150, 18);
            form.getFields().add(combo);
            PDRadioButton radio = new PDRadioButton(form);
            radio.setPartialName("smoker");
            java.util.List<PDAnnotationWidget> ws = new java.util.ArrayList<>();
            for (String[] o : new String[][] {{"Yes", "115"}, {"No", "175"}}) {
                PDAnnotationWidget w = new PDAnnotationWidget();
                w.setRectangle(new PDRectangle(Float.parseFloat(o[1]), 602, 12, 12));
                w.setPage(page);
                org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceDictionary ap =
                        new org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceDictionary();
                org.apache.pdfbox.cos.COSDictionary normal = new org.apache.pdfbox.cos.COSDictionary();
                normal.setItem(org.apache.pdfbox.cos.COSName.getPDFName(o[0]), new org.apache.pdfbox.cos.COSStream());
                normal.setItem(org.apache.pdfbox.cos.COSName.Off, new org.apache.pdfbox.cos.COSStream());
                ap.getCOSObject().setItem(org.apache.pdfbox.cos.COSName.N, normal);
                w.setAppearance(ap);
                page.getAnnotations().add(w);
                ws.add(w);
            }
            radio.setWidgets(ws);
            form.getFields().add(radio);
            // a drop-down right after the radio options, labelled above it (the "No" option is not its label)
            PDComboBox marital = new PDComboBox(form);
            marital.setPartialName("marital");
            marital.setOptions(java.util.List.of("Single", "Married", "Widowed"));
            widget(marital, page, 260, 600, 120, 18);
            form.getFields().add(marital);
            PDCheckBox box = new PDCheckBox(form);
            box.setPartialName("consent");
            widget(box, page, 50, 577, 12, 12);
            form.getFields().add(box);
            PDTextField reason = addText(form, page, "reason", null, 50, 480, 400, 60, true);
            reason.setRequired(true);
            doc.save(f.toFile());
        }
        return f;
    }

    private static PDTextField addText(PDAcroForm form, PDPage page, String name, String tooltip, float x, float y, float w,
            float h, boolean multi) throws IOException {
        PDTextField t = new PDTextField(form);
        t.setPartialName(name);
        if (tooltip != null) {
            t.setAlternateFieldName(tooltip);
        }
        t.setMultiline(multi);
        widget(t, page, x, y, w, h);
        form.getFields().add(t);
        return t;
    }

    private static void widget(org.apache.pdfbox.pdmodel.interactive.form.PDTerminalField f, PDPage page, float x, float y,
            float w, float h) throws IOException {
        PDAnnotationWidget wd = f.getWidgets().get(0);
        wd.setRectangle(new PDRectangle(x, y, w, h));
        wd.setPage(page);
        page.getAnnotations().add(wd);
    }

    /** A printed (not fillable) PDF: blank lines and [ ] boxes in the text. */
    static Path printedPdf(Path dir) throws IOException {
        Path f = dir.resolve("consent.pdf");
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.LETTER);
            doc.addPage(page);
            PDType1Font helv = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            PDType1Font bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                text(cs, bold, 18, 50, 740, "Consent for Telehealth Services");
                text(cs, helv, 10, 50, 715, "Please read and complete this form.");
                text(cs, bold, 12, 50, 690, "PATIENT");
                text(cs, helv, 10, 50, 665, "Name: ______________________  Date of birth: ____________");
                text(cs, helv, 10, 50, 645, "Email: ______________________");
                text(cs, helv, 10, 50, 625, "Preferred contact: [ ] Phone [ ] Email [ ] Text message");
                text(cs, bold, 12, 50, 595, "AGREEMENT");
                text(cs, helv, 10, 50, 570, "[ ] I agree to receive care by video.");
                text(cs, helv, 10, 50, 545, "Signature: ______________________  Date: ____________");
            }
            doc.save(f.toFile());
        }
        return f;
    }
}
