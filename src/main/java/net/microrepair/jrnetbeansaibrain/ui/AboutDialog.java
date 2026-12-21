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
import java.awt.Dimension;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import javax.swing.JButton;
import javax.swing.JEditorPane;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import javax.swing.event.HyperlinkEvent;
import javax.swing.text.html.HTMLEditorKit;
import net.microrepair.jrnetbeansaibrain.Settings;
import net.microrepair.jrnetbeansaibrain.core.ChatClient;
import org.openide.DialogDescriptor;
import org.openide.DialogDisplayer;
import org.openide.awt.HtmlBrowser;

/**
 * Tools &gt; AI Brain &gt; About: the plugin's version, developer, license and third-party software, and the
 * versions and AI settings in use (with a button that copies them, for a support request).
 */
public final class AboutDialog {

    private AboutDialog() {
    }

    /** Plain-text facts for a support request: versions and the AI in use (no keys, no personal data). */
    public static String facts() {
        StringBuilder b = new StringBuilder();
        b.append("JR NetBeans AI Brain ").append(ChatClient.VERSION).append('\n');
        b.append("NetBeans: ").append(netbeans()).append('\n');
        b.append("Java: ").append(System.getProperty("java.version")).append(" (")
                .append(System.getProperty("java.vendor")).append(")\n");
        b.append("OS: ").append(System.getProperty("os.name")).append(' ').append(System.getProperty("os.version"))
                .append(" (").append(System.getProperty("os.arch")).append(")\n");
        try {
            b.append("AI: ").append(Settings.describe(Settings.provider())).append('\n');
            b.append("Offline model: ").append(Settings.offlineModel()).append(Settings.offlineBuiltin()
                    ? " (built-in runner)" : " (Ollama)").append(", when the provider fails: ")
                    .append(Settings.offlineMode()).append('\n');
            b.append("Privacy filter: ").append(Settings.privacyFilter()).append('\n');
        } catch (RuntimeException ex) {
            b.append("Settings: ").append(ex.getMessage()).append('\n');
        }
        return b.toString();
    }

    private static String netbeans() {
        String v = System.getProperty("netbeans.productversion");
        if (v == null || v.isEmpty()) {
            v = System.getProperty("netbeans.buildnumber", "unknown");
        }
        return v;
    }

    static String html() {
        String esc = facts().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\n", "<br>");
        return "<html><body style='font-family: sans-serif; font-size: 11pt; margin: 10px'>"
                + "<h2 style='color: #1f4e79; margin-bottom: 2px'>JR NetBeans AI Brain " + ChatClient.VERSION + "</h2>"
                + "<p>An AI coding assistant for Apache NetBeans, made for PHP and Laravel: chat, plan and agent modes, "
                + "Laravel task mode, Laravel experts that work without an AI, an offline model, a privacy filter, and "
                + "forms from PDF and Word documents.</p>"
                + "<p><b>Developer:</b> Jose Rodriguez Arroyo<br>"
                + "<b>Web:</b> <a href='https://microrepair.net'>https://microrepair.net</a><br>"
                + "<b>Project:</b> <a href='" + HelpWindow.PROJECT_URL + "'>" + HelpWindow.PROJECT_URL + "</a></p>"
                + "<p><b>License:</b> Copyright 2026 Jose Rodriguez Arroyo. Licensed under the Apache License, Version "
                + "2.0 (<a href='https://www.apache.org/licenses/LICENSE-2.0'>apache.org/licenses/LICENSE-2.0</a>).</p>"
                + "<p><b>Third-party software:</b> Apache PDFBox, FontBox, PDFBox-IO and Apache Commons Logging (Apache "
                + "License 2.0), included. The optional built-in runner downloads, when you ask for it, llama.cpp (MIT "
                + "License, the ggml authors) and Qwen2.5-Coder models (Apache License 2.0, Alibaba Cloud); they are not "
                + "part of the plugin.</p>"
                + "<p style='color: #666666'>Ollama, Claude, OpenAI, Gemini, Copilot, Laravel and NetBeans are "
                + "trademarks of their owners; this plugin is not made or endorsed by them.</p>"
                + "<p><b>This installation</b><br><span style='font-family: monospace'>" + esc + "</span></p>"
                + "</body></html>";
    }

    public static void show() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(AboutDialog::show);
            return;
        }
        JEditorPane p = new JEditorPane();
        p.setEditable(false);
        p.setEditorKit(new HTMLEditorKit());
        p.setBackground(Color.WHITE);
        p.setText(html());
        p.setCaretPosition(0);
        p.addHyperlinkListener(e -> {
            if (e.getEventType() == HyperlinkEvent.EventType.ACTIVATED && e.getURL() != null) {
                HtmlBrowser.URLDisplayer.getDefault().showURL(e.getURL());
            }
        });
        JScrollPane sp = new JScrollPane(p);
        sp.setPreferredSize(new Dimension(620, 520));
        JButton copy = new JButton("Copy details");
        copy.setToolTipText("Copy the versions and settings above, for a support request");
        copy.addActionListener(e -> Toolkit.getDefaultToolkit().getSystemClipboard()
                .setContents(new StringSelection(facts()), null));
        JButton help = new JButton("Help");
        help.addActionListener(e -> HelpWindow.show(""));
        DialogDescriptor dd = new DialogDescriptor(sp, "About JR NetBeans AI Brain", true,
                new Object[] {copy, help, DialogDescriptor.CLOSED_OPTION}, DialogDescriptor.CLOSED_OPTION,
                DialogDescriptor.DEFAULT_ALIGN, null, null);
        dd.setClosingOptions(new Object[] {help, DialogDescriptor.CLOSED_OPTION});
        DialogDisplayer.getDefault().notify(dd);
    }
}
