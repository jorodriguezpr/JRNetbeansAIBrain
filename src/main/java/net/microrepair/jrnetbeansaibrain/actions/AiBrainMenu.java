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

import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import net.microrepair.jrnetbeansaibrain.core.WorkMode;
import net.microrepair.jrnetbeansaibrain.ui.ChatTopComponent;
import net.microrepair.jrnetbeansaibrain.ui.ProvidersPanel;
import org.netbeans.api.options.OptionsDisplayer;
import org.openide.awt.ActionID;
import org.openide.awt.ActionReference;
import org.openide.awt.ActionRegistration;

/** The Tools &gt; AI Brain menu (the folder name comes from layer.xml). */
public final class AiBrainMenu {

    private AiBrainMenu() {
    }

    @ActionID(category = "Tools", id = "net.microrepair.jrnetbeansaibrain.menu.Open")
    @ActionRegistration(displayName = "Open AI Brain Chat", lazy = false)
    @ActionReference(path = "Menu/Tools/JRAIBrain", position = 100)
    public static final class Open extends AiAction {
        public Open() {
            super("Open AI Brain Chat");
        }

        @Override
        protected String offName() {
            return "Open AI Brain (Laravel Tools, AI Off)";
        }

        @Override
        protected void run(ActionEvent e) {
            ChatTopComponent.openChat();
        }
    }

    @ActionID(category = "Tools", id = "net.microrepair.jrnetbeansaibrain.menu.Chat")
    @ActionRegistration(displayName = "Chat Mode (answers, no changes)", lazy = false)
    @ActionReference(path = "Menu/Tools/JRAIBrain", position = 200, separatorBefore = 150)
    public static final class Chat extends AiAction {
        public Chat() {
            super("Chat Mode (answers, no changes)");
        }

        @Override
        protected void run(ActionEvent e) {
            ChatTopComponent.openChat().setWorkMode(WorkMode.CHAT);
        }
    }

    @ActionID(category = "Tools", id = "net.microrepair.jrnetbeansaibrain.menu.Plan")
    @ActionRegistration(displayName = "Plan Mode (plan first, then approve)", lazy = false)
    @ActionReference(path = "Menu/Tools/JRAIBrain", position = 210)
    public static final class Plan extends AiAction {
        public Plan() {
            super("Plan Mode (plan first, then approve)");
        }

        @Override
        protected void run(ActionEvent e) {
            ChatTopComponent.openChat().setWorkMode(WorkMode.PLAN);
        }
    }

    @ActionID(category = "Tools", id = "net.microrepair.jrnetbeansaibrain.menu.Agent")
    @ActionRegistration(displayName = "Agent Mode (does the work)", lazy = false)
    @ActionReference(path = "Menu/Tools/JRAIBrain", position = 220)
    public static final class Agent extends AiAction {
        public Agent() {
            super("Agent Mode (does the work)");
        }

        @Override
        protected void run(ActionEvent e) {
            ChatTopComponent.openChat().setWorkMode(WorkMode.AGENT);
        }
    }

    @ActionID(category = "Tools", id = "net.microrepair.jrnetbeansaibrain.menu.Task")
    @ActionRegistration(displayName = "Laravel Task Mode (guided, step by step)", lazy = false)
    @ActionReference(path = "Menu/Tools/JRAIBrain", position = 230)
    public static final class Task extends AiAction {
        public Task() {
            super("Laravel Task Mode (guided, step by step)");
        }

        @Override
        protected void run(ActionEvent e) {
            ChatTopComponent.openChat().setWorkMode(WorkMode.TASK);
        }
    }

    @ActionID(category = "Tools", id = "net.microrepair.jrnetbeansaibrain.menu.ExpertReviewFile")
    @ActionRegistration(displayName = "Laravel Expert: Review This File (no AI)")
    @ActionReference(path = "Menu/Tools/JRAIBrain", position = 235, separatorBefore = 233)
    public static final class ExpertReviewFile implements ActionListener {
        @Override
        public void actionPerformed(ActionEvent e) {
            ChatTopComponent.openChat().quick("/expert review this file", WorkMode.CHAT);
        }
    }

    @ActionID(category = "Tools", id = "net.microrepair.jrnetbeansaibrain.menu.ExpertReviewProject")
    @ActionRegistration(displayName = "Laravel Expert: Review the Project (no AI)")
    @ActionReference(path = "Menu/Tools/JRAIBrain", position = 236)
    public static final class ExpertReviewProject implements ActionListener {
        @Override
        public void actionPerformed(ActionEvent e) {
            ChatTopComponent.openChat().quick("/expert review the project", WorkMode.CHAT);
        }
    }

    @ActionID(category = "Tools", id = "net.microrepair.jrnetbeansaibrain.menu.ExpertImproveFile")
    @ActionRegistration(displayName = "Laravel Expert: Apply the Automatic Fixes to This File")
    @ActionReference(path = "Menu/Tools/JRAIBrain", position = 237)
    public static final class ExpertImproveFile implements ActionListener {
        @Override
        public void actionPerformed(ActionEvent e) {
            ChatTopComponent.openChat().quick("/expert improve this file", WorkMode.AGENT);
        }
    }

    @ActionID(category = "Tools", id = "net.microrepair.jrnetbeansaibrain.menu.DuplicateTab")
    @ActionRegistration(displayName = "Laravel Expert: Duplicate a Tab...")
    @ActionReference(path = "Menu/Tools/JRAIBrain", position = 2375)
    public static final class DuplicateTab implements ActionListener {
        @Override
        public void actionPerformed(ActionEvent e) {
            ChatTopComponent.openChat().duplicateTab();
        }
    }

    @ActionID(category = "Tools", id = "net.microrepair.jrnetbeansaibrain.menu.DuplicatePage")
    @ActionRegistration(displayName = "Laravel Expert: Duplicate a Page / Form...")
    @ActionReference(path = "Menu/Tools/JRAIBrain", position = 2376)
    public static final class DuplicatePage implements ActionListener {
        @Override
        public void actionPerformed(ActionEvent e) {
            ChatTopComponent.openChat().duplicatePage();
        }
    }

    @ActionID(category = "Tools", id = "net.microrepair.jrnetbeansaibrain.menu.FromTable")
    @ActionRegistration(displayName = "Laravel Expert: Generate from a Database Table...")
    @ActionReference(path = "Menu/Tools/JRAIBrain", position = 2377)
    public static final class FromTable implements ActionListener {
        @Override
        public void actionPerformed(ActionEvent e) {
            ChatTopComponent.openChat().generateFromTable();
        }
    }

    @ActionID(category = "Tools", id = "net.microrepair.jrnetbeansaibrain.menu.MoreGenerators")
    @ActionRegistration(displayName = "Laravel Expert: More Generators...")
    @ActionReference(path = "Menu/Tools/JRAIBrain", position = 2378)
    public static final class MoreGenerators implements ActionListener {
        @Override
        public void actionPerformed(ActionEvent e) {
            ChatTopComponent.openChat().moreGenerators();
        }
    }

    /** 0.11.0: the drag-and-drop Visual Builder (works with the AI off; the AI chosen here helps when it is on). */
    @ActionID(category = "Tools", id = "net.microrepair.jrnetbeansaibrain.menu.VisualBuilder")
    @ActionRegistration(displayName = "Visual Builder (Drag and Drop Laravel Pages)...")
    @ActionReference(path = "Menu/Tools/JRAIBrain", position = 2379)
    public static final class VisualBuilder implements ActionListener {
        @Override
        public void actionPerformed(ActionEvent e) {
            ChatTopComponent.openChat().visualBuilder();
        }
    }

    @ActionID(category = "Tools", id = "net.microrepair.jrnetbeansaibrain.menu.CheckNames")
    @ActionRegistration(displayName = "Laravel Expert: Find Wrong Route and View Names")
    @ActionReference(path = "Menu/Tools/JRAIBrain", position = 2380)
    public static final class CheckNames implements ActionListener {
        @Override
        public void actionPerformed(ActionEvent e) {
            ChatTopComponent.openChat().quick("/expert check the route and view names", WorkMode.AGENT);
        }
    }

    @ActionID(category = "Tools", id = "net.microrepair.jrnetbeansaibrain.menu.LaravelDocs")
    @ActionRegistration(displayName = "Laravel Docs (offline)...")
    @ActionReference(path = "Menu/Tools/JRAIBrain", position = 2381)
    public static final class LaravelDocs implements ActionListener {
        @Override
        public void actionPerformed(ActionEvent e) {
            ChatTopComponent.openChat().openDocs();
        }
    }

    @ActionID(category = "Tools", id = "net.microrepair.jrnetbeansaibrain.menu.ExpertVersion")
    @ActionRegistration(displayName = "Laravel Expert: Version and Upgrade Check")
    @ActionReference(path = "Menu/Tools/JRAIBrain", position = 238)
    public static final class ExpertVersion implements ActionListener {
        @Override
        public void actionPerformed(ActionEvent e) {
            ChatTopComponent.openChat().quick("/expert upgrade", WorkMode.CHAT);
        }
    }

    @ActionID(category = "Tools", id = "net.microrepair.jrnetbeansaibrain.menu.NewProject")
    @ActionRegistration(displayName = "New Project with AI...", lazy = false)
    @ActionReference(path = "Menu/Tools/JRAIBrain", position = 300, separatorBefore = 250)
    public static final class NewProject extends AiAction {
        public NewProject() {
            super("New Project with AI...");
        }

        @Override
        protected void run(ActionEvent e) {
            ChatTopComponent.openChat().startNewProject();
        }
    }

    @ActionID(category = "Tools", id = "net.microrepair.jrnetbeansaibrain.menu.FormFromDocument")
    @ActionRegistration(displayName = "Form from PDF/DOCX...")
    @ActionReference(path = "Menu/Tools/JRAIBrain", position = 305)
    public static final class FormFromDocument implements ActionListener {
        @Override
        public void actionPerformed(ActionEvent e) {
            ChatTopComponent.openChat().formFromDocument();
        }
    }

    @ActionID(category = "Tools", id = "net.microrepair.jrnetbeansaibrain.menu.CustomizeForm")
    @ActionRegistration(displayName = "Customize a Form...", lazy = false)
    @ActionReference(path = "Menu/Tools/JRAIBrain", position = 307)
    public static final class CustomizeForm extends AiAction {
        public CustomizeForm() {
            super("Customize a Form...");
        }

        @Override
        protected void run(ActionEvent e) {
            ChatTopComponent.openChat().customizeForm();
        }
    }

    @ActionID(category = "Tools", id = "net.microrepair.jrnetbeansaibrain.menu.FixLastError")
    @ActionRegistration(displayName = "Fix the Last Laravel Error...")
    @ActionReference(path = "Menu/Tools/JRAIBrain", position = 330)
    public static final class FixLastError implements ActionListener {
        @Override
        public void actionPerformed(ActionEvent e) {
            ChatTopComponent.openChat().fixLastError();
        }
    }

    @ActionID(category = "Tools", id = "net.microrepair.jrnetbeansaibrain.menu.RunTests")
    @ActionRegistration(displayName = "Run Tests and Fix", lazy = false)
    @ActionReference(path = "Menu/Tools/JRAIBrain", position = 340)
    public static final class RunTests extends AiAction {
        public RunTests() {
            super("Run Tests and Fix");
        }

        @Override
        protected String offName() {
            return "Run Tests";
        }

        @Override
        protected void run(ActionEvent e) {
            ChatTopComponent.openChat().runTests();
        }
    }

    @ActionID(category = "Tools", id = "net.microrepair.jrnetbeansaibrain.menu.Offline")
    @ActionRegistration(displayName = "Work Offline / Online", lazy = false)
    @ActionReference(path = "Menu/Tools/JRAIBrain", position = 390, separatorBefore = 350)
    public static final class Offline extends AiAction {
        public Offline() {
            super("Work Offline / Online");
        }

        @Override
        protected void run(ActionEvent e) {
            ChatTopComponent c = ChatTopComponent.openChat();
            c.setOffline(!c.isOffline(), false);
        }
    }

    @ActionID(category = "Tools", id = "net.microrepair.jrnetbeansaibrain.menu.Providers")
    @ActionRegistration(displayName = "AI Providers...", lazy = false)
    @ActionReference(path = "Menu/Tools/JRAIBrain", position = 400)
    public static final class Providers extends AiAction {
        public Providers() {
            super("AI Providers...");
        }

        @Override
        protected void run(ActionEvent e) {
            if (ProvidersPanel.showDialog()) {
                org.openide.windows.TopComponent tc = org.openide.windows.WindowManager.getDefault()
                        .findTopComponent("JRAIBrainChat");
                if (tc instanceof ChatTopComponent && tc.isOpened()) {
                    ((ChatTopComponent) tc).providersChanged();
                }
            }
        }
    }

    @ActionID(category = "Tools", id = "net.microrepair.jrnetbeansaibrain.menu.Settings")
    @ActionRegistration(displayName = "Settings...")
    @ActionReference(path = "Menu/Tools/JRAIBrain", position = 410)
    public static final class SettingsAction implements ActionListener {
        @Override
        public void actionPerformed(ActionEvent e) {
            OptionsDisplayer.getDefault().open("Advanced/JRAIBrain");
        }
    }

    @ActionID(category = "Tools", id = "net.microrepair.jrnetbeansaibrain.menu.Help")
    @ActionRegistration(displayName = "Help")
    @ActionReference(path = "Menu/Tools/JRAIBrain", position = 600, separatorBefore = 550)
    public static final class Help implements ActionListener {
        @Override
        public void actionPerformed(ActionEvent e) {
            net.microrepair.jrnetbeansaibrain.ui.HelpWindow.show("");
        }
    }

    @ActionID(category = "Tools", id = "net.microrepair.jrnetbeansaibrain.menu.About")
    @ActionRegistration(displayName = "About JR NetBeans AI Brain")
    @ActionReference(path = "Menu/Tools/JRAIBrain", position = 610)
    public static final class About implements ActionListener {
        @Override
        public void actionPerformed(ActionEvent e) {
            net.microrepair.jrnetbeansaibrain.ui.AboutDialog.show();
        }
    }
}
