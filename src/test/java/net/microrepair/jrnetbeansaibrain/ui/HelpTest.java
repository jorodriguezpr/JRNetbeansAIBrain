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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.text.html.HTMLDocument;
import javax.swing.text.html.HTMLEditorKit;
import net.microrepair.jrnetbeansaibrain.core.ChatClient;
import org.junit.jupiter.api.Test;

/** The help page: every topic link goes somewhere, the version is filled in, Swing can show it. */
class HelpTest {

    @Test
    void helpPageIsComplete() throws Exception {
        String html = HelpWindow.html();
        assertFalse(html.contains("@VERSION@"));
        assertTrue(html.contains(ChatClient.VERSION));
        Set<String> anchors = new HashSet<>();
        Matcher a = Pattern.compile("<a name=\"([\\w-]+)\">").matcher(html);
        while (a.find()) {
            anchors.add(a.group(1));
        }
        Matcher href = Pattern.compile("href=\"#([\\w-]+)\"").matcher(html);
        while (href.find()) {
            assertTrue(anchors.contains(href.group(1)), "no section for #" + href.group(1));
        }
        List<String[]> topics = HelpWindow.topics(html);
        assertTrue(topics.size() >= 18, "topics: " + topics.size());
        for (String must : new String[] {"start", "modes", "providers", "offline", "experts", "knowledge", "privacy",
            "forms", "settings", "trouble", "about"}) {
            assertTrue(anchors.contains(must), must);
        }
        // the chat's help links go to sections that exist
        assertTrue(anchors.contains("experts"));
        // Swing's HTML 3.2 renderer reads it
        HTMLEditorKit kit = new HTMLEditorKit();
        HTMLDocument doc = (HTMLDocument) kit.createDefaultDocument();
        kit.read(new StringReader(html), doc, 0);
        assertTrue(doc.getLength() > 10000);
        assertFalse(doc.getText(0, doc.getLength()).contains("&rarr;"));
    }

    @Test
    void aboutHasNoSecrets() {
        String about = AboutDialog.html();
        assertTrue(about.contains(ChatClient.VERSION) && about.contains("Apache License"));
        assertFalse(about.contains("@") && about.matches("(?s).*[\\w.]+@[\\w.]+\\.\\w+.*"), "no e-mail address");
        assertFalse(AboutDialog.facts().toLowerCase().contains("key"), "no keys in the copied details");
    }
}
