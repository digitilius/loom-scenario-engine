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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * JSON Schema 2020-12 input and output schemas for authoring tools. Every root is an object.
 */
final class AuthoringSchemas {

    private AuthoringSchemas() {
    }

    static Map<String, Object> validateYamlInput() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("yaml", typed("string", "Scenario YAML document"));
        properties.put("source", typed("string", "Source label written into issues"));
        properties.put("fragmentsYaml", typed("string", "Optional fragment YAML document"));
        return object(properties, List.of("yaml"));
    }

    static Map<String, Object> validateFilesInput() {
        Map<String, Object> scenarios = new LinkedHashMap<>();
        scenarios.put("type", "array");
        scenarios.put("minItems", 1);
        scenarios.put("items", Map.of("type", "string"));
        scenarios.put("description", "Scenario files or directories under --root");
        Map<String, Object> level = new LinkedHashMap<>();
        level.put("type", "string");
        level.put("enum", List.of("document", "set", "bindings"));
        level.put("description", "document, set, or bindings");
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("scenarios", scenarios);
        properties.put("fragments", typed("string", "Optional fragment file or directory"));
        properties.put("bindings", typed("string", "Optional BindingCatalog YAML; enables L3"));
        properties.put("level", level);
        return object(properties, List.of("scenarios"));
    }

    static Map<String, Object> dryRunInput() {
        Map<String, Object> depth = new LinkedHashMap<>();
        depth.put("type", "integer");
        depth.put("minimum", 0);
        depth.put("description", "Hop limit, default 64");
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("scenariosDir", typed("string", "Scenario directory or file under --root"));
        properties.put("fragmentsDir", typed("string", "Optional fragment file or directory"));
        properties.put("fromStep", typed("string", "Start step, or scenario.step"));
        properties.put("depth", depth);
        return object(properties, List.of("scenariosDir"));
    }

    static Map<String, Object> listDiagnosticCodesInput() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("prefix", typed("string", "Optional code prefix, such as REF_ or BIND_"));
        return object(properties, List.of());
    }

    static Map<String, Object> getDslSpecInput() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("section", typed("string", "Section id such as 2 or 2.4; omit for the table of contents"));
        return object(properties, List.of());
    }

    static Map<String, Object> emptyInput() {
        return object(Map.of(), List.of());
    }

    static Map<String, Object> validationReportOutput() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("ok", Map.of("type", "boolean"));
        properties.put("dsl", Map.of("type", "string"));
        properties.put("issues", Map.of("type", "array"));
        return object(properties, List.of("ok", "dsl", "issues"), true);
    }

    static Map<String, Object> envelopeOutput() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("ok", Map.of("type", "boolean"));
        properties.put("dsl", Map.of("type", "string"));
        properties.put("level", Map.of("type", "string"));
        properties.put("bindings", Map.of("type", "string"));
        properties.put("issues", Map.of("type", "array"));
        properties.put("dryRun", Map.of("type", List.of("object", "null")));
        return object(properties, List.of("ok", "dsl", "issues"), true);
    }

    static Map<String, Object> diagnosticCodesOutput() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("codes", Map.of("type", "array"));
        return object(properties, List.of("codes"), true);
    }

    static Map<String, Object> specOutput() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("text", Map.of("type", "string"));
        properties.put("section", Map.of("type", List.of("string", "null")));
        return object(properties, List.of("text"), true);
    }

    static Map<String, Object> schemaOutput() {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("$schema", "https://json-schema.org/draft/2020-12/schema");
        schema.put("type", "object");
        return schema;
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
