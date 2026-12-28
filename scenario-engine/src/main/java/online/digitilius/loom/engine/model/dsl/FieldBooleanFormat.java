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

import online.digitilius.loom.engine.model.BooleanInputOptions;

public record FieldBooleanFormat(String yesKey, String noKey) {

    public FieldBooleanFormat {
        if (yesKey == null || yesKey.isBlank()) {
            throw new IllegalArgumentException("boolean yes key must not be blank");
        }
        if (noKey == null || noKey.isBlank()) {
            throw new IllegalArgumentException("boolean no key must not be blank");
        }
    }

    public static FieldBooleanFormat defaults() {
        return new FieldBooleanFormat(BooleanInputOptions.YES_LABEL_KEY, BooleanInputOptions.NO_LABEL_KEY);
    }
}
