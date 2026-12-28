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

import online.digitilius.loom.engine.model.text.TextStyle;

import java.util.List;

public record ScenarioMessageItem(ResolvableText text, List<TextStyle> format) implements ScenarioItem {

    public ScenarioMessageItem {
        if (text == null) {
            throw new IllegalArgumentException("message text must not be null");
        }
        format = format == null ? List.of() : List.copyOf(format);
    }

    public ScenarioMessageItem(ResolvableText text) {
        this(text, List.of());
    }

    public ScenarioMessageItem(String key) {
        this(ResolvableText.key(key), List.of());
    }
}
