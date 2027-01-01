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

import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import online.digitilius.loom.engine.model.ScenarioDefinition;

import java.util.ArrayList;
import java.util.List;

/**
 * Runtime resources. Scenario YAML and session context are never exposed.
 */
final class RuntimeResources {

    static final String SCENARIOS_URI = "loom://runtime/scenarios";

    private RuntimeResources() {
    }

    static List<McpServerFeatures.SyncResourceSpecification> specifications(LoomMcpRuntime runtime) {
        McpSchema.Resource resource = McpSchema.Resource.builder(SCENARIOS_URI, "runtime-scenarios")
                .description("Scenario ids only. YAML and session context are not published.")
                .mimeType("application/json")
                .build();
        return List.of(new McpServerFeatures.SyncResourceSpecification(resource, (exchange, request) -> {
            List<String> ids = new ArrayList<>();
            for (ScenarioDefinition definition : runtime.registry().definitions()) {
                ids.add(definition.id());
            }
            String body = RuntimeJson.write(java.util.Map.of("ids", ids));
            McpSchema.TextResourceContents contents = McpSchema.TextResourceContents.builder(SCENARIOS_URI, body)
                    .mimeType("application/json")
                    .build();
            return McpSchema.ReadResourceResult.builder(List.of(contents)).build();
        }));
    }
}
