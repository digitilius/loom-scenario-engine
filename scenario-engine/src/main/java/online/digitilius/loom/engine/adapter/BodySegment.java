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

import online.digitilius.loom.engine.model.text.TextEntity;

import java.util.List;

/**
 * One body fragment after classpath markdown has been loaded.
 * Platform formatting (for example Telegram {@code MessageEntity[]}) stays in the adapter.
 */
public sealed interface BodySegment {

    record Plain(String text) implements BodySegment {
        public Plain {
            if (text == null) {
                throw new IllegalArgumentException("plain text must not be null");
            }
        }
    }

    record Markdown(String source) implements BodySegment {
        public Markdown {
            if (source == null) {
                throw new IllegalArgumentException("markdown source must not be null");
            }
        }
    }

    /** Inline toast / blockquote. Platform adapters map this to native quote formatting. */
    record Quote(String text, List<TextEntity> entities) implements BodySegment {
        public Quote {
            if (text == null) {
                throw new IllegalArgumentException("quote text must not be null");
            }
            entities = entities == null ? List.of() : List.copyOf(entities);
        }

        public Quote(String text) {
            this(text, List.of());
        }
    }

    record Rich(String text, List<TextEntity> entities) implements BodySegment {
        public Rich {
            if (text == null) {
                throw new IllegalArgumentException("rich text must not be null");
            }
            entities = List.copyOf(entities);
        }
    }

    record Pre(String text, String language) implements BodySegment {
        public Pre {
            if (text == null) {
                throw new IllegalArgumentException("pre text must not be null");
            }
            if (language != null && language.isBlank()) {
                throw new IllegalArgumentException("language must not be blank");
            }
        }
    }
}
