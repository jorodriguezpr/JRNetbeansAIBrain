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
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JEditorPane;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.event.HyperlinkEvent;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultHighlighter;
import javax.swing.text.Document;
import javax.swing.text.html.HTMLEditorKit;
import net.microrepair.jrnetbeansaibrain.core.ChatClient;
import org.openide.awt.HtmlBrowser;
import org.openide.windows.WindowManager;

/**
 * The plugin's help: one HTML page of the plugin (help/help.html) with its topics on the left, a search box, and
 * buttons to open it in the web browser or on the project's web page. Links between topics stay in the window;
 * web links open in the browser.
 */
public final class HelpWindow {

    static final String RESOURCE = "/net/microrepair/jrnetbeansaibrain/help/help.html";
    public static final String PROJECT_URL = "https://github.com/jorodriguezpr/JRNetbeansAIBrain";

    private static JDialog dialog;
    private static JEditorPane page;
    private static JTextField search;
    private static int lastFound = -1;

    private HelpWindow() {
    }

    /** The help page as HTML, with the plugin's version filled in. */
    public static String html() {
        try (InputStream in = HelpWindow.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                return "<html><body><p>The help page is missing from the plugin.</p></body></html>";
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("@VERSION@", ChatClient.VERSION);
        } catch (IOException ex) {
            return "<html><body><p>" + ex.getMessage() + "</p></body></html>";
        }
    }

    /** The topics of the page: {anchor, title} of each h2. */
    static List<String[]> topics(String html) {
        List<String[]> out = new ArrayList<>();
        Matcher m = Pattern.compile("<h2><a name=\"([\\w-]+)\">([^<]+)</a></h2>").matcher(html);
        while (m.find()) {
            out.add(new String[] {m.group(1), m.group(2).replace("&amp;", "&")});
        }
        return out;
    }

    /** Opens (or brings to front) the help at a topic ("" = the top). */
    public static void show(String anchor) {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> show(anchor));
            return;
        }
        if (dialog == null) {
            build();
        }
        dialog.setVisible(true);
        dialog.toFront();
        if (anchor != null && !anchor.isEmpty()) {
            SwingUtilities.invokeLater(() -> page.scrollToReference(anchor));
        }
    }

    private static void build() {
        Frame main = WindowManager.getDefault().getMainWindow();
        dialog = new JDialog(main, "JR NetBeans AI Brain - Help", false);
        String html = html();

        page = new JEditorPane();
        page.setEditable(false);
        page.setEditorKit(new HTMLEditorKit());
        page.setBackground(Color.WHITE);
        page.setText(html);
        page.setCaretPosition(0);
        page.addHyperlinkListener(e -> {
            if (e.getEventType() != HyperlinkEvent.EventType.ACTIVATED) {
                return;
            }
            String d = e.getDescription();
            if (d != null && d.startsWith("#")) {
                page.scrollToReference(d.substring(1));
            } else if (e.getURL() != null) {
                HtmlBrowser.URLDisplayer.getDefault().showURL(e.getURL());
            }
        });

        DefaultListModel<String> model = new DefaultListModel<>();
        List<String[]> topics = topics(html);
        topics.forEach(t -> model.addElement(t[1]));
        JList<String> list = new JList<>(model);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.addListSelectionListener(e -> {
            int i = list.getSelectedIndex();
            if (!e.getValueIsAdjusting() && i >= 0) {
                page.scrollToReference(topics.get(i)[0]);
            }
        });

        search = new JTextField(22);
        search.setToolTipText("Find a word in the help (Enter = next)");
        search.addActionListener(e -> find());
        JButton next = new JButton("Find");
        next.addActionListener(e -> find());
        JButton browser = new JButton("Open in web browser");
        browser.setToolTipText("The same page in your web browser, for printing or a larger view");
        browser.addActionListener(e -> openInBrowser());
        JButton online = new JButton("Project page");
        online.setToolTipText(PROJECT_URL);
        online.addActionListener(e -> openUrl(PROJECT_URL));
        JButton about = new JButton("About");
        about.addActionListener(e -> AboutDialog.show());
        JButton close = new JButton("Close");
        close.addActionListener(e -> dialog.setVisible(false));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        top.add(new JLabel("Find:"));
        top.add(search);
        top.add(next);
        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 4));
        bottom.add(browser);
        bottom.add(online);
        bottom.add(about);
        bottom.add(close);

        JScrollPane left = new JScrollPane(list);
        left.setBorder(BorderFactory.createTitledBorder("Topics"));
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, new JScrollPane(page));
        split.setDividerLocation(210);

        JPanel root = new JPanel(new BorderLayout());
        root.add(top, BorderLayout.NORTH);
        root.add(split, BorderLayout.CENTER);
        root.add(bottom, BorderLayout.SOUTH);
        dialog.setContentPane(root);
        dialog.setSize(new Dimension(1000, 720));
        dialog.setLocationRelativeTo(main);
    }

    /** Selects the next place of the search text, from the last one found. */
    private static void find() {
        String q = search.getText().trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            return;
        }
        Document doc = page.getDocument();
        try {
            String text = doc.getText(0, doc.getLength()).toLowerCase(Locale.ROOT);
            int at = text.indexOf(q, lastFound + 1);
            if (at < 0) {
                at = text.indexOf(q); // from the top again
            }
            page.getHighlighter().removeAllHighlights();
            if (at < 0) {
                search.setBackground(new Color(255, 225, 225));
                lastFound = -1;
                return;
            }
            search.setBackground(Color.WHITE);
            lastFound = at;
            page.getHighlighter().addHighlight(at, at + q.length(),
                    new DefaultHighlighter.DefaultHighlightPainter(new Color(255, 230, 120)));
            page.setCaretPosition(at);
            java.awt.geom.Rectangle2D r = page.modelToView2D(at);
            if (r != null) {
                page.scrollRectToVisible(r.getBounds());
            }
        } catch (BadLocationException ex) {
            lastFound = -1;
        }
    }

    /** Writes the page to a temporary file and opens it in the web browser. */
    static void openInBrowser() {
        try {
            Path f = Files.createTempFile("jrnetbeansaibrain-help-", ".html");
            Files.writeString(f, html(), StandardCharsets.UTF_8);
            f.toFile().deleteOnExit();
            HtmlBrowser.URLDisplayer.getDefault().showURL(f.toUri().toURL());
        } catch (IOException ex) {
            org.openide.DialogDisplayer.getDefault().notify(new org.openide.NotifyDescriptor.Message(
                    "The help could not be opened in the browser: " + ex.getMessage()));
        }
    }

    static void openUrl(String url) {
        try {
            HtmlBrowser.URLDisplayer.getDefault().showURL(new URL(url));
        } catch (java.net.MalformedURLException ex) {
            // a fixed address: cannot happen
        }
    }
}
