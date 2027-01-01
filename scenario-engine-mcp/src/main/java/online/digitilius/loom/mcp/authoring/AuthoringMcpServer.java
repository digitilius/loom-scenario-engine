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

import io.modelcontextprotocol.json.jackson3.JacksonMcpJsonMapper;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.server.transport.StdioServerTransportProvider;
import io.modelcontextprotocol.spec.McpSchema;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Path;

/**
 * Builds the legacy SDK 2.2 authoring stdio server. The design stays open for a later
 * 2026-07-28 transport; this class only wires {@link StdioServerTransportProvider}.
 */
public final class AuthoringMcpServer {

    static final String SERVER_NAME = "loom-mcp-authoring";
    static final String SERVER_VERSION = "0.2.0-SNAPSHOT";

    private AuthoringMcpServer() {
    }

    /**
     * Starts the authoring server on the given streams. Stdout must carry JSON-RPC only.
     *
     * @param root filesystem sandbox
     * @param stdin JSON-RPC input
     * @param stdout JSON-RPC output
     * @return the running synchronous server
     * @throws IOException when {@code root} cannot be resolved
     */
    public static McpSyncServer start(Path root, InputStream stdin, OutputStream stdout) throws IOException {
        AuthoringRoot sandbox = new AuthoringRoot(root);
        AuthoringValidation validation = new AuthoringValidation(sandbox);
        JacksonMcpJsonMapper jsonMapper = new JacksonMcpJsonMapper(JsonMapper.builder().build());
        StdioServerTransportProvider transport = new StdioServerTransportProvider(jsonMapper, stdin, stdout);
        return McpServer.sync(transport)
                .serverInfo(SERVER_NAME, SERVER_VERSION)
                .jsonMapper(jsonMapper)
                .validateToolInputs(true)
                .instructions("Authoring MCP for Loom DSL 2.2. Validate YAML with validate_yaml or validate_files.")
                .capabilities(McpSchema.ServerCapabilities.builder()
                        .tools(true)
                        .resources(false, false)
                        .prompts(false)
                        .build())
                .tools(new AuthoringTools(validation).specifications())
                .resources(AuthoringResources.specifications())
                .prompts(AuthoringPrompts.specifications())
                .build();
    }
}
