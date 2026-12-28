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

package online.digitilius.loom.engine.model;

/**
 * One selectable choice. {@code value} is stored in scenario context and used for validation;
 * it must be stable and never localized. {@code textKey} / {@code text} are presentation only.
 */
public record ChoiceOption(String value, String textKey, String text) {

    public ChoiceOption(String value, String textKey) {
        this(value, textKey, null);
    }
}
