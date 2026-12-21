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
package net.microrepair.jrnetbeansaibrain.core.expert;

/** A file the experts create or change: the path relative to the project, its text before and after. */
public final class Change {
    public final String path;
    public final String before;
    public final String after;
    public final boolean create;
    public final String why;

    public Change(String path, String before, String after, boolean create, String why) {
        this.path = path;
        this.before = before;
        this.after = after;
        this.create = create;
        this.why = why;
    }

    public static Change create(String path, String text, String why) {
        return new Change(path, "", text, true, why);
    }

    public static Change edit(String path, String before, String after, String why) {
        return new Change(path, before, after, false, why);
    }
}
