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

import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Set;
import javax.swing.text.Document;
import net.microrepair.jrnetbeansaibrain.Settings;
import net.microrepair.jrnetbeansaibrain.core.expert.NameContext;
import org.netbeans.api.editor.mimelookup.MimeRegistration;
import org.netbeans.api.editor.mimelookup.MimeRegistrations;
import org.netbeans.lib.editor.hyperlink.spi.HyperlinkProviderExt;
import org.netbeans.lib.editor.hyperlink.spi.HyperlinkType;
import org.openide.awt.StatusDisplayer;

/**
 * Ctrl+click on a Laravel name opens what it names: route('x') opens the controller method of the route (the
 * tooltip also shows the route's line), view('a.b') and @include('a.b') open the Blade file, config('a.b') and
 * __('a.b') open the line of the key, &lt;x-alert&gt; opens the component. A name that does not exist is
 * underlined too and its tooltip says so, so a typo shows before the page is opened.
 */
@MimeRegistrations({
    @MimeRegistration(mimeType = "text/x-php5", service = HyperlinkProviderExt.class),
    @MimeRegistration(mimeType = "text/x-blade", service = HyperlinkProviderExt.class)
})
public final class LaravelHyperlinkProvider implements HyperlinkProviderExt {

    @Override
    public Set<HyperlinkType> getSupportedHyperlinkTypes() {
        return EnumSet.of(HyperlinkType.GO_TO_DECLARATION);
    }

    private static NameContext.Target target(Document doc, int offset) {
        if (!Settings.laravelEditor()) {
            return null;
        }
        Path root = LaravelEditor.root(doc);
        if (root == null) {
            return null;
        }
        try {
            return NameContext.target(LaravelEditor.text(doc), offset, LaravelEditor.index(root));
        } catch (RuntimeException ex) {
            return null;
        }
    }

    @Override
    public boolean isHyperlinkPoint(Document doc, int offset, HyperlinkType type) {
        return target(doc, offset) != null;
    }

    @Override
    public int[] getHyperlinkSpan(Document doc, int offset, HyperlinkType type) {
        NameContext.Target t = target(doc, offset);
        return t == null ? null : new int[] {t.start, t.end};
    }

    @Override
    public void performClickAction(Document doc, int offset, HyperlinkType type) {
        NameContext.Target t = target(doc, offset);
        if (t == null) {
            return;
        }
        if (t.file.isEmpty()) {
            StatusDisplayer.getDefault().setStatusText("AI Brain: the " + t.kind + " '" + t.name
                    + "' does not exist in this project.");
            return;
        }
        Path root = LaravelEditor.root(doc);
        if (root != null) {
            new NbIde().open(root.resolve(t.file), t.line);
        }
    }

    @Override
    public String getTooltipText(Document doc, int offset, HyperlinkType type) {
        NameContext.Target t = target(doc, offset);
        if (t == null) {
            return null;
        }
        if (t.file.isEmpty()) {
            return "<html>The " + t.kind + " <b>" + esc(t.name) + "</b> does not exist in this project.";
        }
        return "<html><b>" + esc(t.name) + "</b> (" + t.kind + ")<br>" + esc(t.file + ":" + t.line)
                + (t.detail.isEmpty() ? "" : "<br>" + esc(t.detail));
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
