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
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** A cloud model behind a local Ollama must count as cloud, so the privacy filter stays on. */
class CloudModelTest {

    @Test
    void cloudNames() {
        assertTrue(ChatClient.isCloudModelName("glm-5.3-flash:cloud"));
        assertTrue(ChatClient.isCloudModelName("mistral-large-3:675b-cloud"));
        assertFalse(ChatClient.isCloudModelName("qwen2.5-coder:7b"));
        assertFalse(ChatClient.isCloudModelName("cloud-coder:7b"));
        assertFalse(ChatClient.isCloudModelName(null));
    }

    @Test
    void localAddresses() {
        for (String u : new String[] {"http://127.0.0.1:11434", "http://localhost:1234/v1", "http://192.168.1.5:11434",
            "http://10.0.0.2", "http://172.20.1.1", "http://pc.local:11434", "http://[::1]:11434"}) {
            assertTrue(ChatClient.isLocalAddress(u), u);
        }
        for (String u : new String[] {"https://ollama.com", "http://10.example.com", "http://192.168.evil.com",
            "http://127.0.0.1.example.com", "http://172.32.0.1", "", "not a url"}) {
            assertFalse(ChatClient.isLocalAddress(u), u);
        }
    }

    @Test
    void renamedCloudModelIsFoundByItsRemoteHost() throws Exception {
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        byte[] body = ("{\"models\":[{\"name\":\"mine:latest\",\"remote_model\":\"glm-5.3-flash\",\"remote_host\":"
                + "\"https://ollama.com\"},{\"name\":\"qwen2.5-coder:7b\"}]}").getBytes(StandardCharsets.UTF_8);
        s.createContext("/api/tags", x -> {
            x.sendResponseHeaders(200, body.length);
            x.getResponseBody().write(body);
            x.close();
        });
        s.start();
        String base = "http://127.0.0.1:" + s.getAddress().getPort();
        try {
            assertTrue(new OllamaClient(base, "", "mine", false, 0.3, 30).sendsToCloud());
            assertFalse(new OllamaClient(base, "", "qwen2.5-coder:7b", false, 0.3, 30).sendsToCloud());
        } finally {
            s.stop(0);
        }
        // the server cannot say: filter on
        assertTrue(new OllamaClient(base, "", "qwen2.5-coder:7b", false, 0.3, 30).sendsToCloud());
    }

    @Test
    void versionMatchesThePom() throws Exception {
        String pom = Files.readString(Path.of("pom.xml"));
        String v = pom.replaceAll("(?s).*?<artifactId>jrnetbeansaibrain</artifactId>\\s*<version>([^<]+)</version>.*", "$1");
        assertEquals(v, ChatClient.VERSION);
    }
}
