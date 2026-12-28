/*
 * Copyright 2026 Stanislav Makarov
 * 
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * 
 *     http://www.apache.org/licenses/LICENSE-2.0
 * 
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package online.digitilius.loom.engine.model.dsl;

import online.digitilius.loom.engine.model.action.ScenarioAction;

import java.util.Objects;

public record ScenarioButtonItem(
        String id,
        boolean visible,
        VisibleWhen visibleWhen,
        ResolvableText text,
        ScenarioAction action
) implements ScenarioItem {

    public ScenarioButtonItem {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(action, "action");
    }

    public ScenarioButtonItem(String id, boolean visible, ResolvableText text, ScenarioAction action) {
        this(id, visible, null, text, action);
    }

    public ScenarioButtonItem(ResolvableText text, ScenarioAction action) {
        this(null, true, null, text, action);
    }

    /** Overloaded constructor for compatibility (legacy call sites). */
    public ScenarioButtonItem(String text, String textKey, ScenarioAction action) {
        this(null, true, null, textKey != null ? ResolvableText.key(textKey) : ResolvableText.literal(text), action);
    }

    public String textKey() {
        return text.textKey();
    }

    public String literalText() {
        return text.text();
    }
}
