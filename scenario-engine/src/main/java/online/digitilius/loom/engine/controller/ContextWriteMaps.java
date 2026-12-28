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

package online.digitilius.loom.engine.controller;

import java.util.Map;

/**
 * Validates context write maps (non-null keys and values) before {@link Map#copyOf}.
 */
final class ContextWriteMaps {

    private ContextWriteMaps() {
    }

    static void requireNonNullKey(String key) {
        if (key == null) {
            throw new IllegalArgumentException("context key must not be null");
        }
    }

    static void requireNonNullValue(String key, Object value) {
        if (value == null) {
            throw new IllegalArgumentException(
                    "context value for key '" + key + "' must not be null; use unset");
        }
    }

    static void requireWriteEntry(String key, Object value) {
        requireNonNullKey(key);
        requireNonNullValue(key, value);
    }

    static void validateWriteMap(Map<String, ?> map) {
        if (map == null || map.isEmpty()) {
            return;
        }
        for (Map.Entry<String, ?> entry : map.entrySet()) {
            requireWriteEntry(entry.getKey(), entry.getValue());
        }
    }
}