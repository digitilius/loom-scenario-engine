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

import online.digitilius.loom.engine.model.text.RichText;
import online.digitilius.loom.engine.model.text.TextEntity;

import java.util.List;

public sealed interface RenderTextBlock permits RenderTextBlock.Plain, RenderTextBlock.Markdown,
        RenderTextBlock.Quote, RenderTextBlock.Rich, RenderTextBlock.Pre {

    static RenderTextBlock line(RichText rich) {
        if (rich == null || rich.isEmpty()) {
            return null;
        }
        if (!rich.hasMarkup()) {
            return new Plain(rich.plain());
        }
        return new Rich(rich.plain(), rich.entities());
    }

    static Quote quote(RichText rich) {
        if (rich == null) {
            return null;
        }
        return new Quote(rich.plain(), rich.entities());
    }

    record Plain(String text) implements RenderTextBlock {
        public Plain {
            if (text == null) {
                throw new IllegalArgumentException("plain text must not be null");
            }
        }
    }

    record Markdown(String classpath) implements RenderTextBlock {
        public Markdown {
            if (classpath == null || classpath.isBlank()) {
                throw new IllegalArgumentException("markdown classpath must not be blank");
            }
        }
    }

    /** Inline toast / blockquote segment in the body stream. */
    record Quote(String text, List<TextEntity> entities) implements RenderTextBlock {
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

    record Rich(String text, List<TextEntity> entities) implements RenderTextBlock {
        public Rich {
            if (text == null) {
                throw new IllegalArgumentException("rich text must not be null");
            }
            entities = entities == null ? List.of() : List.copyOf(entities);
            if (entities.isEmpty()) {
                throw new IllegalArgumentException("rich text requires entities");
            }
        }
    }

    record Pre(String text, String language) implements RenderTextBlock {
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
