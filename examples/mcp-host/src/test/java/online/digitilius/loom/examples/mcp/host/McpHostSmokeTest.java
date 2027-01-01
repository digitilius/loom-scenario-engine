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

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.json.jackson3.JacksonMcpJsonMapper;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.spec.McpSchema;
import online.digitilius.loom.mcp.LoomMcpRuntime;
import online.digitilius.loom.mcp.LoomMcpServer;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Protocol smoke tests for {@code examples/mcp-host}: in-process pipes and the installDist launcher.
 */
class McpHostSmokeTest {

    @Test
    void inProcessSdkClientRunsListStartSubmitEnd() throws Exception {
        try (ClientSession session = ClientSession.inProcess(McpHostRuntime.create())) {
            runDialogSmoke(session);
        }
    }

    @Test
    void installDistLauncherSpeaksMcpOverSubprocessPipes() throws Exception {
        Path launcher = Path.of("build/install/mcp-host/bin/mcp-host").toAbsolutePath();
        assertThat(Files.isExecutable(launcher)).isTrue();

        ProcessBuilder builder = new ProcessBuilder(launcher.toString());
        builder.redirectError(ProcessBuilder.Redirect.DISCARD);
        Process process = builder.start();
        try {
            JacksonMcpJsonMapper mapper = new JacksonMcpJsonMapper(JsonMapper.builder().build());
            InProcessStdioClientTransport transport = new InProcessStdioClientTransport(
                    mapper, process.getInputStream(), process.getOutputStream());
            McpSyncClient client = McpClient.sync(transport)
                    .requestTimeout(Duration.ofSeconds(20))
                    .initializationTimeout(Duration.ofSeconds(20))
                    .build();
            try {
                ClientSession session = new ClientSession(null, client, transport);
                runDialogSmoke(session);
            } finally {
                client.close();
            }
        } finally {
            process.getOutputStream().close();
            process.destroyForcibly();
            process.waitFor(5, TimeUnit.SECONDS);
        }
    }

    private static void runDialogSmoke(ClientSession session) {
        McpSchema.InitializeResult initialized = session.client.initialize();
        assertThat(initialized.protocolVersion()).isNotBlank();

        McpSchema.CallToolResult listed = session.client.callTool(call("loom_list_scenarios", Map.of()));
        assertThat(listed.isError()).isFalse();
        assertThat(structured(listed).get("root")).isEqualTo("home");
        assertThat(structured(listed).toString()).contains("home").contains("snack");

        McpSchema.CallToolResult started = session.client.callTool(
                call("loom_start_session", Map.of("scenarioId", "home")));
        assertThat(started.isError()).isFalse();
        String sessionId = structured(started).get("sessionId").toString();
        assertThat(sessionId).startsWith("mcp:");
        Map<String, Object> screen = screen(started);
        assertThat(screen.get("stepId")).isEqualTo("menu");
        String askId = actionId(screen, "Ask");

        McpSchema.CallToolResult denied = session.client.callTool(call(
                "loom_submit",
                Map.of("sessionId", sessionId, "actionId", "not-on-screen")));
        assertThat(denied.isError()).isTrue();
        assertThat(denied.content().get(0).toString()).contains("ACTION_NOT_ALLOWED");

        McpSchema.CallToolResult asked = session.client.callTool(call(
                "loom_submit",
                Map.of("sessionId", sessionId, "actionId", askId)));
        assertThat(asked.isError()).isFalse();
        assertThat(screen(asked).get("mode")).isEqualTo("INPUT");

        McpSchema.CallToolResult named = session.client.callTool(call(
                "loom_submit",
                Map.of("sessionId", sessionId, "text", "Morgan")));
        assertThat(named.isError()).isFalse();
        assertThat(screen(named).get("stepId")).isEqualTo("done");

        McpSchema.CallToolResult ended = session.client.callTool(
                call("loom_end_session", Map.of("sessionId", sessionId)));
        assertThat(structured(ended).get("ended")).isEqualTo(true);
        McpSchema.CallToolResult endedAgain = session.client.callTool(
                call("loom_end_session", Map.of("sessionId", sessionId)));
        assertThat(endedAgain.isError()).isFalse();
        assertThat(structured(endedAgain).get("ended")).isEqualTo(true);
    }

    private static McpSchema.CallToolRequest call(String name, Map<String, Object> arguments) {
        return McpSchema.CallToolRequest.builder(name).arguments(arguments).build();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> structured(McpSchema.CallToolResult result) {
        return (Map<String, Object>) result.structuredContent();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> screen(McpSchema.CallToolResult result) {
        return (Map<String, Object>) structured(result).get("screen");
    }

    @SuppressWarnings("unchecked")
    private static String actionId(Map<String, Object> screen, String label) {
        List<Map<String, Object>> actions = (List<Map<String, Object>>) screen.get("actions");
        return actions.stream()
                .filter(action -> label.equals(action.get("label")))
                .map(action -> action.get("id").toString())
                .findFirst()
                .orElseThrow();
    }

    private static final class ClientSession implements AutoCloseable {
        private final McpSyncServer server;
        private final McpSyncClient client;
        private final InProcessStdioClientTransport transport;

        private ClientSession(McpSyncServer server, McpSyncClient client, InProcessStdioClientTransport transport) {
            this.server = server;
            this.client = client;
            this.transport = transport;
        }

        static ClientSession inProcess(LoomMcpRuntime runtime) throws Exception {
            PipedInputStream clientToServerIn = new PipedInputStream(1024 * 1024);
            PipedOutputStream clientToServerOut = new PipedOutputStream(clientToServerIn);
            PipedInputStream serverToClientIn = new PipedInputStream(1024 * 1024);
            PipedOutputStream serverToClientOut = new PipedOutputStream(serverToClientIn);

            McpSyncServer server = LoomMcpServer.start(runtime, clientToServerIn, serverToClientOut);
            JacksonMcpJsonMapper mapper = new JacksonMcpJsonMapper(JsonMapper.builder().build());
            InProcessStdioClientTransport transport =
                    new InProcessStdioClientTransport(mapper, serverToClientIn, clientToServerOut);
            McpSyncClient client = McpClient.sync(transport)
                    .requestTimeout(Duration.ofSeconds(20))
                    .initializationTimeout(Duration.ofSeconds(20))
                    .build();
            return new ClientSession(server, client, transport);
        }

        @Override
        public void close() {
            client.close();
            transport.close();
            if (server != null) {
                server.close();
            }
        }
    }
}