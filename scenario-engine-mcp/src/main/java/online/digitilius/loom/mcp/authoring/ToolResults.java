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

import io.modelcontextprotocol.spec.McpSchema;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Builds MCP tool results. Document failures stay {@code isError: false} so an agent can
 * read {@code issues}. Tool refusals set {@code isError: true}.
 */
final class ToolResults {

    private ToolResults() {
    }

    static McpSchema.CallToolResult ok(Map<String, Object> structured) {
        String json = JsonSupport.write(structured);
        return McpSchema.CallToolResult.builder()
                .addTextContent(json)
                .structuredContent(structured)
                .isError(false)
                .build();
    }

    static McpSchema.CallToolResult error(AuthoringException ex) {
        Map<String, Object> structured = new LinkedHashMap<>();
        structured.put("code", ex.code());
        structured.put("message", ex.getMessage());
        String text = ex.code() + ": " + ex.getMessage();
        return McpSchema.CallToolResult.builder()
                .addTextContent(text)
                .structuredContent(structured)
                .isError(true)
                .build();
    }
}
