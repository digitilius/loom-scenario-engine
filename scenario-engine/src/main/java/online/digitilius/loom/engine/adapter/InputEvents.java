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

package online.digitilius.loom.engine.adapter;

import online.digitilius.loom.engine.engine.InputEvent;

import java.util.Optional;

/**
 * Maps kit controls to engine {@link InputEvent}s.
 * Missing or unknown tokens become {@link InputEvent.SystemEvent.Render} —
 * the engine never sees platform tokens.
 */
public final class InputEvents {

    private InputEvents() {
    }

    public static InputEvent from(ScreenControl control) {
        if (control == null) {
            return render();
        }
        return switch (control) {
            case ScreenControl.Action action -> new InputEvent.CallbackInput(action.action());
            case ScreenControl.Choice choice -> new InputEvent.ChoiceInput(choice.target(), choice.value());
        };
    }

    public static InputEvent from(Optional<ScreenControl> control) {
        if (control == null || control.isEmpty()) {
            return render();
        }
        return from(control.get());
    }

    public static InputEvent fromToken(ControlBinding binding, String instanceId, String token) {
        if (binding == null) {
            return render();
        }
        return from(binding.resolve(instanceId, token));
    }

    public static InputEvent text(String value, Object inboundRef) {
        return new InputEvent.TextInput(value, inboundRef);
    }

    public static InputEvent render() {
        return new InputEvent.SystemEvent.Render();
    }
}
