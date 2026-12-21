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
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Short inline completions from a small local model (Qwen2.5 Coder 1.5B): the code before and after the cursor go
 * to the model's fill-in-the-middle mode, which writes what belongs between them. One line when the cursor is in
 * the middle of a line, a few lines at the start of an empty line. Through Ollama (/api/generate with "suffix") or
 * the plugin's built-in llama.cpp runner (/infill). Nothing leaves the PC.
 */
public final class FimCompleter {

    /** Where the model runs. */
    public interface Backend {
        /** The model's text for the gap, raw. */
        String infill(String prefix, String suffix, int maxTokens) throws IOException;
    }

    public static final int PREFIX_CHARS = 3000;
    public static final int SUFFIX_CHARS = 1000;

    private FimCompleter() {
    }

    /** The code before the cursor the model gets (whole lines, at most {@link #PREFIX_CHARS}). */
    static String prefix(String text, int caret) {
        int from = Math.max(0, caret - PREFIX_CHARS);
        if (from > 0) {
            int nl = text.indexOf('\n', from);
            from = nl < 0 || nl >= caret ? from : nl + 1;
        }
        return text.substring(from, caret);
    }

    static String suffix(String text, int caret) {
        return text.substring(caret, Math.min(text.length(), caret + SUFFIX_CHARS));
    }

    /** The completion at {@code caret}, cleaned; "" when the model had nothing useful. */
    public static String complete(String text, int caret, Backend backend) throws IOException {
        String pre = prefix(text, caret);
        String suf = suffix(text, caret);
        int ls = pre.lastIndexOf('\n') + 1;
        boolean midLine = !pre.substring(ls).isBlank();
        String raw = backend.infill(pre, suf, midLine ? 48 : 120);
        return clean(raw, pre, suf, midLine);
    }

    /**
     * The model's text, cut to what fits the cursor: the rest of the line in the middle of a line, up to 6 lines
     * (stopping at an empty line) at the start of one, without text the line after the cursor already has.
     */
    static String clean(String raw, String prefix, String suffix, boolean midLine) {
        if (raw == null) {
            return "";
        }
        String t = raw.replace("\r\n", "\n").replaceAll("<\\|[a-z_]+\\|>.*$", "");
        // the text after the cursor on the same line ("');" of route('|');)
        int sl = suffix.indexOf('\n');
        String restOfLine = (sl < 0 ? suffix : suffix.substring(0, sl)).strip();
        if (midLine) {
            int nl = t.indexOf('\n');
            t = nl < 0 ? t : t.substring(0, nl);
            if (!restOfLine.isEmpty()) {
                // drop the end the line already has: "foo');" + rest "');" -> "foo"
                for (int k = Math.min(t.length(), restOfLine.length()); k > 0; k--) {
                    if (t.endsWith(restOfLine.substring(0, k)) && restOfLine.startsWith(t.substring(t.length() - k))) {
                        t = t.substring(0, t.length() - k);
                        break;
                    }
                }
            }
            return t.stripTrailing();
        }
        List<String> lines = new ArrayList<>();
        for (String l : t.split("\n", -1)) {
            if (l.isBlank() && !lines.isEmpty()) {
                break;
            }
            if (!l.isBlank()) {
                lines.add(l);
            }
            if (lines.size() >= 6) {
                break;
            }
        }
        // stop before a line the code after the cursor starts with
        String nextLine = suffix.stripLeading();
        int nn = nextLine.indexOf('\n');
        String first = (nn < 0 ? nextLine : nextLine.substring(0, nn)).strip();
        for (int i = 0; i < lines.size(); i++) {
            if (!first.isEmpty() && lines.get(i).strip().equals(first)) {
                lines = lines.subList(0, i);
                break;
            }
        }
        // a lone closing brace that the code after the cursor already closes
        while (!lines.isEmpty() && lines.get(lines.size() - 1).strip().matches("[}\\])]+;?") && first.matches("[}\\])].*")) {
            lines = lines.subList(0, lines.size() - 1);
        }
        return String.join("\n", lines).stripTrailing();
    }

    // ---------------------------------------------------------------- backends

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    /** Ollama: POST /api/generate with prompt + suffix (the model's own fill-in-the-middle template). */
    public static Backend ollama(String baseUrl, String model, String keepAlive) {
        return (prefix, suffix, maxTokens) -> {
            Map<String, Object> body = Json.obj("model", model, "prompt", prefix, "suffix", suffix, "stream", false,
                    "keep_alive", keepAlive, "options", Json.obj("num_predict", maxTokens, "temperature", 0.1,
                            "top_p", 0.9, "num_ctx", 4096));
            Map<String, Object> r = post(baseUrl.replaceAll("/+$", "") + "/api/generate", body, "");
            return Json.str(r, "response", "");
        };
    }

    /** llama.cpp's llama-server: POST /infill. */
    public static Backend llamaServer(String baseUrl, String key) {
        return (prefix, suffix, maxTokens) -> {
            Map<String, Object> body = Json.obj("input_prefix", prefix, "input_suffix", suffix, "n_predict", maxTokens,
                    "temperature", 0.1, "top_p", 0.9, "cache_prompt", true);
            Map<String, Object> r = post(baseUrl.replaceAll("/+$", "") + "/infill", body, key);
            return Json.str(r, "content", "");
        };
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> post(String url, Map<String, Object> body, String key) throws IOException {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(60))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(Json.write(body)));
        if (!key.isEmpty()) {
            b.header("Authorization", "Bearer " + key);
        }
        try {
            HttpResponse<String> res = HTTP.send(b.build(), HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) {
                String t = res.body() == null ? "" : res.body();
                throw new IOException("The local model answered " + res.statusCode() + ": " + (t.length() > 300
                        ? t.substring(0, 300) : t));
            }
            Object v = Json.parse(res.body());
            return v instanceof Map ? (Map<String, Object>) v : Map.of();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException("Stopped");
        }
    }
}
