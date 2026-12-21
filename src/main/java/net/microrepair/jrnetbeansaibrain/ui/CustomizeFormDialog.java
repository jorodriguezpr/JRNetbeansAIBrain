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
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import javax.swing.BorderFactory;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import net.microrepair.jrnetbeansaibrain.core.Markdown;
import org.openide.DialogDescriptor;
import org.openide.DialogDisplayer;

/** Tools &gt; AI Brain &gt; Customize a Form...: which form, and what to change in plain words. */
final class CustomizeFormDialog {

    static final class Request {
        String id;
        String text;
    }

    private CustomizeFormDialog() {
    }

    /** The ids of the forms in resources/forms. */
    static List<String> forms(Path root) {
        Path dir = root.resolve("resources/forms");
        List<String> out = new ArrayList<>();
        if (Files.isDirectory(dir)) {
            try (Stream<Path> s = Files.list(dir)) {
                s.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".json")).sorted()
                        .forEach(n -> out.add(n.substring(0, n.length() - 5)));
            } catch (IOException ex) {
                return out;
            }
        }
        return out;
    }

    static Request show(List<String> ids, String selected, String ai) {
        JComboBox<String> form = new JComboBox<>(ids.toArray(new String[0]));
        if (ids.contains(selected)) {
            form.setSelectedItem(selected);
        }
        JTextArea text = new JTextArea(6, 60);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        JPanel top = new JPanel(new BorderLayout(8, 0));
        top.add(new JLabel("Form:"), BorderLayout.WEST);
        top.add(form, BorderLayout.CENTER);
        JPanel p = new JPanel(new BorderLayout(0, 8));
        p.setBorder(BorderFactory.createEmptyBorder(10, 10, 6, 10));
        p.add(top, BorderLayout.NORTH);
        JPanel mid = new JPanel(new BorderLayout(0, 4));
        mid.add(new JLabel("What do you want to change?"), BorderLayout.NORTH);
        mid.add(new JScrollPane(text), BorderLayout.CENTER);
        p.add(mid, BorderLayout.CENTER);
        p.add(new JLabel("<html>Examples:<br>&nbsp;- Make the e-mail required and add a hint under it<br>"
                + "&nbsp;- Add a question for the preferred pharmacy after the phone<br>"
                + "&nbsp;- Show \"Insurance company\" only when they have insurance<br>"
                + "&nbsp;- Add a section Vehicle with the plate, the model and a photo<br><br>"
                + "AI: " + Markdown.esc(ai) + ". You see every change before it is made.</html>"), BorderLayout.SOUTH);
        DialogDescriptor dd = new DialogDescriptor(p, "Customize a form");
        javax.swing.SwingUtilities.invokeLater(text::requestFocusInWindow);
        if (DialogDisplayer.getDefault().notify(dd) != DialogDescriptor.OK_OPTION || text.getText().isBlank()) {
            return null;
        }
        Request r = new Request();
        r.id = String.valueOf(form.getSelectedItem());
        r.text = text.getText().strip();
        return r;
    }
}
