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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Authoring MCP tools: validate YAML, list diagnostic codes, and read the packaged DSL spec.
 */
final class AuthoringTools {

    private final AuthoringValidation validation;

    AuthoringTools(AuthoringValidation validation) {
        this.validation = validation;
    }

    List<McpServerFeatures.SyncToolSpecification> specifications() {
        return List.of(
                tool("validate_yaml",
                        "Validate one DSL 2.2 scenario YAML document. Returns the ScenarioDocuments report.",
                        AuthoringSchemas.validateYamlInput(),
                        AuthoringSchemas.validationReportOutput(),
                        this::validateYaml),
                tool("validate_files",
                        "Validate scenario files or directories under --root. Optional bindings run L3.",
                        AuthoringSchemas.validateFilesInput(),
                        AuthoringSchemas.envelopeOutput(),
                        this::validateFiles),
                tool("dry_run",
                        "Walk the L4 static step graph with stubs after L0-L2 succeed.",
                        AuthoringSchemas.dryRunInput(),
                        AuthoringSchemas.envelopeOutput(),
                        this::dryRun),
                tool("list_diagnostic_codes",
                        "List stable DiagnosticCode values, default hints, and default severity.",
                        AuthoringSchemas.listDiagnosticCodesInput(),
                        AuthoringSchemas.diagnosticCodesOutput(),
                        this::listDiagnosticCodes),
                tool("get_dsl_spec",
                        "Return the packaged DSL 2.2 specification, a section, or the table of contents.",
                        AuthoringSchemas.getDslSpecInput(),
                        AuthoringSchemas.specOutput(),
                        this::getDslSpec),
                tool("get_dsl_schema",
                        "Return the packaged DSL 2.2 JSON Schema.",
                        AuthoringSchemas.emptyInput(),
                        AuthoringSchemas.schemaOutput(),
                        this::getDslSchema));
    }

    private McpSchema.CallToolResult validateYaml(McpSchema.CallToolRequest request) {
        Map<String, Object> args = arguments(request);
        return ToolResults.ok(validation.validateYaml(
                stringArg(args, "yaml", true),
                stringArg(args, "source", false),
                stringArg(args, "fragmentsYaml", false)));
    }

    private McpSchema.CallToolResult validateFiles(McpSchema.CallToolRequest request) {
        Map<String, Object> args = arguments(request);
        return ToolResults.ok(validation.validateFiles(
                stringListArg(args, "scenarios"),
                stringArg(args, "fragments", false),
                stringArg(args, "bindings", false),
                stringArg(args, "level", false)));
    }

    private McpSchema.CallToolResult dryRun(McpSchema.CallToolRequest request) {
        Map<String, Object> args = arguments(request);
        return ToolResults.ok(validation.dryRun(
                stringArg(args, "scenariosDir", true),
                stringArg(args, "fragmentsDir", false),
                stringArg(args, "fromStep", false),
                intArg(args, "depth")));
    }

    private McpSchema.CallToolResult listDiagnosticCodes(McpSchema.CallToolRequest request) {
        return ToolResults.ok(DiagnosticCatalog.catalog(stringArg(arguments(request), "prefix", false)));
    }

    private McpSchema.CallToolResult getDslSpec(McpSchema.CallToolRequest request) {
        String section = stringArg(arguments(request), "section", false);
        String spec = ClasspathDocs.spec();
        Map<String, Object> body = new LinkedHashMap<>();
        if (section == null || section.isBlank()) {
            body.put("text", DslSpecSections.tableOfContents(spec));
            body.put("section", null);
        } else {
            body.put("text", DslSpecSections.section(spec, section));
            body.put("section", section);
        }
        return ToolResults.ok(body);
    }

    private McpSchema.CallToolResult getDslSchema(McpSchema.CallToolRequest request) {
        return ToolResults.ok(JsonSupport.readMap(ClasspathDocs.schema()));
    }

    private static McpServerFeatures.SyncToolSpecification tool(
            String name,
            String description,
            Map<String, Object> inputSchema,
            Map<String, Object> outputSchema,
            ToolHandler handler
    ) {
        McpSchema.Tool tool = McpSchema.Tool.builder(name, inputSchema)
                .description(description)
                .outputSchema(outputSchema)
                .build();
        return McpServerFeatures.SyncToolSpecification.builder()
                .tool(tool)
                .callHandler((exchange, request) -> {
                    try {
                        return handler.handle(request);
                    } catch (AuthoringException ex) {
                        return ToolResults.error(ex);
                    } catch (RuntimeException ex) {
                        System.err.println("loom-mcp-authoring: tool " + name + " failed: " + ex);
                        ex.printStackTrace(System.err);
                        throw ex;
                    }
                })
                .build();
    }

    private static Map<String, Object> arguments(McpSchema.CallToolRequest request) {
        return request.arguments() == null ? Map.of() : request.arguments();
    }

    private static String stringArg(Map<String, Object> args, String name, boolean required) {
        Object value = args.get(name);
        if (value == null) {
            if (required) {
                throw AuthoringException.toolError(name + " is required");
            }
            return null;
        }
        if (!(value instanceof String text)) {
            throw AuthoringException.toolError(name + " must be a string");
        }
        return text;
    }

    private static List<String> stringListArg(Map<String, Object> args, String name) {
        Object value = args.get(name);
        if (!(value instanceof List<?> list) || list.isEmpty()) {
            throw AuthoringException.toolError(name + " must be a non-empty array of strings");
        }
        List<String> paths = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof String text) || text.isBlank()) {
                throw AuthoringException.toolError(name + " must be a non-empty array of strings");
            }
            paths.add(text);
        }
        return paths;
    }

    private static Integer intArg(Map<String, Object> args, String name) {
        Object value = args.get(name);
        if (value == null) {
            return null;
        }
        if (value instanceof Integer number) {
            return number;
        }
        if (value instanceof Number number) {
            return number.intValue();
        }
        throw AuthoringException.toolError(name + " must be an integer");
    }

    @FunctionalInterface
    private interface ToolHandler {
        McpSchema.CallToolResult handle(McpSchema.CallToolRequest request);
    }
}
