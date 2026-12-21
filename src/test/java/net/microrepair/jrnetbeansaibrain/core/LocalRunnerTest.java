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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Random;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The built-in runner, with a small Java program in the place of llama-server. */
class LocalRunnerTest {

    @TempDir
    Path dir;

    /** Stand-in for llama-server: the same arguments, /health and a streamed chat answer. */
    public static final class FakeServer {
        public static void main(String[] a) throws Exception {
            List<String> args = List.of(a);
            if (args.get(args.indexOf("-m") + 1).contains("1.5b")) {
                System.out.println("error: failed to load model");
                System.exit(1);
            }
            String key = System.getenv("LLAMA_API_KEY");
            long start = System.currentTimeMillis();
            HttpServer s = HttpServer.create(new InetSocketAddress(args.get(args.indexOf("--host") + 1),
                    Integer.parseInt(args.get(args.indexOf("--port") + 1))), 0);
            s.createContext("/health", x -> reply(x, System.currentTimeMillis() - start > 900 ? 200 : 503, "{}"));
            s.createContext("/v1/chat/completions", x -> {
                String body = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                boolean ok = ("Bearer " + key).equals(x.getRequestHeaders().getFirst("Authorization"));
                reply(x, ok ? 200 : 401, "data: {\"choices\":[{\"delta\":{\"content\":\"limit "
                        + body.contains("\"max_tokens\":77") + "\"}}]}\n\ndata: [DONE]\n\n");
            });
            s.start();
        }

        private static void reply(HttpExchange x, int code, String text) throws IOException {
            byte[] b = text.getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(code, b.length);
            x.getResponseBody().write(b);
            x.close();
        }
    }

    /** Windows can hold the log of an ended program for a moment. */
    @org.junit.jupiter.api.AfterEach
    void logIsFree() throws Exception {
        for (int k = 0; k < 40; k++) {
            try {
                Files.deleteIfExists(dir.resolve("runner.log"));
                Thread.sleep(200);
                return;
            } catch (IOException ex) {
                Thread.sleep(250);
            }
        }
    }

    private LocalRunner fake() {
        return new LocalRunner(dir, 5) {
            @Override
            List<String> program() {
                return List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-cp",
                        System.getProperty("java.class.path"), FakeServer.class.getName());
            }
        };
    }

    @Test
    void startsAnswersAndStops() throws Exception {
        LocalRunner r = fake();
        ChatClient c = r.acquire(LocalRunner.Model.QWEN_7B, 8192, 77, () -> false);
        try {
            ChatClient.Reply a = c.chat(List.of(Json.obj("role", "user", "content", "x")), null, new ChatClient.Stream() { });
            assertEquals("limit true", a.content.toString());
            assertTrue(ChatClient.isLocalAddress(c.endpoint()));
            String first = c.endpoint();
            assertEquals(first, r.acquire(LocalRunner.Model.QWEN_7B, 8192, 77, () -> false).endpoint(), "started once");
            r.release();
        } finally {
            r.release();
            assertTrue(r.isRunning());
            r.stopServer();
        }
        assertFalse(r.isRunning());
    }

    @Test
    void aFailedStartSaysWhyAndStopWorks() {
        LocalRunner r = fake();
        IOException ex = assertThrows(IOException.class, () -> r.acquire(LocalRunner.Model.QWEN_1_5B, 8192, 77, () -> false));
        assertTrue(ex.getMessage().contains("failed to load model"), ex.getMessage());
        assertThrows(ChatClient.CancelledException.class, () -> r.acquire(LocalRunner.Model.QWEN_7B, 8192, 77, () -> true));
        assertFalse(r.isRunning());
    }

    @Test
    void downloadContinuesAndIsChecked() throws Exception {
        byte[] data = new byte[300_000];
        new Random(7).nextBytes(data);
        int[] calls = {0};
        StringBuilder ranges = new StringBuilder();
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.createContext("/f", x -> {
            String range = x.getRequestHeaders().getFirst("Range");
            ranges.append(range).append(' ');
            int from = range == null ? 0 : Integer.parseInt(range.replaceAll("\\D", ""));
            x.sendResponseHeaders(range == null ? 200 : 206, 0);
            // the first connection breaks off in the middle
            x.getResponseBody().write(data, from, calls[0]++ == 0 ? 100_000 : data.length - from);
            x.close();
        });
        s.start();
        String url = "http://127.0.0.1:" + s.getAddress().getPort() + "/f";
        String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        LocalRunner r = new LocalRunner(dir, 5);
        try {
            r.download(url, dir.resolve("a.bin"), data.length, sha, "a test");
            assertEquals(-1, java.util.Arrays.mismatch(data, Files.readAllBytes(dir.resolve("a.bin"))));
            assertTrue(ranges.toString().contains("bytes=100000-"), ranges.toString());
            IOException ex = assertThrows(IOException.class, () -> r.download(url, dir.resolve("b.bin"), data.length,
                    "0".repeat(64), "a test"));
            assertTrue(ex.getMessage().contains("damaged"));
            assertFalse(Files.exists(dir.resolve("b.bin")) || Files.exists(dir.resolve("b.bin.part")));
        } finally {
            s.stop(0);
        }
    }

    @Test
    void zipCannotWriteOutsideItsFolder() throws Exception {
        Path zip = dir.resolve("x.zip");
        try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(zip))) {
            z.putNextEntry(new ZipEntry("../evil.txt"));
            z.write(1);
        }
        assertThrows(IOException.class, () -> LocalRunner.unpack(zip, dir.resolve("prog")));
        assertFalse(Files.exists(dir.resolve("evil.txt")) || Files.exists(dir.resolve("prog")));
    }
}
