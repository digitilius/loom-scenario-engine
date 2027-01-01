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

import io.modelcontextprotocol.server.McpSyncServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Path;

/**
 * Command-line entry for {@code loom-mcp-authoring}. Stdout is JSON-RPC only; logs go to stderr.
 */
public final class LoomMcpAuthoringServer {

    private LoomMcpAuthoringServer() {
    }

    /**
     * Starts the authoring stdio server.
     *
     * @param args {@code --root DIR}; default root is the process working directory
     */
    public static void main(String[] args) {
        System.exit(run(args, System.in, System.out));
    }

    static int run(String[] args, InputStream stdin, OutputStream stdout) {
        try {
            Path root = parseRoot(args);
            McpSyncServer server = AuthoringMcpServer.start(root, stdin, stdout);
            System.err.println("loom-mcp-authoring: stdio server ready, root=" + root.toAbsolutePath().normalize());
            Runtime.getRuntime().addShutdownHook(new Thread(server::close, "loom-mcp-authoring-shutdown"));
            Thread.currentThread().join();
            return 0;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return 0;
        } catch (IllegalArgumentException | IOException ex) {
            System.err.println("loom-mcp-authoring: " + ex.getMessage());
            return 2;
        }
    }

    static Path parseRoot(String[] args) {
        Path root = Path.of("").toAbsolutePath();
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if ("--root".equals(arg)) {
                if (i + 1 >= args.length) {
                    throw new IllegalArgumentException("Missing value for --root");
                }
                root = Path.of(args[++i]);
                continue;
            }
            throw new IllegalArgumentException("Unknown option: " + arg);
        }
        return root;
    }
}
