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

package online.digitilius.loom.engine.engine;

import online.digitilius.loom.engine.model.action.ScenarioAction;

/**
 * Input accepted by {@link ScenarioEngine#dispatch(InputEvent)}.
 */
public sealed interface InputEvent {

    /** Engine-generated events that do not originate from a user control. */
    sealed interface SystemEvent extends InputEvent {

        /** Requests rendering of the current scenario step. */
        record Render() implements SystemEvent {
        }
    }

    /**
     * Free-form text received from an adapter.
     *
     * @param value submitted text
     * @param inboundRef optional adapter-specific reference to the inbound message
     */
    record TextInput(String value, Object inboundRef, String textEntities) implements InputEvent {

        public TextInput(String value, Object inboundRef) {
            this(value, inboundRef, null);
        }

        public TextInput(String value) {
            this(value, null, null);
        }
    }

    /**
     * Action callback received from an adapter.
     *
     * @param action action encoded by the selected control
     */
    record CallbackInput(ScenarioAction action) implements InputEvent {
    }

    /**
     * Choice value received from an adapter.
     *
     * @param target context key populated by the choice
     * @param value selected option value
     */
    record ChoiceInput(String target, String value) implements InputEvent {
    }
}
