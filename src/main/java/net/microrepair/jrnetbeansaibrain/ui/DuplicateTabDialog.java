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
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.DefaultListModel;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.microrepair.jrnetbeansaibrain.core.expert.TabDuplicator;
import org.openide.DialogDescriptor;
import org.openide.DialogDisplayer;

/**
 * "Duplicate a Tab": the developer picks the tab to copy, writes the new tab's title and prefix, chooses where it
 * goes, and sees what will be copied (with a check box per route) before anything changes.
 */
public final class DuplicateTabDialog {

    private DuplicateTabDialog() {
    }

    /** The plan the developer accepted, or null. Runs on the event thread. */
    public static TabDuplicator.Plan show(TabDuplicator d, String page) {
        List<TabDuplicator.Tab> tabs = d.tabs();
        DefaultListModel<TabDuplicator.Tab> model = new DefaultListModel<>();
        tabs.forEach(model::addElement);
        JList<TabDuplicator.Tab> list = new JList<>(model);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setVisibleRowCount(Math.min(10, Math.max(4, tabs.size())));

        JTextField title = new JTextField(28);
        JTextField prefix = new JTextField(14);
        prefix.setToolTipText("Goes into the new ids, function names, routes and methods (letters and digits)");
        JComboBox<String> where = new JComboBox<>(new String[] {"Right after the tab it copies", "At the end of the tabs"});
        JTextArea preview = new JTextArea(16, 60);
        preview.setEditable(false);
        preview.setLineWrap(true);
        preview.setWrapStyleWord(true);
        preview.setText("Choose the tab to copy on the left, and write the new tab's title.");
        JPanel routes = new JPanel();
        routes.setLayout(new BoxLayout(routes, BoxLayout.Y_AXIS));
        TabDuplicator.Plan[] plan = {null};
        boolean[] prefixTyped = {false};

        Runnable refresh = () -> {
            TabDuplicator.Tab t = list.getSelectedValue();
            routes.removeAll();
            if (t == null || title.getText().isBlank()) {
                plan[0] = null;
                preview.setText(t == null ? "Choose the tab to copy on the left." : "Write the new tab's title.");
                routes.revalidate();
                routes.repaint();
                return;
            }
            try {
                plan[0] = d.plan(t, title.getText(), prefix.getText());
                plan[0].afterSource = where.getSelectedIndex() == 0;
                StringBuilder b = new StringBuilder(TabDuplicator.describe(plan[0]).replace("**", "").replace("`", ""));
                plan[0].notes.forEach(n -> b.append("\nNote: ").append(n));
                preview.setText(b.toString());
                preview.setCaretPosition(0);
                if (!plan[0].endpoints.isEmpty()) {
                    routes.add(new JLabel("Routes the tab uses (ticked = copied with a new URL, name and controller method):"));
                }
                for (TabDuplicator.Endpoint e : plan[0].endpoints) {
                    JCheckBox c = new JCheckBox((e.name.isEmpty() ? e.path : e.name) + "  ->  " + e.controller + "@" + e.method
                            + (e.onlyThisTab ? "" : "   (also used elsewhere)"), e.duplicate);
                    c.addActionListener(x -> e.duplicate = c.isSelected());
                    routes.add(c);
                }
            } catch (RuntimeException ex) {
                plan[0] = null;
                preview.setText("This tab cannot be copied: " + ex);
            }
            routes.revalidate();
            routes.repaint();
        };
        list.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                refresh.run();
            }
        });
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
        where.addActionListener(e -> {
            if (plan[0] != null) {
                plan[0].afterSource = where.getSelectedIndex() == 0;
            }
        });

        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(3, 4, 3, 4);
        g.anchor = GridBagConstraints.WEST;
        g.gridx = 0;
        g.gridy = 0;
        form.add(new JLabel("New tab title:"), g);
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
        g.gridx = 0;
        g.gridy = 2;
        form.add(new JLabel("Place it:"), g);
        g.gridx = 1;
        form.add(where, g);

        JPanel left = new JPanel(new BorderLayout(0, 4));
        left.setBorder(BorderFactory.createTitledBorder("1. The tab to copy"));
        left.add(new JScrollPane(list), BorderLayout.CENTER);
        JPanel right = new JPanel(new BorderLayout(0, 6));
        right.setBorder(BorderFactory.createTitledBorder("2. The new tab"));
        right.add(form, BorderLayout.NORTH);
        JPanel previewBox = new JPanel(new BorderLayout(0, 4));
        previewBox.add(new JScrollPane(preview), BorderLayout.CENTER);
        previewBox.add(new JScrollPane(routes), BorderLayout.SOUTH);
        right.add(previewBox, BorderLayout.CENTER);
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, right);
        split.setDividerLocation(300);
        JPanel root = new JPanel(new BorderLayout(0, 6));
        root.add(new JLabel("<html>Page: <b>" + page + "</b> &nbsp; Every new file and change is shown for you to accept, "
                + "and Undo takes back the whole copy.</html>"), BorderLayout.NORTH);
        root.add(split, BorderLayout.CENTER);
        root.setPreferredSize(new Dimension(980, 560));
        if (tabs.size() == 1) {
            list.setSelectedIndex(0);
        }

        DialogDescriptor dd = new DialogDescriptor(root, "Duplicate a Tab");
        while (true) {
            Object r = DialogDisplayer.getDefault().notify(dd);
            if (r != DialogDescriptor.OK_OPTION) {
                return null;
            }
            if (plan[0] == null) {
                refresh.run();
            }
            if (plan[0] != null) {
                // the route check boxes already wrote the developer's choice into the plan
                plan[0].afterSource = where.getSelectedIndex() == 0;
                return plan[0];
            }
            DialogDisplayer.getDefault().notify(new org.openide.NotifyDescriptor.Message(
                    "Choose the tab to copy and write the new tab's title."));
        }
    }
}
