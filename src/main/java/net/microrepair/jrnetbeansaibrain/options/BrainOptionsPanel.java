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
package net.microrepair.jrnetbeansaibrain.options;

import java.awt.BorderLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.prefs.Preferences;
import javax.swing.BorderFactory;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import net.microrepair.jrnetbeansaibrain.Settings;
import net.microrepair.jrnetbeansaibrain.ui.ProvidersPanel;

/** Tools &gt; Options &gt; Advanced &gt; AI Brain: the AI providers and the general limits. */
final class BrainOptionsPanel extends JPanel {

    private final ProvidersPanel providers = new ProvidersPanel();
    private final JCheckBox think = new JCheckBox("Let the model think before it answers (Ollama; better results, a little slower)");
    private final JCheckBox showThinking = new JCheckBox("Show the model's thinking in the chat");
    private final JSpinner maxSteps = new JSpinner(new SpinnerNumberModel(40, 3, 200, 1));
    private final JSpinner temperature = new JSpinner(new SpinnerNumberModel(0.3, 0.0, 1.5, 0.1));
    private final JSpinner maxTokens = new JSpinner(new SpinnerNumberModel(16000, 1024, 128000, 1024));
    private static final String[] PRIVACY_LABELS = {
        "On for cloud providers (not for local Ollama or a local server)", "On for every provider", "Off"};
    private static final String[] PRIVACY_VALUES = {Settings.PRIVACY_CLOUD, Settings.PRIVACY_ALWAYS, Settings.PRIVACY_OFF};
    private final JComboBox<String> privacy = new JComboBox<>(PRIVACY_LABELS);
    private final JTextArea privateWords = new JTextArea(3, 40);
    private final JCheckBox gitCheckpoint = new JCheckBox("Save a git checkpoint (git stash entry, files untouched) before "
            + "the AI's first change of each message");
    private final JCheckBox saveChats = new JCheckBox("Save chats per project in the NetBeans user folder (reopen with "
            + "Chats...)");
    private final JCheckBox laravelFacts = new JCheckBox("Laravel: give the AI the table columns from the migrations and "
            + "the .env setting names (never values)");
    private final JCheckBox laravelRoutes = new JCheckBox("Laravel: also php artisan route:list (starts the application;"
            + " off by default)");

    BrainOptionsPanel() {
        super(new BorderLayout(0, 10));
        add(providers, BorderLayout.CENTER);
        JPanel general = new JPanel(new GridBagLayout());
        general.setBorder(BorderFactory.createTitledBorder("General"));
        int y = 0;
        y = full(general, y, think);
        y = full(general, y, showThinking);
        y = row(general, y, "Max tool steps per message:", maxSteps);
        y = row(general, y, "Temperature (lower = more exact):", temperature);
        row(general, y, "Max answer tokens (Claude):", maxTokens);

        JPanel priv = new JPanel(new GridBagLayout());
        priv.setBorder(BorderFactory.createTitledBorder("Privacy filter (only code goes out)"));
        int py = 0;
        privacy.setToolTipText("<html>Before anything is sent: e-mails, phones, SSNs, card numbers, Medicare ids, public "
                + "IPs, keys, passwords and the values of<br>patient/personal fields become placeholders such as "
                + "__EMAIL_1__, and data files (CSV, SQL dumps, logs, X12/HL7,<br>storage/, backups/...) cannot be "
                + "read. The placeholders are put back on this PC, so your files keep the real values.</html>");
        py = row(priv, py, "Privacy filter:", privacy);
        privateWords.setLineWrap(true);
        privateWords.setToolTipText("Names of patients, clients or companies that are always private (one per line). "
                + "Per project also in .jrbrain/private-words.txt");
        py = row(priv, py, "Private words (one per line):", new JScrollPane(privateWords));
        full(priv, py, new JLabel("<html><i>Pattern based: it lowers the risk, it is not a guarantee. A name in free "
                + "text is only caught when it is in the private words.</i></html>"));

        JPanel work = new JPanel(new GridBagLayout());
        work.setBorder(BorderFactory.createTitledBorder("Changes, chats and project facts"));
        int wy = 0;
        wy = full(work, wy, gitCheckpoint);
        wy = full(work, wy, saveChats);
        wy = full(work, wy, laravelFacts);
        full(work, wy, laravelRoutes);

        JPanel south = new JPanel();
        south.setLayout(new javax.swing.BoxLayout(south, javax.swing.BoxLayout.Y_AXIS));
        south.add(general);
        south.add(priv);
        south.add(work);
        add(south, BorderLayout.SOUTH);
    }

    private static int row(JPanel p, int y, String label, JComponent c) {
        GridBagConstraints l = new GridBagConstraints();
        l.gridx = 0;
        l.gridy = y;
        l.anchor = GridBagConstraints.WEST;
        l.insets = new Insets(3, 4, 2, 8);
        p.add(new JLabel(label), l);
        GridBagConstraints f = new GridBagConstraints();
        f.gridx = 1;
        f.gridy = y;
        f.weightx = 1;
        f.anchor = GridBagConstraints.WEST;
        f.insets = new Insets(3, 0, 2, 4);
        p.add(c, f);
        return y + 1;
    }

    private static int full(JPanel p, int y, JComponent c) {
        GridBagConstraints f = new GridBagConstraints();
        f.gridx = 0;
        f.gridy = y;
        f.gridwidth = 2;
        f.anchor = GridBagConstraints.WEST;
        f.insets = new Insets(3, 4, 2, 4);
        p.add(c, f);
        return y + 1;
    }

    void load() {
        providers.load();
        think.setSelected(Settings.think());
        showThinking.setSelected(Settings.showThinking());
        maxSteps.setValue(Settings.maxSteps());
        temperature.setValue(Settings.temperature());
        maxTokens.setValue(Settings.maxOutputTokens());
        String pf = Settings.privacyFilter();
        for (int k = 0; k < PRIVACY_VALUES.length; k++) {
            if (PRIVACY_VALUES[k].equals(pf)) {
                privacy.setSelectedIndex(k);
            }
        }
        privateWords.setText(Settings.privateWordsText());
        gitCheckpoint.setSelected(Settings.gitCheckpoint());
        saveChats.setSelected(Settings.saveChats());
        laravelFacts.setSelected(Settings.laravelFacts());
        laravelRoutes.setSelected(Settings.laravelRoutes());
    }

    void store() {
        providers.store();
        Preferences p = Settings.prefs();
        p.putBoolean("think", think.isSelected());
        p.putBoolean("showThinking", showThinking.isSelected());
        p.putInt("maxSteps", (Integer) maxSteps.getValue());
        p.putDouble("temperature", ((Number) temperature.getValue()).doubleValue());
        p.putInt("maxOutputTokens", (Integer) maxTokens.getValue());
        p.put("privacyFilter", PRIVACY_VALUES[Math.max(0, privacy.getSelectedIndex())]);
        p.put("privateWords", privateWords.getText().strip());
        p.putBoolean("gitCheckpoint", gitCheckpoint.isSelected());
        p.putBoolean("saveChats", saveChats.isSelected());
        p.putBoolean("laravelFacts", laravelFacts.isSelected());
        p.putBoolean("laravelRoutes", laravelRoutes.isSelected());
    }
}
