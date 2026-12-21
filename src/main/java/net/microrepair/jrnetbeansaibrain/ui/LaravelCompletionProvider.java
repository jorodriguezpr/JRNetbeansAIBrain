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
import java.nio.file.Path;
import java.util.Map;
import javax.swing.text.BadLocationException;
import javax.swing.text.Document;
import javax.swing.text.JTextComponent;
import net.microrepair.jrnetbeansaibrain.Settings;
import net.microrepair.jrnetbeansaibrain.core.expert.LaravelIndex;
import net.microrepair.jrnetbeansaibrain.core.expert.NameContext;
import org.netbeans.api.editor.completion.Completion;
import org.netbeans.api.editor.mimelookup.MimeRegistration;
import org.netbeans.api.editor.mimelookup.MimeRegistrations;
import org.netbeans.spi.editor.completion.CompletionItem;
import org.netbeans.spi.editor.completion.CompletionProvider;
import org.netbeans.spi.editor.completion.CompletionResultSet;
import org.netbeans.spi.editor.completion.CompletionTask;
import org.netbeans.spi.editor.completion.support.AsyncCompletionQuery;
import org.netbeans.spi.editor.completion.support.AsyncCompletionTask;
import org.netbeans.spi.editor.completion.support.CompletionUtilities;

/**
 * Laravel names in the code completion (Ctrl+Space) of PHP and Blade files: route names in route('...'), view
 * names, config and translation keys, env() names, Blade components after &lt;x-, table columns in where('...'),
 * $request->input('...'), old('...') and name="...", and the validation rules. It opens by itself after the quote.
 * No AI: the names come from the project's files (and the database structure, when it was read).
 */
@MimeRegistrations({
    @MimeRegistration(mimeType = "text/x-php5", service = CompletionProvider.class),
    @MimeRegistration(mimeType = "text/x-blade", service = CompletionProvider.class)
})
public final class LaravelCompletionProvider implements CompletionProvider {

    @Override
    public CompletionTask createTask(int queryType, JTextComponent component) {
        if (queryType == COMPLETION_QUERY_TYPE && AiCompletion.takeRequest()) {
            // Alt+\: the small local model's suggestion only
            return new AsyncCompletionTask(new AsyncCompletionQuery() {
                @Override
                protected void query(CompletionResultSet rs, Document doc, int caret) {
                    try {
                        AiCompletion.query(rs, doc, caret);
                    } finally {
                        rs.finish();
                    }
                }
            }, component);
        }
        if (queryType != COMPLETION_QUERY_TYPE || !Settings.laravelEditor()) {
            return null;
        }
        return new AsyncCompletionTask(new AsyncCompletionQuery() {
            @Override
            protected void query(CompletionResultSet rs, Document doc, int caret) {
                try {
                    Path root = LaravelEditor.root(doc);
                    if (root == null) {
                        return;
                    }
                    NameContext c = NameContext.at(LaravelEditor.text(doc), caret);
                    if (c == null) {
                        return;
                    }
                    LaravelIndex x = LaravelEditor.index(root);
                    int n = 0;
                    for (Map.Entry<String, String> e : c.names(x, root).entrySet()) {
                        if (n++ >= 300) {
                            break;
                        }
                        rs.addItem(new Item(e.getKey(), e.getValue(), c.kind, c.start));
                    }
                    rs.setAnchorOffset(c.start);
                } catch (RuntimeException ex) {
                    // never break the editor's own completion
                } finally {
                    rs.finish();
                }
            }
        }, component);
    }

    @Override
    public int getAutoQueryTypes(JTextComponent component, String typedText) {
        if (!Settings.laravelEditor() || typedText == null || typedText.isEmpty()) {
            return 0;
        }
        char last = typedText.charAt(typedText.length() - 1);
        if (last != '\'' && last != '"' && last != '.' && last != '-' && last != '|') {
            return 0;
        }
        Document doc = component.getDocument();
        if (LaravelEditor.root(doc) == null) {
            return 0;
        }
        int caret = component.getCaretPosition();
        String text = LaravelEditor.text(doc);
        NameContext c = NameContext.at(text, Math.min(text.length(), caret + (caret < text.length()
                && text.charAt(caret) == last ? 1 : 0)));
        return c == null ? 0 : COMPLETION_QUERY_TYPE;
    }

    /** One name. */
    static final class Item implements CompletionItem {
        private final String name;
        private final String detail;
        private final String kind;
        private final int start;

        Item(String name, String detail, String kind, int start) {
            this.name = name;
            this.detail = detail;
            this.kind = kind;
            this.start = start;
        }

        @Override
        public void defaultAction(JTextComponent component) {
            Document doc = component.getDocument();
            try {
                int caret = component.getCaretPosition();
                String text = LaravelEditor.text(doc);
                // replace the typed part and the rest of the old name up to the quote
                int end = caret;
                while (end < text.length() && (Character.isLetterOrDigit(text.charAt(end)) || "._-:".indexOf(text.charAt(end)) >= 0)) {
                    end++;
                }
                doc.remove(start, end - start);
                doc.insertString(start, name, null);
            } catch (BadLocationException ex) {
                // the document changed meanwhile
            }
            Completion.get().hideAll();
        }

        @Override
        public void processKeyEvent(KeyEvent evt) {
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

        private String left() {
            return "<b>" + esc(name) + "</b>";
        }

        private String right() {
            String d = detail.length() > 70 ? detail.substring(0, 70) + "..." : detail;
            return "<font color=\"#808080\">" + esc(kind + (d.isEmpty() ? "" : " · " + d)) + "</font>";
        }

        private static String esc(String s) {
            return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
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
            return -500;
        }

        @Override
        public CharSequence getSortText() {
            return name;
        }

        @Override
        public CharSequence getInsertPrefix() {
            return name;
        }
    }
}
