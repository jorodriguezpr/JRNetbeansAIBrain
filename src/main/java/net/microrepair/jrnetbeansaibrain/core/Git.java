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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The few git commands the plugin runs itself (checkpoints). The model's commands go through run_command. */
public final class Git {

    private Git() {
    }

    /** Exit code and merged output; exit -1 when git could not start or timed out. */
    public static final class Result {
        public final int exit;
        public final String output;

        Result(int exit, String output) {
            this.exit = exit;
            this.output = output;
        }

        public boolean ok() {
            return exit == 0;
        }
    }

    public static boolean isRepo(Path root) {
        return root != null && Files.exists(root.resolve(".git"));
    }

    public static Result run(Path dir, List<String> args, int timeoutSec) {
        try {
            List<String> cmd = new java.util.ArrayList<>();
            cmd.add("git");
            cmd.addAll(args);
            ProcessBuilder pb = new ProcessBuilder(cmd).redirectErrorStream(true).directory(dir.toFile());
            Process p = pb.start();
            p.getOutputStream().close();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Thread reader = new Thread(() -> {
                try (InputStream in = p.getInputStream()) {
                    in.transferTo(out);
                } catch (IOException ignored) {
                    // process ended
                }
            }, "jrnetbeansaibrain-git");
            reader.setDaemon(true);
            reader.start();
            if (!p.waitFor(timeoutSec, TimeUnit.SECONDS)) {
                p.descendants().forEach(ProcessHandle::destroyForcibly);
                p.destroyForcibly();
                return new Result(-1, "git timed out after " + timeoutSec + " s");
            }
            reader.join(2000);
            return new Result(p.exitValue(), out.toString(StandardCharsets.UTF_8).replace("\r\n", "\n").strip());
        } catch (IOException e) {
            return new Result(-1, "could not run git: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Result(-1, "interrupted");
        }
    }

    private static final Pattern SHA = Pattern.compile("(?m)^([0-9a-f]{40})\\s*$");

    /**
     * Save the current state as a git stash entry WITHOUT touching the working tree (git stash create +
     * store). Untracked files are not in it. Returns a description, or an error text starting with "!".
     */
    public static String checkpoint(Path root, String message) {
        Result c = run(root, List.of("stash", "create", message), 60);
        if (!c.ok()) {
            return "!" + c.output;
        }
        Matcher m = SHA.matcher(c.output);
        String sha = "";
        while (m.find()) {
            sha = m.group(1);
        }
        if (sha.isEmpty()) {
            Result h = run(root, List.of("rev-parse", "--short", "HEAD"), 30);
            return h.ok() ? "no uncommitted changes; the last commit " + h.output.strip() + " is the checkpoint"
                    : "!" + h.output;
        }
        Result s = run(root, List.of("stash", "store", "-m", message, sha), 60);
        return s.ok() ? "saved as git stash " + sha.substring(0, 10) + " (see git stash list)" : "!" + s.output;
    }
}
