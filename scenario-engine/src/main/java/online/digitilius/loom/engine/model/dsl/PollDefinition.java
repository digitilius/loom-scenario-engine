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

import online.digitilius.loom.engine.model.PollKind;

import java.util.List;

public record PollDefinition(
        PollKind kind,
        ResolvableText question,
        List<ResolvableText> options,
        Boolean isAnonymous,
        Boolean allowsMultipleAnswers,
        Integer correctOptionIndex,
        ResolvableText explanation
) {
    public PollDefinition {
        if (question == null) {
            throw new IllegalArgumentException("question must not be null");
        }
        if (options == null || options.isEmpty()) {
            throw new IllegalArgumentException("options must not be empty");
        }
        if (options.size() > 12) {
            throw new IllegalArgumentException("options must contain at most 12 items");
        }
        if (kind == PollKind.QUIZ) {
            if (correctOptionIndex == null) {
                throw new IllegalArgumentException("correct option index is required for quiz");
            }
            if (correctOptionIndex < 0 || correctOptionIndex >= options.size()) {
                throw new IllegalArgumentException("correct option index is out of range");
            }
        }
        options = List.copyOf(options);
    }
}
