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

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.swing.text.BadLocationException;
import javax.swing.text.Document;
import net.microrepair.jrnetbeansaibrain.Settings;
import net.microrepair.jrnetbeansaibrain.core.expert.DbSchema;
import net.microrepair.jrnetbeansaibrain.core.expert.LaravelIndex;
import net.microrepair.jrnetbeansaibrain.core.expert.LaravelProfile;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.loaders.DataObject;

/** The Laravel project of an editor document, and its name index, for completion and Ctrl+click. */
final class LaravelEditor {

    private LaravelEditor() {
    }

    private static final Map<Path, Object[]> INDEX = new ConcurrentHashMap<>();

    /** The folder with "artisan" above the document's file, or null when the file is not in a Laravel project. */
    static Path root(Document doc) {
        Object sd = doc.getProperty(Document.StreamDescriptionProperty);
        FileObject fo = sd instanceof DataObject ? ((DataObject) sd).getPrimaryFile() : sd instanceof FileObject
                ? (FileObject) sd : null;
        File f = fo == null ? null : FileUtil.toFile(fo);
        Path p = f == null ? null : f.toPath().getParent();
        for (int i = 0; p != null && i < 12; i++, p = p.getParent()) {
            if (Files.isRegularFile(p.resolve("artisan")) && Files.isDirectory(p.resolve("app"))) {
                return p;
            }
        }
        return null;
    }

    /** The index of the project (looked at again at most every 4 seconds). */
    static LaravelIndex index(Path root) {
        Object[] c = INDEX.get(root);
        long now = System.currentTimeMillis();
        if (c != null && now - (Long) c[1] < 4000) {
            return (LaravelIndex) c[0];
        }
        LaravelProfile p = LaravelProfile.of(root, null).withDatabase(DbSchema.cached(root, "", schemaCache()));
        LaravelIndex x = LaravelIndex.of(p);
        INDEX.put(root, new Object[] {x, now});
        return x;
    }

    /** The index read again now (after the AI changed files), also kept for the editor. */
    static LaravelIndex fresh(Path root) {
        LaravelProfile p = LaravelProfile.of(root, null).withDatabase(DbSchema.cached(root, "", schemaCache()));
        LaravelIndex x = LaravelIndex.of(p);
        INDEX.put(root, new Object[] {x, System.currentTimeMillis()});
        return x;
    }

    /** Where the database structures are kept between NetBeans sessions. */
    static Path schemaCache() {
        return Settings.dataDir().resolve("schema");
    }

    static String text(Document doc) {
        try {
            return doc.getText(0, doc.getLength());
        } catch (BadLocationException ex) {
            return "";
        }
    }
}
