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

package online.digitilius.loom.mcp;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * JSON Schema 2020-12 input and output schemas for runtime tools. Every root is an object.
 */
final class RuntimeSchemas {

    private RuntimeSchemas() {
    }

    static Map<String, Object> emptyInput() {
        return object(Map.of(), List.of());
    }

    static Map<String, Object> startInput() {
        Map<String, Object> session = new LinkedHashMap<>();
        session.put("type", "object");
        session.put("additionalProperties", true);
        session.put("description", "Allowlisted session keys only");
        Map<String, Object> seedProperties = new LinkedHashMap<>();
        seedProperties.put("session", session);
        Map<String, Object> seed = object(seedProperties, List.of(), true);
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("scenarioId", typed("string", "Scenario id; default is the registry root"));
        properties.put("locale", typed("string", "BCP 47 locale tag"));
        properties.put("seed", seed);
        return object(properties, List.of());
    }

    static Map<String, Object> sessionInput() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("sessionId", typed("string", "MCP session handle"));
        return object(properties, List.of("sessionId"));
    }

    static Map<String, Object> submitInput() {
        Map<String, Object> choiceProperties = new LinkedHashMap<>();
        choiceProperties.put("value", typed("string", "Choice value from the current screen"));
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("sessionId", typed("string", "MCP session handle"));
        properties.put("actionId", typed("string", "Action id from the current screen"));
        properties.put("choice", object(choiceProperties, List.of("value")));
        properties.put("text", typed("string", "Free text; allowed only when mode is INPUT"));
        Map<String, Object> page = typed("string", "Pagination control");
        page.put("enum", List.of("first", "prev", "next", "last"));
        properties.put("page", page);
        Map<String, Object> schema = object(properties, List.of("sessionId"));
        schema.put("oneOf", List.of(
                Map.of("required", List.of("actionId")),
                Map.of("required", List.of("choice")),
                Map.of("required", List.of("text")),
                Map.of("required", List.of("page"))));
        return schema;
    }

    static Map<String, Object> historyInput() {
        Map<String, Object> limit = new LinkedHashMap<>();
        limit.put("type", "integer");
        limit.put("minimum", 1);
        limit.put("maximum", 50);
        limit.put("description", "Maximum entries, default 20, ceiling 50");
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("sessionId", typed("string", "MCP session handle"));
        properties.put("limit", limit);
        return object(properties, List.of("sessionId"));
    }

    static Map<String, Object> listOutput() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("scenarios", Map.of("type", "array"));
        properties.put("root", Map.of("type", "string"));
        return object(properties, List.of("scenarios", "root"), true);
    }

    static Map<String, Object> startOutput() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("sessionId", Map.of("type", "string"));
        properties.put("screen", screenSchema());
        return object(properties, List.of("sessionId", "screen"), true);
    }

    static Map<String, Object> stateOutput() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("screen", screenSchema());
        return object(properties, List.of("screen"), true);
    }

    static Map<String, Object> submitOutput() {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("$schema", "https://json-schema.org/draft/2020-12/schema");
        schema.put("type", "object");
        schema.put("oneOf", List.of(stateOutput(), doneOutput()));
        return schema;
    }

    static Map<String, Object> historyOutput() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("entries", Map.of("type", "array"));
        return object(properties, List.of("entries"), true);
    }

    static Map<String, Object> endOutput() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("ended", Map.of("type", "boolean"));
        return object(properties, List.of("ended"), true);
    }

    private static Map<String, Object> doneOutput() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("done", Map.of("type", "boolean"));
        return object(properties, List.of("done"), true);
    }

    private static Map<String, Object> screenSchema() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("sessionId", Map.of("type", "string"));
        properties.put("scenarioId", Map.of("type", List.of("string", "null")));
        properties.put("stepId", Map.of("type", List.of("string", "null")));
        properties.put("done", Map.of("type", "boolean"));
        properties.put("mode", Map.of("type", List.of("string", "null")));
        properties.put("text", Map.of("type", List.of("string", "null")));
        properties.put("prompt", Map.of("type", List.of("string", "null")));
        properties.put("input", Map.of("type", List.of("object", "null")));
        properties.put("actions", Map.of("type", "array"));
        properties.put("notices", Map.of("type", "array"));
        properties.put("context", Map.of("type", "object"));
        return object(properties, List.of("mode", "text", "actions", "notices"), true);
    }

    private static Map<String, Object> typed(String type, String description) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", type);
        schema.put("description", description);
        return schema;
    }

    private static Map<String, Object> object(Map<String, Object> properties, List<String> required) {
        return object(properties, required, false);
    }

    private static Map<String, Object> object(
            Map<String, Object> properties,
            List<String> required,
            boolean allowAdditional
    ) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("$schema", "https://json-schema.org/draft/2020-12/schema");
        schema.put("type", "object");
        schema.put("additionalProperties", allowAdditional);
        schema.put("properties", properties);
        if (!required.isEmpty()) {
            schema.put("required", required);
        }
        return schema;
    }
}
