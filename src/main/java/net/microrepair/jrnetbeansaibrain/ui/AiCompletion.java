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

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.event.KeyEvent;
import java.io.IOException;
import javax.swing.text.BadLocationException;
import javax.swing.text.Document;
import javax.swing.text.JTextComponent;
import net.microrepair.jrnetbeansaibrain.Settings;
import net.microrepair.jrnetbeansaibrain.core.FimCompleter;
import net.microrepair.jrnetbeansaibrain.core.LocalRunner;
import org.netbeans.api.editor.EditorRegistry;
import org.netbeans.api.editor.completion.Completion;
import org.netbeans.spi.editor.completion.CompletionItem;
import org.netbeans.spi.editor.completion.CompletionResultSet;
import org.netbeans.spi.editor.completion.CompletionTask;
import org.netbeans.spi.editor.completion.support.CompletionUtilities;

/**
 * Inline completion from the small local model: Alt+\ (or right-click &gt; AI Brain &gt; Complete Here) opens the
 * code completion with one suggestion of Qwen2.5 Coder 1.5B for the cursor's place (the rest of the line, or a few
 * lines on an empty line); Enter puts it in. It runs in Ollama or in the plugin's built-in runner, on this PC.
 */
public final class AiCompletion {

    private static volatile long requested;

    private AiCompletion() {
    }

    /** Opens the completion popup with the model's suggestion (the action of Alt+\). */
    public static void request() {
        JTextComponent c = EditorRegistry.lastFocusedComponent();
        if (c == null || !Settings.aiCompletion()) {
            return;
        }
        requested = System.currentTimeMillis();
        Completion.get().showCompletion();
    }

    /** True once after {@link #request()} (the completion query that follows it). */
    static boolean takeRequest() {
        boolean r = System.currentTimeMillis() - requested < 4000;
        requested = 0;
        return r;
    }

    /** Worker thread: adds the model's suggestion (or why there is none) to the result set. */
    static void query(CompletionResultSet rs, Document doc, int caret) {
        String text = LaravelEditor.text(doc);
        boolean builtin = Settings.offlineBuiltin();
        LocalRunner runner = builtin ? Settings.completionRunner() : null;
        try {
            FimCompleter.Backend b;
            if (builtin) {
                LocalRunner.Model m = runner.installed(LocalRunner.Model.QWEN_1_5B) ? LocalRunner.Model.QWEN_1_5B
                        : Settings.builtinModel();
                if (!runner.installed(m)) {
                    rs.addItem(new Item("", "Install a model of the built-in runner first (Options > AI Brain > Offline).", caret));
                    return;
                }
                runner.acquire(m, 4096, 120, () -> false);
                String[] ep = runner.endpoint();
                b = FimCompleter.llamaServer(ep[0], ep[1]);
            } else {
                b = FimCompleter.ollama(Settings.offlineUrl(), Settings.completionOllamaModel(), Settings.offlineKeepMinutes() + "m");
            }
            long t0 = System.currentTimeMillis();
            String s = FimCompleter.complete(text, caret, b);
            long ms = System.currentTimeMillis() - t0;
            rs.addItem(s.isBlank() ? new Item("", "The local model had no suggestion here.", caret)
                    : new Item(s, String.format("local model · %.1f s", ms / 1000.0), caret));
        } catch (IOException ex) {
            String msg = String.valueOf(ex.getMessage());
            rs.addItem(new Item("", msg.contains("404") || msg.contains("not found") ? "Get the model first: ollama pull "
                    + Settings.completionOllamaModel() : msg.contains("Connect") || msg.contains("refused")
                    ? "Ollama is not running (or use the built-in runner in Options > AI Brain > Offline)." : msg, caret));
        } finally {
            if (runner != null) {
                runner.release();
            }
        }
    }

    /** The suggestion. */
    static final class Item implements CompletionItem {
        private final String text;
        private final String detail;
        private final int caret;

        Item(String text, String detail, int caret) {
            this.text = text;
            this.detail = detail;
            this.caret = caret;
        }

        @Override
        public void defaultAction(JTextComponent component) {
            if (!text.isEmpty()) {
                Document doc = component.getDocument();
                try {
                    doc.insertString(caret, text, null);
                } catch (BadLocationException ex) {
                    // the document changed meanwhile
                }
            }
            Completion.get().hideAll();
        }

        @Override
        public void processKeyEvent(KeyEvent evt) {
        }

        private String left() {
            if (text.isEmpty()) {
                return "<i>" + esc(detail) + "</i>";
            }
            String[] lines = text.split("\n");
            String first = lines[0].strip();
            return "<b>" + esc(first.length() > 90 ? first.substring(0, 90) + "..." : first) + "</b>"
                    + (lines.length > 1 ? " <font color=\"#808080\">(+" + (lines.length - 1) + " lines)</font>" : "");
        }

        private String right() {
            return text.isEmpty() ? "" : "<font color=\"#808080\">" + esc(detail) + "</font>";
        }

        private static String esc(String s) {
            return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        }

        @Override
        public int getPreferredWidth(Graphics g, Font defaultFont) {
            return CompletionUtilities.getPreferredWidth(left(), right(), g, defaultFont);
        }

        @Override
        public void render(Graphics g, Font defaultFont, Color defaultColor, Color backgroundColor, int width, int height,
                boolean selected) {
            CompletionUtilities.renderHtml(null, left(), right(), g, defaultFont, selected ? Color.WHITE : defaultColor,
                    width, height, selected);
        }

        @Override
        public CompletionTask createDocumentationTask() {
            return null;
        }

        @Override
        public CompletionTask createToolTipTask() {
            return null;
        }

        @Override
        public boolean instantSubstitution(JTextComponent component) {
            return false;
        }

        @Override
        public int getSortPriority() {
            return -1000;
        }

        @Override
        public CharSequence getSortText() {
            return "";
        }

        @Override
        public CharSequence getInsertPrefix() {
            return "";
        }
    }
}
