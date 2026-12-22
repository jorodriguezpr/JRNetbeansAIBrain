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
package net.microrepair.jrnetbeansaibrain.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

/**
 * Remembers what the tools changed during one message ("turn"), so that the whole turn can be undone
 * with one click: files get their old content back, created files and folders are removed, moves are
 * reversed. Before the first change of a turn the project's state can also be saved as a git stash entry
 * (without touching the files). Commands run by the agent cannot be undone; the turn says so.
 */
public final class ChangeJournal {

    /** One recorded change, undone in reverse order. */
    private abstract static class Op {
        abstract List<Path> paths();
    }

    /** A file is about to be written or deleted: its bytes before (null = it did not exist). */
    private static final class FileOp extends Op {
        final Path path;
        final byte[] before;

        FileOp(Path path, byte[] before) {
            this.path = path;
            this.before = before;
        }

        List<Path> paths() {
            return List.of(path);
        }
    }

    private static final class MoveOp extends Op {
        final Path from;
        final Path to;

        MoveOp(Path from, Path to) {
            this.from = from;
            this.to = to;
        }

        List<Path> paths() {
            return List.of(from, to);
        }
    }

    /** A folder that was created (undo: remove it when empty) or deleted (undo: create it). */
    private static final class DirOp extends Op {
        final Path dir;
        final boolean created;

        DirOp(Path dir, boolean created) {
            this.dir = dir;
            this.created = created;
        }

        List<Path> paths() {
            return List.of(dir);
        }
    }

    /** The changes of one message. */
    public static final class Turn {
        public final int id;
        private final List<Op> ops = new ArrayList<>();
        /** Hash of each touched path when the turn ended (-1 = absent, -2 = folder). */
        private final Map<Path, Long> after = new HashMap<>();
        private final Path root;
        public boolean commands;
        public String checkpoint = "";
        public boolean undone;

        Turn(int id, Path root) {
            this.id = id;
            this.root = root;
        }

        /** Project-relative paths of the files and folders this turn changed. */
        public List<String> paths() {
            Set<String> out = new LinkedHashSet<>();
            for (Op o : ops) {
                for (Path p : o.paths()) {
                    out.add(rel(root, p));
                }
            }
            return new ArrayList<>(out);
        }

        public boolean hasChanges() {
            return !ops.isEmpty();
        }

        /** The text a file had before this turn first changed it; null when the turn created it or never wrote it. */
        public String before(String relPath) {
            for (Op o : ops) {
                if (o instanceof FileOp && rel(root, ((FileOp) o).path).equals(relPath)) {
                    byte[] b = ((FileOp) o).before;
                    return b == null ? null : new String(b, java.nio.charset.StandardCharsets.UTF_8);
                }
            }
            return null;
        }

        /** Whether the turn created this file (it did not exist before). */
        public boolean created(String relPath) {
            for (Op o : ops) {
                if (o instanceof FileOp && rel(root, ((FileOp) o).path).equals(relPath)) {
                    return ((FileOp) o).before == null;
                }
            }
            return false;
        }

        public boolean isEmpty() {
            return ops.isEmpty() && !commands;
        }
    }

    /** What {@link #undo} did. */
    public static final class UndoResult {
        public final List<String> restored = new ArrayList<>();
        public final List<String> removed = new ArrayList<>();
        public final List<String> skipped = new ArrayList<>();
        public final List<String> failed = new ArrayList<>();

        public String summary() {
            StringBuilder b = new StringBuilder();
            if (!restored.isEmpty()) {
                b.append("Restored: ").append(String.join(", ", restored)).append(". ");
            }
            if (!removed.isEmpty()) {
                b.append("Removed: ").append(String.join(", ", removed)).append(". ");
            }
            if (!skipped.isEmpty()) {
                b.append("Not undone because they changed afterwards: ").append(String.join(", ", skipped))
                        .append(". ");
            }
            if (!failed.isEmpty()) {
                b.append("Failed: ").append(String.join("; ", failed)).append(". ");
            }
            return b.length() == 0 ? "Nothing to undo." : b.toString().trim();
        }
    }

    private final Path root;
    private final BooleanSupplier gitCheckpoint;
    private Turn cur;
    private int seq;
    private boolean checkpointTried;

    public ChangeJournal(Path root, BooleanSupplier gitCheckpoint) {
        this.root = root;
        this.gitCheckpoint = gitCheckpoint == null ? () -> false : gitCheckpoint;
    }

    /** Number the turns of this journal from {@code n} (keeps ids apart from another journal's). */
    public synchronized void numberFrom(int n) {
        seq = Math.max(seq, n);
    }

    public synchronized void begin() {
        cur = new Turn(++seq, root);
        checkpointTried = false;
    }

    /** End the turn; null when it changed nothing. */
    public synchronized Turn end() {
        Turn t = cur;
        cur = null;
        if (t == null || t.isEmpty()) {
            return null;
        }
        for (Op o : t.ops) {
            for (Path p : o.paths()) {
                t.after.put(p, state(p));
            }
        }
        return t;
    }

    /** The checkpoint text of the running turn ("" when none was made). */
    public synchronized String checkpoint() {
        return cur == null ? "" : cur.checkpoint;
    }

    private void checkpointOnce() {
        if (cur == null || checkpointTried) {
            return;
        }
        checkpointTried = true;
        if (gitCheckpoint.getAsBoolean() && Git.isRepo(root)) {
            String when = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
            cur.checkpoint = Git.checkpoint(root, "AI Brain checkpoint " + when);
        }
    }

    /** Call before writing or deleting a file. */
    public synchronized void file(Path p) throws IOException {
        if (cur == null) {
            return;
        }
        checkpointOnce();
        cur.ops.add(new FileOp(p, Files.isRegularFile(p) ? Files.readAllBytes(p) : null));
    }

    /** Create the folder and its missing parents, remembering the ones that did not exist. */
    public synchronized void mkdirs(Path dir) throws IOException {
        if (dir == null || Files.isDirectory(dir)) {
            return;
        }
        List<Path> missing = new ArrayList<>();
        for (Path d = dir; d != null && !Files.exists(d); d = d.getParent()) {
            missing.add(0, d);
        }
        Files.createDirectories(dir);
        if (cur != null) {
            checkpointOnce();
            for (Path d : missing) {
                cur.ops.add(new DirOp(d, true));
            }
        }
    }

    /** Call after a file or folder was moved. */
    synchronized void moved(Path from, Path to) {
        if (cur != null) {
            cur.ops.add(new MoveOp(from, to));
        }
    }

    /** Call before moving (makes the checkpoint). */
    synchronized void beforeMove() {
        checkpointOnce();
    }

    /** Call after an empty folder was deleted. */
    synchronized void dirDeleted(Path dir) {
        if (cur != null) {
            checkpointOnce();
            cur.ops.add(new DirOp(dir, false));
        }
    }

    /** Call before a command runs (its effects cannot be undone). */
    synchronized void command() {
        if (cur != null) {
            checkpointOnce();
            cur.commands = true;
        }
    }

    private static long state(Path p) {
        try {
            if (Files.isDirectory(p)) {
                return -2;
            }
            if (!Files.isRegularFile(p)) {
                return -1;
            }
            return Arrays.hashCode(Files.readAllBytes(p)) & 0xffffffffL;
        } catch (IOException ex) {
            return -3;
        }
    }

    static String rel(Path root, Path p) {
        try {
            return root.relativize(p).toString().replace('\\', '/');
        } catch (IllegalArgumentException ex) {
            return p.toString();
        }
    }

    /**
     * Undo a turn: newest change first. Paths that changed after the turn ended (by the developer or a later
     * message) are left alone and listed as skipped.
     */
    public static UndoResult undo(Turn t, Ide ide) {
        UndoResult r = new UndoResult();
        if (t == null || t.undone) {
            return r;
        }
        Ide id = ide == null ? Ide.NONE : ide;
        Set<Path> conflicts = new LinkedHashSet<>();
        for (Map.Entry<Path, Long> e : t.after.entrySet()) {
            if (state(e.getKey()) != e.getValue()) {
                conflicts.add(e.getKey());
            }
        }
        Set<String> restored = new LinkedHashSet<>();
        Set<String> removed = new LinkedHashSet<>();
        Set<String> skipped = new LinkedHashSet<>();
        for (int k = t.ops.size() - 1; k >= 0; k--) {
            Op o = t.ops.get(k);
            boolean blocked = false;
            for (Path p : o.paths()) {
                if (conflicts.contains(p)) {
                    blocked = true;
                    skipped.add(rel(t.root, p));
                }
            }
            if (blocked) {
                continue;
            }
            try {
                if (o instanceof FileOp) {
                    FileOp f = (FileOp) o;
                    String rp = rel(t.root, f.path);
                    if (f.before == null) {
                        if (Files.isRegularFile(f.path)) {
                            Files.delete(f.path);
                            removed.add(rp);
                            restored.remove(rp);
                        }
                    } else {
                        String text = new String(f.before, StandardCharsets.UTF_8);
                        String norm = text.replace("\r\n", "\n");
                        if (norm.startsWith("﻿")) {
                            norm = norm.substring(1);
                        }
                        if (!Files.isRegularFile(f.path) || !id.replaceOpenText(f.path, norm)) {
                            if (f.path.getParent() != null) {
                                Files.createDirectories(f.path.getParent());
                            }
                            Files.write(f.path, f.before);
                        }
                        restored.add(rp);
                        removed.remove(rp);
                    }
                    id.refresh(f.path.getParent() == null ? t.root : f.path.getParent());
                } else if (o instanceof MoveOp) {
                    MoveOp m = (MoveOp) o;
                    if (Files.exists(m.to) && !Files.exists(m.from)) {
                        if (m.from.getParent() != null) {
                            Files.createDirectories(m.from.getParent());
                        }
                        Files.move(m.to, m.from);
                        restored.add(rel(t.root, m.from));
                        id.refresh(m.from.getParent() == null ? t.root : m.from.getParent());
                        id.refresh(m.to.getParent() == null ? t.root : m.to.getParent());
                    } else {
                        skipped.add(rel(t.root, m.to));
                    }
                } else if (o instanceof DirOp) {
                    DirOp d = (DirOp) o;
                    if (d.created) {
                        if (Files.isDirectory(d.dir) && isEmptyDir(d.dir)) {
                            Files.delete(d.dir);
                            removed.add(rel(t.root, d.dir) + "/");
                        }
                    } else if (!Files.exists(d.dir)) {
                        Files.createDirectories(d.dir);
                        restored.add(rel(t.root, d.dir) + "/");
                    }
                    id.refresh(d.dir.getParent() == null ? t.root : d.dir.getParent());
                }
            } catch (IOException | RuntimeException ex) {
                r.failed.add(o.paths().get(0).getFileName() + ": " + ex.getMessage());
            }
        }
        r.restored.addAll(restored);
        r.removed.addAll(removed);
        r.skipped.addAll(skipped);
        t.undone = true;
        return r;
    }

    private static boolean isEmptyDir(Path d) throws IOException {
        try (Stream<Path> s = Files.list(d)) {
            return s.findAny().isEmpty();
        }
    }
}
