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
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import net.microrepair.jrnetbeansaibrain.Settings;
import net.microrepair.jrnetbeansaibrain.core.LocalRunner;
import net.microrepair.jrnetbeansaibrain.ui.ProvidersPanel;

/** Tools &gt; Options &gt; Advanced &gt; AI Brain: the AI providers and the general limits. */
final class BrainOptionsPanel extends JPanel {

    private final ProvidersPanel providers = new ProvidersPanel();
    // 0.10.0: the AI on/off switch (off on a new installation)
    private final JCheckBox aiOn = new JCheckBox("Turn on the AI features");
    private final java.util.List<JComponent> aiSections = new java.util.ArrayList<>();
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

    // 0.8.0
    private final JCheckBox laravelEditor = new JCheckBox("Laravel names in the editor: complete route, view, config, "
            + "translation and column names, Ctrl+click opens them");
    private final JCheckBox aiCompletion = new JCheckBox("Alt+\\ in the editor: one suggestion of the small local model "
            + "at the cursor");
    private final JTextField completionModel = new JTextField(20);
    private final JSpinner keepMinutes = new JSpinner(new SpinnerNumberModel(15, 1, 240, 1));
    private final JTextField phpCommand = new JTextField(20);
    private final JTextField taskModel = new JTextField(20);
    private final JTextField taskFallback = new JTextField(20);
    // 0.9.0
    private final JCheckBox autoContext = new JCheckBox("Give the AI the models, columns, routes and files of each request "
            + "before it starts (fewer steps, fewer invented names)");
    private final JSpinner contextChars = new JSpinner(new SpinnerNumberModel(30_000, 4_000, 120_000, 2_000));
    private final JCheckBox autoCheck = new JCheckBox("Agent mode: after changes, check syntax, route and view names and "
            + "the tests of the changed files, and let the AI fix what fails");
    private final JSpinner checkRounds = new JSpinner(new SpinnerNumberModel(2, 0, 5, 1));
    private final JCheckBox templatesFirst = new JCheckBox("Laravel: make what a template covers (CRUD, field, "
            + "relationship, policy, factory, list tools, tests) without AI, also online");
    private final JTextField strongModel = new JTextField(20);
    private final JSpinner localContext = new JSpinner(new SpinnerNumberModel(16384, 4096, 262144, 4096));
    private static final String[] OFFLINE_LABELS = {
        "Ask me (offer the local model)", "Automatic (switch by itself)", "Off"};
    private static final String[] OFFLINE_VALUES = {Settings.OFFLINE_ASK, Settings.OFFLINE_AUTO, Settings.OFFLINE_OFF};
    private final JComboBox<String> offline = new JComboBox<>(OFFLINE_LABELS);
    private final JComboBox<String> offlineModel = new JComboBox<>();
    private final JTextField offlineUrl = new JTextField(28);
    private final JButton offlineCheck = new JButton("Check");
    private final JLabel offlineStatus = new JLabel(" ");
    private final JComboBox<String> engine = new JComboBox<>(new String[] {
        "Built-in runner (no Ollama needed)", "Ollama", "The laptop's model (jrbtbrain, Bluetooth)"});
    private final JComboBox<LocalRunner.Model> builtinModel = new JComboBox<>(LocalRunner.Model.values());
    private final JButton install = new JButton("Install");
    private final JLabel installStatus = new JLabel(" ");
    private final JPanel engineCards = new JPanel(new java.awt.CardLayout());
    private final javax.swing.Timer installTimer = new javax.swing.Timer(500, e -> showInstall());

    BrainOptionsPanel() {
        super(new BorderLayout(0, 10));
        JPanel sw = new JPanel(new GridBagLayout());
        sw.setBorder(BorderFactory.createTitledBorder("AI features"));
        aiOn.setFont(aiOn.getFont().deriveFont(java.awt.Font.BOLD));
        aiOn.setToolTipText("<html>The AI chat, the Chat / Plan / Agent / Laravel task modes, AI providers, the offline "
                + "model,<br>Alt+\\ completion and the editor's AI actions (Fix with AI, Explain, Add Comments, Write "
                + "Tests, Optimize).</html>");
        aiOn.addActionListener(e -> showAi());
        int sy = full(sw, 0, aiOn);
        full(sw, sy, new JLabel("<html><i>Off: the menus show only the Laravel tools without AI (Laravel experts, "
                + "generators, Laravel docs, route and view names in the editor, Run Tests),<br>the offline model does not "
                + "start, and nothing is sent to an AI. A new installation starts with the AI features off.</i></html>"));
        add(sw, BorderLayout.NORTH);
        add(providers, BorderLayout.CENTER);
        aiSections.add(providers);
        JPanel general = new JPanel(new GridBagLayout());
        general.setBorder(BorderFactory.createTitledBorder("General"));
        int y = 0;
        y = full(general, y, think);
        y = full(general, y, showThinking);
        y = row(general, y, "Max tool steps per message:", maxSteps);
        y = row(general, y, "Temperature (lower = more exact):", temperature);
        y = row(general, y, "Max answer tokens (Claude):", maxTokens);
        localContext.setToolTipText("<html>How much a model in your local Ollama can read at once when you use it as the "
                + "provider.<br>More needs more memory. Cloud models and the offline model do not use this.</html>");
        y = row(general, y, "Context of local Ollama models (tokens):", localContext);
        taskModel.setToolTipText("<html>Model for the <b>Laravel task</b> mode (guided agent), on the chat's provider."
                + "<br>Empty = the chat's model (glm-5.3-flash by default)."
                + "<br>When offline, the offline model is used.</html>");
        y = row(general, y, "Model for Laravel tasks (empty = automatic):", taskModel);
        taskFallback.setToolTipText("<html>Used for the rest of a Laravel task when the first model fails (does not answer, "
                + "cannot write a usable plan, or gets a file wrong twice).<br>Empty = the model after a failure (below). "
                + "Write - for none.</html>");
        row(general, y, "If it fails, continue with (empty = automatic):", taskFallback);

        JPanel off = new JPanel(new GridBagLayout());
        off.setBorder(BorderFactory.createTitledBorder("Offline model (when the AI provider cannot be reached)"));
        int oy = 0;
        oy = row(off, oy, "When that happens:", offline);
        offlineModel.setEditable(true);
        offlineModel.setPrototypeDisplayValue("qwen2.5-coder:7b-instruct-q4");
        JPanel om = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 0, 0));
        om.add(offlineModel);
        om.add(javax.swing.Box.createHorizontalStrut(6));
        om.add(offlineCheck);
        JPanel ol = new JPanel(new GridBagLayout());
        row(ol, 0, "Model:", om);
        row(ol, 1, "Ollama address:", offlineUrl);
        full(ol, 2, offlineStatus);
        JPanel bi = new JPanel(new GridBagLayout());
        row(bi, 0, "Model:", builtinModel);
        JPanel ib = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 0, 0));
        ib.add(install);
        ib.add(javax.swing.Box.createHorizontalStrut(8));
        ib.add(installStatus);
        full(bi, 1, ib);
        install.setToolTipText("<html>Downloads the model and a small program (llama.cpp, 27 MB) once, to<br>"
                + Settings.runner().folder() + "</html>");
        install.addActionListener(e -> install());
        builtinModel.addActionListener(e -> showInstall());
        engineCards.add(bi, "builtin");
        engineCards.add(ol, "ollama");
        engineCards.add(new JLabel("<html>The model of the provider <b>jrbtbrain laptop (local model)</b> (address and model "
                + "in AI providers),<br>over Bluetooth: start-laptop-bridge.cmd here, start-laptop-gateway.cmd on the "
                + "laptop.</html>"), "laptop");
        engine.addActionListener(e -> showEngine());
        oy = row(off, oy, "Run it with:", engine);
        oy = full(off, oy, engineCards);
        offlineCheck.addActionListener(e -> checkOffline());
        full(off, oy, new JLabel("<html><i>It answers from the code in the editor and the files you name, and proposes "
                + "changes you accept one by one.<br>It runs no commands. Nothing goes to the internet.</i></html>"));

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

        JPanel lar = new JPanel(new GridBagLayout());
        lar.setBorder(BorderFactory.createTitledBorder("Laravel editor help and local speed"));
        int ly = 0;
        ly = full(lar, ly, laravelEditor);
        ly = full(lar, ly, aiCompletion);
        completionModel.setToolTipText("The Ollama model of Alt+\\ (the built-in runner uses Qwen2.5 Coder 1.5B). "
                + "Get it with: ollama pull qwen2.5-coder:1.5b");
        ly = row(lar, ly, "Ollama model of Alt+\\ (empty = qwen2.5-coder:1.5b):", completionModel);
        keepMinutes.setToolTipText("The next question starts at once and reuses what the model already read. Uses the "
                + "model's memory meanwhile.");
        ly = row(lar, ly, "Keep the offline model loaded (minutes):", keepMinutes);
        phpCommand.setToolTipText("Used by Generate from a Database Table (it reads only the structure, with the "
                + "project's own settings). Empty = php on the PATH.");
        ly = row(lar, ly, "PHP command (empty = php):", phpCommand);
        full(lar, ly, new JLabel("<html><i>The Laravel docs for offline answers: Tools &gt; AI Brain &gt; Laravel Docs "
                + "(offline) &gt; Download (about 3 MB, once per Laravel version).</i></html>"));

        JPanel onl = new JPanel(new GridBagLayout());
        onl.setBorder(BorderFactory.createTitledBorder("Online speed and accuracy"));
        int ny = 0;
        ny = full(onl, ny, autoContext);
        contextChars.setToolTipText("Most characters of file text added to one request (about a third as many tokens).");
        ny = row(onl, ny, "Most file text per request (characters):", contextChars);
        ny = full(onl, ny, autoCheck);
        checkRounds.setToolTipText("0 = only report the problems; the tests are run only when they cannot touch your "
                + "real database.");
        ny = row(onl, ny, "Fix rounds after a failed check:", checkRounds);
        ny = full(onl, ny, templatesFirst);
        strongModel.setToolTipText("<html>Takes over only after a failure: a fix that still does not pass the check, or a "
                + "failed Laravel task step.<br>The chat's model does everything else. Empty = kimi-k2.7-code on Ollama "
                + "Cloud and through jrbtbrain, none with other "
                + "providers. Write - to never switch.</html>");
        row(onl, ny, "Model after a failure (empty = automatic):", strongModel);

        aiSections.add(onl);
        aiSections.add(off);
        aiSections.add(general);
        aiSections.add(priv);
        JPanel south = new JPanel();
        south.setLayout(new javax.swing.BoxLayout(south, javax.swing.BoxLayout.Y_AXIS));
        south.add(onl);
        south.add(off);
        south.add(lar);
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

    private static String text(JComboBox<String> c) {
        Object o = c.isEditable() ? c.getEditor().getItem() : c.getSelectedItem();
        return o == null ? "" : o.toString().trim();
    }

    private void showEngine() {
        ((java.awt.CardLayout) engineCards.getLayout()).show(engineCards, engine.getSelectedIndex() == 0 ? "builtin"
                : engine.getSelectedIndex() == 2 ? "laptop" : "ollama");
    }

    private void install() {
        LocalRunner r = Settings.runner();
        if (r.installing()) {
            r.cancelInstall();
            return;
        }
        LocalRunner.Model m = (LocalRunner.Model) builtinModel.getSelectedItem();
        new Thread(() -> {
            try {
                r.install(m);
                Settings.prefs().put("builtinModel", m.name());
                Settings.prefs().put("offlineEngine", Settings.ENGINE_BUILTIN);
            } catch (java.io.IOException ex) {
                // the reason is in the runner's status
            }
        }, "JRNetbeansAIBrain-runner-install").start();
        installStatus.setText("Starting ...");
        installTimer.start();
    }

    /** The install button and its message; the install goes on when this page is closed. */
    private void showInstall() {
        LocalRunner r = Settings.runner();
        LocalRunner.Model m = (LocalRunner.Model) builtinModel.getSelectedItem();
        boolean there = r.installed(m);
        if (r.installing()) {
            install.setText("Stop");
            install.setEnabled(true);
            builtinModel.setEnabled(false);
            installStatus.setText(r.status());
            installTimer.start();
            return;
        }
        installTimer.stop();
        builtinModel.setEnabled(true);
        install.setText(there ? "Installed" : "Install");
        install.setEnabled(!there && LocalRunner.supported());
        installStatus.setText(there ? "Ready." : !LocalRunner.supported() ? "Only for 64-bit Windows. Use Ollama here."
                : r.status().startsWith("Ready") || r.status().isEmpty() ? "Not installed yet. Needs internet once."
                : r.status());
    }

    /** List the models that run on this PC and say whether the chosen one is there. */
    private void checkOffline() {
        String model = text(offlineModel);
        String url = offlineUrl.getText().trim();
        offlineCheck.setEnabled(false);
        offlineStatus.setText("Checking ...");
        new Thread(() -> {
            java.util.List<String> found = new java.util.ArrayList<>();
            String msg;
            try {
                found = Settings.offlineClient(url.isEmpty() ? Settings.offlineUrl() : url, model).listLocalModels();
                boolean ok = found.contains(model) || found.contains(model + ":latest");
                msg = found.isEmpty() ? "Ollama runs, but has no local chat model. Run: ollama pull qwen2.5-coder:7b"
                        : ok ? "Ready: " + model + " is installed."
                        : "Not installed: " + model + ". Choose one of the list, or run: ollama pull " + model;
            } catch (java.io.IOException | RuntimeException ex) {
                msg = "Ollama does not answer: " + ex.getMessage();
            }
            final java.util.List<String> list = found;
            final String m = msg;
            SwingUtilities.invokeLater(() -> {
                offlineModel.removeAllItems();
                list.forEach(offlineModel::addItem);
                offlineModel.getEditor().setItem(model);
                offlineStatus.setText(m);
                offlineCheck.setEnabled(true);
            });
        }, "JRNetbeansAIBrain-offline-check").start();
    }

    /** The AI sections and settings are shown only while the switch is on. */
    private void showAi() {
        boolean on = aiOn.isSelected();
        for (JComponent c : aiSections) {
            c.setVisible(on);
        }
        aiCompletion.setEnabled(on);
        completionModel.setEnabled(on);
        keepMinutes.setEnabled(on);
        gitCheckpoint.setEnabled(on);
        laravelFacts.setEnabled(on);
        laravelRoutes.setEnabled(on);
        revalidate();
        repaint();
    }

    void load() {
        aiOn.setSelected(Settings.aiEnabled());
        localContext.setValue(Settings.localContextTokens());
        taskModel.setText(Settings.prefs().get("taskModel", ""));
        taskFallback.setText(Settings.prefs().get("taskFallback", ""));
        offline.setSelectedIndex(Math.max(0, java.util.Arrays.asList(OFFLINE_VALUES).indexOf(Settings.offlineMode())));
        offlineModel.getEditor().setItem(Settings.offlineOllamaModel());
        engine.setSelectedIndex(Settings.offlineBuiltin() ? 0 : Settings.offlineLaptop() ? 2 : 1);
        builtinModel.setSelectedItem(Settings.builtinModel());
        showEngine();
        showInstall();
        offlineUrl.setText(Settings.offlineUrl());
        offlineStatus.setText(" ");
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
        laravelEditor.setSelected(Settings.laravelEditor());
        aiCompletion.setSelected(Settings.prefs().getBoolean("aiCompletion", true)); // its own value, also while AI is off
        completionModel.setText(Settings.prefs().get("completionModel", ""));
        keepMinutes.setValue(Settings.offlineKeepMinutes());
        phpCommand.setText(Settings.prefs().get("phpCommand", ""));
        autoContext.setSelected(Settings.autoContext());
        contextChars.setValue(Settings.autoContextChars());
        autoCheck.setSelected(Settings.autoCheck());
        checkRounds.setValue(Settings.checkRounds());
        templatesFirst.setSelected(Settings.templatesFirst());
        strongModel.setText(Settings.prefs().get("strongModel", ""));
        showAi();
    }

    void store() {
        boolean wasOn = Settings.aiEnabled();
        boolean nowOn = aiOn.isSelected();
        Settings.setAiEnabled(nowOn);
        if (wasOn != nowOn) {
            if (!nowOn) {
                // the offline models stop at once (they are not used while the AI features are off)
                new org.openide.util.RequestProcessor("JRNetbeansAIBrain-ai-off").post(() -> {
                    Settings.runner().stopServer();
                    Settings.completionRunner().stopServer();
                });
            }
            SwingUtilities.invokeLater(net.microrepair.jrnetbeansaibrain.ui.ChatTopComponent::aiSwitched);
        }
        providers.store();
        Preferences p = Settings.prefs();
        p.putInt("localContextTokens", (Integer) localContext.getValue());
        p.put("taskModel", taskModel.getText().trim());
        p.put("taskFallback", taskFallback.getText().trim());
        p.put("offlineMode", OFFLINE_VALUES[Math.max(0, offline.getSelectedIndex())]);
        p.put("offlineModel", text(offlineModel));
        p.put("offlineEngine", engine.getSelectedIndex() == 0 ? Settings.ENGINE_BUILTIN
                : engine.getSelectedIndex() == 2 ? Settings.ENGINE_LAPTOP : Settings.ENGINE_OLLAMA);
        p.put("builtinModel", ((LocalRunner.Model) builtinModel.getSelectedItem()).name());
        p.put("offlineUrl", offlineUrl.getText().trim());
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
        p.putBoolean("laravelEditor", laravelEditor.isSelected());
        p.putBoolean("aiCompletion", aiCompletion.isSelected());
        p.put("completionModel", completionModel.getText().trim());
        p.putInt("offlineKeepMinutes", (Integer) keepMinutes.getValue());
        p.put("phpCommand", phpCommand.getText().trim());
        p.putBoolean("autoContext", autoContext.isSelected());
        p.putInt("autoContextChars", (Integer) contextChars.getValue());
        p.putBoolean("autoCheck", autoCheck.isSelected());
        p.putInt("checkRounds", (Integer) checkRounds.getValue());
        p.putBoolean("templatesFirst", templatesFirst.isSelected());
        p.put("strongModel", strongModel.getText().trim());
    }
}
