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
import io.modelcontextprotocol.server.transport.StdioServerTransportProvider;
import io.modelcontextprotocol.spec.McpSchema;
import tools.jackson.databind.json.JsonMapper;

import java.io.InputStream;
import java.io.OutputStream;

/**
 * Experimental MCP stdio server wiring. This change constructs a zero-tool stdio
 * server specification and does not start the stdin read loop; tools arrive later.
 */
public final class LoomMcpServer {

    static final String SERVER_NAME = "loom-mcp";
    static final String SERVER_VERSION = "0.2.0-SNAPSHOT";

    private LoomMcpServer() {
    }

    /**
     * Command-line entry. Constructs the stdio server object and exits without
     * reading stdin so packaging can be smoke-tested.
     *
     * @param args command-line arguments; a non-empty list is reported on stderr and ignored
     */
    public static void main(String[] args) {
        System.exit(run(args, System.in, System.out));
    }

    static int run(String[] args, InputStream stdin, OutputStream stdout) {
        if (args.length > 0) {
            System.err.println("loom-mcp: this experimental slice ignores command-line arguments.");
        }
        createStdioServerSpec(stdin, stdout);
        System.err.println("loom-mcp: constructed a stdio MCP server with zero tools.");
        return 0;
    }

    /**
     * Builds a synchronous stdio server specification with no tools registered.
     * Callers must not invoke {@code build()} unless they intend to start the
     * transport read loop.
     *
     * @param stdin  JSON-RPC input stream
     * @param stdout JSON-RPC output stream
     * @return a server specification that has not started reading {@code stdin}
     */
    static McpServer.SingleSessionSyncSpecification createStdioServerSpec(
            InputStream stdin,
            OutputStream stdout) {
        JacksonMcpJsonMapper jsonMapper = new JacksonMcpJsonMapper(JsonMapper.builder().build());
        StdioServerTransportProvider transport = new StdioServerTransportProvider(jsonMapper, stdin, stdout);
        McpServer.SingleSessionSyncSpecification spec = McpServer.sync(transport);
        spec.serverInfo(SERVER_NAME, SERVER_VERSION)
                .jsonMapper(jsonMapper)
                .capabilities(McpSchema.ServerCapabilities.builder()
                        .tools(false)
                        .build());
        return spec;
    }
}
