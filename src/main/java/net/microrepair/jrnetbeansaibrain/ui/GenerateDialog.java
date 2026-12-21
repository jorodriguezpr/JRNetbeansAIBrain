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

import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.List;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import org.openide.DialogDescriptor;
import org.openide.DialogDisplayer;

/**
 * "More Generators": what to make for which model; the answer becomes an /expert request in the chat (so it is
 * in the conversation, can be undone and works online or offline).
 */
final class GenerateDialog {

    static final String[] KINDS = {
        "Relationship: the model belongs to another one (foreign key, select, hasMany)",
        "Search, filters, sorting and CSV export on the list page",
        "Policy and permissions (Spatie roles when the project uses them)",
        "Factory and seeder (sample rows from the table)",
        "Feature tests for the model's controller",
    };

    private GenerateDialog() {
    }

    /** The /expert request, or null. Runs on the event thread. */
    static String show(List<String> models) {
        if (models.isEmpty()) {
            return null;
        }
        JComboBox<String> kind = new JComboBox<>(KINDS);
        JComboBox<String> model = new JComboBox<>(models.toArray(new String[0]));
        JComboBox<String> parent = new JComboBox<>(models.toArray(new String[0]));
        JLabel parentLabel = new JLabel("belongs to:");
        Runnable sync = () -> {
            boolean rel = kind.getSelectedIndex() == 0;
            parent.setVisible(rel);
            parentLabel.setVisible(rel);
        };
        kind.addActionListener(e -> sync.run());
        sync.run();
        JPanel p = new JPanel(new GridBagLayout());
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(4, 6, 4, 6);
        g.anchor = GridBagConstraints.WEST;
        g.gridx = 0;
        g.gridy = 0;
        p.add(new JLabel("Make:"), g);
        g.gridx = 1;
        p.add(kind, g);
        g.gridx = 0;
        g.gridy = 1;
        p.add(new JLabel("Model:"), g);
        g.gridx = 1;
        p.add(model, g);
        g.gridx = 0;
        g.gridy = 2;
        p.add(parentLabel, g);
        g.gridx = 1;
        p.add(parent, g);
        g.gridx = 0;
        g.gridy = 3;
        g.gridwidth = 2;
        p.add(new JLabel("<html><small>No AI is needed. Every file is shown for you to accept, and Undo takes it all back."
                + "</small></html>"), g);
        DialogDescriptor dd = new DialogDescriptor(p, "Laravel Expert: More Generators");
        if (DialogDisplayer.getDefault().notify(dd) != DialogDescriptor.OK_OPTION) {
            return null;
        }
        String m = (String) model.getSelectedItem();
        switch (kind.getSelectedIndex()) {
            case 0:
                return "/expert " + m + " belongs to " + parent.getSelectedItem();
            case 1:
                return "/expert search, filters, sorting and export for " + m;
            case 2:
                return "/expert policy for " + m;
            case 3:
                return "/expert factory and seeder for " + m;
            default:
                return "/expert feature tests for " + m;
        }
    }
}
