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
import java.util.List;
import java.util.Map;

/**
 * The client of the chat while the AI features are off: the window still runs the Laravel experts (they need the
 * agent's tools, not a model), and anything that would ask a model fails with the given message, without a request.
 */
public final class AiOffClient extends ChatClient {

    private final String message;

    public AiOffClient(String message) {
        super("", 30);
        this.message = message;
        named("AI off");
    }

    @Override
    public String endpoint() {
        return "";
    }

    @Override
    public boolean sendsToCloud() {
        return false;
    }

    @Override
    protected Reply once(List<Map<String, Object>> messages, List<Map<String, Object>> tools, Stream stream)
            throws IOException {
        throw new ApiException(403, message); // not retried
    }
}
