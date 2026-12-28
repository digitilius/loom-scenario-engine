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

public sealed interface MarkdownSource permits MarkdownSource.Literal, MarkdownSource.Ref {

    record Literal(String classpath) implements MarkdownSource {
        public Literal {
            if (classpath == null || classpath.isBlank()) {
                throw new IllegalArgumentException("markdown classpath must not be blank");
            }
        }
    }

    record Ref(String key) implements MarkdownSource {
        public Ref {
            if (key == null || key.isBlank()) {
                throw new IllegalArgumentException("markdown ref must not be blank");
            }
        }
    }
}
