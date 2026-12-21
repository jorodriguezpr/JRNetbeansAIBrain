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
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Runs the offline model without Ollama: the official llama.cpp server (one small program) and one model file, both
 * downloaded once from their publishers and checked by SHA-256. The program starts with the first offline question,
 * listens only on this PC behind a random key, and ends after some idle minutes or when NetBeans closes.
 */
public class LocalRunner {

    /** A model the runner can download. Both have the Apache 2.0 license. */
    public enum Model {
        QWEN_7B("Qwen2.5 Coder 7B (4.7 GB, needs about 6 GB of free memory)", "qwen2.5-coder 7B",
                "Qwen/Qwen2.5-Coder-7B-Instruct-GGUF", "13fb94bfda8c8cf22497dc57b78f391a9acb426a",
                "qwen2.5-coder-7b-instruct-q4_k_m.gguf", 4683073536L,
                "509287f78cb4d4cf6b3843734733b914b2c158e43e22a7f4bf5e963800894d3c"),
        QWEN_1_5B("Qwen2.5 Coder 1.5B (1.1 GB, faster, makes more mistakes)", "qwen2.5-coder 1.5B",
                "Qwen/Qwen2.5-Coder-1.5B-Instruct-GGUF", "f86cb2c1fa58255f8052cc32aeede1b7482d4361",
                "qwen2.5-coder-1.5b-instruct-q4_k_m.gguf", 1117320768L,
                "cc324af070c2ecbfd324a30884d2f951a7ff756aba85cb811a6ec436933bb046");

        public final String label;
        public final String shortName;
        final String url;
        final String file;
        final long size;
        final String sha256;

        Model(String label, String shortName, String repo, String revision, String file, long size, String sha256) {
            this.label = label;
            this.shortName = shortName;
            this.url = "https://huggingface.co/" + repo + "/resolve/" + revision + "/" + file;
            this.file = file;
            this.size = size;
            this.sha256 = sha256;
        }

        public static Model parse(String s) {
            return QWEN_1_5B.name().equals(s) ? QWEN_1_5B : QWEN_7B;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    /** The stable llama.cpp release 1.2.0. */
    private static final String BUILD = "b13368";
    private static final long START_SECONDS = 300;

    private final Path dir;
    private final int idleMinutes;
    private Process process;
    private Model running;
    private int port;
    private String key = "";
    private int users;
    private long lastUse;
    private ScheduledExecutorService idle;
    private volatile String status = "";
    private volatile boolean installing;
    private volatile boolean cancelInstall;

    public LocalRunner(Path dir, int idleMinutes) {
        this.dir = dir;
        this.idleMinutes = idleMinutes;
    }

    public Path folder() {
        return dir;
    }

    public static boolean supported() {
        return CommandRunner.WINDOWS && (arm() || System.getProperty("os.arch", "").contains("64"));
    }

    private static boolean arm() {
        return System.getProperty("os.arch", "").toLowerCase(Locale.ROOT).contains("aarch64");
    }

    private Path programDir() {
        return dir.resolve("llama.cpp-" + BUILD);
    }

    /** The command that starts the server, without its arguments (tests use another program). */
    List<String> program() {
        return List.of(programDir().resolve("llama-server.exe").toString());
    }

    boolean programInstalled() {
        return Files.isRegularFile(programDir().resolve("llama-server.exe"));
    }

    private Path modelFile(Model m) {
        return dir.resolve("models").resolve(m.file);
    }

    public boolean installed(Model m) {
        return programInstalled() && Files.isRegularFile(modelFile(m));
    }

    // ---------------------------------------------------------------- install

    public boolean installing() {
        return installing;
    }

    /** Progress or result of the last install, for the settings page. */
    public String status() {
        return status;
    }

    public void cancelInstall() {
        cancelInstall = true;
    }

    /** Download what is missing. An interrupted download continues where it stopped. Blocks: use a worker thread. */
    public void install(Model m) throws IOException {
        synchronized (this) {
            if (installing) {
                throw new IOException("An install is already running.");
            }
            installing = true;
            cancelInstall = false;
        }
        try {
            if (!supported()) {
                throw new IOException("The built-in runner is only for 64-bit Windows. Use Ollama on this system.");
            }
            Files.createDirectories(dir.resolve("models"));
            if (!programInstalled()) {
                String name = "llama-" + BUILD + "-bin-win-cpu-" + (arm() ? "arm64" : "x64") + ".zip";
                Path zip = dir.resolve(name);
                download("https://github.com/ggml-org/llama.cpp/releases/download/" + BUILD + "/" + name, zip,
                        arm() ? 15285060L : 27446602L, arm()
                        ? "657c75770f99e64ad1be8714244af0889e68fa77cb12fc080867e497286c7598"
                        : "6ddc1b22f4d41c191097cb1474e6ccc64d76f006c2b178cb04c61e64cddc103f", "the runner");
                unpack(zip, programDir());
                Files.deleteIfExists(zip);
            }
            Path file = modelFile(m);
            if (!Files.isRegularFile(file) && !linkFromOllama(m, file)) {
                download(m.url, file, m.size, m.sha256, m.shortName);
            }
            status = "Ready: " + m.shortName + " is installed.";
        } catch (IOException ex) {
            status = ex.getMessage();
            throw ex;
        } finally {
            installing = false;
        }
    }

    /** Ollama may already have the 7B model: a hard link uses the same file without another 4.7 GB. */
    private boolean linkFromOllama(Model m, Path file) {
        if (m != Model.QWEN_7B) {
            return false;
        }
        try {
            String home = System.getenv("OLLAMA_MODELS");
            Path models = home == null || home.isBlank() ? Path.of(System.getProperty("user.home"), ".ollama", "models")
                    : Path.of(home);
            Map<String, Object> manifest = Json.parseObjectOrNull(Files.readString(
                    models.resolve("manifests/registry.ollama.ai/library/qwen2.5-coder/7b"), StandardCharsets.UTF_8));
            Object layers = manifest == null ? null : manifest.get("layers");
            if (layers instanceof List) {
                for (Object o : (List<?>) layers) {
                    String type = o instanceof Map ? String.valueOf(((Map<?, ?>) o).get("mediaType")) : "";
                    String digest = o instanceof Map ? String.valueOf(((Map<?, ?>) o).get("digest")) : "";
                    if (type.endsWith("image.model") && digest.matches("sha256:[0-9a-f]{64}")) {
                        Path blob = models.resolve("blobs").resolve(digest.replace(':', '-'));
                        if (Files.size(blob) > 1_000_000_000L) {
                            status = "Checking the copy that Ollama has ...";
                            if (sha256(blob).equals(digest.substring(7))) {
                                Files.createLink(file, blob);
                                return true;
                            }
                        }
                    }
                }
            }
        } catch (IOException | RuntimeException ex) {
            // no Ollama, or its models are on another drive: download
        }
        return false;
    }

    void download(String url, Path target, long size, String sha, String what) throws IOException {
        Path part = target.resolveSibling(target.getFileName() + ".part");
        long have = Files.isRegularFile(part) ? Files.size(part) : 0;
        if (have > size) {
            Files.delete(part);
            have = 0;
        }
        long free = Files.getFileStore(target.getParent()).getUsableSpace();
        if (free < size - have + 1_000_000_000L) {
            throw new IOException("Not enough space on the disk for " + what + ": it needs " + gb(size - have)
                    + " and 1 GB to spare, and " + gb(free) + " is free.");
        }
        HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(20)).build();
        int failures = 0;
        while (have < size) {
            long before = have;
            try {
                HttpRequest.Builder rb = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(60))
                        .header("User-Agent", "JRNetbeansAIBrain/" + ChatClient.VERSION);
                if (have > 0) {
                    rb.header("Range", "bytes=" + have + "-");
                }
                HttpResponse<InputStream> r = http.send(rb.build(), HttpResponse.BodyHandlers.ofInputStream());
                try (InputStream in = r.body()) {
                    if (r.statusCode() == HttpURLConnection.HTTP_OK) {
                        have = 0; // the server sends the whole file
                    } else if (r.statusCode() != HttpURLConnection.HTTP_PARTIAL) {
                        throw new IOException("the server answered HTTP " + r.statusCode());
                    }
                    have = copy(in, part, have, size, what);
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IOException("The install was stopped.", ex);
            } catch (IOException ex) {
                stopIfCancelled();
                have = Files.isRegularFile(part) ? Files.size(part) : 0;
                failures = have > before ? 0 : failures + 1;
                if (failures >= 4) {
                    throw new IOException("Downloading " + what + " failed: " + ex.getMessage() + ". Press Install to "
                            + "continue from " + gb(have) + ".", ex);
                }
                pause(2000L * (failures + 1));
            }
        }
        status = "Checking " + what + " ...";
        if (have != size || !sha256(part).equals(sha)) {
            Files.delete(part);
            throw new IOException("The download of " + what + " is damaged (its checksum is wrong) and was deleted. "
                    + "Press Install to try again.");
        }
        Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
    }

    private long copy(InputStream in, Path part, long from, long size, String what) throws IOException {
        long have = from;
        byte[] buf = new byte[1 << 16];
        try (OutputStream out = from > 0 ? Files.newOutputStream(part, StandardOpenOption.APPEND)
                : Files.newOutputStream(part)) {
            int n;
            while ((n = in.read(buf)) > 0) {
                stopIfCancelled();
                if (have + n > size) {
                    throw new IOException("the file is larger than expected");
                }
                out.write(buf, 0, n);
                have += n;
                status = "Downloading " + what + ": " + have * 100 / size + "% of " + gb(size);
            }
        }
        if (have < size) {
            throw new IOException("the connection closed");
        }
        return have;
    }

    private void stopIfCancelled() throws IOException {
        if (cancelInstall) {
            throw new IOException("Stopped. Press Install to continue the download later.");
        }
    }

    private static void pause(long ms) throws IOException {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException("Stopped.", ex);
        }
    }

    private static String gb(long bytes) {
        return bytes < 100_000_000L ? bytes / 1_000_000 + " MB" : String.format(Locale.ROOT, "%.1f GB", bytes / 1e9);
    }

    private String sha256(Path p) throws IOException {
        try (InputStream in = Files.newInputStream(p)) {
            MessageDigest d = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[1 << 20];
            int n;
            while ((n = in.read(buf)) > 0) {
                stopIfCancelled();
                d.update(buf, 0, n);
            }
            return HexFormat.of().formatHex(d.digest());
        } catch (NoSuchAlgorithmException ex) {
            throw new IOException(ex);
        }
    }

    /** Unpack in a temporary folder first, so a stopped install never looks complete. */
    static void unpack(Path zip, Path target) throws IOException {
        Path tmp = target.resolveSibling(target.getFileName() + ".new");
        Files.createDirectories(tmp);
        try (ZipInputStream in = new ZipInputStream(Files.newInputStream(zip))) {
            ZipEntry e;
            while ((e = in.getNextEntry()) != null) {
                Path p = tmp.resolve(e.getName()).normalize();
                if (!p.startsWith(tmp)) {
                    throw new IOException("Unexpected file in the download: " + e.getName());
                }
                if (e.isDirectory()) {
                    Files.createDirectories(p);
                } else {
                    Files.createDirectories(p.getParent());
                    Files.copy(in, p, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
        Files.move(tmp, target);
    }

    // ---------------------------------------------------------------- run

    /**
     * Start the server when it is not running and give a client for it. Call {@link #release()} after the answer.
     *
     * @param stop true = the developer pressed Stop
     */
    public ChatClient acquire(Model m, int contextTokens, int answerTokens, BooleanSupplier stop) throws IOException {
        synchronized (this) {
            if (process == null || !process.isAlive() || running != m) {
                stopServer();
                start(m, contextTokens);
            }
            users++;
        }
        try {
            waitReady(stop);
        } catch (IOException ex) {
            synchronized (this) {
                users--;
                stopServer();
            }
            throw ex;
        }
        ChatClient c = new OpenAiClient("http://127.0.0.1:" + port + "/v1", key, m.shortName, 0.2, 300)
                .answerLimit(answerTokens);
        return c.named("Offline");
    }

    public synchronized void release() {
        users = Math.max(0, users - 1);
        lastUse = System.currentTimeMillis();
        if (idle == null) {
            idle = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "JRNetbeansAIBrain-runner-idle");
                t.setDaemon(true);
                return t;
            });
            idle.scheduleWithFixedDelay(this::stopWhenIdle, 30, 30, TimeUnit.SECONDS);
        }
    }

    private synchronized void stopWhenIdle() {
        if (users == 0 && System.currentTimeMillis() - lastUse > idleMinutes * 60_000L) {
            stopServer();
        }
    }

    public synchronized boolean isRunning() {
        return process != null && process.isAlive();
    }

    /** End the server now and free its memory. */
    public synchronized void stopServer() {
        Process p = process;
        process = null;
        running = null;
        if (p != null) {
            p.destroy();
            try {
                if (!p.waitFor(5, TimeUnit.SECONDS)) {
                    p.destroyForcibly();
                }
            } catch (InterruptedException ex) {
                p.destroyForcibly();
                Thread.currentThread().interrupt();
            }
        }
    }

    private String logName = "runner.log";

    /** A second runner (the inline completions) writes its own log. */
    public LocalRunner logTo(String name) {
        this.logName = name;
        return this;
    }

    private Path log() {
        return dir.resolve(logName);
    }

    /** The address and key of the running server, after {@link #acquire}: {"http://127.0.0.1:port", key}. */
    public synchronized String[] endpoint() {
        return new String[] {"http://127.0.0.1:" + port, key};
    }

    private void start(Model m, int contextTokens) throws IOException {
        try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            port = s.getLocalPort();
        }
        byte[] b = new byte[24];
        new SecureRandom().nextBytes(b);
        key = HexFormat.of().formatHex(b);
        List<String> cmd = new ArrayList<>(program());
        // --cache-reuse: a question about the same code reuses what the server already read of the prompt
        cmd.addAll(List.of("-m", modelFile(m).toString(), "-c", String.valueOf(contextTokens), "--parallel", "1",
                "--cache-reuse", "256",
                "--host", "127.0.0.1", "--port", String.valueOf(port)));
        ProcessBuilder pb = new ProcessBuilder(cmd).directory(dir.toFile()).redirectErrorStream(true)
                .redirectOutput(log().toFile());
        Map<String, String> env = pb.environment();
        env.put("LLAMA_API_KEY", key);
        if (CommandRunner.WINDOWS) {
            // the Visual C++ runtime that comes with Java, for a PC that does not have it installed
            String path = env.containsKey("Path") ? "Path" : "PATH";
            env.put(path, env.getOrDefault(path, "") + ";" + Path.of(System.getProperty("java.home"), "bin"));
        }
        Process p = pb.start();
        p.getOutputStream().close();
        Runtime.getRuntime().addShutdownHook(new Thread(p::destroyForcibly));
        process = p;
        running = m;
    }

    private void waitReady(BooleanSupplier stop) throws IOException {
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        HttpRequest health = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/health"))
                .timeout(Duration.ofSeconds(5)).build();
        long end = System.currentTimeMillis() + START_SECONDS * 1000;
        while (System.currentTimeMillis() < end) {
            if (stop.getAsBoolean()) {
                throw new ChatClient.CancelledException();
            }
            Process p;
            synchronized (this) {
                p = process;
            }
            if (p == null || !p.isAlive()) {
                throw new IOException("The built-in runner ended while it loaded the model. Close other programs if memory "
                        + "is low. Its last messages:\n" + logTail());
            }
            try {
                if (http.sendAsync(health, HttpResponse.BodyHandlers.discarding()).get(6, TimeUnit.SECONDS)
                        .statusCode() == 200) {
                    return;
                }
            } catch (ExecutionException | java.util.concurrent.TimeoutException ex) {
                // still starting
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new ChatClient.CancelledException();
            }
            pause(300);
        }
        throw new IOException("The built-in runner did not load the model in " + START_SECONDS / 60 + " minutes.");
    }

    private String logTail() {
        try {
            String s = new String(Files.readAllBytes(log()), StandardCharsets.UTF_8).strip();
            return s.length() > 800 ? s.substring(s.length() - 800) : s;
        } catch (IOException ex) {
            return "";
        }
    }
}
