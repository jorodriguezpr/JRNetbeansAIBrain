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
package net.microrepair.jrnetbeansaibrain.actions;

import java.awt.event.ActionEvent;
import net.microrepair.jrnetbeansaibrain.ui.AiCompletion;
import org.openide.awt.ActionID;
import org.openide.awt.ActionReference;
import org.openide.awt.ActionReferences;
import org.openide.awt.ActionRegistration;

/** Alt+\ in a PHP or Blade file: one suggestion of the small local model at the cursor (Enter puts it in). */
@ActionID(category = "Edit", id = "net.microrepair.jrnetbeansaibrain.editor.AiComplete")
@ActionRegistration(displayName = "Complete Here (local model, Alt+\\)", lazy = false)
@ActionReferences({
    @ActionReference(path = "Editors/Popup/AI Brain", position = 50),
    @ActionReference(path = "Shortcuts", name = "O-BACK_SLASH")
})
public final class AiCompleteAction extends AiAction {
    public AiCompleteAction() {
        super("Complete Here (local model, Alt+\\)");
    }

    @Override
    protected void run(ActionEvent e) {
        AiCompletion.request();
    }
}
