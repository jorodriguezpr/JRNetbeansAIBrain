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
import java.awt.Frame;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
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
import javax.swing.text.html.HTMLEditorKit;
import net.microrepair.jrnetbeansaibrain.Settings;
import net.microrepair.jrnetbeansaibrain.core.LaravelDocs;
import net.microrepair.jrnetbeansaibrain.core.Markdown;
import net.microrepair.jrnetbeansaibrain.core.ProjectInfo;
import net.microrepair.jrnetbeansaibrain.core.expert.LaravelProfile;
import org.openide.util.RequestProcessor;
import org.openide.windows.WindowManager;

/**
 * Laravel Docs (offline): the official documentation of the project's Laravel version, downloaded once (about 3 MB)
 * and searched on the PC. The local model and the experts use the same pages for their answers.
 */
public final class DocsWindow {

    private static final RequestProcessor RP = new RequestProcessor("JRNetbeansAIBrain-docs", 1);
    private static JDialog dialog;
    private static JComboBox<String> version;
    private static JTextField search;
    private static DefaultListModel<String> results;
    private static List<LaravelDocs.Hit> hits = new ArrayList<>();
    private static JEditorPane page;
    private static JLabel state;
    private static JButton download;

    private DocsWindow() {
    }

    /** The folder of the downloaded docs (next to the built-in runner's files, outside the NetBeans folder). */
    public static Path base() {
        return Settings.runner().folder();
    }

    /** Opens the window for the project's version and searches {@code query} when it is not empty. */
    public static void show(Path project, String query) {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> show(project, query));
            return;
        }
        LaravelDocs.setBase(base());
        if (dialog == null) {
            build();
        }
        int major = 0;
        if (project != null) {
            major = LaravelProfile.majorOf(ProjectInfo.detect(project, "").frameworkVersion);
        }
        version.setSelectedItem(LaravelDocs.branch(major));
        refreshState();
        if (query != null && !query.isBlank()) {
            search.setText(query);
            runSearch();
        }
        dialog.setVisible(true);
        dialog.toFront();
        search.requestFocusInWindow();
    }

    private static int major() {
        String v = (String) version.getSelectedItem();
        return v == null ? 13 : Integer.parseInt(v.replace(".x", ""));
    }

    private static void build() {
        Frame main = WindowManager.getDefault().getMainWindow();
        dialog = new JDialog(main, "Laravel Docs (offline)", false);
        version = new JComboBox<>(new String[] {"13.x", "12.x", "11.x", "10.x"});
        search = new JTextField(30);
        results = new DefaultListModel<>();
        JList<String> list = new JList<>(results);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        page = new JEditorPane();
        page.setEditable(false);
        page.setEditorKit(new HTMLEditorKit());
        page.setContentType("text/html");
        page.addHyperlinkListener(e -> {
            if (e.getEventType() == HyperlinkEvent.EventType.ACTIVATED && e.getURL() != null) {
                HelpWindow.openUrl(e.getURL().toString());
            }
        });
        state = new JLabel(" ");
        download = new JButton("Download");
        download.addActionListener(e -> downloadDocs());
        version.addActionListener(e -> {
            refreshState();
            runSearch();
        });
        search.addActionListener(e -> runSearch());
        list.addListSelectionListener(e -> {
            int i = list.getSelectedIndex();
            if (!e.getValueIsAdjusting() && i >= 0 && i < hits.size()) {
                LaravelDocs.Section s = hits.get(i).section;
                String md = "## " + s.title() + "\n\n" + s.text + "\n\n[Open on laravel.com](" + s.url("" + version.getSelectedItem()) + ")";
                page.setText("<html><body style='font-family:sans-serif;padding:8px'>" + Markdown.toHtml(md, new ArrayList<>())
                        + "</body></html>");
                page.setCaretPosition(0);
            }
        });
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        top.add(new JLabel("Laravel"));
        top.add(version);
        top.add(new JLabel("Search:"));
        top.add(search);
        JButton go = new JButton("Search");
        go.addActionListener(e -> runSearch());
        top.add(go);
        top.add(download);
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, new JScrollPane(list), new JScrollPane(page));
        split.setResizeWeight(0.33);
        JPanel root = new JPanel(new BorderLayout(0, 4));
        root.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        root.add(top, BorderLayout.NORTH);
        root.add(split, BorderLayout.CENTER);
        JLabel credit = new JLabel("<html><small>Documentation: github.com/laravel/docs, MIT license, Copyright (c) Taylor "
                + "Otwell. Laravel is a trademark of Taylor Otwell.</small></html>");
        JPanel bottom = new JPanel(new BorderLayout());
        bottom.add(state, BorderLayout.WEST);
        bottom.add(credit, BorderLayout.EAST);
        root.add(bottom, BorderLayout.SOUTH);
        dialog.setContentPane(root);
        dialog.setSize(new Dimension(1000, 640));
        dialog.setLocationRelativeTo(main);
    }

    private static void refreshState() {
        boolean ok = LaravelDocs.installed(base(), major());
        download.setText(ok ? "Download Again" : "Download");
        state.setText(ok ? "Laravel " + version.getSelectedItem() + " documentation on this PC (works offline)."
                : "Not on this PC yet: Download it once (about 3 MB from github.com/laravel/docs).");
    }

    private static void runSearch() {
        String q = search.getText().strip();
        results.clear();
        hits = new ArrayList<>();
        LaravelDocs d = LaravelDocs.get(major());
        if (d == null) {
            page.setText("<html><body><p>Download the Laravel " + version.getSelectedItem() + " documentation first.</p></body></html>");
            return;
        }
        if (q.isEmpty()) {
            return;
        }
        hits = d.search(q, 40);
        for (LaravelDocs.Hit h : hits) {
            results.addElement(h.section.title());
        }
        if (hits.isEmpty()) {
            page.setText("<html><body><p>Nothing matches.</p></body></html>");
        }
    }

    private static void downloadDocs() {
        int major = major();
        download.setEnabled(false);
        RP.post(() -> {
            try {
                LaravelDocs.install(base(), major, s -> SwingUtilities.invokeLater(() -> state.setText(s)));
                SwingUtilities.invokeLater(() -> {
                    refreshState();
                    runSearch();
                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> state.setText("The download failed: " + ex.getMessage()));
            } finally {
                SwingUtilities.invokeLater(() -> download.setEnabled(true));
            }
        });
    }
}
