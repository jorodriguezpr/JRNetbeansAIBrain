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
import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JMenuItem;
import net.microrepair.jrnetbeansaibrain.Settings;
import org.openide.awt.DynamicMenuContent;
import org.openide.awt.StatusDisplayer;
import org.openide.util.actions.Presenter;

/**
 * An action of the AI features: its menu item (Tools &gt; AI Brain, editor right-click) is hidden while the AI
 * features are off (Tools &gt; Options &gt; Advanced &gt; AI Brain), or shows {@link #offName()} when the action
 * also does something useful without AI. A shortcut or Quick Search that still reaches a hidden action only shows
 * {@link Settings#AI_OFF} in the status bar. Registered with {@code lazy = false}.
 */
public abstract class AiAction extends AbstractAction implements Presenter.Menu, Presenter.Popup {

    private final String onName;

    protected AiAction(String onName) {
        super(onName);
        this.onName = onName;
    }

    /** The menu text while the AI features are off; null (the default) hides the item. */
    protected String offName() {
        return null;
    }

    /** What the action does (the AI features are on, or {@link #offName()} is not null). */
    protected abstract void run(ActionEvent e);

    /** The menu text now, or null when the item is hidden. */
    final String currentName() {
        return Settings.aiEnabled() ? onName : offName();
    }

    @Override
    public final void actionPerformed(ActionEvent e) {
        if (currentName() == null) {
            StatusDisplayer.getDefault().setStatusText(Settings.AI_OFF);
            return;
        }
        run(e);
    }

    @Override
    public JMenuItem getMenuPresenter() {
        return new Item(this);
    }

    @Override
    public JMenuItem getPopupPresenter() {
        return new Item(this);
    }

    /** A menu item that is there only while its action is available (checked each time the menu opens). */
    private static final class Item extends JMenuItem implements DynamicMenuContent {
        private final AiAction action;

        Item(AiAction action) {
            super(action.onName);
            this.action = action;
            addActionListener(action::actionPerformed);
        }

        @Override
        public JComponent[] getMenuPresenters() {
            String n = action.currentName();
            if (n == null) {
                return new JComponent[0];
            }
            setText(n);
            return new JComponent[] {this};
        }

        @Override
        public JComponent[] synchMenuPresenters(JComponent[] items) {
            return getMenuPresenters();
        }
    }
}
