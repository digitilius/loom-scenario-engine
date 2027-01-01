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
import java.util.Map;

/**
 * Authoring prompt {@code author_scenario}: YAML/Java boundary and the validate-before-finish loop.
 */
final class AuthoringPrompts {

    static final String AUTHOR_SCENARIO = "author_scenario";

    private AuthoringPrompts() {
    }

    static List<McpServerFeatures.SyncPromptSpecification> specifications() {
        McpSchema.Prompt prompt = McpSchema.Prompt.builder(AUTHOR_SCENARIO)
                .description("Rules for writing Loom scenario YAML and the validation loop to run before finishing.")
                .arguments(List.of(McpSchema.PromptArgument.builder("goal")
                        .description("Optional description of the scenario to author")
                        .required(false)
                        .build()))
                .build();
        return List.of(new McpServerFeatures.SyncPromptSpecification(prompt, (exchange, request) -> {
            String goal = goal(request.arguments());
            String text = """
                    Write Loom Scenario DSL 2.2 YAML. YAML declares structure and binding names only.
                    Decisions, writes, and value-based visibility belong in Java controllers.
                    Every mapping is closed. Quote identifiers YAML would retype.

                    Before finishing, call validate_files on the scenario set (and fragments when used).
                    Read issues, fix every error by code, pointer, and hint, and repeat until ok is true.
                    Use validate_yaml for a pasted document. When a BindingCatalog exists, pass bindings.
                    Use dry_run to see unreachable steps. Do not call runtime loom_* tools to validate YAML.
                    """;
            if (goal != null && !goal.isBlank()) {
                text = "Goal: " + goal + "\n\n" + text;
            }
            return McpSchema.GetPromptResult.builder(List.of(
                            McpSchema.PromptMessage.builder(
                                            McpSchema.Role.USER,
                                            McpSchema.TextContent.builder(text).build())
                                    .build()))
                    .description("Author a Loom scenario")
                    .build();
        }));
    }

    private static String goal(Map<String, Object> arguments) {
        if (arguments == null) {
            return null;
        }
        Object value = arguments.get("goal");
        return value instanceof String text ? text : null;
    }
}
