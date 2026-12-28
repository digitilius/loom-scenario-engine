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

import java.util.List;

public record PollRender(
        PollKind kind,
        String question,
        List<String> options,
        Boolean isAnonymous,
        Boolean allowsMultipleAnswers,
        Integer correctOptionIndex,
        String explanation
) {
    public PollRender {
        if (kind == null) {
            throw new IllegalArgumentException("kind must not be null");
        }
        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException("question must not be blank");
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
