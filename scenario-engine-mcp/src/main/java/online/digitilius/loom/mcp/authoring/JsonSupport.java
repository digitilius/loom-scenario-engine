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

package online.digitilius.loom.mcp.authoring;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;

/**
 * Jackson helpers for MCP structured content.
 */
final class JsonSupport {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {
    };

    private JsonSupport() {
    }

    static String write(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to encode JSON", ex);
        }
    }

    static Map<String, Object> readMap(String json) {
        try {
            return JSON.readValue(json, MAP);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to decode JSON", ex);
        }
    }
}
