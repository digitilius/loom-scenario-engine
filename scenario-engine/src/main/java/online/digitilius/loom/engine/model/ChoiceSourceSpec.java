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
import java.util.Objects;

public sealed interface ChoiceSourceSpec
        permits ChoiceSourceSpec.ProviderId, ChoiceSourceSpec.EnumSource, ChoiceSourceSpec.StaticOptions {

    static ProviderId providerId(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        return new ProviderId(id);
    }

    record ProviderId(String id) implements ChoiceSourceSpec {
        public ProviderId {
            if (id == null || id.isBlank()) {
                throw new IllegalArgumentException("Choice provider id must not be blank");
            }
        }
    }

    record EnumSource(String className, List<String> values, String textKeyPattern) implements ChoiceSourceSpec {
        public EnumSource {
            Objects.requireNonNull(className, "className");
            values = values == null ? List.of() : List.copyOf(values);
        }

        public EnumSource(String className) {
            this(className, List.of(), null);
        }
    }

    record StaticOptions(List<ChoiceOption> options) implements ChoiceSourceSpec {
        public StaticOptions {
            options = options == null ? List.of() : List.copyOf(options);
        }
    }
}
