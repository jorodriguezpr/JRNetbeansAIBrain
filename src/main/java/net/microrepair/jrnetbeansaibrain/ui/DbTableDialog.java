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
import java.awt.FlowLayout;
import java.util.Locale;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.ButtonGroup;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.microrepair.jrnetbeansaibrain.core.expert.DbSchema;
import net.microrepair.jrnetbeansaibrain.core.expert.EntitySpec;
import net.microrepair.jrnetbeansaibrain.core.expert.LaravelProfile;
import net.microrepair.jrnetbeansaibrain.core.expert.TableImporter;
import org.openide.DialogDescriptor;
import org.openide.DialogDisplayer;

/**
 * "Generate from a Database Table": the tables of the real database (filter by name), the model name, pages or a
 * JSON API, and a preview of the fields, keys and notes before anything is written.
 */
final class DbTableDialog {

    /** What the developer chose. */
    static final class Choice {
        final DbSchema.Table table;
        final String model;
        final boolean api;
        /** Read the database again instead. */
        final boolean reread;

        Choice(DbSchema.Table table, String model, boolean api, boolean reread) {
            this.table = table;
            this.model = model;
            this.api = api;
            this.reread = reread;
        }
    }

    private DbTableDialog() {
    }

    /** Runs on the event thread; null = cancelled. */
    static Choice show(LaravelProfile p, DbSchema db) {
        JTextField filter = new JTextField(20);
        DefaultListModel<String> names = new DefaultListModel<>();
        JList<String> list = new JList<>(names);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        JTextField model = new JTextField(18);
        JRadioButton pages = new JRadioButton("Blade pages", true);
        JRadioButton api = new JRadioButton("JSON API");
        ButtonGroup group = new ButtonGroup();
        group.add(pages);
        group.add(api);
        JTextArea preview = new JTextArea(16, 50);
        preview.setEditable(false);
        preview.setLineWrap(true);
        preview.setWrapStyleWord(true);
        TableImporter imp = new TableImporter(p, db);
        boolean[] modelTyped = {false};

        Runnable fill = () -> {
            String f = filter.getText().strip().toLowerCase(Locale.ROOT);
            names.clear();
            for (DbSchema.Table t : db.tables) {
                if (f.isEmpty() || t.qualified().toLowerCase(Locale.ROOT).contains(f)) {
                    names.addElement(t.qualified());
                }
            }
        };
        Runnable show = () -> {
            String n = list.getSelectedValue();
            DbSchema.Table t = n == null ? null : db.table(n);
            if (t == null) {
                preview.setText("Choose a table.");
                return;
            }
            if (!modelTyped[0]) {
                model.setText(imp.modelFor(t));
            }
            TableImporter one = new TableImporter(p, db);
            EntitySpec s = one.spec(t, model.getText(), api.isSelected());
            StringBuilder b = new StringBuilder();
            b.append("Table ").append(t.qualified()).append(" -> model ").append(s.model).append(", URL /").append(s.routeName())
                    .append("\nKey: ").append(s.primaryKey).append(s.incrementing ? " (numbered by the database)" : " (typed in the form)")
                    .append(s.timestamps ? "" : "\nNo created_at / updated_at").append(s.softDeletes ? "\nSoft deletes (deleted_at)" : "")
                    .append("\n\nForm fields:\n");
            for (EntitySpec.Field fl : s.fields) {
                b.append("  ").append(fl.name).append("  ").append(fl.type).append(fl.isForeign() ? " -> " + fl.references + "."
                        + fl.refColumn + " (" + fl.relatedModel() + ")" : "").append(fl.length > 0 ? " max " + fl.length : "")
                        .append(fl.nullable ? ", optional" : "").append(fl.unique ? ", unique" : "")
                        .append(fl.defaultValue != null ? ", default " + fl.defaultValue : "").append('\n');
            }
            one.notes.forEach(x -> b.append("\nNote: ").append(x));
            if (p.exists("app/Models/" + s.model + ".php")) {
                b.append("\nNote: app/Models/").append(s.model).append(".php exists and is kept.");
            }
            preview.setText(b.toString());
            preview.setCaretPosition(0);
        };
        filter.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                fill.run();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                fill.run();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                fill.run();
            }
        });
        list.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                modelTyped[0] = false;
                show.run();
            }
        });
        model.addKeyListener(new java.awt.event.KeyAdapter() {
            @Override
            public void keyReleased(java.awt.event.KeyEvent e) {
                modelTyped[0] = !model.getText().isBlank();
                show.run();
            }
        });
        pages.addActionListener(e -> show.run());
        api.addActionListener(e -> show.run());
        fill.run();

        JPanel left = new JPanel(new BorderLayout(0, 4));
        JPanel f = new JPanel(new BorderLayout(4, 0));
        f.add(new JLabel("Filter:"), BorderLayout.WEST);
        f.add(filter, BorderLayout.CENTER);
        left.add(f, BorderLayout.NORTH);
        left.add(new JScrollPane(list), BorderLayout.CENTER);
        JPanel right = new JPanel(new BorderLayout(0, 4));
        JPanel opts = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        opts.add(new JLabel("Model:"));
        opts.add(model);
        opts.add(pages);
        opts.add(api);
        right.add(opts, BorderLayout.NORTH);
        right.add(new JScrollPane(preview), BorderLayout.CENTER);
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, right);
        split.setResizeWeight(0.35);
        JPanel root = new JPanel(new BorderLayout(0, 6));
        root.add(new JLabel("<html>" + db.tables.size() + " tables in the <b>" + db.connection + "</b> database (" + db.driver
                + "). The model, form and rules follow the table; no migration is written. Every file is shown for you to "
                + "accept.</html>"), BorderLayout.NORTH);
        root.add(split, BorderLayout.CENTER);
        JButton reread = new JButton("Read the Database Again");
        root.setPreferredSize(new Dimension(920, 560));
        DialogDescriptor dd = new DialogDescriptor(root, "Generate from a Database Table");
        dd.setOptions(new Object[] {DialogDescriptor.OK_OPTION, reread, DialogDescriptor.CANCEL_OPTION});
        while (true) {
            Object r = DialogDisplayer.getDefault().notify(dd);
            if (r == reread) {
                return new Choice(null, "", false, true);
            }
            if (r != DialogDescriptor.OK_OPTION) {
                return null;
            }
            String n = list.getSelectedValue();
            if (n == null || model.getText().isBlank() || !model.getText().strip().matches("[A-Z][A-Za-z0-9]*")) {
                preview.setText("Choose a table and write the model name (a PHP class name such as Customer).\n\n"
                        + preview.getText());
                continue;
            }
            return new Choice(db.table(n), model.getText().strip(), api.isSelected(), false);
        }
    }
}
