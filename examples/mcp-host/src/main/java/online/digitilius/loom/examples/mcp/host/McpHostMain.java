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

package online.digitilius.loom.examples.mcp.host;

import io.modelcontextprotocol.server.McpSyncServer;
import online.digitilius.loom.mcp.LoomMcpRuntime;
import online.digitilius.loom.mcp.LoomMcpServer;

/**
 * Standalone MCP host for Cursor and other stdio MCP clients. Logs go to stderr; stdout is JSON-RPC.
 */
public final class McpHostMain {

    private McpHostMain() {
    }

    /**
     * Starts the runtime MCP server on stdio until the client closes the transport.
     *
     * @param args ignored
     */
    public static void main(String[] args) {
        System.exit(run(args));
    }

    static int run(String[] args) {
        try {
            LoomMcpRuntime runtime = McpHostRuntime.create();
            McpSyncServer server = LoomMcpServer.start(runtime, System.in, System.out);
            System.err.println("mcp-host: loom MCP runtime ready on stdio (scenarios: home, snack)");
            Runtime.getRuntime().addShutdownHook(new Thread(server::close, "mcp-host-shutdown"));
            Thread.currentThread().join();
            return 0;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return 0;
        } catch (RuntimeException ex) {
            System.err.println("mcp-host: " + ex.getMessage());
            return 2;
        }
    }
}