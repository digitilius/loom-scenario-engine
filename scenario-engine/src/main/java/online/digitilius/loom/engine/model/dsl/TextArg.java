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

public sealed interface TextArg permits TextArg.RefArg, TextArg.LiteralArg {

    record RefArg(String path, String format) implements TextArg {

        public RefArg(String path) {
            this(path, null);
        }

        public RefArg {
            if (path == null || path.isBlank()) {
                throw new IllegalArgumentException("ref path must not be blank");
            }
        }
    }

    record LiteralArg(Object value) implements TextArg {
        public LiteralArg {
            if (value == null) {
                throw new IllegalArgumentException("literal value must not be null");
            }
        }
    }
}
