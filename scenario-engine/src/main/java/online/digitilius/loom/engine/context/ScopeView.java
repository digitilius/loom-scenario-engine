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

package online.digitilius.loom.engine.context;

import java.util.Collections;
import java.util.Map;

/**
 * Read-only view of one context scope. {@link #get(String)} returns read-only nested
 * collections when applicable. Values read through {@link #asMap()} are not re-wrapped; do not
 * mutate nested collections obtained from {@code asMap()}.
 */
public final class ScopeView {

    private final Map<String, Object> values;

    public ScopeView(Map<String, Object> values) {
        this.values = values == null ? Map.of() : Collections.unmodifiableMap(values);
    }

    public Object get(String key) {
        return ContextImmutability.readOnlyView(values.get(key));
    }

    public boolean contains(String key) {
        return values.containsKey(key);
    }

    public Map<String, Object> asMap() {
        return values;
    }
}
