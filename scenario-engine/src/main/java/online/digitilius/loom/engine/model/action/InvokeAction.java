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

package online.digitilius.loom.engine.model.action;

import online.digitilius.loom.engine.model.Sticker;
import online.digitilius.loom.engine.model.Toast;

import java.util.Objects;

public record InvokeAction(
        String name,
        String argument,
        boolean count,
        Toast toast,
        Sticker sticker
) implements ScenarioAction {

    public InvokeAction {
        Objects.requireNonNull(name, "name");
        if (name.isBlank()) {
            throw new IllegalArgumentException("invoke name must not be blank");
        }
    }

    public InvokeAction(String name) {
        this(name, null, false, null, null);
    }

    public InvokeAction(String name, String argument) {
        this(name, argument, false, null, null);
    }

    public InvokeAction(String name, String argument, boolean count) {
        this(name, argument, count, null, null);
    }
}
