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

import io.modelcontextprotocol.json.jackson3.JacksonMcpJsonMapper;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.server.transport.StdioServerTransportProvider;
import io.modelcontextprotocol.spec.McpSchema;
import tools.jackson.databind.json.JsonMapper;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.Objects;

/**
 * Runtime MCP stdio server. A host application embeds {@link LoomMcpRuntime}
 * and starts this server; the process does not listen on a port.
 */
public final class LoomMcpServer {

    static final String SERVER_NAME = "loom-mcp";
    static final String SERVER_VERSION = "0.2.0-SNAPSHOT";

    private LoomMcpServer() {
    }

    /**
     * Command-line entry. Runtime stdio needs a host that supplies the registry,
     * store, engine factory, and controllers. {@code examples/mcp-host} is the
     * standalone host; this module exposes the embedding API.
     *
     * @param args unused
     */
    public static void main(String[] args) {
        System.exit(run(args, System.in, System.out));
    }

    static int run(String[] args, InputStream stdin, OutputStream stdout) {
        System.err.println(
                "loom-mcp: runtime stdio requires a host application. "
                        + "Embed LoomMcpRuntime and call LoomMcpServer.start.");
        return 2;
    }

    /**
     * Starts the runtime server on the given streams. Stdout must carry JSON-RPC only.
     *
     * @param runtime host runtime
     * @param stdin JSON-RPC input
     * @param stdout JSON-RPC output
     * @return the running synchronous server
     */
    public static McpSyncServer start(LoomMcpRuntime runtime, InputStream stdin, OutputStream stdout) {
        Objects.requireNonNull(runtime, "runtime");
        Objects.requireNonNull(stdin, "stdin");
        Objects.requireNonNull(stdout, "stdout");
        LoomSessionRegistry sessions = new LoomSessionRegistry(runtime);
        JacksonMcpJsonMapper jsonMapper = new JacksonMcpJsonMapper(JsonMapper.builder().build());
        StdioServerTransportProvider transport = new StdioServerTransportProvider(jsonMapper, stdin, stdout);
        return McpServer.sync(transport)
                .serverInfo(SERVER_NAME, SERVER_VERSION)
                .jsonMapper(jsonMapper)
                .validateToolInputs(true)
                .instructions("Runtime MCP for Loom. Read screen and call loom_submit with ids from that screen.")
                .capabilities(McpSchema.ServerCapabilities.builder()
                        .tools(true)
                        .resources(false, false)
                        .prompts(false)
                        .build())
                .tools(new LoomMcpTools(sessions).specifications())
                .resources(RuntimeResources.specifications(runtime))
                .prompts(RuntimePrompts.specifications())
                .build();
    }
}
