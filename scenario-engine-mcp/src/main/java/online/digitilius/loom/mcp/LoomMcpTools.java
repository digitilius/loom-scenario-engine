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

import java.util.List;
import java.util.Map;

/**
 * Runtime MCP tools for direction B: current screen and allowed actions only.
 */
final class LoomMcpTools {

    private final LoomSessionRegistry sessions;

    LoomMcpTools(LoomSessionRegistry sessions) {
        this.sessions = sessions;
    }

    List<McpServerFeatures.SyncToolSpecification> specifications() {
        return List.of(
                tool("loom_list_scenarios",
                        "List scenario ids and start steps. Does not return YAML.",
                        RuntimeSchemas.emptyInput(),
                        RuntimeSchemas.listOutput(),
                        request -> RuntimeToolResults.ok(sessions.listScenarios())),
                tool("loom_start_session",
                        "Start a Loom dialog and return sessionId plus the first screen.",
                        RuntimeSchemas.startInput(),
                        RuntimeSchemas.startOutput(),
                        this::start),
                tool("loom_get_state",
                        "Return the current screen without submitting an action.",
                        RuntimeSchemas.sessionInput(),
                        RuntimeSchemas.stateOutput(),
                        request -> RuntimeToolResults.ok(sessions.state(sessionId(request)))),
                tool("loom_submit",
                        "Submit exactly one of actionId, choice, text, or page from the current screen.",
                        RuntimeSchemas.submitInput(),
                        RuntimeSchemas.submitOutput(),
                        this::submit),
                tool("loom_get_history",
                        "Return brief screen and submit records without session context.",
                        RuntimeSchemas.historyInput(),
                        RuntimeSchemas.historyOutput(),
                        this::history),
                tool("loom_end_session",
                        "End the session. A second call is safe.",
                        RuntimeSchemas.sessionInput(),
                        RuntimeSchemas.endOutput(),
                        request -> RuntimeToolResults.ok(sessions.end(sessionId(request)))));
    }

    private McpSchema.CallToolResult start(McpSchema.CallToolRequest request) {
        Map<String, Object> args = arguments(request);
        return RuntimeToolResults.ok(sessions.start(
                stringArg(args, "scenarioId"),
                stringArg(args, "locale"),
                seedSession(args.get("seed"))));
    }

    private McpSchema.CallToolResult submit(McpSchema.CallToolRequest request) {
        Map<String, Object> args = arguments(request);
        return RuntimeToolResults.ok(sessions.submit(sessionId(request), args));
    }

    private McpSchema.CallToolResult history(McpSchema.CallToolRequest request) {
        Map<String, Object> args = arguments(request);
        return RuntimeToolResults.ok(sessions.history(sessionId(request), intArg(args, "limit")));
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
                    } catch (RuntimeToolException ex) {
                        return RuntimeToolResults.error(ex);
                    } catch (RuntimeException ex) {
                        System.err.println("loom-mcp: tool " + name + " failed");
                        ex.printStackTrace(System.err);
                        throw ex;
                    }
                })
                .build();
    }

    private static String sessionId(McpSchema.CallToolRequest request) {
        return stringArg(arguments(request), "sessionId");
    }

    private static Map<String, Object> arguments(McpSchema.CallToolRequest request) {
        return request.arguments() == null ? Map.of() : request.arguments();
    }

    private static String stringArg(Map<String, Object> args, String name) {
        Object value = args.get(name);
        if (value == null) {
            return null;
        }
        if (!(value instanceof String text)) {
            throw RuntimeToolException.toolError(name + " must be a string");
        }
        return text;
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
        throw RuntimeToolException.toolError(name + " must be an integer");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> seedSession(Object seed) {
        if (seed == null) {
            return Map.of();
        }
        if (!(seed instanceof Map<?, ?> seedMap)) {
            throw RuntimeToolException.toolError("seed must be an object");
        }
        Object session = seedMap.get("session");
        if (session == null) {
            return Map.of();
        }
        if (!(session instanceof Map<?, ?> sessionMap)) {
            throw RuntimeToolException.toolError("seed.session must be an object");
        }
        return (Map<String, Object>) sessionMap;
    }

    @FunctionalInterface
    private interface ToolHandler {
        McpSchema.CallToolResult handle(McpSchema.CallToolRequest request);
    }
}
