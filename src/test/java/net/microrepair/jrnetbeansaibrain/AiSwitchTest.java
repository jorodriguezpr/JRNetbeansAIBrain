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
package net.microrepair.jrnetbeansaibrain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import net.microrepair.jrnetbeansaibrain.core.AiOffClient;
import net.microrepair.jrnetbeansaibrain.core.ChatClient;
import org.junit.jupiter.api.Test;

/** 0.10.0: the AI on/off switch. */
class AiSwitchTest {

    @Test
    void newInstallationStartsWithTheAiOff() {
        assertFalse(Settings.aiOnByDefault(new String[0]));
        assertFalse(Settings.aiOnByDefault(new String[] {"aiEnabled"}));
    }

    @Test
    void anUpdateKeepsTheAiOn() {
        assertTrue(Settings.aiOnByDefault(new String[] {"provider"}));
        assertTrue(Settings.aiOnByDefault(new String[] {"workMode", "aiEnabled"}));
    }

    @Test
    void theAiOffClientNeverSendsAndIsNotRetried() {
        AiOffClient c = new AiOffClient(Settings.AI_OFF);
        assertFalse(c.sendsToCloud());
        assertEquals("", c.endpoint());
        long t0 = System.currentTimeMillis();
        IOException ex = assertThrows(ChatClient.ApiException.class, () -> c.chat(
                List.of(Map.of("role", "user", "content", "hello")), null, new ChatClient.Stream() {
                }));
        assertEquals(Settings.AI_OFF, ex.getMessage());
        assertTrue(System.currentTimeMillis() - t0 < 1000, "no retry waits");
    }
}
