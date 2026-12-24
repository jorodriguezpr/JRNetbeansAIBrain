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
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JEditorPane;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;
import javax.swing.event.HyperlinkEvent;
import javax.swing.text.html.HTMLEditorKit;
import javax.swing.text.html.StyleSheet;
import net.microrepair.jrnetbeansaibrain.Settings;
import net.microrepair.jrnetbeansaibrain.core.Agent;
import net.microrepair.jrnetbeansaibrain.core.AutoContext;
import net.microrepair.jrnetbeansaibrain.core.Verifier;
import net.microrepair.jrnetbeansaibrain.core.expert.LaravelIndex;
import net.microrepair.jrnetbeansaibrain.core.ChangeJournal;
import net.microrepair.jrnetbeansaibrain.core.ChatStore;
import net.microrepair.jrnetbeansaibrain.core.Json;
import net.microrepair.jrnetbeansaibrain.core.CommandRunner;
import net.microrepair.jrnetbeansaibrain.core.LaravelFacts;
import net.microrepair.jrnetbeansaibrain.core.LaravelLog;
import net.microrepair.jrnetbeansaibrain.core.OfflineHelper;
import net.microrepair.jrnetbeansaibrain.core.OllamaClient;
import net.microrepair.jrnetbeansaibrain.core.TestRunner;
import net.microrepair.jrnetbeansaibrain.core.Gate;
import net.microrepair.jrnetbeansaibrain.core.Markdown;
import net.microrepair.jrnetbeansaibrain.core.Scaffold;
import org.netbeans.api.project.ProjectManager;
import net.microrepair.jrnetbeansaibrain.core.ChatClient;
import net.microrepair.jrnetbeansaibrain.core.Provider;
import net.microrepair.jrnetbeansaibrain.core.WorkMode;
import net.microrepair.jrnetbeansaibrain.core.ProjectInfo;
import net.microrepair.jrnetbeansaibrain.core.Prompt;
import net.microrepair.jrnetbeansaibrain.core.Tools;
import net.microrepair.jrnetbeansaibrain.core.Workspace;
import org.netbeans.api.options.OptionsDisplayer;
import org.netbeans.api.project.FileOwnerQuery;
import org.netbeans.api.project.Project;
import org.netbeans.api.project.ProjectUtils;
import org.netbeans.api.project.ui.OpenProjects;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.awt.ActionID;
import org.openide.awt.ActionReference;
import org.openide.awt.ActionReferences;
import org.openide.awt.HtmlBrowser;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.RequestProcessor;
import org.openide.windows.TopComponent;
import org.openide.windows.WindowManager;

/** The chat window: conversation, tool steps, and the question box. */
@TopComponent.Description(
        preferredID = "JRAIBrainChat",
        persistenceType = TopComponent.PERSISTENCE_ALWAYS)
@TopComponent.Registration(mode = "properties", openAtStartup = false)
@ActionID(category = "Window", id = "net.microrepair.jrnetbeansaibrain.OpenChat")
@ActionReferences({
    @ActionReference(path = "Menu/Window", position = 333),
    @ActionReference(path = "Shortcuts", name = "DOS-B")
})
@TopComponent.OpenActionRegistration(displayName = "AI Brain", preferredID = "JRAIBrainChat")
public final class ChatTopComponent extends TopComponent {

    private static final RequestProcessor RP = new RequestProcessor("JRNetbeansAIBrain", 1, true);

    /** One item in the conversation view. */
    private static final class Entry {
        enum Kind { USER, ASSISTANT, TOOL, NOTICE, ERROR, PLAN, ACTION }

        final Kind kind;
        final StringBuilder text = new StringBuilder();
        final StringBuilder thinking = new StringBuilder();
        String label = "";
        Boolean ok;
        String detail = "";
        String live = "";
        final StringBuilder output = new StringBuilder();

        Entry(Kind kind, String text) {
            this.kind = kind;
            this.text.append(text);
        }
    }

    /** A project the chat can work in. */
    private static final class Choice {
        final String name;
        final Path root;
        final String nbType;

        Choice(String name, Path root, String nbType) {
            this.name = name;
            this.root = root;
            this.nbType = nbType;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    private final List<Entry> entries = new ArrayList<>();
    private final List<Markdown.Block> blocks = new ArrayList<>();
    private final DefaultComboBoxModel<Choice> projectModel = new DefaultComboBoxModel<>();
    private final JComboBox<Choice> projectBox = new JComboBox<>(projectModel);
    private final JLabel headline = new JLabel(" ");
    private final JEditorPane view = new JEditorPane();
    private final JScrollPane viewScroll = new JScrollPane(view);
    private final JTextArea input = new JTextArea(3, 30);
    private final JButton sendButton = new JButton("Send");
    private final JLabel status = new JLabel(" ");
    private final JComboBox<WorkMode> workBox = new JComboBox<>(WorkMode.values());
    private final JComboBox<Gate.Mode> modeBox = new JComboBox<>(
            new Gate.Mode[] {Gate.Mode.ASK, Gate.Mode.AUTO_EDIT, Gate.Mode.FULL_AUTO});
    private final DefaultComboBoxModel<Object> providerModel = new DefaultComboBoxModel<>();
    private final JComboBox<Object> providerBox = new JComboBox<>(providerModel);
    private static final String SETUP_PROVIDERS = "Set up AI providers...";
    private boolean ignoreProviderEvents;
    private volatile WorkMode work = WorkMode.AGENT;
    private final JButton newProjectButton = new JButton("New project...");
    private final Timer repaintTimer;
    private Gate gate;
    private volatile Scaffold scaffold;

    private boolean dirty;
    private boolean busy;
    private boolean ignoreProjectEvents;
    private Agent agent;
    private Choice current;
    private ProjectInfo info;
    private String pendingSelection = "";
    private String pendingSelectionFile = "";
    /** The provider of the agent's current client (decides whether the privacy filter applies). */
    private volatile Provider clientProvider;
    private final JLabel privacyLabel = new JLabel();
    /** Changes of each message, for "Undo these changes". */
    private final Map<Integer, ChangeJournal.Turn> turns = new HashMap<>();
    /** Saved-chat id of this conversation (null until the first question). */
    private String chatId;
    private int chatQuestions;
    private final JButton errorButton = new JButton("Fix last error");
    private final JButton testsButton = new JButton("Run tests");
    private final javax.swing.JCheckBox offlineBox = new javax.swing.JCheckBox("Work offline");
    private final JLabel offlineLabel = new JLabel();
    /** 0.10.0: the rows of the AI features (provider, Chat/Plan/Agent mode), hidden while they are off. */
    private JPanel aiRow;
    private JPanel modeRow;
    private final JLabel aiOffLabel = new JLabel("AI off \u00b7 Laravel tools only");
    /** Questions go to the local model (see OfflineHelper) instead of the AI provider. */
    private volatile boolean offline;
    /** Offline because there was no connection: look for it again before each question. */
    private volatile boolean offlineProbe;
    /** Told to the online AI once, with the first question after offline answers. */
    private volatile String offlineNote;
    /** The question that failed, for "Continue with the local model". */
    private OfflineHelper.Request pendingOffline;
    /** Project file and line of the Laravel error, for the offline model. */
    private String errorFile = "";
    private int errorLine;
    /** "Fix the failing tests" is running: several AI turns and test runs. */
    private volatile boolean looping;
    /** Files the automatic context already gave the AI in this chat (path -> hash of the text then). */
    private final Map<String, Integer> sentContext = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile boolean loopStop;
    private volatile CommandRunner testRunner;
    private TestRunner.Report lastTests;
    /** The database warning the developer accepted for this project's tests. */
    private String acceptedRisk = "";
    /** History of a reopened chat, given to the agent when it is created. */
    private List<Map<String, Object>> pendingHistory;

    public ChatTopComponent() {
        Settings.aiEnabled(); // a new installation starts with the AI features off (decided before any setting is saved)
        setName("AI Brain");
        setToolTipText("JR NetBeans AI Brain - chat with the AI about this project");
        setLayout(new BorderLayout());

        JPanel top = new JPanel(new BorderLayout(6, 2));
        top.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
        JPanel row = new JPanel(new BorderLayout(6, 0));
        row.add(new JLabel("Project:"), BorderLayout.WEST);
        row.add(projectBox, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 4, 0));
        JButton newChat = new JButton("New chat");
        newChat.setToolTipText("Forget this conversation and start again");
        newChat.addActionListener(e -> newChat());
        JButton chats = new JButton("Chats...");
        chats.setToolTipText("Reopen or delete a saved chat of this project");
        chats.addActionListener(e -> showChats());
        JButton settings = new JButton("Settings");
        settings.addActionListener(e -> OptionsDisplayer.getDefault().open("Advanced/JRAIBrain"));
        JButton help = new JButton("Help");
        help.setToolTipText("How to use every feature of the plugin (Tools > AI Brain > Help)");
        help.addActionListener(e -> HelpWindow.show(""));
        buttons.add(newChat);
        buttons.add(chats);
        buttons.add(settings);
        buttons.add(help);
        row.add(buttons, BorderLayout.EAST);
        top.add(row, BorderLayout.NORTH);
        JPanel row2 = new JPanel(new BorderLayout(6, 0));
        // Explicit mode: Chat / Plan / Agent; the permission list applies to Agent mode.
        String oldMode = Settings.prefs().get("mode", "ASK");
        work = WorkMode.parse(Settings.prefs().get("workMode", null),
                "READ_ONLY".equals(oldMode) ? WorkMode.CHAT : WorkMode.AGENT);
        workBox.setSelectedItem(work);
        workBox.setToolTipText("<html><b>Chat</b>: " + WorkMode.CHAT.tip + "<br><b>Plan</b>: " + WorkMode.PLAN.tip
                + "<br><b>Agent</b>: " + WorkMode.AGENT.tip + "<br><b>Laravel task</b>: " + WorkMode.TASK.tip
                + "</html>");
        workBox.addActionListener(e -> {
            WorkMode w = (WorkMode) workBox.getSelectedItem();
            if (w != null) {
                work = w;
                Settings.prefs().put("workMode", w.name());
                applyMode();
            }
        });
        Gate.Mode perm = Gate.Mode.parse(oldMode, Gate.Mode.ASK);
        modeBox.setSelectedItem(perm == Gate.Mode.READ_ONLY ? Gate.Mode.ASK : perm);
        modeBox.setToolTipText("Agent mode: what the AI may do without asking you (dangerous commands always ask)");
        modeBox.addActionListener(e -> {
            Gate.Mode m = (Gate.Mode) modeBox.getSelectedItem();
            if (m != null) {
                Settings.prefs().put("mode", m.name());
                applyMode();
            }
        });
        JPanel modeWrap = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 4, 0));
        modeRow = modeWrap;
        modeWrap.add(new JLabel("Mode:"));
        modeWrap.add(workBox);
        modeWrap.add(modeBox);
        row2.add(modeWrap, BorderLayout.CENTER);
        newProjectButton.setToolTipText("Create a whole new project from a description");
        newProjectButton.addActionListener(e -> newProject());
        row2.add(newProjectButton, BorderLayout.EAST);
        JPanel row3 = new JPanel(new BorderLayout(6, 0));
        aiRow = row3;
        row3.add(new JLabel("AI:"), BorderLayout.WEST);
        providerBox.setToolTipText("The AI provider and model for this chat (the conversation continues when you switch)");
        refreshProviders();
        providerBox.addActionListener(e -> {
            if (!ignoreProviderEvents) {
                providerChosen();
            }
        });
        row3.add(providerBox, BorderLayout.CENTER);
        privacyLabel.setFont(privacyLabel.getFont().deriveFont(privacyLabel.getFont().getSize2D() - 1f));
        row3.add(privacyLabel, BorderLayout.EAST);
        updatePrivacyLabel();
        JPanel row4 = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 4, 0));
        errorButton.setToolTipText("Read the newest error in storage/logs (without its data values) and fix it");
        errorButton.addActionListener(e -> fixLastError());
        testsButton.setToolTipText("Run the Pest or PHPUnit tests; when some fail, the AI can fix them and run them again");
        testsButton.addActionListener(e -> runTests());
        offlineBox.setToolTipText("<html>Use the small model on this PC instead of the AI provider. It answers from the "
                + "code in the editor and the files you name,<br>and proposes changes you accept one by one. It runs no "
                + "commands.</html>");
        offlineBox.addActionListener(e -> setOffline(offlineBox.isSelected(), false));
        offlineLabel.setOpaque(true);
        offlineLabel.setBackground(new Color(0xb4, 0x53, 0x09));
        offlineLabel.setForeground(Color.WHITE);
        offlineLabel.setBorder(BorderFactory.createEmptyBorder(1, 6, 1, 6));
        row4.add(errorButton);
        row4.add(testsButton);
        row4.add(offlineBox);
        row4.add(offlineLabel);
        aiOffLabel.setOpaque(true);
        aiOffLabel.setBackground(new Color(0x47, 0x55, 0x69));
        aiOffLabel.setForeground(Color.WHITE);
        aiOffLabel.setBorder(BorderFactory.createEmptyBorder(1, 6, 1, 6));
        aiOffLabel.setToolTipText("<html>The AI features are off: no question goes to an AI. The Laravel experts, "
                + "generators, docs and tests work without AI.<br>Type a request for the experts (for example: crud for "
                + "products with name, price decimal), or turn the AI on in Settings.</html>");
        row4.add(aiOffLabel);
        JPanel rows = new JPanel(new BorderLayout(0, 2));
        rows.add(row2, BorderLayout.NORTH);
        rows.add(row3, BorderLayout.CENTER);
        rows.add(row4, BorderLayout.SOUTH);
        updateTools();
        applyMode();
        JPanel mid = new JPanel(new BorderLayout(0, 2));
        mid.add(rows, BorderLayout.NORTH);
        headline.setFont(headline.getFont().deriveFont(Font.PLAIN, headline.getFont().getSize2D() - 1f));
        mid.add(headline, BorderLayout.SOUTH);
        top.add(mid, BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);

        view.setEditable(false);
        HTMLEditorKit kit = new HTMLEditorKit();
        kit.setStyleSheet(styles());
        view.setEditorKit(kit);
        view.addHyperlinkListener(e -> {
            if (e.getEventType() == HyperlinkEvent.EventType.ACTIVATED) {
                link(e.getDescription(), e.getURL());
            }
        });
        viewScroll.setBorder(BorderFactory.createEmptyBorder());
        add(viewScroll, BorderLayout.CENTER);

        JPanel bottom = new JPanel(new BorderLayout(6, 4));
        bottom.setBorder(BorderFactory.createEmptyBorder(4, 6, 6, 6));
        input.setLineWrap(true);
        input.setWrapStyleWord(true);
        input.setToolTipText("Enter sends, Shift+Enter makes a new line");
        input.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER && !e.isShiftDown() && !e.isControlDown()) {
                    e.consume();
                    if (!busy) {
                        send();
                    }
                }
            }
        });
        JScrollPane inScroll = new JScrollPane(input);
        inScroll.setPreferredSize(new Dimension(200, 70));
        bottom.add(inScroll, BorderLayout.CENTER);
        sendButton.addActionListener(e -> {
            if (busy) {
                stop();
            } else {
                send();
            }
        });
        bottom.add(sendButton, BorderLayout.EAST);
        status.setFont(status.getFont().deriveFont(status.getFont().getSize2D() - 1f));
        bottom.add(status, BorderLayout.SOUTH);
        add(bottom, BorderLayout.SOUTH);

        projectBox.addActionListener(e -> {
            if (ignoreProjectEvents) {
                return;
            }
            Object o = projectBox.getSelectedItem();
            if (o instanceof Choice && o != current) {
                if (((Choice) o).root == null) {
                    chooseFolder();
                } else {
                    switchTo((Choice) o);
                }
            }
        });
        OpenProjects.getDefault().addPropertyChangeListener(e -> {
            if (OpenProjects.PROPERTY_OPEN_PROJECTS.equals(e.getPropertyName())) {
                SwingUtilities.invokeLater(this::refreshProjects);
            }
        });

        repaintTimer = new Timer(120, e -> {
            if (dirty) {
                dirty = false;
                render();
            }
        });
        repaintTimer.start();
        render();
    }

    /** Open (or focus) the chat window. */
    public static ChatTopComponent openChat() {
        TopComponent tc = WindowManager.getDefault().findTopComponent("JRAIBrainChat");
        ChatTopComponent c = tc instanceof ChatTopComponent ? (ChatTopComponent) tc : new ChatTopComponent();
        c.open();
        c.requestActive();
        return c;
    }

    /** Switch between Chat, Plan and Agent mode (also used by the Tools menu). */
    public void setWorkMode(WorkMode w) {
        workBox.setSelectedItem(w);
    }

    /** Tools &gt; AI Brain &gt; New Project with AI... */
    public void startNewProject() {
        newProject();
    }

    /** Tools &gt; AI Brain &gt; AI Providers...: after the dialog, use the (maybe new) provider. */
    public void providersChanged() {
        refreshProviders();
        useProvider();
    }

    private void applyMode() {
        WorkMode w = work;
        modeBox.setEnabled(w == WorkMode.AGENT);
        Gate g = gate;
        if (g != null) {
            g.setMode(w.effective((Gate.Mode) modeBox.getSelectedItem()));
        }
        status.setText(Settings.aiEnabled() ? w.label + " mode: " + w.tip + "."
                : "AI off: requests go to the Laravel experts (no AI). Turn the AI on in Settings.");
    }

    /** Tools &gt; Options: the AI features were turned on or off. */
    public static void aiSwitched() {
        TopComponent tc = WindowManager.getDefault().findTopComponent("JRAIBrainChat");
        if (tc instanceof ChatTopComponent && tc.isOpened()) {
            ((ChatTopComponent) tc).aiChanged();
        }
    }

    private void aiChanged() {
        boolean ai = Settings.aiEnabled();
        if (!ai) {
            if (busy) {
                stop();
            }
            if (offline) {
                setOffline(false, false);
            }
        }
        pendingProvider = true; // the next question makes the chat's client again (the AI's, or the "AI off" one)
        updateTools();
        applyMode();
        updatePrivacyLabel();
        addNotice(ai ? "The AI features are on." : "The AI features are off: nothing is sent to an AI. The Laravel "
                + "experts, generators, docs and tests still work. [Settings](jrbrain:options)");
    }

    private void refreshProviders() {
        ignoreProviderEvents = true;
        try {
            providerModel.removeAllElements();
            for (Provider p : Provider.values()) {
                providerModel.addElement(new ProviderChoice(p));
            }
            providerModel.addElement(SETUP_PROVIDERS);
            Provider act = Settings.provider();
            for (int k = 0; k < providerModel.getSize(); k++) {
                Object o = providerModel.getElementAt(k);
                if (o instanceof ProviderChoice && ((ProviderChoice) o).p == act) {
                    providerBox.setSelectedIndex(k);
                }
            }
        } finally {
            ignoreProviderEvents = false;
        }
    }

    /** A provider in the "AI:" list, shown with its model. */
    private static final class ProviderChoice {
        final Provider p;

        ProviderChoice(Provider p) {
            this.p = p;
        }

        @Override
        public String toString() {
            return Settings.describe(p);
        }
    }

    private void providerChosen() {
        Object o = providerBox.getSelectedItem();
        if (SETUP_PROVIDERS.equals(o)) {
            ProvidersPanel.showDialog();
            refreshProviders();
            useProvider();
            return;
        }
        if (o instanceof ProviderChoice) {
            Settings.setProvider(((ProviderChoice) o).p);
            useProvider();
        }
    }

    /** Point the running conversation at the active provider (the history is kept). */
    private void useProvider() {
        Agent a = agent;
        if (a != null && !busy) {
            try {
                a.setClient(Settings.client());
                clientProvider = Settings.provider();
                addNotice("Now using " + Settings.describe(Settings.provider()) + "; the conversation continues."
                        + (Settings.privacyOn(clientProvider) ? " The privacy filter is on for it." : ""));
            } catch (IOException ex) {
                addError(ex.getMessage() + " [AI providers](jrbrain:providers)");
            }
        } else if (a != null) {
            addNotice("The new provider is used from your next message.");
            pendingProvider = true;
        }
        if (info != null) {
            headline.setText(info.headline() + (info.memoryFile.isEmpty() ? "" : " · " + info.memoryFile)
                    + " · " + Settings.describe(Settings.provider()));
        }
        updatePrivacyLabel();
    }

    private void updatePrivacyLabel() {
        if (offline) {
            privacyLabel.setText("  Offline: nothing goes to the internet");
            privacyLabel.setToolTipText("Questions go to " + Settings.offlineModel() + (Settings.offlineBuiltin()
                    ? " in the built-in runner on this PC" : " at " + Settings.offlineUrl()));
            return;
        }
        boolean on = Settings.privacyOn(Settings.provider());
        privacyLabel.setText(on ? "  Privacy filter on" : "  Privacy filter off");
        privacyLabel.setToolTipText(on ? "<html>Personal data, PHI and secrets are replaced by placeholders before "
                + "anything is sent,<br>data files (CSV, SQL dumps, logs, storage/...) are not read, and the "
                + "placeholders are put back on this PC.</html>"
                : "<html>Everything the AI reads is sent as it is (local provider or filter turned off).<br>"
                + "Tools &gt; Options &gt; Advanced &gt; AI Brain &gt; Privacy filter.</html>");
    }

    private volatile boolean pendingProvider;

    /** Called by "Ask AI Brain about the selection": attach the selection to the next question. */
    public void askAbout(String selection, String file) {
        pendingSelection = selection == null ? "" : selection;
        pendingSelectionFile = file == null ? "" : file;
        if (!pendingSelection.isEmpty()) {
            addNotice("The selected code (" + pendingSelection.split("\n", -1).length
                    + " lines) will be sent with your next question.");
        }
        input.requestFocusInWindow();
    }

    @Override
    protected void componentOpened() {
        refreshProjects();
    }

    @Override
    protected void componentActivated() {
        if (current == null) {
            refreshProjects();
        }
        updatePrivacyLabel();
        updateTools();
        input.requestFocusInWindow();
    }

    // ---------------------------------------------------------------- projects

    private void refreshProjects() {
        ignoreProjectEvents = true;
        try {
            Choice keep = current;
            projectModel.removeAllElements();
            Choice preferred = null;
            Path editorRoot = editorProjectRoot();
            for (Project p : OpenProjects.getDefault().getOpenProjects()) {
                File f = FileUtil.toFile(p.getProjectDirectory());
                if (f == null) {
                    continue;
                }
                Choice c = new Choice(ProjectUtils.getInformation(p).getDisplayName(), f.toPath(), nbType(p));
                projectModel.addElement(c);
                if (keep != null && c.root.equals(keep.root)) {
                    preferred = c;
                }
                if (preferred == null && editorRoot != null && c.root.equals(editorRoot)) {
                    preferred = c;
                }
            }
            if (keep != null && preferred == null && keep.root != null) {
                projectModel.addElement(keep);
                preferred = keep;
            }
            if (preferred == null) {
                Project main = OpenProjects.getDefault().getMainProject();
                for (int k = 0; k < projectModel.getSize() && main != null; k++) {
                    File f = FileUtil.toFile(main.getProjectDirectory());
                    if (f != null && projectModel.getElementAt(k).root.equals(f.toPath())) {
                        preferred = projectModel.getElementAt(k);
                    }
                }
            }
            if (preferred == null && projectModel.getSize() > 0) {
                preferred = projectModel.getElementAt(0);
            }
            projectModel.addElement(new Choice("Other folder...", null, ""));
            if (preferred != null) {
                projectBox.setSelectedItem(preferred);
                if (keep == null || !preferred.root.equals(keep.root)) {
                    switchTo(preferred);
                }
            } else {
                projectBox.setSelectedIndex(-1);
                headline.setText("Open a project in NetBeans, or choose \"Other folder...\".");
            }
        } finally {
            ignoreProjectEvents = false;
        }
    }

    private static String nbType(Project p) {
        String n = p.getClass().getSimpleName();
        return n.isEmpty() ? p.getClass().getName() : n;
    }

    private static Path editorProjectRoot() {
        EditorBridge.State s = EditorBridge.state();
        if (s == null || s.absFile() == null) {
            return null;
        }
        FileObject fo = FileUtil.toFileObject(s.absFile());
        Project p = fo == null ? null : FileOwnerQuery.getOwner(fo);
        File f = p == null ? null : FileUtil.toFile(p.getProjectDirectory());
        return f == null ? null : f.toPath();
    }

    private void chooseFolder() {
        JFileChooser fc = new JFileChooser(current != null && current.root != null ? current.root.toFile() : null);
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        fc.setDialogTitle("Folder for AI Brain to work in");
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            Path p = fc.getSelectedFile().toPath();
            Choice c = new Choice(p.getFileName() == null ? p.toString() : p.getFileName().toString(), p, "");
            ignoreProjectEvents = true;
            projectModel.insertElementAt(c, Math.max(0, projectModel.getSize() - 1));
            projectBox.setSelectedItem(c);
            ignoreProjectEvents = false;
            switchTo(c);
        } else {
            ignoreProjectEvents = true;
            projectBox.setSelectedItem(current);
            ignoreProjectEvents = false;
        }
    }

    private void switchTo(Choice c) {
        if (busy) {
            stop();
        }
        current = c;
        agent = null;
        info = null;
        entries.clear();
        turns.clear();
        chatId = null;
        chatQuestions = 0;
        pendingHistory = null;
        pendingOffline = null;
        offlineNote = null;
        lastTests = null;
        acceptedRisk = "";
        updateTools();
        headline.setText("Looking at " + c.root + " ...");
        RP.post(() -> {
            ProjectInfo pi = ProjectInfo.detect(c.root, c.nbType);
            addFacts(pi, c.root);
            SwingUtilities.invokeLater(() -> {
                if (current == c) {
                    info = pi;
                    updateTools();
                    headline.setText(pi.headline() + (pi.memoryFile.isEmpty() ? "" : " · " + pi.memoryFile)
                            + " · " + Settings.describe(Settings.provider()));
                    dirty = true;
                }
            });
        });
        dirty = true;
    }

    /** Laravel facts (tables from the migrations, .env names, routes when enabled) for the system prompt. */
    private static void addFacts(ProjectInfo pi, Path root) {
        if (pi == null || !pi.isLaravel() || !Settings.laravelFacts()) {
            return;
        }
        try {
            String routes = Settings.laravelRoutes() ? LaravelFacts.routes(root, 60) : "";
            pi.facts = LaravelFacts.facts(root, true, true, routes, 8000);
        } catch (RuntimeException ex) {
            pi.facts = "";
        }
    }

    // ---------------------------------------------------------------- chat

    private void newChat() {
        if (busy) {
            stop();
        }
        agent = null;
        entries.clear();
        status.setText(" ");
        if (current != null) {
            switchTo(current);
        }
        dirty = true;
        input.requestFocusInWindow();
    }

    private void send() {
        String q = input.getText().trim();
        if (q.isEmpty()) {
            return;
        }
        if (current == null || current.root == null) {
            addError("Choose a project first (the list at the top).");
            return;
        }
        Agent a;
        try {
            a = agent();
        } catch (IOException ex) {
            addError(ex.getMessage() + " [AI providers](jrbrain:providers)");
            return;
        }
        input.setText("");
        StringBuilder msg = new StringBuilder(q);
        EditorBridge.State es = EditorBridge.state();
        Path root = current.root;
        final OfflineHelper.Request off = offlineRequest(q, es);
        final String formId = openFormId();
        if (!pendingSelection.isEmpty()) {
            msg.append("\n\nSelected code").append(pendingSelectionFile.isEmpty() ? "" : " from "
                    + relTo(root, pendingSelectionFile)).append(":\n```\n").append(pendingSelection).append("\n```");
        }
        if (pendingUndoNote != null) {
            msg.append("\n\n").append(pendingUndoNote);
            pendingUndoNote = null;
        }
        if (es != null && es.file() != null && Path.of(es.file()).toAbsolutePath().startsWith(root)) {
            msg.append("\n\n(Editor: ").append(relTo(root, es.file())).append(", cursor at line ").append(es.line())
                    .append(es.selection().isEmpty() ? "" : ", " + es.selection().length() + " characters selected")
                    .append(")");
        }
        pendingSelection = "";
        pendingSelectionFile = "";
        entries.removeIf(e -> e.kind == Entry.Kind.ACTION && ("execplan".equals(e.text.toString())
                || "offline".equals(e.text.toString())));
        entries.add(new Entry(Entry.Kind.USER, q));
        if (chatId == null) {
            chatId = ChatStore.newId();
        }
        chatQuestions++;
        a.setMaxSteps(Settings.maxSteps());
        setBusy(true);
        status.setText(!Settings.aiEnabled() ? "Laravel expert ..." : offline ? "OFFLINE: asking " + Settings.offlineModel()
                + " ..." : "Asking " + who(a) + " (" + work.label + " mode) ...");
        dirty = true;
        final Choice runFor = current;
        final WorkMode w = work;
        if (net.microrepair.jrnetbeansaibrain.core.expert.TabDuplicator.asked(q) && current != null && current.root != null
                && java.nio.file.Files.isRegularFile(current.root.resolve("artisan"))) {
            // "duplicate the tab ...": the developer picks the tab in the dialog (online or offline, no AI)
            setBusy(false);
            entries.removeIf(e -> e.kind == Entry.Kind.USER && e.text.toString().equals(q));
            duplicateTab();
            return;
        }
        if (net.microrepair.jrnetbeansaibrain.core.expert.PageDuplicator.asked(q) && current != null && current.root != null
                && java.nio.file.Files.isRegularFile(current.root.resolve("artisan"))) {
            // "duplicate this page / form": the Blade view in the editor (online or offline, no AI)
            setBusy(false);
            entries.removeIf(e -> e.kind == Entry.Kind.USER && e.text.toString().equals(q));
            duplicatePage();
            return;
        }
        final boolean aiOn = Settings.aiEnabled();
        // 0.10.0: with the AI features off, every request goes to the Laravel experts (no AI)
        final boolean expertCommand = !aiOn || q.matches("(?is)^/expert\\b.*");
        final String editorRel = es != null && es.file() != null && Path.of(es.file()).toAbsolutePath().startsWith(root)
                ? relTo(root, es.file()) : "";
        RP.post(() -> {
            if (expertCommand || w == WorkMode.TASK && offline) {
                // the Laravel experts: always for "/expert ...", and first for a Laravel task when offline
                boolean done = false;
                try {
                    // with the AI off the mode box is hidden: changes are still offered one by one
                    // 0.11.0: the experts ask the chosen provider online too (the offline model when offline)
                    done = runExpert(a, runFor, q, off.file, !aiOn || w != WorkMode.CHAT && w != WorkMode.PLAN, false,
                            aiOn);
                } finally {
                    if (done || expertCommand) {
                        if (!done) {
                            ui(() -> addNotice("The Laravel experts do not handle this request. They know: CRUD pages or "
                                    + "an API for a new table (\"/expert crud for products with name, price decimal\"), new "
                                    + "fields (\"/expert add a field notes text to products\"), reviews (\"/expert review "
                                    + "the project\"), automatic fixes (\"/expert improve this file\") and the Laravel "
                                    + "version (\"/expert upgrade\"). [How to ask](jrbrain:help:experts)"
                                    + (aiOn ? "" : "\n\nThe AI features are off, so nothing else answers it. "
                                    + "[Turn the AI on](jrbrain:options)")));
                        }
                        ui(() -> {
                            if (current == runFor) {
                                setBusy(false);
                            }
                        });
                    }
                }
                if (done || expertCommand) {
                    return;
                }
            }
            if (!offline && !expertCommand && (w == WorkMode.AGENT || w == WorkMode.TASK) && Settings.templatesFirst()
                    && java.nio.file.Files.isRegularFile(runFor.root.resolve("artisan"))
                    && runExpert(a, runFor, q, off.file, true, false, false, TEMPLATE_KINDS)) {
                // 0.9.0: a Laravel template made it (no AI); the AI only does what the request asks beyond it
                List<String> made = lastChanged;
                if (made.isEmpty() || !MORE_THAN_TEMPLATE.matcher(q).find()) {
                    ui(() -> {
                        if (current == runFor) {
                            setBusy(false);
                        }
                    });
                    return;
                }
                String rest = "My last request is only partly done: the IDE's Laravel templates made " + String.join(", ", made)
                        + ". Do the rest of that request now. Do not redo or rewrite what the templates made.";
                if (w == WorkMode.TASK) {
                    runTask(a, runFor, q + "\n\n(Already done by the IDE's templates: " + String.join(", ", made)
                            + ". Plan only what is still missing.)");
                } else {
                    runOnline(a, rest, runFor, w, null, q, editorRel);
                }
                return;
            }
            if (w == WorkMode.TASK) {
                runTask(a, runFor, q);
            } else if (offline && off.edit && !formId.isEmpty() && off.selection.isBlank()) {
                customForm = formId;
                customize(runFor, formId, q);
            } else if (offline && !(offlineProbe && ChatClient.reachable(Settings.baseUrl(Settings.provider()), 2500)
                    && backOnline(a))) {
                runOffline(a, off, runFor, false);
            } else {
                runOnline(a, msg.toString(), runFor, w, off, q, editorRel);
            }
        });
    }

    // ---------------------------------------------------------------- 0.9.0: context, model choice, checks

    /** The template kinds that are used before the online AI (only when they produce changes). */
    private static final java.util.Set<String> TEMPLATE_KINDS = java.util.Set.of("crud", "field", "relation", "list",
            "policy", "factory", "tests");
    /** A request that asks for more than one thing: after a template, the AI does the rest. */
    private static final java.util.regex.Pattern MORE_THAN_TEMPLATE = java.util.regex.Pattern.compile("(?iu)(;|\\n|"
            + "\\b(?:then|also|luego|despu[eé]s|adem[aá]s|tambi[eé]n)\\b|\\b(?:and|y)\\s+(?:show|display|send|validate|"
            + "export|print|email|notify|calculate|update|use|make|create|add|change|put|muestra|mostrar|env[ií]a|valida|"
            + "exporta|imprime|calcula|actualiza|usa|crea|agrega|cambia|pon)\\b)");

    /**
     * One online request with the chat's model: the IDE's context goes with it, and in Agent mode
     * the changes are checked (syntax, names, affected tests) and sent back to the AI until they pass.
     */
    private void runOnline(Agent a, String msg, Choice runFor, WorkMode w, OfflineHelper.Request off, String question,
            String editorRel) {
        ChatClient chatClient = a.client();
        looping = true;
        try {
            String full = msg;
            if (Settings.autoContext() && runFor.root != null && w != WorkMode.TASK) {
                ui(() -> status.setText("Reading the project for the AI ..."));
                try {
                    LaravelIndex x = java.nio.file.Files.isRegularFile(runFor.root.resolve("artisan"))
                            ? LaravelEditor.fresh(runFor.root) : null;
                    int budget = Settings.autoContextChars();
                    if (chatClient.contextTokens() > 0) {
                        budget = Math.min(budget, chatClient.contextTokens()); // a local model: about a third of it
                    }
                    AutoContext.Result ctx = AutoContext.build(a.tools(), x, question, editorRel, sentContext,
                            a.privacyActive(), budget);
                    if (!ctx.isEmpty()) {
                        full = msg + "\n\n" + ctx.text;
                        final String sum = ctx.summary();
                        if (!sum.isEmpty()) {
                            ui(() -> addNotice("Project context for the AI: " + sum + " (" + ctx.millis + " ms)"
                                    + (ctx.files.isEmpty() ? "" : ": " + String.join(", ", ctx.files)) + "."));
                        }
                    }
                } catch (RuntimeException ex) {
                    ui(() -> addNotice("The project context could not be read (" + ex.getMessage() + "); the AI reads "
                            + "the files itself."));
                }
            }
            Agent.Stats st = run(a, full, runFor, w, off);
            if (st != null && w == WorkMode.AGENT && !offline && Settings.autoCheck() && st.changes != null
                    && st.changes.hasChanges()) {
                checkLoop(a, st, runFor);
            }
        } finally {
            if (a.client() != chatClient && !offline) {
                a.setClient(chatClient);
            }
            looping = false;
            ui(() -> {
                if (current == runFor) {
                    setBusy(false);
                }
            });
        }
    }

    /** The strong model of the chat's provider, or null. */
    private ChatClient strongClient() {
        try {
            Provider p = clientProvider == null ? Settings.provider() : clientProvider;
            return Settings.strongClient(p);
        } catch (IOException ex) {
            return null;
        }
    }

    /** Check what the AI changed and let it fix the problems, up to {@link Settings#checkRounds} times. */
    private void checkLoop(Agent a, Agent.Stats first, Choice c) {
        java.util.Set<String> changed = new java.util.LinkedHashSet<>(first.changes.paths());
        List<ChangeJournal.Turn> made = new ArrayList<>(List.of(first.changes));
        java.util.function.Function<String, String> before = rel -> {
            for (ChangeJournal.Turn t : made) {
                if (t.created(rel)) {
                    return null;
                }
                String b = t.before(rel);
                if (b != null) {
                    return b;
                }
            }
            return null;
        };
        boolean laravel = java.nio.file.Files.isRegularFile(c.root.resolve("artisan"));
        boolean riskTold = false;
        String lastSig = null;
        int max = Settings.checkRounds();
        for (int round = 1; ; round++) {
            if (loopStop || current != c) {
                return;
            }
            ui(() -> status.setText("Checking the changes ..."));
            LaravelIndex x = laravel ? LaravelEditor.fresh(c.root) : null;
            Verifier.Report vr = Verifier.check(a.tools(), changed, before, x);
            TestRunner.Report tr = null;
            List<String> aff = vr.ok() && !TestRunner.command(c.root).isEmpty()
                    ? TestRunner.affected(c.root, changed) : List.of();
            if (!aff.isEmpty()) {
                String risk = TestRunner.databaseRisk(c.root);
                if (!risk.isEmpty() && !risk.equals(acceptedRisk)) {
                    if (!riskTold) {
                        riskTold = true;
                        ui(() -> addNotice("The tests of the changed files were not run automatically: " + risk
                                + " Run them with Tools > AI Brain > Run Tests and Fix when it is safe."));
                    }
                } else {
                    lastChanged = new ArrayList<>(changed);
                    tr = testStep(c);
                    if (tr == null || tr.stopped || loopStop) {
                        return;
                    }
                    lastTests = tr;
                }
            }
            final TestRunner.Report tests = tr;
            if (vr.ok() && (tr == null || tr.passed())) {
                String okText = Verifier.passed(vr, tr);
                if (!okText.isEmpty()) {
                    ui(() -> addNotice(okText));
                }
                return;
            }
            List<String> list = new ArrayList<>(vr.problems);
            if (tr != null && !tr.passed()) {
                list.add(tr.summary() + " in the tests of the changed files");
            }
            String sig = vr.signature() + "|" + (tr == null ? "" : tr.signature());
            if (round > max || sig.equals(lastSig)) {
                final boolean same = sig.equals(lastSig);
                ui(() -> {
                    addNotice((max == 0 ? "The check found problems" : same ? "The same problems are still there after "
                            + "the fix, so the check stopped" : "The check still finds problems after " + max + " fix round"
                            + (max == 1 ? "" : "s")) + ":\n- " + String.join("\n- ", list));
                    if (tests != null && !tests.passed()) {
                        afterTests(tests, c);
                    }
                });
                return;
            }
            lastSig = sig;
            if (round >= 2) {
                // the chat's model fixed once and the check still fails: the other model looks at it fresh
                ChatClient strong = strongClient();
                if (strong != null && !strong.model().equalsIgnoreCase(a.client().model())) {
                    a.setClient(strong);
                    ui(() -> addNotice("The fix did not pass the check; " + strong.model() + " takes over."));
                }
            }
            final int n = round;
            ui(() -> addNotice("The check found " + list.size() + " problem" + (list.size() == 1 ? "" : "s")
                    + "; the AI fixes " + (list.size() == 1 ? "it" : "them") + " (round " + n + " of " + max + "):\n- "
                    + String.join("\n- ", list)));
            Agent.Stats st = run(a, Verifier.message(vr, tr, round), c, WorkMode.AGENT, null);
            if (st == null || loopStop || current != c) {
                return;
            }
            if (st.changes == null || !st.changes.hasChanges()) {
                ui(() -> addNotice("The AI changed nothing, so the check stopped."));
                return;
            }
            made.add(st.changes);
            changed.addAll(st.changes.paths());
        }
    }

    // ---------------------------------------------------------------- Laravel task (guided agent)

    /** A Laravel task with the guided agent: plan, one file per step, checks, tests; every change is asked. */
    private void runTask(Agent a, Choice runFor, String task) {
        boolean local = offline;
        boolean acquired = false;
        loopStop = false;
        Entry planStep = null;
        try {
            ChatClient client = local ? openOffline(16384, 4000) : Settings.taskClient();
            if (client == null) {
                return;
            }
            acquired = local && Settings.offlineBuiltin();
            ProjectInfo pi = info != null ? info : ProjectInfo.detect(runFor.root, runFor.nbType);
            net.microrepair.jrnetbeansaibrain.core.PrivacyGuard.Vault vault = !local
                    && Settings.privacyOn(Settings.provider(), client)
                    ? new net.microrepair.jrnetbeansaibrain.core.PrivacyGuard.Vault() : null;
            net.microrepair.jrnetbeansaibrain.core.GuidedAgent g = new net.microrepair.jrnetbeansaibrain.core.GuidedAgent(
                    client, a.tools(), pi, vault, Settings.privateWords(runFor.root), local);
            if (!local) {
                g.setFallback(Settings.taskFallbackClient());
            }
            guided = g;
            final String who = (local ? "OFFLINE, " : "") + client.model();
            final Entry ps = formStep("Plan the task (" + who + ")");
            planStep = ps;
            final List<Entry> stepEntries = new ArrayList<>();
            net.microrepair.jrnetbeansaibrain.core.GuidedAgent.Result r = g.run(task,
                    new net.microrepair.jrnetbeansaibrain.core.GuidedAgent.Listener() {
                @Override
                public void status(String text) {
                    ui(() -> {
                        status.setText((local ? "OFFLINE: " : "") + text);
                    });
                }

                @Override
                public void note(String text) {
                    ui(() -> addNotice(text));
                }

                @Override
                public boolean approvePlan(net.microrepair.jrnetbeansaibrain.core.GuidedAgent.Plan plan) {
                    StringBuilder b = new StringBuilder();
                    int k = 1;
                    for (net.microrepair.jrnetbeansaibrain.core.GuidedAgent.Step st : plan.steps) {
                        b.append(k++).append(". ").append(st.action.equals("create") ? "Create " : "Edit ")
                                .append(st.file).append("\n   ").append(st.what).append('\n');
                    }
                    endStep(ps, true, plan.summary + "\n\n" + b.toString().strip());
                    return askPlan(plan, b.toString(), runFor.root);
                }

                @Override
                public Gate.Decision ask(Gate.Change change) {
                    return ApprovalDialog.ask(change);
                }

                @Override
                public void step(int index, net.microrepair.jrnetbeansaibrain.core.GuidedAgent.Step st, String state) {
                    if (state.equals("working")) {
                        Entry e = formStep((index + 1) + ". " + (st.action.equals("create") ? "Create " : "Edit ")
                                + st.file);
                        ui(() -> e.live = st.what);
                        stepEntries.add(e);
                    } else if (!stepEntries.isEmpty()) {
                        endStep(stepEntries.get(stepEntries.size() - 1), state.startsWith("done"), state);
                    }
                }
            });
            if (r.plan == null || r.plan.steps.isEmpty()) {
                endStep(ps, false, String.join("\n", r.notes));
            }
            boolean migration = r.changed.stream().anyMatch(f -> f.startsWith("database/migrations/"));
            ui(() -> {
                if (current != runFor) {
                    return;
                }
                if (r.turn != null && !r.turn.isEmpty()) {
                    addTurn(r.turn);
                }
                r.notes.forEach(this::addNotice);
                if (!r.privacy.isEmpty()) {
                    addNotice("Privacy filter: " + r.privacy + " replaced by placeholders before sending.");
                }
                if (r.tests != null) {
                    if (r.tests.passed()) {
                        addNotice("Tests: " + r.tests.summary() + ".");
                    } else {
                        addError("Tests: " + r.tests.summary() + ". Ask for a fix, or use Run Tests and Fix.\n"
                                + r.tests.describe(1500));
                    }
                }
                addNotice((r.stopped ? "Stopped. " : "") + (r.changed.isEmpty() ? "Nothing was changed."
                        : "Changed " + r.changed.size() + " file" + (r.changed.size() == 1 ? "" : "s") + ": "
                        + String.join(", ", r.changed) + ".") + String.format(Locale.ROOT, " (%s, %d calls, %.0f s)",
                        r.model.isEmpty() || who.endsWith(r.model) ? who : who + " then " + r.model, r.calls,
                        r.millis / 1000.0));
                if (migration && !r.stopped) {
                    entries.add(new Entry(Entry.Kind.ACTION, "taskmigrate"));
                }
                status.setText("Laravel task finished.");
                dirty = true;
                saveChat();
            });
            a.history().add(Json.obj("role", "user", "content", "(Laravel task) " + task));
            a.history().add(Json.obj("role", "assistant", "content", "The guided agent " + (r.changed.isEmpty()
                    ? "changed nothing." : "changed: " + String.join(", ", r.changed) + ".")
                    + (r.tests == null ? "" : " Tests: " + r.tests.summary() + ".")));
        } catch (ChatClient.CancelledException ex) {
            ui(() -> addNotice("Stopped."));
        } catch (IOException | RuntimeException ex) {
            if (planStep != null) {
                endStep(planStep, false, ex.getMessage());
            }
            ui(() -> addError("Laravel task: " + ex.getMessage()));
        } finally {
            guided = null;
            formClient = null;
            if (acquired) {
                Settings.runner().release();
            }
            ui(() -> {
                if (current == runFor) {
                    setBusy(false);
                }
            });
        }
    }

    /** Show the plan; true = do it. Sets {@code plan.runTests}. */
    private boolean askPlan(net.microrepair.jrnetbeansaibrain.core.GuidedAgent.Plan plan, String steps, Path root) {
        boolean[] ok = {false};
        Runnable show = () -> {
            javax.swing.JTextArea t = new javax.swing.JTextArea(steps.strip(), Math.min(22, 4 + plan.steps.size() * 2),
                    90);
            t.setEditable(false);
            t.setLineWrap(true);
            t.setWrapStyleWord(true);
            boolean hasTests = !net.microrepair.jrnetbeansaibrain.core.TestRunner.command(root).isEmpty();
            javax.swing.JCheckBox tests = new javax.swing.JCheckBox("Run the tests after the changes, and let the AI fix "
                    + "failures (at most 2 rounds)", hasTests);
            tests.setEnabled(hasTests);
            javax.swing.JPanel p = new javax.swing.JPanel(new BorderLayout(0, 8));
            p.add(new javax.swing.JLabel("<html><b>" + Markdown.esc(plan.summary) + "</b><br>Each change is shown "
                    + "before it is written. Undo takes back all of them.</html>"), BorderLayout.NORTH);
            p.add(new javax.swing.JScrollPane(t), BorderLayout.CENTER);
            p.add(tests, BorderLayout.SOUTH);
            NotifyDescriptor.Confirmation q = new NotifyDescriptor.Confirmation(p, "Laravel task: the plan",
                    NotifyDescriptor.OK_CANCEL_OPTION);
            ok[0] = DialogDisplayer.getDefault().notify(q) == NotifyDescriptor.OK_OPTION;
            plan.runTests = tests.isSelected();
        };
        try {
            if (javax.swing.SwingUtilities.isEventDispatchThread()) {
                show.run();
            } else {
                javax.swing.SwingUtilities.invokeAndWait(show);
            }
        } catch (InterruptedException | java.lang.reflect.InvocationTargetException ex) {
            return false;
        }
        return ok[0];
    }

    // ---------------------------------------------------------------- offline model

    /** What the offline model needs to know about the question; used when the provider cannot be reached. */
    private OfflineHelper.Request offlineRequest(String q, EditorBridge.State es) {
        OfflineHelper.Request r = new OfflineHelper.Request();
        r.question = q;
        r.edit = work == WorkMode.AGENT;
        if (es != null && es.file() != null) {
            r.file = es.file();
            r.line = es.line();
            r.selection = es.selection();
        }
        if (!pendingSelection.isEmpty()) {
            r.selection = pendingSelection;
            r.selectionFile = pendingSelectionFile;
        }
        if (!errorFile.isEmpty()) {
            r.file = errorFile;
            r.line = errorLine;
            r.selection = "";
            r.selectionFile = "";
            errorFile = "";
        }
        for (Entry e : entries) {
            if (e.kind == Entry.Kind.USER) {
                r.previousQuestion = e.text.toString();
                r.previousAnswer = "";
            } else if (e.kind == Entry.Kind.ASSISTANT) {
                r.previousAnswer = e.text.toString();
            }
        }
        return r;
    }

    /** The buttons of this project type, the offline check box and its label. */
    private void updateTools() {
        boolean ai = Settings.aiEnabled();
        if (aiRow != null) {
            aiRow.setVisible(ai);
            modeRow.setVisible(ai);
        }
        newProjectButton.setVisible(ai);
        aiOffLabel.setVisible(!ai);
        setToolTipText(ai ? "JR NetBeans AI Brain - chat with the AI about this project"
                : "JR NetBeans AI Brain - the Laravel tools (the AI features are off)");
        ProjectInfo i = info;
        errorButton.setVisible(i != null && i.isLaravel());
        testsButton.setVisible(current != null && current.root != null && !TestRunner.command(current.root).isEmpty());
        if (offline && !Settings.offlineEnabled()) {
            setOffline(false, false);
            return;
        }
        offlineBox.setVisible(Settings.offlineEnabled());
        offlineBox.setSelected(offline);
        offlineLabel.setVisible(offline);
        offlineLabel.setText("OFFLINE · " + Settings.offlineModel());
    }

    /** Switch between the local model and the AI provider (check box, Tools menu, links). */
    public void setOffline(boolean on, boolean probe) {
        if (on && !Settings.offlineEnabled()) {
            addNotice("The offline model is turned off. Turn it on in Tools > Options > Advanced > AI Brain.");
            return;
        }
        boolean was = offline;
        offline = on;
        offlineProbe = on && probe;
        if (on != was) {
            if (on) {
                addNotice("OFFLINE: the next questions go to " + Settings.offlineModel() + " on this PC. It only sees the "
                        + "code in the editor and the files you name, so select the code or name the file. It is much "
                        + "weaker than the online AI: check its answers.");
            } else {
                addNotice("Online again: the next questions go to " + Settings.describe(Settings.provider()) + ".");
                freeOfflineModel();
            }
        }
        updateTools();
        updatePrivacyLabel();
    }

    public boolean isOffline() {
        return offline;
    }

    private static void freeOfflineModel() {
        if (Settings.offlineBuiltin()) {
            new RequestProcessor("JRNetbeansAIBrain-unload").post(() -> Settings.runner().stopServer());
        } else if (!Settings.provider().runsLocally()) {
            OllamaClient c = Settings.offlineClient();
            new RequestProcessor("JRNetbeansAIBrain-unload").post(c::unload);
        }
    }

    /** Worker thread: the connection is back, so use the provider again. */
    private boolean backOnline(Agent a) {
        try {
            a.setClient(Settings.client()); // the settings may have changed while offline
            clientProvider = Settings.provider();
            pendingProvider = false;
        } catch (IOException ex) {
            return false;
        }
        offline = false;
        ui(() -> {
            addNotice("The connection is back: using " + Settings.describe(Settings.provider()) + " again.");
            updateTools();
            updatePrivacyLabel();
        });
        freeOfflineModel();
        return true;
    }

    private void continueOffline() {
        OfflineHelper.Request r = pendingOffline;
        if (busy || r == null || current == null || current.root == null) {
            return;
        }
        pendingOffline = null;
        entries.removeIf(e -> e.kind == Entry.Kind.ACTION && "offline".equals(e.text.toString()));
        setOffline(true, true);
        if (!offline) {
            return;
        }
        Agent a;
        try {
            a = agent();
        } catch (IOException ex) {
            addError(ex.getMessage());
            return;
        }
        setBusy(true);
        final Choice runFor = current;
        RP.post(() -> runOffline(a, r, runFor, true));
    }

    /**
     * The client of the offline model, started when needed (worker thread); null when it is not installed, with a
     * message in the chat. With the built-in runner, call its release() after the answer.
     */
    private ChatClient openOffline() throws IOException {
        return openOffline(8192, 2000);
    }

    private ChatClient openOffline(int context, int answer) throws IOException {
        Settings.requireAi(); // 0.10.0: the offline model never starts while the AI features are off
        boolean builtin = Settings.offlineBuiltin();
        String model = Settings.offlineModel();
        ui(() -> status.setText("OFFLINE: starting " + model + " ..."));
        ChatClient client = null;
        if (!builtin) {
            OllamaClient o = Settings.offlineClient();
            client = o.installed() ? o : null;
        } else if (Settings.runner().installed(Settings.builtinModel())) {
            client = Settings.runner().acquire(Settings.builtinModel(), context, answer, () -> loopStop);
        }
        if (client == null) {
            if (Settings.offlineLaptop()) {
                ui(() -> {
                    addError("The laptop's model " + model + " does not answer. Start start-laptop-bridge.cmd on this PC and "
                            + "start-laptop-gateway.cmd on the laptop (Ollama running there, the model pulled), or choose "
                            + "another offline model in [the settings](jrbrain:options).");
                    status.setText("OFFLINE: the laptop does not answer.");
                });
                return null;
            }
            ui(() -> {
                addError("The offline model " + model + " is not installed on this PC. When you have internet, "
                        + (builtin ? "press Install in [the settings](jrbrain:options)." : "run `ollama pull " + model
                        + "`, or choose an installed model in [the settings](jrbrain:options)."));
                status.setText("OFFLINE: no model.");
            });
            return null;
        }
        formClient = client;
        if (loopStop) {
            client.cancel();
        }
        return client;
    }

    // ---------------------------------------------------------------- Laravel experts

    /**
     * Duplicate a Page / Form: the Blade view in the editor becomes a new page with new ids, copies of its own
     * parts, the route that opens it and the routes only it uses. The developer sees what will be copied first; the
     * files are then shown one by one and form one answer that Undo takes back. Needs no AI, online or offline.
     */
    public void duplicatePage() {
        if (busy) {
            status.setText("The AI is still working on the last message; try again when it is done.");
            return;
        }
        if (current == null || current.root == null) {
            addError("Choose a project first (the list at the top).");
            return;
        }
        Agent a;
        try {
            a = agent();
        } catch (IOException ex) {
            addError(ex.getMessage() + " [AI providers](jrbrain:providers)");
            return;
        }
        EditorBridge.State es = EditorBridge.state();
        final Choice runFor = current;
        final String file = es == null || es.file() == null ? "" : relTo(runFor.root, es.file());
        if (net.microrepair.jrnetbeansaibrain.core.expert.PageDuplicator.viewOf(file).isEmpty()) {
            addNotice("Duplicate a page: open the Blade page (the .blade.php file in resources/views) in the editor, then "
                    + "try again. [How it works](jrbrain:help:duplicatepage)");
            return;
        }
        setBusy(true);
        status.setText("Duplicate a page: reading " + file + " ...");
        RP.post(() -> {
            try {
                net.microrepair.jrnetbeansaibrain.core.expert.LaravelProfile p =
                        net.microrepair.jrnetbeansaibrain.core.expert.LaravelProfile.of(runFor.root, info);
                net.microrepair.jrnetbeansaibrain.core.expert.PageDuplicator d =
                        new net.microrepair.jrnetbeansaibrain.core.expert.PageDuplicator(p);
                final net.microrepair.jrnetbeansaibrain.core.expert.PageDuplicator.Plan[] plan = {null};
                javax.swing.SwingUtilities.invokeAndWait(() -> plan[0] = DuplicatePageDialog.show(d, file));
                if (plan[0] == null) {
                    ui(() -> status.setText("Duplicate a page: cancelled."));
                    return;
                }
                List<net.microrepair.jrnetbeansaibrain.core.expert.Change> changes = d.generate(plan[0]);
                String msg = "**Laravel expert** - new page **" + plan[0].title() + "**, a copy of `" + file
                        + "` (no AI needed):\n\n" + net.microrepair.jrnetbeansaibrain.core.expert.PageDuplicator.describe(plan[0])
                        + "\nThe new code is between BEGIN and END comments. " + changes.size()
                        + " files; each one is shown for you to accept:";
                applyCopy(a, runFor, changes, "Duplicate the page " + file + " as \"" + plan[0].title() + "\"", msg,
                        plan[0].notes, "Duplicate a page");
            } catch (Exception ex) {
                ui(() -> addError("Duplicate a page: " + ex.getMessage()));
            } finally {
                ui(() -> {
                    if (current == runFor) {
                        setBusy(false);
                    }
                });
            }
        });
    }

    /**
     * Generate from a Database Table: the database structure is read with the project's own PHP and settings (once;
     * kept until read again), the developer picks a table and the model name, and the pages (or API) follow the
     * table. No AI, online or offline.
     */
    public void generateFromTable() {
        if (busy) {
            status.setText("The AI is still working on the last message; try again when it is done.");
            return;
        }
        if (current == null || current.root == null || !java.nio.file.Files.isRegularFile(current.root.resolve("artisan"))) {
            addError("Choose a Laravel project first (the list at the top).");
            return;
        }
        Agent a;
        try {
            a = agent();
        } catch (IOException ex) {
            addError(ex.getMessage() + " [AI providers](jrbrain:providers)");
            return;
        }
        final Choice runFor = current;
        setBusy(true);
        RP.post(() -> {
            try {
                net.microrepair.jrnetbeansaibrain.core.expert.DbSchema db =
                        net.microrepair.jrnetbeansaibrain.core.expert.DbSchema.cached(runFor.root, "", LaravelEditor.schemaCache());
                while (true) {
                    if (db == null) {
                        ui(() -> status.setText("Reading the database structure with " + Settings.phpCommand() + " (tables, "
                                + "columns, keys; no rows) ..."));
                        db = net.microrepair.jrnetbeansaibrain.core.expert.DbSchema.read(runFor.root, "", Settings.phpCommand(),
                                LaravelEditor.schemaCache(), new CommandRunner(), 120);
                    }
                    final net.microrepair.jrnetbeansaibrain.core.expert.DbSchema fdb = db;
                    net.microrepair.jrnetbeansaibrain.core.expert.LaravelProfile p =
                            net.microrepair.jrnetbeansaibrain.core.expert.LaravelProfile.of(runFor.root, info).withDatabase(fdb);
                    final DbTableDialog.Choice[] ch = {null};
                    javax.swing.SwingUtilities.invokeAndWait(() -> ch[0] = DbTableDialog.show(p, fdb));
                    if (ch[0] == null) {
                        ui(() -> status.setText("Generate from a table: cancelled."));
                        return;
                    }
                    if (ch[0].reread) {
                        db = null;
                        continue;
                    }
                    net.microrepair.jrnetbeansaibrain.core.expert.LaravelExpert ex =
                            new net.microrepair.jrnetbeansaibrain.core.expert.LaravelExpert(runFor.root, info, null).withDatabase(fdb);
                    net.microrepair.jrnetbeansaibrain.core.expert.LaravelExpert.Result res =
                            ex.fromTable(ch[0].table, ch[0].model, ch[0].api);
                    applyCopy(a, runFor, res.changes, "Generate " + (ch[0].api ? "an API" : "pages") + " from the table "
                            + ch[0].table.qualified() + " (model " + ch[0].model + ")", res.message, res.notes,
                            "Generate from a table");
                    return;
                }
            } catch (Exception ex) {
                ui(() -> addError("Generate from a table: " + ex.getMessage()));
            } finally {
                ui(() -> {
                    if (current == runFor) {
                        setBusy(false);
                    }
                });
            }
        });
    }

    /** Laravel Docs (offline) for the chosen project's version; the editor's selection is the first search. */
    public void openDocs() {
        EditorBridge.State es = EditorBridge.state();
        String sel = es == null || es.selection() == null ? "" : es.selection().strip();
        DocsWindow.show(current == null ? null : current.root, sel.length() > 2 && sel.length() < 80 && !sel.contains("\n")
                ? sel : "");
    }

    /** More Generators: a dialog that becomes an /expert request (relationship, list tools, policy, seeder, tests). */
    public void moreGenerators() {
        if (current == null || current.root == null || !java.nio.file.Files.isRegularFile(current.root.resolve("artisan"))) {
            addError("Choose a Laravel project first (the list at the top).");
            return;
        }
        List<String> models = new net.microrepair.jrnetbeansaibrain.core.expert.Generators(
                net.microrepair.jrnetbeansaibrain.core.expert.LaravelProfile.of(current.root, info)).models();
        if (models.isEmpty()) {
            addNotice("This project has no models in app/Models yet. Create one first, for example: /expert crud for "
                    + "products with name, price decimal");
            return;
        }
        String request = GenerateDialog.show(models);
        if (request != null) {
            quick(request, WorkMode.AGENT);
        }
    }

    // ---------------------------------------------------------------- 0.11.0: the Visual Builder

    private static final Map<Path, net.microrepair.jrnetbeansaibrain.core.builder.BuilderServer> BUILDERS =
            new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * 0.11.0 (from JR NetBeans Pilot 0.6.0-0.10.0): the Visual Builder, a drag-and-drop page builder in the browser
     * (on 127.0.0.1 only, with a token). It makes Blade pages, modules, modals, Livewire and JSON APIs, opens existing
     * views (Aire, tabs, includes) and links their JavaScript, all without AI; the AI chosen here (a provider, or the
     * offline model while working offline) only helps with what the rules cannot do from words. Built files come back
     * to this window, one by one, with Undo. Works with the AI features off too.
     */
    public void visualBuilder() {
        if (current == null || current.root == null || !java.nio.file.Files.isRegularFile(current.root.resolve("artisan"))) {
            addError("Choose a Laravel project first (the list at the top).");
            return;
        }
        final Path root = current.root;
        EditorBridge.State es = EditorBridge.state();
        String rel = es == null || es.file() == null || !Path.of(es.file()).toAbsolutePath().startsWith(root) ? ""
                : relTo(root, es.file()).replace('\\', '/');
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^resources/builder/([a-z0-9\\-]+)\\.json$").matcher(rel);
        final String open = m.find() ? m.group(1) : "";
        RP.post(() -> {
            try {
                net.microrepair.jrnetbeansaibrain.core.builder.BuilderServer s = BUILDERS.computeIfAbsent(root,
                        r -> new net.microrepair.jrnetbeansaibrain.core.builder.BuilderServer(r, builderHost(r)));
                s.start();
                String url = s.url(open);
                ui(() -> addNotice("Visual Builder for " + root.getFileName() + " is open in your browser. If it did not "
                        + "open, paste this address in the browser (only this computer can use it): " + url
                        + " [How it works](jrbrain:help:builder)"));
                browse(url);
            } catch (IOException | RuntimeException ex) {
                ui(() -> addError("Visual Builder: " + ex.getMessage()));
            }
        });
    }

    private static void browse(String url) {
        try {
            if (java.awt.Desktop.isDesktopSupported()
                    && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE)) {
                java.awt.Desktop.getDesktop().browse(java.net.URI.create(url));
                return;
            }
        } catch (IOException | RuntimeException ex) {
            // the IDE's way below
        }
        try {
            org.openide.awt.HtmlBrowser.URLDisplayer.getDefault().showURLExternal(new URL(url));
        } catch (java.net.MalformedURLException ex) {
            // the notice has the address
        }
    }

    private net.microrepair.jrnetbeansaibrain.core.builder.BuilderServer.Host builderHost(Path projectRoot) {
        return new net.microrepair.jrnetbeansaibrain.core.builder.BuilderServer.Host() {
            @Override
            public net.microrepair.jrnetbeansaibrain.core.expert.LaravelExpert.Ai ai() {
                return laravelAi("Visual Builder", projectRoot);
            }

            @Override
            public String aiName() {
                return Settings.aiEnabled() ? laravelAiName() : "the AI is off";
            }

            @Override
            public void review(Path root, String message, List<String> notes,
                    List<net.microrepair.jrnetbeansaibrain.core.expert.Change> changes) {
                RP.post(() -> applyBuilder(root, message, notes, changes));
            }

            @Override
            public void written(Path root, String message, ChangeJournal.Turn turn) {
                ui(() -> {
                    entries.add(new Entry(Entry.Kind.ASSISTANT, "Visual Builder (live): " + message));
                    dirty = true;
                    if (current != null && root.equals(current.root)) {
                        addTurn(turn);
                    }
                });
            }

            @Override
            public String php() {
                return Settings.phpCommand();
            }

            @Override
            public Path schemaCache() {
                return LaravelEditor.schemaCache();
            }

            @Override
            public void open(Path file, int line) {
                new NbIde().open(file, line);
            }

            @Override
            public String readText(Path file) throws IOException {
                String text = new NbIde().openText(file);
                return text != null ? text : java.nio.file.Files.readString(file);
            }

            @Override
            public boolean replaceOpen(Path file, String text) {
                return new NbIde().replaceOpenText(file, text);
            }
        };
    }

    /** Worker thread: the builder's files, offered one by one in this window (one Undo turn). */
    private void applyBuilder(Path root, String message, List<String> notes,
            List<net.microrepair.jrnetbeansaibrain.core.expert.Change> changes) {
        final Choice[] runFor = {null};
        final boolean[] wasBusy = {false};
        final Agent[] agent = {null};
        final String[] problem = {null};
        try {
            SwingUtilities.invokeAndWait(() -> {
                openChat();
                if (current == null || !root.equals(current.root)) {
                    problem[0] = "Visual Builder: choose the project " + root.getFileName() + " in the list at the top, "
                            + "then press Build in the builder again.";
                    return;
                }
                if (busy) {
                    wasBusy[0] = true;
                    return;
                }
                try {
                    agent[0] = agent();
                } catch (IOException ex) {
                    problem[0] = "Visual Builder: " + ex.getMessage();
                    return;
                }
                runFor[0] = current;
                setBusy(true);
                status.setText("Visual Builder: " + changes.size() + " files to look at ...");
            });
        } catch (InterruptedException | java.lang.reflect.InvocationTargetException ex) {
            return;
        }
        if (wasBusy[0]) {
            ui(() -> addNotice("Visual Builder: the AI is still working on the last message; press Build in the builder "
                    + "again when it is done."));
            return;
        }
        if (problem[0] != null) {
            ui(() -> addError(problem[0]));
            return;
        }
        try {
            applyCopy(agent[0], runFor[0], changes, "Visual Builder: build the page", message, notes, "Visual Builder");
        } catch (IOException | Workspace.ToolError | RuntimeException ex) {
            ui(() -> addError("Visual Builder: " + ex.getMessage()));
        } finally {
            ui(() -> {
                if (current == runFor[0]) {
                    setBusy(false);
                }
            });
        }
    }

    /** Shows the copy's summary, offers its files one by one (one Undo turn), and records it in the conversation. */
    private void applyCopy(Agent a, Choice runFor, List<net.microrepair.jrnetbeansaibrain.core.expert.Change> changes,
            String userLine, String msg, List<String> planNotes, String what) throws IOException, Workspace.ToolError {
        ui(() -> {
            entries.add(new Entry(Entry.Kind.USER, userLine));
            entries.add(new Entry(Entry.Kind.ASSISTANT, msg));
            dirty = true;
        });
        OfflineHelper helper = new OfflineHelper(a.tools());
        List<OfflineHelper.Proposal> list = new ArrayList<>();
        for (net.microrepair.jrnetbeansaibrain.core.expert.Change c : changes) {
            OfflineHelper.Proposal x = new OfflineHelper.Proposal();
            x.path = a.tools().workspace().resolve(c.path);
            x.before = c.before;
            x.after = c.after;
            x.create = c.create;
            x.why = what + ": " + c.why + ".";
            list.add(x);
        }
        List<String> done;
        a.tools().journal().begin();
        try {
            done = helper.apply(list, ApprovalDialog::ask);
        } finally {
            ChangeJournal.Turn t = a.tools().journal().end();
            ui(() -> {
                if (current == runFor) {
                    addTurn(t);
                }
            });
        }
        a.history().add(Json.obj("role", "user", "content", userLine + "."));
        a.history().add(Json.obj("role", "assistant", "content", msg + (done.isEmpty() ? ""
                : "\n\n(The developer accepted: " + String.join(", ", done) + ".)")));
        final List<String> accepted = done;
        lastChanged = new ArrayList<>(accepted);
        final List<String> notes = new ArrayList<>(planNotes);
        if (accepted.size() < list.size()) {
            notes.add((list.size() - accepted.size()) + " of the " + list.size() + " files were not accepted; the others "
                    + "may need them.");
        }
        ui(() -> {
            notes.forEach(this::addNotice);
            status.setText(what + " · " + accepted.size() + " file" + (accepted.size() == 1 ? "" : "s") + " changed · no AI");
            if (current == runFor) {
                saveChat();
            }
        });
    }

    /**
     * Duplicate a Tab: the page with the tabs comes from the file in the editor (the page, or the body of one of its
     * tabs); the developer picks the tab in a dialog and sees what will be copied; the files are then shown one by
     * one and form one answer that Undo takes back. Needs no AI, online or offline.
     */
    public void duplicateTab() {
        if (busy) {
            status.setText("The AI is still working on the last message; try again when it is done.");
            return;
        }
        if (current == null || current.root == null) {
            addError("Choose a project first (the list at the top).");
            return;
        }
        Agent a;
        try {
            a = agent();
        } catch (IOException ex) {
            addError(ex.getMessage() + " [AI providers](jrbrain:providers)");
            return;
        }
        EditorBridge.State es = EditorBridge.state();
        final Choice runFor = current;
        final String file = es == null || es.file() == null ? "" : relTo(runFor.root, es.file());
        setBusy(true);
        status.setText("Duplicate a tab: reading the page ...");
        RP.post(() -> {
            try {
                net.microrepair.jrnetbeansaibrain.core.expert.LaravelProfile p =
                        net.microrepair.jrnetbeansaibrain.core.expert.LaravelProfile.of(runFor.root, info);
                String page = net.microrepair.jrnetbeansaibrain.core.expert.TabDuplicator.pageFor(p, file);
                if (page.isEmpty()) {
                    ui(() -> addNotice("Duplicate a tab: open the Blade page that has the tabs (the one with the tab "
                            + "headers and the @include of each tab's body) or one of its tab files, then try again."
                            + (file.isEmpty() ? "" : " " + file + " has no tabs and no page includes it.")
                            + " [How it works](jrbrain:help:duplicatetab)"));
                    return;
                }
                net.microrepair.jrnetbeansaibrain.core.expert.TabDuplicator d =
                        new net.microrepair.jrnetbeansaibrain.core.expert.TabDuplicator(p, page);
                final net.microrepair.jrnetbeansaibrain.core.expert.TabDuplicator.Plan[] plan = {null};
                javax.swing.SwingUtilities.invokeAndWait(() -> plan[0] = DuplicateTabDialog.show(d, page));
                if (plan[0] == null) {
                    ui(() -> status.setText("Duplicate a tab: cancelled."));
                    return;
                }
                List<net.microrepair.jrnetbeansaibrain.core.expert.Change> changes = d.generate(plan[0]);
                String msg = "**Laravel expert** - new tab **" + plan[0].title + "**, a copy of **" + plan[0].source.label
                        + "** in `" + page + "` (no AI needed):\n\n"
                        + net.microrepair.jrnetbeansaibrain.core.expert.TabDuplicator.describe(plan[0])
                        + "\nThe new code is between BEGIN and END comments. " + changes.size()
                        + " files; each one is shown for you to accept:";
                ui(() -> {
                    entries.add(new Entry(Entry.Kind.USER, "Duplicate the tab \"" + plan[0].source.label + "\" as \""
                            + plan[0].title + "\""));
                    entries.add(new Entry(Entry.Kind.ASSISTANT, msg));
                    dirty = true;
                });
                OfflineHelper helper = new OfflineHelper(a.tools());
                List<OfflineHelper.Proposal> list = new ArrayList<>();
                for (net.microrepair.jrnetbeansaibrain.core.expert.Change c : changes) {
                    OfflineHelper.Proposal x = new OfflineHelper.Proposal();
                    x.path = a.tools().workspace().resolve(c.path);
                    x.before = c.before;
                    x.after = c.after;
                    x.create = c.create;
                    x.why = "Duplicate a tab: " + c.why + ".";
                    list.add(x);
                }
                List<String> done;
                a.tools().journal().begin();
                try {
                    done = helper.apply(list, ApprovalDialog::ask);
                } finally {
                    ChangeJournal.Turn t = a.tools().journal().end();
                    ui(() -> {
                        if (current == runFor) {
                            addTurn(t);
                        }
                    });
                }
                a.history().add(Json.obj("role", "user", "content", "Duplicate the tab \"" + plan[0].source.label
                        + "\" of " + page + " as \"" + plan[0].title + "\"."));
                a.history().add(Json.obj("role", "assistant", "content", msg + (done.isEmpty() ? ""
                        : "\n\n(The developer accepted: " + String.join(", ", done) + ".)")));
                final List<String> accepted = done;
                final List<String> notes = new ArrayList<>(plan[0].notes);
                if (accepted.size() < list.size()) {
                    notes.add((list.size() - accepted.size()) + " of the " + list.size() + " files were not accepted; "
                            + "the others may need them.");
                }
                ui(() -> {
                    notes.forEach(this::addNotice);
                    status.setText("Duplicate a tab · " + accepted.size() + " file" + (accepted.size() == 1 ? "" : "s")
                            + " changed · no AI");
                    if (current == runFor) {
                        saveChat();
                    }
                });
            } catch (Exception ex) {
                ui(() -> addError("Duplicate a tab: " + ex.getMessage()));
            } finally {
                ui(() -> {
                    if (current == runFor) {
                        setBusy(false);
                    }
                });
            }
        });
    }

    /**
     * The Laravel experts (core.expert) try the request: CRUD, new fields, review, automatic fixes, versions. True
     * when they answered; their changes are offered one by one and form one turn that Undo takes back. They ask the AI
     * (0.11.0: the provider chosen in the "AI:" list, or the offline model while working offline) only for the fields
     * of an entity the request does not list ({@code allowAi}).
     */
    private boolean runExpert(Agent a, Choice runFor, String question, String file, boolean edit, boolean inHistory,
            boolean allowAi) {
        return runExpert(a, runFor, question, file, edit, inHistory, allowAi, null);
    }

    /** @param onlyKinds when given, only results of these kinds that change files are used (else false, nothing shown) */
    private boolean runExpert(Agent a, Choice runFor, String question, String file, boolean edit, boolean inHistory,
            boolean allowAi, java.util.Set<String> onlyKinds) {
        if (runFor == null || runFor.root == null) {
            return false;
        }
        final String aiName = laravelAiName();
        net.microrepair.jrnetbeansaibrain.core.expert.LaravelExpert.Ai ai = !allowAi ? null
                : laravelAi("Laravel expert", runFor.root);
        long t0 = System.currentTimeMillis();
        try {
            Path root = runFor.root;
            String rel = file == null || file.isEmpty() ? "" : relTo(root, file);
            net.microrepair.jrnetbeansaibrain.core.expert.LaravelExpert ex =
                    new net.microrepair.jrnetbeansaibrain.core.expert.LaravelExpert(root, info, ai).withDatabase(
                            net.microrepair.jrnetbeansaibrain.core.expert.DbSchema.cached(root, "", LaravelEditor.schemaCache()));
            ui(() -> status.setText("Laravel expert: reading the project ..."));
            net.microrepair.jrnetbeansaibrain.core.expert.LaravelExpert.Result res = ex.handle(question, rel);
            if (res == null || onlyKinds != null && (!onlyKinds.contains(res.kind) || res.changes.isEmpty())) {
                return false;
            }
            ui(() -> {
                entries.add(new Entry(Entry.Kind.ASSISTANT, res.message));
                dirty = true;
            });
            List<String> notes = new ArrayList<>(res.notes);
            List<String> done = new ArrayList<>();
            if (!res.changes.isEmpty() && !edit) {
                notes.add(0, "Ask mode: nothing was changed. Choose Agent (or Laravel task) mode and ask again to get "
                        + "these " + res.changes.size() + " files as changes you accept one by one.");
            } else if (!res.changes.isEmpty()) {
                OfflineHelper helper = new OfflineHelper(a.tools());
                List<OfflineHelper.Proposal> list = new ArrayList<>();
                for (net.microrepair.jrnetbeansaibrain.core.expert.Change c : res.changes) {
                    OfflineHelper.Proposal x = new OfflineHelper.Proposal();
                    x.path = a.tools().workspace().resolve(c.path);
                    x.before = c.before;
                    x.after = c.after;
                    x.create = c.create;
                    x.why = "Laravel expert: " + c.why + ".";
                    list.add(x);
                }
                a.tools().journal().begin();
                try {
                    done = helper.apply(list, ApprovalDialog::ask);
                    if (done.size() < list.size()) {
                        notes.add((list.size() - done.size()) + " of the " + list.size() + " files were not accepted"
                                + " (the others may need them).");
                    }
                } finally {
                    ChangeJournal.Turn t = a.tools().journal().end();
                    ui(() -> {
                        if (current == runFor) {
                            addTurn(t);
                        }
                    });
                }
            }
            if (!inHistory) {
                a.history().add(Json.obj("role", "user", "content", question));
            }
            a.history().add(Json.obj("role", "assistant", "content", res.message + (done.isEmpty() ? ""
                    : "\n\n(The developer accepted: " + String.join(", ", done) + ".)")));
            final List<String> accepted = done;
            final long ms = System.currentTimeMillis() - t0;
            lastChanged = new ArrayList<>(accepted);
            ui(() -> {
                notes.forEach(this::addNotice);
                if (accepted.stream().anyMatch(x -> x.startsWith("database/migrations/"))
                        || res.migration && res.changes.isEmpty()) {
                    entries.add(new Entry(Entry.Kind.ACTION, "taskmigrate"));
                }
                if (res.tests && !accepted.isEmpty()) {
                    entries.add(new Entry(Entry.Kind.ACTION, "experttests"));
                }
                status.setText("Laravel expert · " + (accepted.isEmpty() ? "no files changed" : accepted.size()
                        + " file" + (accepted.size() == 1 ? "" : "s") + " changed") + (res.usedAi ? " · asked "
                        + aiName : " · no AI") + " · " + String.format(Locale.ROOT, "%.1f s", ms / 1000.0));
                dirty = true;
                if (current == runFor) {
                    saveChat();
                }
            });
            return true;
        } catch (IOException | Workspace.ToolError | RuntimeException ex) {
            ui(() -> addError("Laravel expert: " + ex.getMessage()));
            return true;
        }
    }

    // ---------------------------------------------------------------- 0.11.0: the AI of the Laravel tools

    /** Where the Laravel tools' questions go now: the chosen provider, or the offline model while working offline. */
    String laravelAiName() {
        return offline ? Settings.offlineModel() + " (offline)" : Settings.describe(Settings.provider());
    }

    /**
     * 0.11.0: the AI that helps the Laravel tools (the experts' field suggestions, the Visual Builder's words): the
     * provider chosen in the chat's "AI:" list, or the offline model while working offline. Null when the AI features
     * are off. Each question opens the client (a built-in offline model is released after the answer); with the
     * privacy filter on, what is sent is scrubbed and the answer restored. Not for the UI thread.
     */
    private net.microrepair.jrnetbeansaibrain.core.expert.LaravelExpert.Ai laravelAi(String what, Path root) {
        if (!Settings.aiEnabled()) {
            return null;
        }
        return msgs -> {
            boolean local = offline;
            String name = laravelAiName();
            ui(() -> status.setText(what + ": asking " + name + " ..."));
            Provider p = Settings.provider();
            ChatClient c = local ? openOffline(8192, 2000) : Settings.client(p);
            if (c == null) {
                throw new IOException(local ? "the offline model " + Settings.offlineModel() + " does not answer"
                        : "no AI provider is set up (Tools > AI Brain > AI Providers)");
            }
            boolean acquired = local && Settings.offlineBuiltin();
            formClient = c;
            try {
                net.microrepair.jrnetbeansaibrain.core.PrivacyGuard.Vault vault = !local && Settings.privacyOn(p, c)
                        ? new net.microrepair.jrnetbeansaibrain.core.PrivacyGuard.Vault() : null;
                List<Map<String, Object>> sent = msgs;
                if (vault != null) {
                    List<String> words = Settings.privateWords(root);
                    sent = new ArrayList<>();
                    for (Map<String, Object> m : msgs) {
                        Map<String, Object> x = new java.util.LinkedHashMap<>(m);
                        if (x.get("content") instanceof String s) {
                            x.put("content", net.microrepair.jrnetbeansaibrain.core.PrivacyGuard.scrub(s, vault, words).text);
                        }
                        sent.add(x);
                    }
                }
                String answer = c.chat(sent, null, new ChatClient.Stream() {
                }).content.toString();
                return vault == null ? answer : net.microrepair.jrnetbeansaibrain.core.PrivacyGuard.restore(answer, vault);
            } finally {
                formClient = null;
                if (acquired) {
                    Settings.runner().release();
                }
            }
        };
    }

    /** One question to the local model; its changes are always asked one by one and can be undone. */
    private void runOffline(Agent a, OfflineHelper.Request r, Choice runFor, boolean inHistory) {
        boolean builtin = Settings.offlineBuiltin();
        boolean acquired = false;
        final String model = Settings.offlineModel();
        loopStop = false;
        final Entry[] cur = {null};
        StringBuilder answer = new StringBuilder();
        try {
            if (runExpert(a, runFor, r.question, r.file, r.edit, inHistory, true)) {
                return; // the Laravel experts did it, without the model (or with one short question to it)
            }
            OfflineHelper helper = new OfflineHelper(a.tools());
            OfflineHelper.Prepared p = helper.prepare(r);
            // a long file given whole (answered with SEARCH/REPLACE blocks) needs the larger context
            final ChatClient client = p.bigContext() ? openOffline(16384, 3000) : openOffline();
            if (client == null) {
                // no local model: the knowledge cards of the project's Laravel version may still answer
                net.microrepair.jrnetbeansaibrain.core.expert.LaravelExpert.Result k = runFor == null || runFor.root == null
                        ? null : new net.microrepair.jrnetbeansaibrain.core.expert.LaravelExpert(runFor.root, info, null)
                                .knowledgeAnswer(r.question);
                if (k != null) {
                    ui(() -> {
                        entries.add(new Entry(Entry.Kind.ASSISTANT, k.message));
                        dirty = true;
                    });
                }
                return;
            }
            acquired = builtin;
            ui(() -> {
                addNotice("OFFLINE · " + client.model() + (p.files.isEmpty() ? "" : " was given: "
                        + String.join(", ", p.files)) + (p.note.isEmpty() ? "" : ". " + p.note));
                status.setText("OFFLINE: " + client.model() + " is reading the code; the first words can take a minute "
                        + "or more ...");
            });
            ChatClient.Stream stream = new ChatClient.Stream() {
                @Override
                public void content(String t) {
                    answer.append(t);
                    ui(() -> {
                        if (cur[0] == null) {
                            cur[0] = new Entry(Entry.Kind.ASSISTANT, "");
                            entries.add(cur[0]);
                            status.setText("OFFLINE: " + client.model() + " is writing ...");
                        }
                        cur[0].text.append(t);
                        dirty = true;
                    });
                }

                @Override
                public void retrying(String why, int attempt) {
                    answer.setLength(0);
                    ui(() -> {
                        if (cur[0] != null) {
                            entries.remove(cur[0]);
                            cur[0] = null;
                        }
                        addNotice(model + ": " + why + " Trying again (" + attempt + "/3) ...");
                    });
                }
            };
            ChatClient.Reply first = client.chat(p.messages, null, stream);
            ChatClient.Reply second = null;
            String described = "";
            if (r.edit && !"length".equals(first.doneReason) && OfflineHelper.onlyDescribed(answer.toString())) {
                // small models often explain the change instead of writing it: ask once more for the code
                described = answer.toString();
                List<Map<String, Object>> more = new ArrayList<>(p.messages);
                more.add(Json.obj("role", "assistant", "content", described));
                more.add(Json.obj("role", "user", "content", p.bigContext()
                        ? "Now do it: write the SEARCH/REPLACE blocks of the change, as the rules say. If nothing needs "
                        + "to change, answer only: NO CHANGE" : OfflineHelper.writeItNow()));
                answer.setLength(0);
                ui(() -> {
                    cur[0] = null;
                    addNotice("The offline model only described the change; asking it to write the code ...");
                    status.setText("OFFLINE: " + client.model() + " is writing the code ...");
                });
                second = client.chat(more, null, stream);
            }
            String bad = second != null || "length".equals(first.doneReason) ? null
                    : OfflineHelper.searchProblem(p, answer.toString());
            if (r.edit && bad != null) {
                // the SEARCH lines of a long file were not copied exactly: show the problem and ask once more
                List<Map<String, Object>> more = new ArrayList<>(p.messages);
                more.add(Json.obj("role", "assistant", "content", answer.toString()));
                more.add(Json.obj("role", "user", "content", OfflineHelper.fixSearch(bad)));
                answer.setLength(0);
                ui(() -> {
                    cur[0] = null;
                    addNotice("The offline model's SEARCH lines did not match the file; asking it to copy them again ...");
                    status.setText("OFFLINE: " + client.model() + " is writing the change again ...");
                });
                second = client.chat(more, null, stream);
            }
            final ChatClient.Reply reply = second == null ? first : second;
            final long millis = first.millis + (second == null ? 0 : second.millis);
            boolean cut = "length".equals(reply.doneReason);
            List<String> notes = new ArrayList<>();
            List<String> done = new ArrayList<>();
            if (cut) {
                notes.add("The answer was cut because it reached the length limit of the offline model. Select a smaller "
                        + "part of the code.");
            } else if (answer.toString().isBlank()) {
                notes.add("The offline model gave no answer. Ask again in other words.");
            }
            if (r.edit && !cut && OfflineHelper.onlyDescribed(answer.toString())) {
                notes.add("The offline model did not write the code of the change, so nothing was changed. Open the file "
                        + "to change, put the cursor in the function (or select the code) and ask again, one change at a "
                        + "time.");
            }
            if (!r.edit && OfflineHelper.asksForChange(r.question)) {
                notes.add("Ask mode: the offline model only answers. Choose Agent to get the change as a diff you can "
                        + "accept.");
            }
            if (r.edit && !cut) {
                List<OfflineHelper.Proposal> list = helper.proposals(p, answer.toString(), notes);
                if (!list.isEmpty()) {
                    a.tools().journal().begin();
                    try {
                        done = helper.apply(list, ApprovalDialog::ask);
                        if (done.size() < list.size()) {
                            notes.add((list.size() - done.size()) + " proposed change" + (list.size() - done.size() == 1
                                    ? " was" : "s were") + " not accepted.");
                        }
                    } finally {
                        ChangeJournal.Turn t = a.tools().journal().end();
                        ui(() -> {
                            if (current == runFor) {
                                addTurn(t);
                            }
                        });
                    }
                }
            }
            if (!inHistory) {
                a.history().add(Json.obj("role", "user", "content", r.question));
            }
            // the label is not part of the answer: the online AI would copy it into its own answers
            a.history().add(Json.obj("role", "assistant", "content", described.isEmpty() ? answer.toString()
                    : described + "\n\n" + answer));
            offlineNote = "(Note from the IDE: while there was no connection, a small offline model answered before this. "
                    + "Its answers may be wrong; check them." + (done.isEmpty() ? "" : " It changed "
                    + String.join(", ", done) + ".") + ")";
            final String time = String.format(Locale.ROOT, "%.0f s", millis / 1000.0);
            ui(() -> {
                notes.forEach(this::addNotice);
                status.setText("OFFLINE · " + client.model() + " · " + k(reply.promptTokens) + " in / "
                        + k(reply.outputTokens) + " out · " + time);
                if (current == runFor) {
                    saveChat();
                }
            });
        } catch (ChatClient.CancelledException ex) {
            ui(() -> {
                addNotice("Stopped.");
                status.setText("Stopped.");
            });
        } catch (ChatClient.UnreachableException ex) {
            ui(() -> {
                addError(builtin ? "The built-in runner stopped. Ask again to start it. " + ex.getMessage()
                        : "Ollama does not answer at " + Settings.offlineUrl() + ". Start Ollama and ask again, or choose the "
                        + "built-in runner, which needs no Ollama, in [the settings](jrbrain:options).");
                status.setText("OFFLINE: no answer.");
            });
        } catch (IOException | Workspace.ToolError | RuntimeException ex) {
            ui(() -> {
                addError("Offline model: " + ex.getMessage());
                status.setText("Error.");
            });
        } finally {
            formClient = null;
            if (acquired) {
                Settings.runner().release();
            }
            ui(() -> {
                if (current == runFor) {
                    setBusy(false);
                }
            });
        }
    }

    /** The provider failed: continue offline (automatic) or offer it. Returns true when the question was answered. */
    private void outage(Agent a, OfflineHelper.Request r, Choice runFor, IOException ex) {
        boolean noConnection = ex instanceof ChatClient.UnreachableException;
        if (Settings.offlineMode().equals(Settings.OFFLINE_AUTO)) {
            offline = true;
            offlineProbe = noConnection;
            ui(() -> {
                addNotice(Settings.describe(Settings.provider()) + " is not available (" + ex.getMessage() + ") Working "
                        + "OFFLINE with " + Settings.offlineModel() + "; check its answers." + (noConnection ? " The "
                        + "provider is used again when the connection is back." : " Clear \"Work offline\" to try the "
                        + "provider again."));
                updateTools();
                updatePrivacyLabel();
            });
            runOffline(a, r, runFor, true);
        } else {
            ui(() -> {
                if (current == runFor) {
                    pendingOffline = r;
                    Entry e = new Entry(Entry.Kind.ACTION, "offline");
                    e.detail = Settings.offlineModel() + " on this PC answers this question; nothing goes to the internet";
                    entries.add(e);
                    dirty = true;
                }
            });
        }
    }

    // ---------------------------------------------------------------- last Laravel error

    /** Read the newest error of storage/logs, show it, and let the AI fix it. */
    public void fixLastError() {
        if (busy) {
            status.setText("The AI is still working; try again when it is done.");
            return;
        }
        if (current == null || current.root == null) {
            addError("Choose the Laravel project first (the list at the top).");
            return;
        }
        LaravelLog.Entry e;
        try {
            e = LaravelLog.lastError(current.root);
        } catch (IOException | RuntimeException ex) {
            addError("Could not read the Laravel log: " + ex.getMessage());
            return;
        }
        if (e == null) {
            addNotice("There is no error in storage/logs/laravel*.log of " + current.name + ".");
            return;
        }
        // an error the expert knows is fixed without an AI (and without sending it anywhere)
        try {
            if (new net.microrepair.jrnetbeansaibrain.core.expert.ErrorFixer(
                    net.microrepair.jrnetbeansaibrain.core.expert.LaravelProfile.of(current.root, info)).fix(e.message, e.frames) != null) {
                quick("/expert fix the last error", WorkMode.AGENT);
                return;
            }
        } catch (RuntimeException ignored) {
            // the AI tries it
        }
        if (!Settings.aiEnabled()) {
            addNotice("The newest error in " + e.file + " (" + e.time + "):\n\n" + e.describe() + "\n\nThe Laravel expert "
                    + "has no automatic fix for it, and the AI features are off. [Turn the AI on](jrbrain:options)");
            return;
        }
        JTextArea area = new JTextArea(e.describe(), 16, 90);
        area.setLineWrap(true);
        area.setCaretPosition(0);
        JPanel p = new JPanel(new BorderLayout(0, 6));
        p.setBorder(BorderFactory.createEmptyBorder(8, 8, 4, 8));
        p.add(new JLabel("<html>The newest error in " + Markdown.esc(e.file) + " (" + Markdown.esc(e.time) + "). Data values "
                + "were taken out; remove anything else that should not be sent.<br>OK sends it to "
                + Markdown.esc(offline ? Settings.offlineModel() + " (offline)" : Settings.describe(Settings.provider()))
                + ", which looks for the cause and fixes it.</html>"), BorderLayout.NORTH);
        p.add(new JScrollPane(area), BorderLayout.CENTER);
        org.openide.DialogDescriptor dd = new org.openide.DialogDescriptor(p, "Fix the last Laravel error");
        if (DialogDisplayer.getDefault().notify(dd) != org.openide.DialogDescriptor.OK_OPTION || area.getText().isBlank()) {
            return;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(.+?\\.php)(?::(\\d+))?").matcher(
                e.frames.isEmpty() ? "" : e.frames.get(0));
        if (m.find() && !m.group(1).contains("vendor/")) {
            errorFile = m.group(1);
            errorLine = m.group(2) == null ? 1 : Integer.parseInt(m.group(2));
        }
        pendingSelection = "";
        pendingSelectionFile = "";
        setWorkMode(WorkMode.AGENT);
        input.setText("Fix this error of my Laravel application. [value] marks a data value that was taken out.\n\n```\n"
                + area.getText().strip().replace("```", "'''") + "\n```\n\nRead the files it names, find the cause, explain "
                + "it in one or two sentences, fix it, and check the fix (php -l, a test or a quick command).");
        send();
    }

    // ---------------------------------------------------------------- tests

    /** Run the project's tests; when some fail, offer to fix them. */
    public void runTests() {
        if (busy) {
            status.setText("The AI is still working; try again when it is done.");
            return;
        }
        if (current == null || current.root == null) {
            addError("Choose a project first (the list at the top).");
            return;
        }
        if (TestRunner.command(current.root).isEmpty()) {
            addError("This project has no Pest or PHPUnit in vendor/bin. Run composer install first.");
            return;
        }
        String risk = TestRunner.databaseRisk(current.root);
        if (!risk.isEmpty() && !risk.equals(acceptedRisk)) {
            JButton run = new JButton("Run the tests anyway");
            JButton cancel = new JButton("Cancel");
            JTextArea t = new JTextArea(risk, 5, 60);
            t.setEditable(false);
            t.setLineWrap(true);
            t.setWrapStyleWord(true);
            org.openide.DialogDescriptor dd = new org.openide.DialogDescriptor(new JScrollPane(t),
                    "The tests can erase your database", true, new Object[] {run, cancel}, cancel,
                    org.openide.DialogDescriptor.DEFAULT_ALIGN, null, null);
            if (DialogDisplayer.getDefault().notify(dd) != run) {
                addNotice("The tests were not run. " + risk);
                return;
            }
            acceptedRisk = risk;
        }
        entries.removeIf(e -> e.kind == Entry.Kind.ACTION && "fixtests".equals(e.text.toString()));
        entries.add(new Entry(Entry.Kind.USER, "Run the tests"));
        loopStop = false;
        setBusy(true);
        dirty = true;
        final Choice c = current;
        RP.post(() -> {
            try {
                TestRunner.Report r = testStep(c);
                ui(() -> afterTests(r, c));
            } finally {
                ui(() -> {
                    if (current == c) {
                        setBusy(false);
                    }
                });
            }
        });
    }

    /** The files the last expert answer changed (for running only the tests that use them). */
    private volatile List<String> lastChanged = List.of();
    /** The next test run runs every test (the "run all the tests" link). */
    private volatile boolean allTestsNext;

    /** Worker thread: one test run as a step in the chat; null when it could not start. */
    private TestRunner.Report testStep(Choice c) {
        List<String> only = null;
        if (!allTestsNext && !lastChanged.isEmpty()) {
            only = TestRunner.affected(c.root, lastChanged);
        }
        allTestsNext = false;
        final List<String> files = only == null || only.isEmpty() ? null : only;
        Entry step = formStep(files == null ? "Run the tests" : "Run the " + files.size() + " test file"
                + (files.size() == 1 ? "" : "s") + " that use the changed files");
        CommandRunner runner = new CommandRunner();
        testRunner = runner;
        try {
            TestRunner.Report r = TestRunner.run(c.root, runner, 1200, line -> ui(() -> {
                step.live = line;
                dirty = true;
            }), files);
            if (files != null) {
                ui(() -> addNotice("Only the tests that use the changed files ran (" + String.join(", ", files)
                        + "). [Run all the tests](jrbrain:alltests)"));
            }
            endStep(step, r.passed(), r.summary() + "\n\n" + r.output.strip() + "\n(" + r.summary() + String.format(
                    Locale.ROOT, ", %.1f s)", r.seconds));
            return r;
        } catch (IOException | RuntimeException ex) {
            endStep(step, false, String.valueOf(ex.getMessage()));
            return null;
        } finally {
            testRunner = null;
        }
    }

    private void afterTests(TestRunner.Report r, Choice c) {
        if (r == null || current != c) {
            return;
        }
        lastTests = r;
        status.setText("Tests: " + r.summary() + ".");
        if (r.stopped) {
            addNotice("Stopped.");
        } else if (r.passed()) {
            addNotice(r.tests == 0 ? "The project has no tests yet. Right-click in a class > AI Brain > Write Tests."
                    : "All tests pass (" + r.summary() + ").");
        } else {
            StringBuilder b = new StringBuilder(r.summary()).append('.');
            for (int k = 0; k < Math.min(8, r.failures.size()); k++) {
                b.append(k == 0 ? " " : "; ").append(r.failures.get(k).test);
            }
            if (r.failures.size() > 8) {
                b.append("; ...");
            }
            addNotice(b.toString());
            if (!Settings.aiEnabled()) {
                dirty = true;
                return;
            }
            Entry e = new Entry(Entry.Kind.ACTION, "fixtests");
            e.detail = "the AI fixes the code and the tests run again, up to " + MAX_ROUNDS + " times";
            entries.add(e);
        }
        dirty = true;
    }

    private static final int MAX_ROUNDS = 5;

    /** Fix, run the tests, and repeat until they pass, nothing improves, or the developer stops it. */
    private void fixTests() {
        if (busy || current == null || lastTests == null || lastTests.passed()) {
            return;
        }
        if (offline) {
            addNotice("Fixing the tests in a loop needs the online AI. Offline, open the code that fails, put the cursor in "
                    + "the function, and ask about one failure.");
            return;
        }
        Agent a;
        try {
            setWorkMode(WorkMode.AGENT);
            a = agent();
        } catch (IOException ex) {
            addError(ex.getMessage() + " [AI providers](jrbrain:providers)");
            return;
        }
        entries.removeIf(e -> e.kind == Entry.Kind.ACTION && "fixtests".equals(e.text.toString()));
        entries.add(new Entry(Entry.Kind.USER, "Fix the failing tests"));
        if (chatId == null) {
            chatId = ChatStore.newId();
        }
        chatQuestions++;
        a.setMaxSteps(Settings.maxSteps());
        loopStop = false;
        looping = true;
        setBusy(true);
        dirty = true;
        final Choice c = current;
        final TestRunner.Report first = lastTests;
        final String risk = acceptedRisk;
        RP.post(() -> {
            TestRunner.Report rep = first;
            String why = "";
            try {
                for (int round = 1; round <= MAX_ROUNDS; round++) {
                    final int n = round;
                    ui(() -> addNotice("Round " + n + " of " + MAX_ROUNDS + "."));
                    String before = rep.signature();
                    Agent.Stats st = run(a, testMessage(rep, round), c, WorkMode.AGENT, null);
                    if (st == null || loopStop || current != c) {
                        return;
                    }
                    if (st.changes == null || st.changes.isEmpty()) {
                        why = "The AI changed nothing in this round, so the loop stopped.";
                        break;
                    }
                    String now = TestRunner.databaseRisk(c.root);
                    if (!now.isEmpty() && !now.equals(risk)) {
                        why = "The tests were not run again. " + now;
                        break;
                    }
                    TestRunner.Report next = testStep(c);
                    if (next == null || next.stopped || loopStop) {
                        return;
                    }
                    rep = next;
                    if (rep.passed()) {
                        break;
                    }
                    if (rep.signature().equals(before)) {
                        why = "The same tests fail in the same way after the fix, so the loop stopped. Look at the changes, "
                                + "undo them if they do not help, or tell the AI more about what the code should do.";
                        break;
                    }
                    if (round == MAX_ROUNDS) {
                        why = "Stopped after " + MAX_ROUNDS + " rounds.";
                    }
                }
                final TestRunner.Report last = rep;
                final String reason = why;
                ui(() -> {
                    if (!reason.isEmpty()) {
                        addNotice(reason);
                    }
                    afterTests(last, c);
                });
            } finally {
                looping = false;
                ui(() -> {
                    if (current == c) {
                        setBusy(false);
                    }
                });
            }
        });
    }

    private static String testMessage(TestRunner.Report r, int round) {
        return (round == 1 ? "The project's tests were run and " : "The tests were run again after your changes and ")
                + (r.broken.isEmpty() ? r.failures.size() + " of " + r.tests + " fail" : "could not finish")
                + ":\n\n```\n" + r.describe(9000).replace("```", "'''") + "\n```\n\nFind the cause in the code and fix it. "
                + "The tests describe what the code should do: do not delete, skip or weaken a test to make it pass. Change "
                + "a test only when it is clearly wrong, and say why. Do not run the whole test suite; the IDE runs it after "
                + "your answer. Finish with one or two sentences on the cause and the fix.";
    }

    /** Start a turn with a message written by the plugin (shown short, sent in full). */
    private void startTurn(String shown, String message, int maxSteps) {
        if (offline) {
            addNotice("This needs the online AI: it has many steps and runs commands. Clear \"Work offline\" when you have "
                    + "a connection, and ask again.");
            return;
        }
        Agent a;
        try {
            a = agent();
        } catch (IOException ex) {
            addError(ex.getMessage() + " [AI providers](jrbrain:providers)");
            return;
        }
        a.setMaxSteps(maxSteps);
        entries.add(new Entry(Entry.Kind.NOTICE, shown));
        setBusy(true);
        status.setText("Asking " + who(a) + " ...");
        dirty = true;
        final Choice runFor = current;
        final WorkMode w = work;
        RP.post(() -> run(a, message, runFor, w, null));
    }

    private static String who(Agent a) {
        ChatClient c = a.client();
        String n = c.providerName();
        return n.isEmpty() || n.equals(c.model()) ? c.model() : c.model().equals("Copilot app") ? n : n + " " + c.model();
    }

    /** Plan mode answered: carry the plan out in Agent mode. */
    private void executePlan() {
        if (busy || current == null) {
            return;
        }
        entries.removeIf(e -> e.kind == Entry.Kind.ACTION && "execplan".equals(e.text.toString()));
        setWorkMode(WorkMode.AGENT);
        startTurn("Carry out the plan (Agent mode).", "The plan above is approved. Now do the work: carry it out step "
                + "by step with the tools, keep the plan checklist up to date, then verify (tests or a quick command) "
                + "and give a short summary of what you changed.", Math.max(Settings.maxSteps(), 80));
    }

    private static String relTo(Path root, String file) {
        try {
            Path p = Path.of(file).toAbsolutePath();
            return p.startsWith(root) ? root.relativize(p).toString().replace('\\', '/') : file;
        } catch (RuntimeException ex) {
            return file;
        }
    }

    /** The chat's client while the AI features are off: the experts use the agent's tools, nothing asks a model. */
    private static ChatClient aiOffClient() {
        return new net.microrepair.jrnetbeansaibrain.core.AiOffClient(Settings.AI_OFF);
    }

    private Agent agent() throws IOException {
        if (agent != null) {
            if (pendingProvider && !offline) {
                agent.setClient(Settings.aiEnabled() ? Settings.client() : aiOffClient());
                clientProvider = Settings.provider();
                pendingProvider = false;
            }
            return agent;
        }
        // offline without a chat yet: the provider's client (and its key) is needed only when back online
        pendingProvider = offline || !Settings.aiEnabled();
        Workspace ws = new Workspace(current.root);
        ChatClient client = !Settings.aiEnabled() ? aiOffClient() : offline ? Settings.offlineClient() : Settings.client();
        clientProvider = Settings.provider();
        final Choice c = current;
        java.util.function.Supplier<ProjectInfo> pi = () -> {
            ProjectInfo i = info;
            return i != null ? i : ProjectInfo.detect(c.root, c.nbType);
        };
        Gate g = new Gate(work.effective((Gate.Mode) modeBox.getSelectedItem()), ApprovalDialog::ask);
        gate = g;
        Tools tools = new Tools(ws, pi, () -> {
            EditorBridge.State s = EditorBridge.state();
            if (s != null && s.file() != null) {
                s.file = relTo(ws.root(), s.file());
            }
            return s;
        }, new NbIde(), g);
        String os = System.getProperty("os.name") + " " + System.getProperty("os.version");
        tools.setJournal(new ChangeJournal(ws.root(), Settings::gitCheckpoint));
        agent = new Agent(client, tools, () -> Prompt.system(ws.root(), pi.get(), os, g.mode(), work),
                Settings.maxSteps());
        sentContext.clear();
        final Path root = ws.root();
        final Agent made = agent;
        agent.setPrivacy(() -> {
            Provider p = clientProvider;
            return Settings.privacyOn(p == null ? Settings.provider() : p, made.client());
        }, () -> Settings.privateWords(root));
        if (pendingHistory != null) {
            agent.history().addAll(pendingHistory);
            pendingHistory = null;
        }
        return agent;
    }

    /**
     * One message to the agent (worker thread).
     *
     * @param off the same question for the offline model, or null when it cannot be used for it
     * @return the totals, or null when it was stopped or failed
     */
    private Agent.Stats run(Agent a, String msg, Choice runFor, WorkMode mode, OfflineHelper.Request off) {
        final Entry[] cur = {null};
        final long[] thinkStart = {0};
        Agent.Listener l = new Agent.Listener() {
            @Override
            public void stepStart(int step) {
                ui(() -> {
                    cur[0] = null;
                    status.setText("Step " + step + " · " + who(a) + " is working (" + mode.label + " mode) ...");
                });
            }

            private Entry assistant() {
                if (cur[0] == null) {
                    cur[0] = new Entry(Entry.Kind.ASSISTANT, "");
                    entries.add(cur[0]);
                }
                return cur[0];
            }

            @Override
            public void thinking(String t) {
                ui(() -> {
                    if (thinkStart[0] == 0) {
                        thinkStart[0] = System.currentTimeMillis();
                    }
                    assistant().thinking.append(t);
                    dirty = true;
                });
            }

            @Override
            public void content(String t) {
                ui(() -> {
                    assistant().text.append(t);
                    dirty = true;
                });
            }

            @Override
            public void retrying(String why, int attempt) {
                ui(() -> {
                    if (cur[0] != null) {
                        entries.remove(cur[0]);
                        cur[0] = null;
                    }
                    addNotice("Connection problem (" + why + "). Trying again (" + attempt + "/3) ...");
                });
            }

            @Override
            public void toolStart(String name, String label) {
                ui(() -> {
                    cur[0] = null;
                    Entry e = new Entry(Entry.Kind.TOOL, "");
                    e.label = label;
                    entries.add(e);
                    dirty = true;
                });
            }

            @Override
            public void toolEnd(String name, boolean ok, String result) {
                String diff = a.tools().takeLastDiff();
                ui(() -> {
                    for (int k = entries.size() - 1; k >= 0; k--) {
                        Entry e = entries.get(k);
                        if (e.kind == Entry.Kind.TOOL && e.ok == null) {
                            e.ok = ok;
                            e.detail = diff == null ? result : result + "\n\n" + diff;
                            e.live = "";
                            break;
                        }
                    }
                    dirty = true;
                });
            }

            @Override
            public void toolProgress(String line) {
                ui(() -> {
                    for (int k = entries.size() - 1; k >= 0; k--) {
                        Entry e = entries.get(k);
                        if (e.kind == Entry.Kind.TOOL && e.ok == null) {
                            e.live = line;
                            dirty = true;
                            break;
                        }
                    }
                });
            }

            @Override
            public void plan(String steps) {
                ui(() -> {
                    cur[0] = null;
                    Entry pe = null;
                    for (int k = entries.size() - 1; k >= 0; k--) {
                        if (entries.get(k).kind == Entry.Kind.USER) {
                            break;
                        }
                        if (entries.get(k).kind == Entry.Kind.PLAN) {
                            pe = entries.get(k);
                            break;
                        }
                    }
                    if (pe != null) {
                        entries.remove(pe);
                    }
                    entries.add(new Entry(Entry.Kind.PLAN, steps));
                    dirty = true;
                });
            }

            @Override
            public void notice(String text) {
                ui(() -> addNotice(text));
            }

            @Override
            public void progress(String text) {
                ui(() -> status.setText(text));
            }
        };
        try {
            String note = offlineNote;
            offlineNote = null;
            Agent.Stats st = a.send(note == null ? msg : msg + "\n\n" + note, l);
            ui(() -> afterMessage(st, runFor));
            if (mode == WorkMode.PLAN) {
                ui(() -> {
                    if (current == runFor) {
                        entries.add(new Entry(Entry.Kind.ACTION, "execplan"));
                        dirty = true;
                    }
                });
            }
            ui(() -> status.setText(String.format(Locale.ROOT, "%s · %d step%s · %d tool call%s · %s in / %s out · %.1f s%s",
                    who(a), st.steps, st.steps == 1 ? "" : "s", st.toolCalls, st.toolCalls == 1 ? "" : "s",
                    k(st.promptTokens), k(st.outputTokens), st.millis / 1000.0, st.stepLimit ? " · step limit" : "")));
            return st;
        } catch (ChatClient.CancelledException ex) {
            ui(() -> {
                addNotice("Stopped.");
                status.setText("Stopped.");
                afterMessage(null, runFor);
            });
        } catch (IOException ex) {
            ui(() -> {
                addError(ex.getMessage() + (ex instanceof ChatClient.ApiException
                        && ((ChatClient.ApiException) ex).status / 100 == 4 ? " [AI providers](jrbrain:providers)" : ""));
                status.setText("Error.");
                afterMessage(null, runFor);
            });
            if (off != null && Settings.offlineEnabled() && ChatClient.isOutage(ex)
                    && (clientProvider == null || !clientProvider.runsLocally())) {
                outage(a, off, runFor, ex);
            }
        } catch (RuntimeException ex) {
            ui(() -> {
                addError("Internal error: " + ex);
                status.setText("Error.");
                afterMessage(null, runFor);
            });
        } finally {
            ui(() -> {
                if (current == runFor && !looping) {
                    setBusy(false);
                }
            });
        }
        return null;
    }

    /** After a message (or a stop): what the filter hid, the undo link, REMEMBER notes, and saving the chat. */
    private void afterMessage(Agent.Stats st, Choice runFor) {
        if (current != runFor) {
            return;
        }
        Agent a = agent;
        if (st == null && a != null) {
            st = a.lastStats();
        }
        ChangeJournal.Turn t = st == null ? null : st.changes;
        if (st != null && !st.privacy.isEmpty()) {
            addNotice("Privacy filter: " + st.privacy + " replaced by placeholders before sending. The real values "
                    + "stayed on this PC and were put back in the answer and in the changes.");
        }
        if (t != null) {
            if (t.checkpoint.startsWith("!")) {
                addNotice("Git checkpoint failed: " + t.checkpoint.substring(1));
            } else if (!t.checkpoint.isEmpty()) {
                addNotice("Git checkpoint before the changes: " + t.checkpoint + ".");
            }
            if (t.hasChanges()) {
                turns.put(t.id, t);
                Entry e = new Entry(Entry.Kind.ACTION, "undo:" + t.id);
                List<String> ps = t.paths();
                e.detail = ps.size() + " file" + (ps.size() == 1 ? "" : "s") + ": " + String.join(", ",
                        ps.size() > 6 ? ps.subList(0, 6) : ps) + (ps.size() > 6 ? ", ..." : "")
                        + (t.commands ? " (commands it ran are not undone)" : "");
                entries.add(e);
            }
        }
        for (int k = entries.size() - 1; k >= 0; k--) {
            Entry e = entries.get(k);
            if (e.kind == Entry.Kind.USER) {
                break;
            }
            if (e.kind == Entry.Kind.ASSISTANT) {
                for (String note : ChatStore.rememberLines(e.text.toString())) {
                    Entry r = new Entry(Entry.Kind.ACTION, "remember");
                    r.detail = note;
                    entries.add(r);
                }
                break;
            }
        }
        dirty = true;
        saveChat();
    }

    // ---------------------------------------------------------------- saved chats

    private void saveChat() {
        Agent a = agent;
        Choice c = current;
        if (!Settings.saveChats() || a == null || c == null || c.root == null || chatId == null
                || a.history().isEmpty()) {
            return;
        }
        String title = "";
        List<Map<String, Object>> list = new ArrayList<>();
        for (Entry e : entries) {
            if (e.kind == Entry.Kind.ACTION) {
                continue;
            }
            if (title.isEmpty() && e.kind == Entry.Kind.USER) {
                title = ChatStore.title(e.text.toString());
            }
            String d = e.detail == null ? "" : e.detail;
            list.add(Json.obj("kind", e.kind.name(), "text", e.text.toString(), "label", e.label,
                    "ok", e.ok == null ? "" : e.ok.toString(), "detail", d.length() > 20000 ? d.substring(0, 20000)
                    + "\n[... cut]" : d));
        }
        // serialize now (the agent may change its history during the next message)
        String id = chatId;
        String t = title;
        String provider = Settings.describe(Settings.provider());
        int qs = chatQuestions;
        Object history = Json.parse(Json.write(a.history()));
        RP.post(() -> {
            try {
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> h = (List<Map<String, Object>>) history;
                new ChatStore(Settings.dataDir(), c.root).save(id, t, provider, qs, list, h);
            } catch (IOException | RuntimeException ex) {
                ui(() -> status.setText("Could not save the chat: " + ex.getMessage()));
            }
        });
    }

    private void showChats() {
        if (current == null || current.root == null) {
            status.setText("Choose a project first.");
            return;
        }
        ChatStore store = new ChatStore(Settings.dataDir(), current.root);
        List<ChatStore.Info> all = store.list();
        if (all.isEmpty()) {
            DialogDisplayer.getDefault().notify(new NotifyDescriptor.Message("There are no saved chats for "
                    + current.name + " yet. Chats are saved after each answer" + (Settings.saveChats() ? "."
                    : " when \"Save chats\" is on in the settings.")));
            return;
        }
        javax.swing.DefaultListModel<ChatStore.Info> model = new javax.swing.DefaultListModel<>();
        all.forEach(model::addElement);
        javax.swing.JList<ChatStore.Info> list = new javax.swing.JList<>(model);
        java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm");
        list.setCellRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(javax.swing.JList<?> l, Object v, int i,
                    boolean sel, boolean focus) {
                ChatStore.Info in = (ChatStore.Info) v;
                String text = "<html><b>" + Markdown.esc(in.title) + "</b><br><span style='font-size:90%'>"
                        + fmt.format(new java.util.Date(in.updated)) + " · " + in.questions + " question"
                        + (in.questions == 1 ? "" : "s") + (in.provider.isEmpty() ? "" : " · "
                        + Markdown.esc(in.provider)) + "</span></html>";
                return super.getListCellRendererComponent(l, text, i, sel, focus);
            }
        });
        list.setSelectedIndex(0);
        list.setVisibleRowCount(12);
        JButton open = new JButton("Open");
        JButton delete = new JButton("Delete");
        JButton close = new JButton("Close");
        org.openide.DialogDescriptor dd = new org.openide.DialogDescriptor(new JScrollPane(list),
                "Saved chats - " + current.name, true, new Object[] {open, delete, close}, open,
                org.openide.DialogDescriptor.DEFAULT_ALIGN, null, null);
        dd.setClosingOptions(new Object[] {open, close});
        delete.addActionListener(e -> {
            ChatStore.Info in = list.getSelectedValue();
            if (in != null) {
                try {
                    store.delete(in.file);
                    model.removeElement(in);
                } catch (IOException ex) {
                    status.setText("Could not delete: " + ex.getMessage());
                }
            }
        });
        list.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2) {
                    open.doClick();
                }
            }
        });
        Object r = DialogDisplayer.getDefault().notify(dd);
        ChatStore.Info chosen = list.getSelectedValue();
        if (r == open && chosen != null) {
            openChat(store, chosen);
        }
    }

    @SuppressWarnings("unchecked")
    private void openChat(ChatStore store, ChatStore.Info in) {
        Map<String, Object> doc = store.load(in.file);
        if (doc == null) {
            addError("Could not read the saved chat " + in.file.getFileName() + ".");
            return;
        }
        if (busy) {
            stop();
        }
        agent = null;
        entries.clear();
        turns.clear();
        Object es = doc.get("entries");
        if (es instanceof List) {
            for (Object o : (List<Object>) es) {
                if (!(o instanceof Map)) {
                    continue;
                }
                Map<String, Object> m = (Map<String, Object>) o;
                Entry.Kind kind;
                try {
                    kind = Entry.Kind.valueOf(Json.str(m, "kind", "NOTICE"));
                } catch (IllegalArgumentException ex) {
                    kind = Entry.Kind.NOTICE;
                }
                Entry e = new Entry(kind, Json.str(m, "text", ""));
                e.label = Json.str(m, "label", "");
                String ok = Json.str(m, "ok", "");
                e.ok = ok.isEmpty() ? (kind == Entry.Kind.TOOL ? Boolean.TRUE : null) : Boolean.valueOf(ok);
                e.detail = Json.str(m, "detail", "");
                entries.add(e);
            }
        }
        List<Map<String, Object>> h = new ArrayList<>();
        Object ho = doc.get("history");
        if (ho instanceof List) {
            for (Object o : (List<Object>) ho) {
                if (o instanceof Map) {
                    h.add((Map<String, Object>) o);
                }
            }
        }
        pendingHistory = h;
        String name = in.file.getFileName().toString();
        chatId = name.endsWith(".json") ? name.substring(0, name.length() - 5) : name;
        chatQuestions = Math.max(in.questions, 0);
        addNotice("Reopened the chat \"" + in.title + "\". Your next question continues it"
                + (in.provider.isEmpty() ? "" : " (it was with " + in.provider + "; it now uses "
                + Settings.describe(Settings.provider()) + ")") + ". Undo links of the old session are gone.");
        status.setText("Saved chat reopened.");
        dirty = true;
    }

    // ---------------------------------------------------------------- form from PDF/DOCX

    /** Tools &gt; AI Brain &gt; Form from PDF/DOCX...: read the document, make the form JSON, then the Laravel pages. */
    public void formFromDocument() {
        if (busy) {
            status.setText("The AI is still working; try again when it is done.");
            return;
        }
        if (current == null || current.root == null) {
            addError("Choose the Laravel project first (the Project list at the top).");
            return;
        }
        final Choice c = current;
        ProjectInfo pi = info != null ? info : ProjectInfo.detect(c.root, c.nbType);
        if (!pi.isLaravel()) {
            addError("Form from PDF/DOCX creates Laravel pages, and " + c.name + " is not a Laravel project. Choose a "
                    + "Laravel project in the list at the top.");
            return;
        }
        FormFromDocumentDialog.Spec spec = FormFromDocumentDialog.show(c.root, pi);
        if (spec == null) {
            return;
        }
        entries.removeIf(e -> e.kind == Entry.Kind.ACTION && "execplan".equals(e.text.toString()));
        entries.add(new Entry(Entry.Kind.USER, "Form from " + spec.document.getFileName() + " -> resources/forms/"
                + spec.id + ".json" + (spec.refine ? " (refined by the AI)" : "")));
        setBusy(true);
        dirty = true;
        RP.post(() -> buildForm(spec, c, pi));
    }

    /** A step line in the chat; returns it so it can be finished. */
    private Entry formStep(String label) {
        Entry e = new Entry(Entry.Kind.TOOL, "");
        e.label = label;
        ui(() -> {
            entries.add(e);
            status.setText(label + " ...");
            dirty = true;
        });
        return e;
    }

    private void endStep(Entry e, boolean ok, String detail) {
        ui(() -> {
            e.ok = ok;
            e.detail = detail;
            e.live = "";
            dirty = true;
        });
    }

    private void buildForm(FormFromDocumentDialog.Spec spec, Choice c, ProjectInfo pi) {
        try {
            String fname = spec.document.getFileName().toString();
            Entry read = formStep("Read " + fname);
            net.microrepair.jrnetbeansaibrain.core.forms.DocModel doc;
            try {
                doc = fname.toLowerCase(Locale.ROOT).endsWith(".pdf")
                        ? net.microrepair.jrnetbeansaibrain.core.forms.PdfExtractor.read(spec.document)
                        : net.microrepair.jrnetbeansaibrain.core.forms.DocxExtractor.read(spec.document);
            } catch (IOException | RuntimeException ex) {
                endStep(read, false, "Could not read the document: " + ex.getMessage());
                ui(() -> addError("Could not read " + fname + ": " + ex.getMessage()));
                return;
            }
            final net.microrepair.jrnetbeansaibrain.core.forms.DocModel d = doc;
            endStep(read, true, doc.outline(200_000) + "\n(" + doc.fields().size() + " fill-in places found)");
            for (String w : doc.warnings) {
                ui(() -> addNotice(w));
            }

            Entry draftStep = formStep("Draft the form by rules");
            boolean document = "document".equals(spec.layout);
            Map<String, Object> form = net.microrepair.jrnetbeansaibrain.core.forms.FormSchema.draft(doc, spec.id,
                    spec.title, document);
            if (document) {
                net.microrepair.jrnetbeansaibrain.core.forms.DocumentLayout.attach(form, doc);
            }
            endStep(draftStep, true, net.microrepair.jrnetbeansaibrain.core.forms.FormSchema.pretty(form) + "\n("
                    + net.microrepair.jrnetbeansaibrain.core.forms.FormSchema.stats(form) + ")");

            if (spec.refine) {
                Provider p = Settings.provider();
                Entry ai = formStep("The AI designs the form (" + Settings.describe(p) + ")");
                try {
                    ChatClient client = Settings.client();
                    formClient = client;
                    net.microrepair.jrnetbeansaibrain.core.PrivacyGuard.Vault vault = Settings.privacyOn(p, client)
                            ? new net.microrepair.jrnetbeansaibrain.core.PrivacyGuard.Vault() : null;
                    net.microrepair.jrnetbeansaibrain.core.forms.FormRefiner.Result r =
                            net.microrepair.jrnetbeansaibrain.core.forms.FormRefiner.refine(client, d, form, vault,
                                    Settings.privateWords(c.root), msg -> ui(() -> {
                                        ai.live = msg;
                                        status.setText(msg);
                                        dirty = true;
                                    }));
                    form = r.form;
                    endStep(ai, r.refined, r.refined ? net.microrepair.jrnetbeansaibrain.core.forms.FormSchema.pretty(form)
                            : String.join("\n", r.warnings));
                    if (!r.privacy.isEmpty()) {
                        ui(() -> addNotice("Privacy filter: " + r.privacy + " replaced by placeholders before sending."));
                    }
                    List<String> ws = r.warnings.size() > 8 ? r.warnings.subList(0, 8) : r.warnings;
                    for (String w : ws) {
                        ui(() -> addNotice(w));
                    }
                } catch (ChatClient.CancelledException ex) {
                    endStep(ai, false, "Stopped; the form made by rules is kept.");
                } catch (IOException | RuntimeException ex) {
                    endStep(ai, false, ex.getMessage());
                    ui(() -> addNotice("The AI could not refine the form (" + ex.getMessage() + "); the form made by "
                            + "rules is used. You can edit the JSON, or ask in the chat to improve it."));
                } finally {
                    formClient = null;
                }
            }

            Entry write = formStep("Write resources/forms/" + spec.id + ".json");
            ChangeJournal j = new ChangeJournal(c.root, Settings::gitCheckpoint);
            j.numberFrom(100_000 + (++formTurns) * 10);
            j.begin();
            String rel;
            List<String> assets = new ArrayList<>();
            try {
                // page images or the HTML copy first: they set the image names in the JSON
                assets.addAll(net.microrepair.jrnetbeansaibrain.core.forms.DocumentLayout.writeAssets(c.root, form, d,
                        spec.document, j, new NbIde()));
                rel = net.microrepair.jrnetbeansaibrain.core.forms.LaravelFormKit.writeForm(c.root, form, j, new NbIde());
            } catch (IOException | RuntimeException ex) {
                j.end();
                endStep(write, false, ex.getMessage());
                ui(() -> addError("Could not write the form: " + ex.getMessage()));
                return;
            }
            ChangeJournal.Turn t = j.end();
            final Map<String, Object> done = form;
            endStep(write, true, rel + (assets.isEmpty() ? "" : "\n" + String.join("\n", assets)));
            ui(() -> {
                if (current != c) {
                    return;
                }
                addTurn(t);
                addNotice("The form: " + net.microrepair.jrnetbeansaibrain.core.forms.FormSchema.stats(done)
                        + ". It is open in the editor: check the labels, types, required fields and conditions (show_if),"
                        + " and change anything; the pages read it each time."
                        + (net.microrepair.jrnetbeansaibrain.core.forms.DocumentLayout.isDocument(done)
                        ? " It keeps the look of the document: " + ("pdf".equals(d.format)
                        ? "the pages are images in public/form-pages/" + spec.id + "/ and each field's \"slot\" names its place "
                        + "in \"document\".\"places\" (x, y, w, h in points, from the top left of the page)."
                        : "the Word copy is resources/forms/" + spec.id + ".html; each field's \"slot\" is a "
                        + "<span class=\"df-slot\"> in it.") : ""));
                boolean installed = net.microrepair.jrnetbeansaibrain.core.forms.LaravelFormKit.installed(c.root);
                if (spec.installKit) {
                    String th = spec.theme.isEmpty()
                            ? net.microrepair.jrnetbeansaibrain.core.forms.LaravelFormKit.detectTheme(pi) : spec.theme;
                    Entry k = new Entry(Entry.Kind.ACTION, "formkit:" + th + ":" + spec.id);
                    k.detail = "controller, Blade views, JavaScript, migration and routes (" + th + " look)";
                    entries.add(k);
                } else if (installed) {
                    Entry o = new Entry(Entry.Kind.ACTION, "formopen:" + spec.id);
                    o.detail = "/forms/" + spec.id + " (start the app with php artisan serve if it is not running)";
                    entries.add(o);
                }
                customizeLink(spec.id);
                dirty = true;
            });
            new NbIde().open(c.root.resolve(rel), 1);
        } finally {
            ui(() -> {
                setBusy(false);
                status.setText("Form ready.");
            });
        }
    }

    // ---------------------------------------------------------------- customize a form

    /** The form of "Customize again" and of the next request. */
    private String customForm = "";

    /** Tools &gt; AI Brain &gt; Customize a Form...: say in plain words what to change in a generated form. */
    public void customizeForm() {
        if (busy) {
            status.setText("The AI is still working; try again when it is done.");
            return;
        }
        if (current == null || current.root == null) {
            addError("Choose the Laravel project first (the Project list at the top).");
            return;
        }
        List<String> ids = CustomizeFormDialog.forms(current.root);
        if (ids.isEmpty()) {
            addNotice("This project has no form in resources/forms yet. Make one with Tools > AI Brain > Form from "
                    + "PDF/DOCX.");
            return;
        }
        String open = openFormId();
        CustomizeFormDialog.Request r = CustomizeFormDialog.show(ids, open.isEmpty() ? customForm : open, offline
                ? Settings.offlineModel() + " (offline)" : Settings.describe(Settings.provider()));
        if (r != null) {
            startCustomize(r.id, r.text);
        }
    }

    /** The id of the form JSON in the editor, or "". */
    private String openFormId() {
        EditorBridge.State s = EditorBridge.state();
        if (s == null || s.file() == null || current == null || current.root == null) {
            return "";
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^resources/forms/([\\w.-]+)\\.json$").matcher(
                relTo(current.root, s.file()));
        return m.matches() ? m.group(1) : "";
    }

    private void startCustomize(String id, String request) {
        customForm = id;
        entries.removeIf(e -> e.kind == Entry.Kind.ACTION && (e.text.toString().startsWith("formcustom:")
                || e.text.toString().equals("formoffline")));
        entries.add(new Entry(Entry.Kind.USER, "Form " + id + ": " + request));
        loopStop = false;
        setBusy(true);
        dirty = true;
        final Choice c = current;
        RP.post(() -> customize(c, id, request));
    }

    /** Worker thread: ask the AI for the changes, show them, write the form. */
    private void customize(Choice c, String id, String request) {
        Path file = c.root.resolve("resources/forms/" + id + ".json");
        boolean local = offline;
        boolean acquired = false;
        Entry step = formStep("The AI works out the changes (" + (local ? "OFFLINE, " + Settings.offlineModel()
                : Settings.describe(Settings.provider())) + ")");
        try {
            String open = new NbIde().openText(file);
            String text = (open != null ? open : java.nio.file.Files.readString(file)).replace("\r\n", "\n");
            Map<String, Object> form = Json.parseObjectOrNull(text.startsWith("\uFEFF") ? text.substring(1) : text);
            if (form == null || !(form.get("sections") instanceof List)) {
                throw new IOException("resources/forms/" + id + ".json is not a valid form. Fix its JSON first.");
            }
            ChatClient client = local ? openOffline() : Settings.client();
            if (client == null) {
                endStep(step, false, "No offline model.");
                return;
            }
            acquired = local && Settings.offlineBuiltin();
            formClient = client;
            net.microrepair.jrnetbeansaibrain.core.PrivacyGuard.Vault vault = !local
                    && Settings.privacyOn(Settings.provider(), client)
                    ? new net.microrepair.jrnetbeansaibrain.core.PrivacyGuard.Vault() : null;
            net.microrepair.jrnetbeansaibrain.core.forms.FormCustomizer.Result r =
                    net.microrepair.jrnetbeansaibrain.core.forms.FormCustomizer.customize(client, form, request, vault,
                            Settings.privateWords(c.root), local ? 12_000 : 60_000, msg -> ui(() -> {
                                step.live = msg;
                                status.setText((local ? "OFFLINE: " : "") + msg);
                                dirty = true;
                            }));
            endStep(step, !r.changes.isEmpty(), r.changes.isEmpty() ? "Nothing was changed." : String.join("\n", r.changes));
            if (!r.privacy.isEmpty()) {
                ui(() -> addNotice("Privacy filter: " + r.privacy + " replaced by placeholders before sending."));
            }
            if (r.changes.isEmpty()) {
                ui(() -> {
                    addNotice("The form was not changed: it is already like that, or the AI did not find the field. Use the "
                            + "field's label or name, and ask for one thing at a time.");
                    r.notes.forEach(this::addNotice);
                    customizeLink(id);
                });
                return;
            }
            String after = net.microrepair.jrnetbeansaibrain.core.forms.FormSchema.pretty(r.form);
            StringBuilder why = new StringBuilder(local ? "OFFLINE model: check this with care.\n" : "");
            r.changes.forEach(x -> why.append("- ").append(x).append('\n'));
            r.notes.forEach(x -> why.append("! ").append(x).append('\n'));
            Gate.Decision d = ApprovalDialog.ask(new Gate.Change(Gate.Kind.EDIT, "resources/forms/" + id + ".json", text, after,
                    "", why.toString().strip(), false));
            if (!d.allowed) {
                ui(() -> {
                    addNotice("The changes were not accepted; the form is as it was.");
                    customizeLink(id);
                });
                return;
            }
            String now = new NbIde().openText(file);
            if (!(now != null ? now : java.nio.file.Files.readString(file)).replace("\r\n", "\n").equals(text)) {
                throw new IOException("The form changed while the AI was working, so it was not touched. Ask again.");
            }
            ChangeJournal j = new ChangeJournal(c.root, Settings::gitCheckpoint);
            j.numberFrom(100_000 + (++formTurns) * 10);
            j.begin();
            ChangeJournal.Turn t;
            try {
                net.microrepair.jrnetbeansaibrain.core.forms.LaravelFormKit.writeText(c.root, file, after, j, new NbIde());
            } finally {
                t = j.end();
            }
            ui(() -> {
                if (current != c) {
                    return;
                }
                addTurn(t);
                addNotice("The form " + id + " was changed: " + String.join("; ", r.changes) + ".");
                r.notes.forEach(this::addNotice);
                if (net.microrepair.jrnetbeansaibrain.core.forms.LaravelFormKit.installed(c.root)) {
                    Entry o = new Entry(Entry.Kind.ACTION, "formopen:" + id);
                    o.detail = "/forms/" + id + " (reload the page if it is open)";
                    entries.add(o);
                }
                customizeLink(id);
            });
        } catch (ChatClient.CancelledException ex) {
            endStep(step, false, "Stopped; the form is as it was.");
        } catch (IOException | RuntimeException ex) {
            endStep(step, false, String.valueOf(ex.getMessage()));
            if (!local && ex instanceof IOException && Settings.offlineEnabled() && ChatClient.isOutage((IOException) ex)
                    && formClient != null && !Settings.provider().runsLocally()) {
                customOffline(c, id, request, (IOException) ex);
            } else {
                ui(() -> addError("The form was not changed: " + ex.getMessage()));
            }
        } finally {
            formClient = null;
            if (acquired) {
                Settings.runner().release();
            }
            ui(() -> {
                if (current == c) {
                    setBusy(false);
                    status.setText("Form done.");
                }
            });
        }
    }

    /** The provider is not available: use the local model for the same request (automatic) or offer it. */
    private void customOffline(Choice c, String id, String request, IOException ex) {
        boolean auto = Settings.offlineMode().equals(Settings.OFFLINE_AUTO);
        ui(() -> addNotice(Settings.describe(Settings.provider()) + " is not available (" + ex.getMessage() + ")"
                + (auto ? " Working OFFLINE with " + Settings.offlineModel() + "." : "")));
        if (auto) {
            offline = true;
            offlineProbe = ex instanceof ChatClient.UnreachableException;
            ui(() -> {
                updateTools();
                updatePrivacyLabel();
            });
            customize(c, id, request);
            return;
        }
        ui(() -> {
            if (current == c) {
                customRequest = request;
                Entry e = new Entry(Entry.Kind.ACTION, "formoffline");
                e.detail = Settings.offlineModel() + " on this PC makes this change; nothing goes to the internet";
                entries.add(e);
                dirty = true;
            }
        });
    }

    private String customRequest = "";

    private void customizeLink(String id) {
        Entry e = new Entry(Entry.Kind.ACTION, "formcustom:" + id);
        e.detail = "say in plain words what to change: fields, labels, choices, conditions, order";
        entries.add(e);
        dirty = true;
    }

    /** Remember a turn for "Undo these changes" (also used by the form steps). */
    private void addTurn(ChangeJournal.Turn t) {
        if (t == null) {
            return;
        }
        if (t.checkpoint.startsWith("!")) {
            addNotice("Git checkpoint failed: " + t.checkpoint.substring(1));
        } else if (!t.checkpoint.isEmpty()) {
            addNotice("Git checkpoint before the changes: " + t.checkpoint + ".");
        }
        if (t.hasChanges()) {
            turns.put(t.id, t);
            Entry e = new Entry(Entry.Kind.ACTION, "undo:" + t.id);
            List<String> ps = t.paths();
            e.detail = ps.size() + " file" + (ps.size() == 1 ? "" : "s") + ": " + String.join(", ",
                    ps.size() > 6 ? ps.subList(0, 6) : ps) + (ps.size() > 6 ? ", ..." : "");
            entries.add(e);
        }
    }

    private void installFormKit(String arg) {
        if (busy || current == null || current.root == null) {
            return;
        }
        int colon = arg.indexOf(':');
        String theme = colon < 0 ? "" : arg.substring(0, colon);
        String id = colon < 0 ? arg : arg.substring(colon + 1);
        final Choice c = current;
        entries.removeIf(e -> e.kind == Entry.Kind.ACTION && e.text.toString().startsWith("formkit:"));
        setBusy(true);
        Entry step = formStep("Create the form pages in Laravel");
        RP.post(() -> {
            try {
                ProjectInfo pi = ProjectInfo.detect(c.root, c.nbType);
                ChangeJournal j = new ChangeJournal(c.root, Settings::gitCheckpoint);
                j.numberFrom(100_000 + (++formTurns) * 10);
                j.begin();
                net.microrepair.jrnetbeansaibrain.core.forms.LaravelFormKit.Report r;
                try {
                    boolean update = net.microrepair.jrnetbeansaibrain.core.forms.LaravelFormKit.installedVersion(c.root)
                            < net.microrepair.jrnetbeansaibrain.core.forms.LaravelFormKit.KIT;
                    r = net.microrepair.jrnetbeansaibrain.core.forms.LaravelFormKit.install(c.root, pi, theme, update, j,
                            new NbIde());
                } catch (IOException ex) {
                    ChangeJournal.Turn partial = j.end();
                    endStep(step, false, ex.getMessage());
                    ui(() -> {
                        addTurn(partial);
                        addError("Creating the form pages failed: " + ex.getMessage());
                    });
                    return;
                }
                ChangeJournal.Turn t = j.end();
                endStep(step, true, "Written:\n" + String.join("\n", r.written)
                        + (r.kept.isEmpty() ? "" : "\n\nKept (yours or already there):\n" + String.join("\n", r.kept)));
                ui(() -> {
                    addTurn(t);
                    for (String n : r.notes) {
                        addNotice(n);
                    }
                    entries.add(new Entry(Entry.Kind.ACTION, "formmigrate"));
                    Entry o = new Entry(Entry.Kind.ACTION, "formopen:" + id);
                    o.detail = "/forms/" + id + " (start the app with php artisan serve if it is not running)";
                    entries.add(o);
                    dirty = true;
                });
            } finally {
                ui(() -> setBusy(false));
            }
        });
    }

    private void runMigrate() {
        if (busy || current == null || current.root == null) {
            return;
        }
        final Choice c = current;
        boolean form = entries.stream().anyMatch(e -> e.kind == Entry.Kind.ACTION && "formmigrate".equals(e.text
                .toString()));
        NotifyDescriptor.Confirmation q = new NotifyDescriptor.Confirmation("Run php artisan migrate --no-interaction in "
                + c.root + "?\n\n" + (form ? "It creates the form_submissions table (and runs any other new migrations "
                + "of the project)." : "It runs the new migrations of the project."), "Run php artisan migrate",
                NotifyDescriptor.OK_CANCEL_OPTION);
        if (DialogDisplayer.getDefault().notify(q) != NotifyDescriptor.OK_OPTION) {
            return;
        }
        entries.removeIf(e -> e.kind == Entry.Kind.ACTION && ("formmigrate".equals(e.text.toString())
                || "taskmigrate".equals(e.text.toString())));
        setBusy(true);
        Entry step = formStep("Run php artisan migrate --no-interaction");
        RP.post(() -> {
            try {
                net.microrepair.jrnetbeansaibrain.core.CommandRunner.Result r = new net.microrepair.jrnetbeansaibrain
                        .core.CommandRunner().run("php artisan migrate --no-interaction", c.root, 300,
                                line -> ui(() -> {
                                    step.live = line;
                                    dirty = true;
                                }));
                endStep(step, r.exit == 0, r.output.toString().trim());
                if (r.exit != 0) {
                    ui(() -> addError("php artisan migrate failed (exit " + r.exit + "); see the details of the step."));
                }
            } catch (IOException ex) {
                endStep(step, false, ex.getMessage());
            } finally {
                ui(() -> setBusy(false));
            }
        });
    }

    private void openForm(String id) {
        if (current == null || current.root == null) {
            return;
        }
        String base = "http://127.0.0.1:8000";
        try {
            Path env = current.root.resolve(".env");
            if (java.nio.file.Files.isRegularFile(env)) {
                for (String line : java.nio.file.Files.readAllLines(env)) {
                    String l = line.trim();
                    if (l.startsWith("APP_URL=")) {
                        String v = l.substring(8).trim().replaceAll("^[\"']|[\"']$", "");
                        if (v.startsWith("http")) {
                            base = v.replaceAll("/+$", "");
                        }
                    }
                }
            }
            HtmlBrowser.URLDisplayer.getDefault().showURL(new URL(base + "/forms/" + id));
            status.setText("Opened " + base + "/forms/" + id + " (the app must be running).");
        } catch (IOException | RuntimeException ex) {
            status.setText("Could not open the browser: " + ex.getMessage());
        }
    }

    // ---------------------------------------------------------------- quick actions (editor right-click)

    /**
     * Ask about the selection (or the whole file) from the editor's right-click menu: the request is sent at
     * once in {@code mode}, with the selected code attached.
     */
    public void quick(String request, WorkMode mode) {
        if (busy) {
            status.setText("The AI is still working on the last message; try again when it is done.");
            return;
        }
        EditorBridge.State s = EditorBridge.state();
        if (s != null && current != null && current.root != null && s.absFile() != null
                && !s.absFile().toPath().toAbsolutePath().startsWith(current.root)) {
            Path er = editorProjectRoot();
            if (er != null) {
                for (int k = 0; k < projectModel.getSize(); k++) {
                    Choice c = projectModel.getElementAt(k);
                    if (er.equals(c.root)) {
                        projectBox.setSelectedItem(c);
                        break;
                    }
                }
            }
        }
        if (s != null && !s.selection().isEmpty()) {
            pendingSelection = s.selection();
            pendingSelectionFile = s.file() == null ? "" : s.file();
        }
        setWorkMode(mode);
        input.setText(request);
        send();
    }

    private static String k(int n) {
        return n >= 1000 ? String.format(Locale.ROOT, "%.1fk", n / 1000.0) : String.valueOf(n);
    }

    private void stop() {
        Agent a = agent;
        if (a != null) {
            a.cancel();
        }
        Scaffold sc = scaffold;
        if (sc != null) {
            sc.stop();
        }
        ChatClient fc = formClient;
        if (fc != null) {
            fc.cancel();
        }
        net.microrepair.jrnetbeansaibrain.core.GuidedAgent ga = guided;
        if (ga != null) {
            ga.stop();
        }
        loopStop = true;
        CommandRunner tr = testRunner;
        if (tr != null) {
            tr.stop();
        }
        setBusy(false);
    }

    private void setBusy(boolean b) {
        busy = b;
        sendButton.setText(b ? "Stop" : "Send");
        projectBox.setEnabled(!b);
        newProjectButton.setEnabled(!b);
        errorButton.setEnabled(!b);
        testsButton.setEnabled(!b);
        offlineBox.setEnabled(!b);
    }

    // ---------------------------------------------------------------- new project

    private void newProject() {
        if (busy) {
            return;
        }
        Path suggested = current != null && current.root != null ? current.root.getParent() : null;
        NewProjectDialog.Result r = NewProjectDialog.show(suggested);
        if (r == null) {
            return;
        }
        final Scaffold.Spec spec = r.spec;
        final Path folder = spec.folder();
        entries.clear();
        turns.clear();
        agent = null;
        current = null;
        chatId = null;
        chatQuestions = 0;
        pendingHistory = null;
        headline.setText("Creating " + folder + " ...");
        entries.add(new Entry(Entry.Kind.USER, "New project \"" + spec.name + "\" (" + spec.template.label + "):\n"
                + spec.description));
        dirty = true;
        setBusy(true);
        Scaffold sc = new Scaffold();
        scaffold = sc;
        RP.post(() -> {
            try {
                sc.create(spec, new Scaffold.Listener() {
                    @Override
                    public void step(String label) {
                        ui(() -> {
                            for (Entry e : entries) {
                                if (e.kind == Entry.Kind.TOOL && e.ok == null) {
                                    e.ok = true;
                                    e.live = "";
                                }
                            }
                            Entry e = new Entry(Entry.Kind.TOOL, "");
                            e.label = label;
                            entries.add(e);
                            status.setText(label + " ...");
                            dirty = true;
                        });
                    }

                    @Override
                    public void line(String text) {
                        ui(() -> {
                            for (int k = entries.size() - 1; k >= 0; k--) {
                                Entry e = entries.get(k);
                                if (e.kind == Entry.Kind.TOOL) {
                                    e.live = text;
                                    if (e.output.length() < 200_000) {
                                        e.output.append(text).append('\n');
                                    }
                                    e.detail = e.output.toString();
                                    dirty = true;
                                    break;
                                }
                            }
                        });
                    }
                });
            } catch (IOException ex) {
                ui(() -> {
                    for (Entry e : entries) {
                        if (e.kind == Entry.Kind.TOOL && e.ok == null) {
                            e.ok = false;
                            e.live = "";
                        }
                    }
                    addError("Creating the project failed: " + ex.getMessage());
                    status.setText("Error.");
                    scaffold = null;
                    setBusy(false);
                });
                return;
            }
            Project p = null;
            try {
                FileObject fo = FileUtil.toFileObject(FileUtil.normalizeFile(folder.toFile()));
                if (fo != null) {
                    fo.refresh();
                    p = ProjectManager.getDefault().findProject(fo);
                }
                if (p != null) {
                    OpenProjects.getDefault().open(new Project[] {p}, false, true);
                }
            } catch (IOException | IllegalArgumentException ex) {
                p = null;
            }
            final String nbType = p == null ? "" : nbType(p);
            ui(() -> {
                scaffold = null;
                for (Entry e : entries) {
                    if (e.kind == Entry.Kind.TOOL && e.ok == null) {
                        e.ok = true;
                        e.live = "";
                    }
                }
                Choice c = new Choice(spec.name, folder, nbType);
                ignoreProjectEvents = true;
                projectModel.insertElementAt(c, 0);
                projectBox.setSelectedItem(c);
                ignoreProjectEvents = false;
                current = c;
                info = ProjectInfo.detect(folder, nbType);
                updateTools();
                headline.setText(info.headline() + " · " + Settings.describe(Settings.provider()));
                setWorkMode(WorkMode.AGENT);
                modeBox.setSelectedItem(r.auto ? Gate.Mode.FULL_AUTO : Gate.Mode.ASK);
                addNotice("The skeleton is ready" + (spec.git ? " and saved in git" : "") + ". The AI now builds the "
                        + "application" + (r.auto ? " (it works without asking; dangerous commands still ask)" : "")
                        + ".");
                setBusy(false);
                startTurn("Build the application described above.", Scaffold.kickoff(spec, info),
                        Math.max(Settings.maxSteps(), 150));
            });
        });
    }

    private static void ui(Runnable r) {
        SwingUtilities.invokeLater(r);
    }

    private void addNotice(String t) {
        entries.add(new Entry(Entry.Kind.NOTICE, t));
        dirty = true;
    }

    private void addError(String t) {
        entries.add(new Entry(Entry.Kind.ERROR, t));
        dirty = true;
    }

    // ---------------------------------------------------------------- view

    private void render() {
        JScrollBar bar = viewScroll.getVerticalScrollBar();
        boolean atBottom = bar.getValue() + bar.getVisibleAmount() >= bar.getMaximum() - 40;
        blocks.clear();
        StringBuilder h = new StringBuilder("<html><body>");
        if (entries.isEmpty()) {
            h.append("<div class='welcome'><h2>JR NetBeans AI Brain</h2><p>Ask about this project: how something "
                    + "works, where a feature lives, what is wrong, or how to build something new. The AI reads the "
                    + "project's files itself before it answers.</p><p class='dim'>Examples:<br>"
                    + "&nbsp;&middot; Explain how the routes and controllers of this project fit together<br>"
                    + "&nbsp;&middot; Where is the login handled, and how is it validated?<br>"
                    + "&nbsp;&middot; Write a Blade page with a form to create a Post, matching the existing layout"
                    + "<br>&nbsp;&middot; Add a categories table and let posts have a category, with the form and the "
                    + "list filter</p><p class='dim'><b>Mode</b>: <b>Chat</b> answers and changes nothing; "
                    + "<b>Plan</b> explores and writes a plan you approve with one click; <b>Agent</b> does the "
                    + "work. In Agent mode the second list decides what it may do without asking: ask before every "
                    + "change (you see a diff and Accept or Reject), accept edits, or accept edits and commands.</p>"
                    + "<p class='dim'><b>AI</b>: Ollama Cloud, local Ollama, the jrbtbrain bridge, Claude, OpenAI, "
                    + "Gemini, any OpenAI-compatible server, or the Copilot app; switch at any time (Tools &gt; AI "
                    + "Brain &gt; AI Providers). <b>New project...</b> creates a whole application from your "
                    + "description.</p><p class='dim'><b>Undo these changes</b> after a message puts the files "
                    + "back (a git checkpoint is saved first); <b>Chats...</b> reopens a saved chat; right-click in "
                    + "the editor &gt; <b>AI Brain</b> for Fix with AI, Explain, Add Comments, Write Tests and "
                    + "Optimize. The <b>privacy filter</b> keeps personal data, PHI and secrets out of what goes to "
                    + "cloud providers. Tools &gt; AI Brain &gt; <b>Form from PDF/DOCX</b> turns a paper form into a "
                    + "dynamic Laravel form.</p><p class='dim'><b>Fix last error</b> reads the newest error of the "
                    + "Laravel log; <b>Run tests</b> runs Pest or PHPUnit and can fix what fails; <b>Work offline</b> "
                    + "uses a small model on this PC when there is no internet; offline, <a href='jrbrain:help:experts'>Laravel "
                    + "experts</a> write CRUD pages, new fields, reviews and fixes without any AI (or ask <b>/expert ...</b>)."
                    + "</p><p class='dim'>Enter sends · Shift+Enter new line · Ctrl+Alt+Shift+B opens "
                    + "this window · click a file name to open it · <a href='jrbrain:help'>Help</a> explains every feature."
                    + "</p></div>");
        }
        for (int k = 0; k < entries.size(); k++) {
            Entry e = entries.get(k);
            switch (e.kind) {
                case USER:
                    h.append("<div class='user'>").append(Markdown.esc(e.text.toString()).replace("\n", "<br>"))
                            .append("</div>");
                    break;
                case ASSISTANT:
                    if (e.thinking.length() > 0 && Settings.showThinking()) {
                        String t = e.thinking.toString().trim();
                        if (e.text.length() == 0) {
                            String tail = t.length() > 500 ? "..." + t.substring(t.length() - 500) : t;
                            h.append("<div class='think'>Thinking: ").append(Markdown.esc(tail)).append("</div>");
                        } else {
                            h.append("<div class='think'>Thought (").append(t.length()).append(" characters)</div>");
                        }
                    }
                    if (e.text.length() > 0) {
                        h.append("<div class='ai'>").append(Markdown.toHtml(e.text.toString(), blocks)).append("</div>");
                    }
                    break;
                case TOOL: {
                    String mark = e.ok == null ? "&#9675;" : e.ok ? "&#10003;" : "&#10007;";
                    String cls = e.ok == null ? "tool" : e.ok ? "tool" : "toolerr";
                    h.append("<div class='").append(cls).append("'>").append(mark).append(' ')
                            .append(Markdown.esc(e.label));
                    if (e.ok != null) {
                        h.append(" <span class='dim'>").append(Markdown.esc(summary(e))).append("</span>")
                                .append(" &nbsp;<a href='jrbrain:tool:").append(k).append("'>details</a>");
                    } else if (!e.live.isBlank()) {
                        String lv = e.live.length() > 160 ? e.live.substring(0, 160) + "..." : e.live;
                        h.append("<br><span class='dim'>&nbsp;&nbsp;&nbsp;").append(Markdown.esc(lv)).append("</span>");
                    }
                    h.append("</div>");
                    break;
                }
                case PLAN: {
                    h.append("<div class='plan'><b>Plan</b>");
                    for (String line : e.text.toString().split("\n")) {
                        String t = line.trim().replaceFirst("^[-*]\\s*", "");
                        if (t.isEmpty()) {
                            continue;
                        }
                        String mark = "&#9744;";
                        String cls = "";
                        if (t.startsWith("[x]") || t.startsWith("[X]")) {
                            mark = "&#9745;";
                            cls = " class='dim'";
                            t = t.substring(3).trim();
                        } else if (t.startsWith("[~]")) {
                            mark = "&#9654;";
                            t = t.substring(3).trim();
                        } else if (t.startsWith("[ ]")) {
                            t = t.substring(3).trim();
                        }
                        h.append("<br><span").append(cls).append('>').append(mark).append(' ')
                                .append(Markdown.esc(t)).append("</span>");
                    }
                    h.append("</div>");
                    break;
                }
                case NOTICE:
                    h.append("<div class='notice'>").append(Markdown.esc(e.text.toString())).append("</div>");
                    break;
                case ERROR:
                    h.append("<div class='error'>").append(Markdown.toHtml(e.text.toString(), blocks)).append("</div>");
                    break;
                case ACTION: {
                    String act = e.text.toString();
                    if (act.equals("execplan")) {
                        h.append("<div class='action'><a href='jrbrain:execplan'>&#9654; Carry out this plan in Agent "
                                + "mode</a> <span class='dim'>&nbsp;or write what to change in the plan</span></div>");
                    } else if (act.startsWith("undo:")) {
                        h.append("<div class='action'><a href='jrbrain:").append(Markdown.esc(act))
                                .append("'>&#8630; Undo these changes</a> <span class='dim'>&nbsp;")
                                .append(Markdown.esc(e.detail)).append("</span></div>");
                    } else if (act.startsWith("undone")) {
                        h.append("<div class='notice'>&#8630; ").append(Markdown.esc(e.detail)).append("</div>");
                    } else if (act.startsWith("formkit:")) {
                        h.append("<div class='action'><a href='jrbrain:").append(Markdown.esc(act))
                                .append("'>&#9654; Create the form pages in Laravel</a> <span class='dim'>&nbsp;")
                                .append(Markdown.esc(e.detail)).append("</span></div>");
                    } else if (act.equals("experttests")) {
                        h.append("<div class='action'><a href='jrbrain:experttests'>&#9654; Run the tests</a>"
                                + " <span class='dim'>&nbsp;the project's tests, with the new ones</span></div>");
                    } else if (act.equals("taskmigrate")) {
                        h.append("<div class='action'><a href='jrbrain:taskmigrate'>&#9654; Run php artisan migrate</a>"
                                + " <span class='dim'>&nbsp;runs the new migrations of this task</span></div>");
                    } else if (act.equals("formmigrate")) {
                        h.append("<div class='action'><a href='jrbrain:formmigrate'>&#9654; Run php artisan migrate</a>"
                                + " <span class='dim'>&nbsp;creates the form_submissions table</span></div>");
                    } else if (act.startsWith("formopen:")) {
                        h.append("<div class='action'><a href='jrbrain:").append(Markdown.esc(act))
                                .append("'>&#8599; Open the form in the browser</a> <span class='dim'>&nbsp;")
                                .append(Markdown.esc(e.detail)).append("</span></div>");
                    } else if (act.startsWith("formcustom:")) {
                        h.append("<div class='action'><a href='jrbrain:").append(Markdown.esc(act))
                                .append("'>&#9998; Customize this form</a> <span class='dim'>&nbsp;")
                                .append(Markdown.esc(e.detail)).append("</span></div>");
                    } else if (act.equals("formoffline")) {
                        h.append("<div class='action'><a href='jrbrain:formoffline'>&#9654; Continue with the local model</a> "
                                + "<span class='dim'>&nbsp;").append(Markdown.esc(e.detail)).append("</span></div>");
                    } else if (act.equals("offline")) {
                        h.append("<div class='action'><a href='jrbrain:offline'>&#9654; Continue with the local model</a> "
                                + "<span class='dim'>&nbsp;").append(Markdown.esc(e.detail)).append("</span></div>");
                    } else if (act.equals("fixtests")) {
                        h.append("<div class='action'><a href='jrbrain:fixtests'>&#9654; Fix the failing tests</a> "
                                + "<span class='dim'>&nbsp;").append(Markdown.esc(e.detail)).append("</span></div>");
                    } else if (act.equals("remember")) {
                        h.append("<div class='action'><a href='jrbrain:remember:").append(k)
                                .append("'>+ Add to the project notes</a> <span class='dim'>&nbsp;")
                                .append(Markdown.esc(e.detail)).append("</span></div>");
                    } else if (act.equals("remembered")) {
                        h.append("<div class='notice'>&#10003; Added to the project notes: ")
                                .append(Markdown.esc(e.detail)).append("</div>");
                    }
                    break;
                }
                default:
                    break;
            }
        }
        h.append("</body></html>");
        view.setText(h.toString());
        if (atBottom || busy) {
            SwingUtilities.invokeLater(() -> view.setCaretPosition(view.getDocument().getLength()));
        }
    }

    private static String summary(Entry e) {
        String d = e.detail == null ? "" : e.detail.trim();
        if (!Boolean.TRUE.equals(e.ok)) {
            String first = d.split("\n", 2)[0];
            return first.length() > 140 ? first.substring(0, 140) + "..." : first;
        }
        String last = d.isEmpty() ? "" : d.substring(d.lastIndexOf('\n') + 1);
        if (last.startsWith("(") && last.endsWith(")") && last.length() < 120) {
            return last;
        }
        int lines = d.isEmpty() ? 0 : d.split("\n", -1).length;
        return lines + " line" + (lines == 1 ? "" : "s");
    }

    private void link(String desc, URL url) {
        if (desc == null) {
            return;
        }
        if (desc.startsWith("code-insert:") || desc.startsWith("code-copy:")) {
            int idx;
            try {
                idx = Integer.parseInt(desc.substring(desc.indexOf(':') + 1));
            } catch (NumberFormatException ex) {
                return;
            }
            if (idx < 0 || idx >= blocks.size()) {
                return;
            }
            String code = blocks.get(idx).code;
            if (desc.startsWith("code-copy:")) {
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(code), null);
                status.setText("Code copied to the clipboard.");
            } else {
                String err = EditorBridge.insert(code);
                status.setText(err == null ? "Code inserted at the cursor (Ctrl+Z undoes it)." : err);
            }
        } else if (desc.startsWith("jrbrain:open:")) {
            if (current == null || current.root == null) {
                return;
            }
            String ref = desc.substring("jrbrain:open:".length());
            int line = 1;
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(.*?):(\\d+)(?:-\\d+)?$").matcher(ref);
            if (m.matches()) {
                ref = m.group(1);
                line = Integer.parseInt(m.group(2));
            }
            try {
                Path p = new Workspace(current.root).resolve(ref);
                if (java.nio.file.Files.isRegularFile(p)) {
                    new NbIde().open(p, line);
                } else {
                    status.setText("Not found in the project: " + ref);
                }
            } catch (IOException | Workspace.ToolError ex) {
                status.setText(ex.getMessage());
            }
        } else if (desc.equals("jrbrain:execplan")) {
            executePlan();
        } else if (desc.startsWith("jrbrain:formcustom:")) {
            customForm = desc.substring("jrbrain:formcustom:".length());
            customizeForm();
        } else if (desc.equals("jrbrain:formoffline")) {
            if (!busy && !customForm.isEmpty() && !customRequest.isBlank()) {
                setOffline(true, true);
                startCustomize(customForm, customRequest);
            }
        } else if (desc.equals("jrbrain:offline")) {
            continueOffline();
        } else if (desc.equals("jrbrain:fixtests")) {
            fixTests();
        } else if (desc.startsWith("jrbrain:undo:")) {
            undoTurn(desc.substring("jrbrain:undo:".length()));
        } else if (desc.startsWith("jrbrain:formkit:")) {
            installFormKit(desc.substring("jrbrain:formkit:".length()));
        } else if (desc.equals("jrbrain:formmigrate")) {
            runMigrate();
        } else if (desc.equals("jrbrain:help") || desc.startsWith("jrbrain:help:")) {
            HelpWindow.show(desc.startsWith("jrbrain:help:") ? desc.substring("jrbrain:help:".length()) : "");
        } else if (desc.equals("jrbrain:duplicatepage")) {
            duplicatePage();
        } else if (desc.equals("jrbrain:duplicatetab")) {
            duplicateTab();
        } else if (desc.equals("jrbrain:alltests")) {
            allTestsNext = true;
            runTests();
        } else if (desc.equals("jrbrain:docs")) {
            DocsWindow.show(current == null ? null : current.root, "");
        } else if (desc.equals("jrbrain:dbtable")) {
            generateFromTable();
        } else if (desc.equals("jrbrain:experttests")) {
            entries.removeIf(e -> e.kind == Entry.Kind.ACTION && "experttests".equals(e.text.toString()));
            runTests();
        } else if (desc.equals("jrbrain:taskmigrate")) {
            runMigrate();
        } else if (desc.startsWith("jrbrain:formopen:")) {
            openForm(desc.substring("jrbrain:formopen:".length()));
        } else if (desc.startsWith("jrbrain:remember:")) {
            remember(desc.substring("jrbrain:remember:".length()));
        } else if (desc.equals("jrbrain:providers")) {
            ProvidersPanel.showDialog();
            providersChanged();
        } else if (desc.equals("jrbrain:options")) {
            OptionsDisplayer.getDefault().open("Advanced/JRAIBrain");
        } else if (desc.startsWith("jrbrain:tool:")) {
            try {
                Entry e = entries.get(Integer.parseInt(desc.substring("jrbrain:tool:".length())));
                JTextArea ta = new JTextArea(e.detail, 24, 100);
                ta.setEditable(false);
                ta.setFont(new Font(Font.MONOSPACED, Font.PLAIN, ta.getFont().getSize()));
                ta.setCaretPosition(0);
                DialogDisplayer.getDefault().notify(new NotifyDescriptor.Message(new JScrollPane(ta),
                        NotifyDescriptor.PLAIN_MESSAGE));
            } catch (RuntimeException ignore) {
                // entry gone (new chat)
            }
        } else if (url != null && (desc.startsWith("http://") || desc.startsWith("https://"))) {
            HtmlBrowser.URLDisplayer.getDefault().showURL(url);
        }
    }

    private void undoTurn(String idText) {
        if (busy) {
            status.setText("Wait until the AI is done, then undo.");
            return;
        }
        int id;
        try {
            id = Integer.parseInt(idText);
        } catch (NumberFormatException ex) {
            return;
        }
        ChangeJournal.Turn t = turns.get(id);
        if (t == null || t.undone) {
            status.setText("These changes were already undone.");
            return;
        }
        List<String> ps = t.paths();
        String msg = "Put back these " + ps.size() + " file" + (ps.size() == 1 ? "" : "s") + " as they were before the "
                + "message?\n\n" + String.join("\n", ps.size() > 25 ? ps.subList(0, 25) : ps)
                + (ps.size() > 25 ? "\n..." : "") + "\n\nFiles created by the AI are deleted. Files that changed "
                + "since are left alone." + (t.commands ? "\nCommands the AI ran (migrations, installs...) are NOT "
                + "undone." : "");
        NotifyDescriptor.Confirmation c = new NotifyDescriptor.Confirmation(msg, "Undo these changes",
                NotifyDescriptor.OK_CANCEL_OPTION);
        if (DialogDisplayer.getDefault().notify(c) != NotifyDescriptor.OK_OPTION) {
            return;
        }
        status.setText("Undoing ...");
        RP.post(() -> {
            ChangeJournal.UndoResult r = ChangeJournal.undo(t, new NbIde());
            ui(() -> {
                for (Entry e : entries) {
                    if (e.kind == Entry.Kind.ACTION && e.text.toString().equals("undo:" + id)) {
                        e.text.setLength(0);
                        e.text.append("undone");
                        e.detail = "Undone. " + r.summary();
                    }
                }
                status.setText("Undone.");
                dirty = true;
                Agent a = agent;
                if (a != null && a.history().size() > 0) {
                    addNotice("The AI will be told about the undo with your next question.");
                    pendingUndoNote = "(Note: the developer undid your changes to " + String.join(", ", ps)
                            + ". Read the files again before changing them.)";
                }
            });
        });
    }

    private String pendingUndoNote;
    private volatile ChatClient formClient;
    private volatile net.microrepair.jrnetbeansaibrain.core.GuidedAgent guided;
    private int formTurns;

    private void remember(String idx) {
        Entry e;
        try {
            e = entries.get(Integer.parseInt(idx));
        } catch (RuntimeException ex) {
            return;
        }
        if (e.kind != Entry.Kind.ACTION || !"remember".equals(e.text.toString()) || current == null
                || current.root == null) {
            return;
        }
        try {
            String file = ChatStore.addNote(current.root, info == null ? "" : info.memoryFile, e.detail);
            e.text.setLength(0);
            e.text.append("remembered");
            e.detail = e.detail + " (" + file + ")";
            Choice c = current;
            RP.post(() -> {
                ProjectInfo pi = ProjectInfo.detect(c.root, c.nbType);
                ProjectInfo old = info;
                pi.facts = old == null ? "" : old.facts;
                ui(() -> {
                    if (current == c) {
                        info = pi;
                    }
                });
            });
            new NbIde().refresh(current.root);
            dirty = true;
        } catch (IOException ex) {
            addError("Could not write the project notes: " + ex.getMessage());
        }
    }

    private static StyleSheet styles() {
        Color bg = color("TextArea.background", Color.WHITE);
        Color fg = color("TextArea.foreground", Color.BLACK);
        boolean dark = (bg.getRed() + bg.getGreen() + bg.getBlue()) / 3 < 128;
        Font f = UIManager.getFont("Label.font");
        int size = f == null ? 12 : f.getSize();
        String family = f == null ? "SansSerif" : f.getFamily();
        String dim = hex(mix(fg, bg, 0.45));
        String codeBg = hex(dark ? mix(bg, Color.WHITE, 0.06) : mix(bg, Color.BLACK, 0.04));
        String headBg = hex(dark ? mix(bg, Color.WHITE, 0.12) : mix(bg, Color.BLACK, 0.09));
        String userBg = hex(dark ? mix(bg, new Color(70, 120, 200), 0.25) : mix(bg, new Color(70, 120, 200), 0.12));
        String link = dark ? "#7fb2ff" : "#1a5fb4";
        String err = dark ? "#ff8a80" : "#b00020";
        StyleSheet s = new StyleSheet();
        s.addRule("body { font-family: '" + family + "'; font-size: " + size + "pt; color: " + hex(fg)
                + "; background-color: " + hex(bg) + "; margin: 6px; }");
        s.addRule("a { color: " + link + "; }");
        s.addRule("p { margin-top: 3px; margin-bottom: 5px; }");
        s.addRule("h2 { font-size: " + (size + 4) + "pt; margin-top: 4px; margin-bottom: 4px; }");
        s.addRule("h3 { font-size: " + (size + 2) + "pt; margin-top: 6px; margin-bottom: 3px; }");
        s.addRule("h4 { font-size: " + (size + 1) + "pt; margin-top: 5px; margin-bottom: 2px; }");
        s.addRule("ul, ol { margin-top: 2px; margin-bottom: 4px; margin-left: 18px; }");
        s.addRule("code { font-family: Monospaced; background-color: " + codeBg + "; }");
        s.addRule("pre { font-family: Monospaced; font-size: " + size + "pt; margin: 0px; }");
        s.addRule("table.code { margin-top: 4px; margin-bottom: 6px; border: 1px solid " + headBg + "; }");
        s.addRule("td.codehead { background-color: " + headBg + "; font-size: " + (size - 1) + "pt; color: " + dim + "; }");
        s.addRule("td.codebody { background-color: " + codeBg + "; }");
        s.addRule(".user { background-color: " + userBg + "; padding: 6px; margin-top: 10px; margin-bottom: 4px; }");
        s.addRule(".ai { margin-top: 2px; margin-bottom: 4px; }");
        s.addRule(".think { color: " + dim + "; font-size: " + (size - 1) + "pt; font-style: italic; margin-top: 2px; }");
        s.addRule(".tool { color: " + dim + "; font-size: " + (size - 1) + "pt; margin-top: 1px; margin-left: 4px; }");
        s.addRule(".toolerr { color: " + err + "; font-size: " + (size - 1) + "pt; margin-top: 1px; margin-left: 4px; }");
        s.addRule(".notice { color: " + dim + "; font-size: " + (size - 1) + "pt; margin-top: 3px; }");
        s.addRule(".error { color: " + err + "; margin-top: 4px; }");
        s.addRule(".dim { color: " + dim + "; }");
        s.addRule(".cont { margin-left: 22px; }");
        s.addRule(".plan { border: 1px solid " + headBg + "; padding: 5px; margin-top: 5px; margin-bottom: 5px; }");
        s.addRule(".welcome { margin: 8px; }");
        s.addRule(".action { border: 1px solid " + headBg + "; padding: 6px; margin-top: 4px; margin-bottom: 6px; }");
        return s;
    }

    private static Color color(String key, Color def) {
        Color c = UIManager.getColor(key);
        return c == null ? def : c;
    }

    private static Color mix(Color a, Color b, double t) {
        return new Color((int) (a.getRed() * (1 - t) + b.getRed() * t), (int) (a.getGreen() * (1 - t) + b.getGreen() * t),
                (int) (a.getBlue() * (1 - t) + b.getBlue() * t));
    }

    private static String hex(Color c) {
        return String.format("#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue());
    }
}
