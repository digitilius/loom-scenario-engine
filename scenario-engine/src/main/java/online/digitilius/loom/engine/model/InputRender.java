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

import online.digitilius.loom.engine.model.text.TextStyle;

import java.util.List;

public record InputRender(
        ScenarioInputType type,
        String target,
        List<ChoiceOption> options,
        Object initialValue,
        String promptMessage,
        List<TextStyle> promptFormat,
        String emptyMessage,
        List<TextStyle> emptyFormat,
        ChoicePaginationRender pagination) {

    public InputRender {
        // A null option list means "this input type has no options at all" and is not the same as
        // an empty list, which renders the emptyState text.
        options = options == null ? null : List.copyOf(options);
        promptFormat = promptFormat == null ? List.of() : List.copyOf(promptFormat);
        emptyFormat = emptyFormat == null ? List.of() : List.copyOf(emptyFormat);
    }

    public InputRender(ScenarioInputType type, String target) {
        this(type, target, null, null, null, List.of(), null, List.of(), null);
    }

    public InputRender(ScenarioInputType type, String target, List<ChoiceOption> options) {
        this(type, target, options, null, null, List.of(), null, List.of(), null);
    }

    public InputRender(ScenarioInputType type, String target, List<ChoiceOption> options, Object initialValue) {
        this(type, target, options, initialValue, null, List.of(), null, List.of(), null);
    }

    public InputRender(
            ScenarioInputType type,
            String target,
            List<ChoiceOption> options,
            Object initialValue,
            String emptyMessage) {
        this(type, target, options, initialValue, null, List.of(), emptyMessage, List.of(), null);
    }

    public InputRender(
            ScenarioInputType type,
            String target,
            List<ChoiceOption> options,
            Object initialValue,
            String promptMessage,
            String emptyMessage) {
        this(type, target, options, initialValue, promptMessage, List.of(), emptyMessage, List.of(), null);
    }

    public InputRender(
            ScenarioInputType type,
            String target,
            List<ChoiceOption> options,
            Object initialValue,
            String promptMessage,
            String emptyMessage,
            ChoicePaginationRender pagination) {
        this(type, target, options, initialValue, promptMessage, List.of(), emptyMessage, List.of(), pagination);
    }

    public InputRender(
            ScenarioInputType type,
            String target,
            List<ChoiceOption> options,
            Object initialValue,
            String promptMessage,
            List<TextStyle> promptFormat,
            String emptyMessage) {
        this(type, target, options, initialValue, promptMessage, promptFormat, emptyMessage, List.of(), null);
    }
}
