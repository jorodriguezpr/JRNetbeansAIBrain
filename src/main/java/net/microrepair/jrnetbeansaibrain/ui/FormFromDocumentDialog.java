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
package net.microrepair.jrnetbeansaibrain.ui;

import java.awt.BorderLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.filechooser.FileNameExtensionFilter;
import net.microrepair.jrnetbeansaibrain.Settings;
import net.microrepair.jrnetbeansaibrain.core.ProjectInfo;
import net.microrepair.jrnetbeansaibrain.core.forms.FormSchema;
import net.microrepair.jrnetbeansaibrain.core.forms.LaravelFormKit;
import org.openide.DialogDescriptor;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.NbPreferences;

/** Tools &gt; AI Brain &gt; Form from PDF/DOCX...: the document, the form id and title, and the options. */
final class FormFromDocumentDialog {

    /** What the developer chose. */
    static final class Spec {
        Path document;
        String id;
        String title;
        boolean refine;
        /** "" = detect. */
        String theme;
        boolean installKit;
        /** document (looks like the original) or web (responsive sections). */
        String layout = "document";
    }

    private FormFromDocumentDialog() {
    }

    static Spec show(Path root, ProjectInfo pi) {
        JTextField file = new JTextField(36);
        JButton browse = new JButton("Browse...");
        JTextField id = new JTextField(24);
        JTextField title = new JTextField(36);
        String provider = Settings.describe(Settings.provider());
        boolean privacy = Settings.privacyOn(Settings.provider());
        JCheckBox refine = new JCheckBox("Let the AI refine the form (" + provider + ")", true);
        JComboBox<String> layout = new JComboBox<>(new String[] {
            "Same as the document (PDF pages / Word look, inputs where the boxes are)",
            "Web form (sections and fields that adapt to phones)"});
        layout.setSelectedIndex("web".equals(NbPreferences.forModule(FormFromDocumentDialog.class).get("formLayout",
                "document")) ? 1 : 0);
        String detected = LaravelFormKit.detectTheme(pi);
        JComboBox<String> theme = new JComboBox<>(new String[] {"Match the project (" + detected + ")", "Tailwind",
            "Bootstrap", "Plain CSS"});
        boolean installed = LaravelFormKit.installed(root);
        int version = installed ? LaravelFormKit.installedVersion(root) : 0;
        JCheckBox kit = new JCheckBox(installed ? (version < LaravelFormKit.KIT
                ? "Update the form pages in the project (kit " + version + " -> " + LaravelFormKit.KIT + ")"
                : "The form pages are installed (kit " + version + "); only the JSON is needed")
                : "Then create the form pages in the project (controller, views, JavaScript, migration, routes)",
                !installed || version < LaravelFormKit.KIT);
        kit.setEnabled(!installed || version < LaravelFormKit.KIT);
        theme.setEnabled(!installed);

        String last = NbPreferences.forModule(FormFromDocumentDialog.class).get("formDocDir", "");
        browse.addActionListener(e -> {
            JFileChooser fc = new JFileChooser(file.getText().isBlank() ? (last.isEmpty() ? null : new File(last))
                    : new File(file.getText()).getParentFile());
            fc.setFileFilter(new FileNameExtensionFilter("Forms (*.pdf, *.docx)", "pdf", "docx"));
            if (fc.showOpenDialog(file) == JFileChooser.APPROVE_OPTION) {
                File f = fc.getSelectedFile();
                file.setText(f.getAbsolutePath());
                String base = f.getName().replaceAll("(?i)\\.(pdf|docx)$", "");
                id.setText(FormSchema.slug(base, "-"));
                if (title.getText().isBlank()) {
                    title.setToolTipText("Empty = the title found in the document");
                }
            }
        });

        JPanel p = new JPanel(new GridBagLayout());
        p.setBorder(BorderFactory.createEmptyBorder(10, 10, 6, 10));
        int y = 0;
        JPanel fileRow = new JPanel(new BorderLayout(6, 0));
        fileRow.add(file, BorderLayout.CENTER);
        fileRow.add(browse, BorderLayout.EAST);
        y = row(p, y, "PDF or Word form:", fileRow);
        y = row(p, y, "Form id (URL /forms/<id>):", id);
        y = row(p, y, "Title (empty = from the document):", title);
        y = row(p, y, "Layout:", layout);
        if (Settings.aiEnabled()) { // 0.10.0: with the AI features off the form is made without the AI step
            y = full(p, y, refine);
            y = full(p, y, new JLabel("<html><span style='font-size:90%'>" + (privacy
                    ? "The privacy filter is on: personal data, PHI and secrets in the document are replaced before "
                    + "anything is sent."
                    : "<b>The privacy filter is off for this provider</b>: the document's text is sent as it is.")
                    + " Use a <b>blank</b> form, not one filled in for a patient.</span></html>"));
        }
        y = row(p, y, "Look of the forms (buttons, web layout):", theme);
        y = full(p, y, kit);
        full(p, y, new JLabel("<html><span style='font-size:90%'>Project: " + root + "<br>The form is saved as "
                + "resources/forms/&lt;id&gt;.json and opened for you to check before the pages are created.</span></html>"));

        while (true) {
            DialogDescriptor dd = new DialogDescriptor(p, "Form from PDF/DOCX");
            if (DialogDisplayer.getDefault().notify(dd) != DialogDescriptor.OK_OPTION) {
                return null;
            }
            String err = null;
            Path doc = file.getText().isBlank() ? null : Path.of(file.getText().trim());
            String formId = FormSchema.slug(id.getText(), "-");
            if (doc == null || !Files.isRegularFile(doc)) {
                err = "Choose the PDF or Word (.docx) file.";
            } else if (!doc.getFileName().toString().toLowerCase().matches(".*\\.(pdf|docx)")) {
                err = "Only .pdf and .docx files can be read. Save a .doc file as .docx first.";
            } else if (formId.isEmpty()) {
                err = "Give the form an id (letters, numbers and dashes), for example patient-intake.";
            } else if (Files.exists(root.resolve("resources/forms/" + formId + ".json"))) {
                NotifyDescriptor.Confirmation c = new NotifyDescriptor.Confirmation("resources/forms/" + formId
                        + ".json already exists. Replace it? (Undo can put it back.)", "Form from PDF/DOCX",
                        NotifyDescriptor.YES_NO_OPTION);
                if (DialogDisplayer.getDefault().notify(c) != NotifyDescriptor.YES_OPTION) {
                    continue;
                }
            }
            if (err != null) {
                DialogDisplayer.getDefault().notify(new NotifyDescriptor.Message(err, NotifyDescriptor.WARNING_MESSAGE));
                continue;
            }
            NbPreferences.forModule(FormFromDocumentDialog.class).put("formDocDir", doc.getParent().toString());
            Spec s = new Spec();
            s.document = doc;
            s.id = formId;
            s.title = title.getText().trim();
            s.refine = Settings.aiEnabled() && refine.isSelected();
            s.theme = new String[] {"", "tailwind", "bootstrap", "plain"}[Math.max(0, theme.getSelectedIndex())];
            s.installKit = kit.isSelected() && kit.isEnabled();
            s.layout = layout.getSelectedIndex() == 1 ? "web" : "document";
            NbPreferences.forModule(FormFromDocumentDialog.class).put("formLayout", s.layout);
            return s;
        }
    }

    private static int row(JPanel p, int y, String label, JComponent c) {
        GridBagConstraints l = new GridBagConstraints();
        l.gridx = 0;
        l.gridy = y;
        l.anchor = GridBagConstraints.WEST;
        l.insets = new Insets(4, 0, 4, 8);
        p.add(new JLabel(label), l);
        GridBagConstraints f = new GridBagConstraints();
        f.gridx = 1;
        f.gridy = y;
        f.weightx = 1;
        f.fill = GridBagConstraints.HORIZONTAL;
        f.insets = new Insets(4, 0, 4, 0);
        p.add(c, f);
        return y + 1;
    }

    private static int full(JPanel p, int y, JComponent c) {
        GridBagConstraints f = new GridBagConstraints();
        f.gridx = 0;
        f.gridy = y;
        f.gridwidth = 2;
        f.anchor = GridBagConstraints.WEST;
        f.fill = GridBagConstraints.HORIZONTAL;
        f.insets = new Insets(4, 0, 4, 0);
        p.add(c, f);
        return y + 1;
    }
}
