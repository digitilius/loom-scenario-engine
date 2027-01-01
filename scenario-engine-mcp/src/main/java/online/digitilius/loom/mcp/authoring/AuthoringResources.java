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

import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.util.List;

/**
 * Authoring resources served from the module classpath, never from the agent workspace.
 */
final class AuthoringResources {

    static final String SPEC_URI = "loom://dsl/2.2/spec";
    static final String SCHEMA_URI = "loom://dsl/2.2/schema";
    static final String SKILL_URI = "loom://dsl/2.2/skill";
    static final String CODES_URI = "loom://diagnostics/codes";

    private AuthoringResources() {
    }

    static List<McpServerFeatures.SyncResourceSpecification> specifications() {
        return List.of(
                resource(SPEC_URI, "dsl-2.2-spec", "DSL 2.2 specification", "text/markdown", ClasspathDocs::spec),
                resource(SCHEMA_URI, "dsl-2.2-schema", "DSL 2.2 JSON Schema", "application/json", ClasspathDocs::schema),
                resource(SKILL_URI, "dsl-2.2-skill", "DSL 2.2 authoring skill", "text/markdown", ClasspathDocs::skill),
                resource(CODES_URI, "diagnostic-codes", "Diagnostic code catalog", "application/json", DiagnosticCatalog::toJson));
    }

    private static McpServerFeatures.SyncResourceSpecification resource(
            String uri,
            String name,
            String description,
            String mimeType,
            TextSupplier text
    ) {
        McpSchema.Resource resource = McpSchema.Resource.builder(uri, name)
                .description(description)
                .mimeType(mimeType)
                .build();
        return new McpServerFeatures.SyncResourceSpecification(resource, (exchange, request) -> {
            String body = text.get();
            McpSchema.TextResourceContents contents = McpSchema.TextResourceContents.builder(uri, body)
                    .mimeType(mimeType)
                    .build();
            return McpSchema.ReadResourceResult.builder(List.of(contents)).build();
        });
    }

    @FunctionalInterface
    private interface TextSupplier {
        String get();
    }
}
