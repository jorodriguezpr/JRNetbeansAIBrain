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
import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import javax.swing.BoxLayout;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.microrepair.jrnetbeansaibrain.core.expert.PageDuplicator;
import net.microrepair.jrnetbeansaibrain.core.expert.TabDuplicator;
import org.openide.DialogDescriptor;
import org.openide.DialogDisplayer;

/**
 * "Duplicate a Page / Form": the developer writes the new page's title and prefix and sees what will be copied, with
 * a check box per part (@include) and per route, before anything changes.
 */
public final class DuplicatePageDialog {

    private DuplicatePageDialog() {
    }

    /** The plan the developer accepted, or null. Runs on the event thread. */
    public static PageDuplicator.Plan show(PageDuplicator d, String page) {
        JTextField title = new JTextField(28);
        JTextField prefix = new JTextField(14);
        prefix.setToolTipText("Goes into the new ids, file names, routes and methods (letters and digits)");
        JTextArea preview = new JTextArea(14, 60);
        preview.setEditable(false);
        preview.setLineWrap(true);
        preview.setWrapStyleWord(true);
        preview.setText("Write the new page's title.");
        JPanel boxes = new JPanel();
        boxes.setLayout(new BoxLayout(boxes, BoxLayout.Y_AXIS));
        PageDuplicator.Plan[] plan = {null};
        boolean[] prefixTyped = {false};

        Runnable refresh = () -> {
            boxes.removeAll();
            if (title.getText().isBlank()) {
                plan[0] = null;
                preview.setText("Write the new page's title.");
            } else {
                try {
                    plan[0] = d.plan(page, title.getText(), prefix.getText());
                    StringBuilder b = new StringBuilder(PageDuplicator.describe(plan[0]).replace("**", "").replace("`", ""));
                    plan[0].notes.forEach(n -> b.append("\nNote: ").append(n));
                    preview.setText(b.toString());
                    preview.setCaretPosition(0);
                    if (!plan[0].partials.isEmpty()) {
                        boxes.add(new JLabel("Parts of the page (@include) - ticked = copied with new ids, unticked = shared:"));
                    }
                    for (PageDuplicator.Partial part : plan[0].partials) {
                        JCheckBox c = new JCheckBox(part.view + (part.onlyThisPage ? "" : "   (other pages use it too)"),
                                part.copy);
                        c.addActionListener(x -> part.copy = c.isSelected());
                        boxes.add(c);
                    }
                    if (!plan[0].endpoints.isEmpty()) {
                        boxes.add(new JLabel("Routes - ticked = copied with a new URL, name and controller method:"));
                    }
                    for (TabDuplicator.Endpoint e : plan[0].endpoints) {
                        boolean opens = plan[0].opens.contains(e);
                        JCheckBox c = new JCheckBox((e.name.isEmpty() ? e.path : e.name) + "  ->  " + e.controller + "@" + e.method
                                + (opens ? "   (opens the page)" : e.onlyThisTab ? "" : "   (also used elsewhere)"), e.duplicate);
                        c.addActionListener(x -> e.duplicate = c.isSelected());
                        boxes.add(c);
                    }
                } catch (RuntimeException ex) {
                    plan[0] = null;
                    preview.setText("This page cannot be copied: " + ex);
                }
            }
            boxes.revalidate();
            boxes.repaint();
        };
        title.getDocument().addDocumentListener(new DocumentListener() {
            private void changed() {
                if (!prefixTyped[0]) {
                    prefix.setText(TabDuplicator.suggestPrefix(title.getText()));
                }
                refresh.run();
            }

            @Override
            public void insertUpdate(DocumentEvent e) {
                changed();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                changed();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                changed();
            }
        });
        prefix.addKeyListener(new java.awt.event.KeyAdapter() {
            @Override
            public void keyReleased(java.awt.event.KeyEvent e) {
                prefixTyped[0] = !prefix.getText().isBlank();
                refresh.run();
            }
        });

        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(3, 4, 3, 4);
        g.anchor = GridBagConstraints.WEST;
        g.gridx = 0;
        g.gridy = 0;
        form.add(new JLabel("New page title:"), g);
        g.gridx = 1;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.weightx = 1;
        form.add(title, g);
        g.gridx = 0;
        g.gridy = 1;
        g.fill = GridBagConstraints.NONE;
        g.weightx = 0;
        form.add(new JLabel("Prefix for the new names:"), g);
        g.gridx = 1;
        form.add(prefix, g);

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, new JScrollPane(preview), new JScrollPane(boxes));
        split.setResizeWeight(0.55);
        JPanel root = new JPanel(new BorderLayout(0, 6));
        JPanel top = new JPanel(new BorderLayout(0, 4));
        top.add(new JLabel("<html>Page to copy: <b>" + page + "</b><br>Every new file and change is shown for you to "
                + "accept, and Undo takes back the whole copy.</html>"), BorderLayout.NORTH);
        top.add(form, BorderLayout.CENTER);
        root.add(top, BorderLayout.NORTH);
        root.add(split, BorderLayout.CENTER);
        root.setPreferredSize(new Dimension(900, 600));

        DialogDescriptor dd = new DialogDescriptor(root, "Duplicate a Page / Form");
        while (true) {
            Object r = DialogDisplayer.getDefault().notify(dd);
            if (r != DialogDescriptor.OK_OPTION) {
                return null;
            }
            if (plan[0] == null) {
                refresh.run();
            }
            if (plan[0] != null) {
                return plan[0]; // the check boxes already wrote the developer's choices into the plan
            }
            DialogDisplayer.getDefault().notify(new org.openide.NotifyDescriptor.Message("Write the new page's title."));
        }
    }
}
