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
package net.microrepair.jrnetbeansaibrain.actions;

import java.awt.BorderLayout;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import net.microrepair.jrnetbeansaibrain.core.WorkMode;
import net.microrepair.jrnetbeansaibrain.ui.ChatTopComponent;
import net.microrepair.jrnetbeansaibrain.ui.EditorBridge;
import org.openide.DialogDescriptor;
import org.openide.DialogDisplayer;
import org.openide.awt.ActionID;
import org.openide.awt.ActionReference;
import org.openide.awt.ActionReferences;
import org.openide.awt.ActionRegistration;

/**
 * Editor right-click &gt; AI Brain: Fix with AI..., Explain, Add Comments, Write Tests, Optimize. Each works on
 * the selection, or on the whole file without one, and sends the request to the AI Brain chat at once
 * (Explain in Chat mode, the others in Agent mode with the chat's permission setting).
 */
public final class EditorActions {

    private EditorActions() {
    }

    private static final String WHAT = "the selected code (or, without a selection, the file I am working on)";

    static void quick(String request, WorkMode mode) {
        ChatTopComponent.openChat().quick(request, mode);
    }

    @ActionID(category = "Edit", id = "net.microrepair.jrnetbeansaibrain.editor.Fix")
    @ActionRegistration(displayName = "Fix with AI...", lazy = false)
    @ActionReferences({
        @ActionReference(path = "Editors/Popup/AI Brain", position = 100),
        @ActionReference(path = "Menu/Tools/JRAIBrain", position = 320)
    })
    public static final class Fix extends AiAction {
        public Fix() {
            super("Fix with AI...");
        }

        @Override
        protected void run(ActionEvent e) {
            String clip = "";
            try {
                Object c = Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor);
                clip = c == null ? "" : c.toString();
            } catch (Exception ignored) {
                // no text on the clipboard
            }
            boolean looksLikeError = clip.length() < 20000 && clip.matches("(?is).*(error|exception|warning|undefined"
                    + "|not found|failed|stack trace|on line \\d+|\\.php:\\d+|SQLSTATE).*");
            JTextArea area = new JTextArea(looksLikeError ? clip.strip() : "", 10, 70);
            area.setLineWrap(true);
            JPanel p = new JPanel(new BorderLayout(0, 6));
            p.setBorder(BorderFactory.createEmptyBorder(8, 8, 4, 8));
            p.add(new JLabel("<html>Paste the error message or stack trace (browser, laravel.log, the Output "
                    + "window...), or describe what goes wrong.<br>The AI reads the files it names and fixes the "
                    + "problem (Agent mode)." + (looksLikeError ? "<br><i>Taken from the clipboard.</i>" : "")
                    + "</html>"), BorderLayout.NORTH);
            p.add(new JScrollPane(area), BorderLayout.CENTER);
            DialogDescriptor dd = new DialogDescriptor(p, "Fix with AI");
            if (DialogDisplayer.getDefault().notify(dd) != DialogDescriptor.OK_OPTION) {
                return;
            }
            String error = area.getText().strip();
            EditorBridge.State s = EditorBridge.state();
            StringBuilder req = new StringBuilder("Fix this problem in my project.");
            if (s != null && s.line() > 0) {
                req.append(" The cursor is on line ").append(s.line()).append(" of the file I am working on.");
            }
            if (!error.isEmpty()) {
                String fence = error.contains("```") ? "~~~~" : "```";
                req.append("\n\nThe error:\n").append(fence).append('\n').append(error).append('\n').append(fence);
            }
            req.append("\n\nRead the files the error names, find the cause, explain it in one or two sentences, fix "
                    + "it, and check the fix (php -l, a test or a quick command).");
            quick(req.toString(), WorkMode.AGENT);
        }
    }

    @ActionID(category = "Edit", id = "net.microrepair.jrnetbeansaibrain.editor.DuplicateTab")
    @ActionRegistration(displayName = "Duplicate a Tab...")
    @ActionReference(path = "Editors/Popup/AI Brain", position = 600, separatorBefore = 550)
    public static final class DuplicateTab implements ActionListener {
        @Override
        public void actionPerformed(ActionEvent e) {
            net.microrepair.jrnetbeansaibrain.ui.ChatTopComponent.openChat().duplicateTab();
        }
    }

    @ActionID(category = "Edit", id = "net.microrepair.jrnetbeansaibrain.editor.DuplicatePage")
    @ActionRegistration(displayName = "Duplicate this Page / Form...")
    @ActionReference(path = "Editors/Popup/AI Brain", position = 610)
    public static final class DuplicatePage implements ActionListener {
        @Override
        public void actionPerformed(ActionEvent e) {
            net.microrepair.jrnetbeansaibrain.ui.ChatTopComponent.openChat().duplicatePage();
        }
    }

    @ActionID(category = "Edit", id = "net.microrepair.jrnetbeansaibrain.editor.Explain")
    @ActionRegistration(displayName = "Explain", lazy = false)
    @ActionReference(path = "Editors/Popup/AI Brain", position = 200)
    public static final class Explain extends AiAction {
        public Explain() {
            super("Explain");
        }

        @Override
        protected void run(ActionEvent e) {
            quick("Explain " + WHAT + ": what it does, how it works with the rest of the project, and any problems "
                    + "you see.", WorkMode.CHAT);
        }
    }

    @ActionID(category = "Edit", id = "net.microrepair.jrnetbeansaibrain.editor.Comments")
    @ActionRegistration(displayName = "Add Comments", lazy = false)
    @ActionReference(path = "Editors/Popup/AI Brain", position = 300)
    public static final class Comments extends AiAction {
        public Comments() {
            super("Add Comments");
        }

        @Override
        protected void run(ActionEvent e) {
            quick("Add clear comments to " + WHAT + ": PHPDoc/docblocks for classes and methods and short inline "
                    + "comments where the logic is not obvious. Do not change its behavior.", WorkMode.AGENT);
        }
    }

    @ActionID(category = "Edit", id = "net.microrepair.jrnetbeansaibrain.editor.Tests")
    @ActionRegistration(displayName = "Write Tests", lazy = false)
    @ActionReference(path = "Editors/Popup/AI Brain", position = 400)
    public static final class Tests extends AiAction {
        public Tests() {
            super("Write Tests");
        }

        @Override
        protected void run(ActionEvent e) {
            quick("Write automated tests for " + WHAT + ". Follow the project's test setup (PHPUnit or Pest, "
                    + "feature or unit tests in tests/, its factories), create the test files and run them.",
                    WorkMode.AGENT);
        }
    }

    @ActionID(category = "Edit", id = "net.microrepair.jrnetbeansaibrain.editor.Optimize")
    @ActionRegistration(displayName = "Optimize", lazy = false)
    @ActionReference(path = "Editors/Popup/AI Brain", position = 500)
    public static final class Optimize extends AiAction {
        public Optimize() {
            super("Optimize");
        }

        @Override
        protected void run(ActionEvent e) {
            quick("Optimize " + WHAT + ": make it faster, simpler and safer (N+1 queries, repeated work, "
                    + "validation, escaping) without changing what it does. Explain each change briefly.",
                    WorkMode.AGENT);
        }
    }
}
