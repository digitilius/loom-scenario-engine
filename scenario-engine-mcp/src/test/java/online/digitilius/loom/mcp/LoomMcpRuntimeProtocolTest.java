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

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.json.jackson3.JacksonMcpJsonMapper;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class LoomMcpRuntimeProtocolTest {

    @Test
    void sdkClientRunsADialogAndEnforcesSessionRules() throws Exception {
        TestRuntimeHost host = new TestRuntimeHost();
        try (ProtocolSession session = ProtocolSession.start(host.runtime)) {
            McpSchema.InitializeResult initialized = session.client.initialize();
            assertThat(initialized.protocolVersion()).isNotBlank();
            assertThat(session.client.getServerInfo().name()).isEqualTo("loom-mcp");

            McpSchema.ListToolsResult tools = session.client.listTools();
            assertThat(tools.tools()).extracting(McpSchema.Tool::name)
                    .containsExactlyInAnyOrder(
                            "loom_list_scenarios",
                            "loom_start_session",
                            "loom_get_state",
                            "loom_submit",
                            "loom_get_history",
                            "loom_end_session");
            assertThat(tools.tools())
                    .allMatch(tool -> tool.inputSchema() != null && "object".equals(tool.inputSchema().get("type")));

            McpSchema.CallToolResult listed = session.client.callTool(call("loom_list_scenarios", Map.of()));
            assertThat(listed.isError()).isFalse();
            assertThat(structured(listed).get("root")).isEqualTo("home");
            assertThat(structured(listed).toString()).contains("home");

            McpSchema.ReadResourceResult scenarios = session.client.readResource(
                    McpSchema.ReadResourceRequest.builder(RuntimeResources.SCENARIOS_URI).build());
            String resourceText = ((McpSchema.TextResourceContents) scenarios.contents().get(0)).text();
            assertThat(resourceText).contains("home").doesNotContain("start: menu");

            McpSchema.GetPromptResult prompt = session.client.getPrompt(
                    McpSchema.GetPromptRequest.builder(RuntimePrompts.CONTINUE_DIALOG).build());
            assertThat(prompt.messages()).isNotEmpty();

            McpSchema.CallToolResult started = session.client.callTool(
                    call("loom_start_session", Map.of("scenarioId", "home")));
            assertThat(started.isError()).isFalse();
            String sessionId = structured(started).get("sessionId").toString();
            assertThat(sessionId).startsWith("mcp:");
            Map<String, Object> screen = screen(started);
            assertThat(screen.get("mode")).isEqualTo("COMMAND");
            assertThat(screen.get("stepId")).isEqualTo("menu");
            String askId = actionId(screen, "Ask");

            McpSchema.CallToolResult denied = session.client.callTool(call(
                    "loom_submit",
                    Map.of("sessionId", sessionId, "actionId", "not-on-screen")));
            assertThat(denied.isError()).isTrue();
            assertThat(denied.content().get(0).toString()).contains("ACTION_NOT_ALLOWED");
            McpSchema.CallToolResult stillMenu = session.client.callTool(
                    call("loom_get_state", Map.of("sessionId", sessionId)));
            assertThat(screen(stillMenu).get("stepId")).isEqualTo("menu");

            McpSchema.CallToolResult textOnCommand = session.client.callTool(call(
                    "loom_submit",
                    Map.of("sessionId", sessionId, "text", "nope")));
            assertThat(textOnCommand.isError()).isTrue();
            assertThat(textOnCommand.content().get(0).toString()).contains("ACTION_NOT_ALLOWED");

            McpSchema.CallToolResult asked = session.client.callTool(call(
                    "loom_submit",
                    Map.of("sessionId", sessionId, "actionId", askId)));
            assertThat(asked.isError()).isFalse();
            assertThat(screen(asked).get("mode")).isEqualTo("INPUT");
            assertThat(screen(asked).get("stepId")).isEqualTo("ask");

            McpSchema.CallToolResult named = session.client.callTool(call(
                    "loom_submit",
                    Map.of("sessionId", sessionId, "text", "Ada")));
            assertThat(named.isError()).isFalse();
            assertThat(screen(named).get("stepId")).isEqualTo("done");
            assertThat(screen(named).get("text").toString()).contains("Finished");

            McpSchema.CallToolResult history = session.client.callTool(call(
                    "loom_get_history",
                    Map.of("sessionId", sessionId, "limit", 20)));
            assertThat(history.isError()).isFalse();
            assertThat(structured(history).get("entries").toString()).doesNotContain("user.name");

            McpSchema.CallToolResult second = session.client.callTool(
                    call("loom_start_session", Map.of("scenarioId", "home")));
            String otherId = structured(second).get("sessionId").toString();
            assertThat(otherId).isNotEqualTo(sessionId);
            McpSchema.CallToolResult otherState = session.client.callTool(
                    call("loom_get_state", Map.of("sessionId", otherId)));
            assertThat(screen(otherState).get("stepId")).isEqualTo("menu");
            McpSchema.CallToolResult firstState = session.client.callTool(
                    call("loom_get_state", Map.of("sessionId", sessionId)));
            assertThat(screen(firstState).get("stepId")).isEqualTo("done");

            McpSchema.CallToolResult missing = session.client.callTool(
                    call("loom_get_state", Map.of("sessionId", "mcp:deadbeef")));
            assertThat(missing.isError()).isTrue();
            assertThat(missing.content().get(0).toString()).contains("SESSION_NOT_FOUND");
            assertThat(missing.content().get(0).toString()).doesNotContain("deadbeef");

            McpSchema.CallToolResult ended = session.client.callTool(
                    call("loom_end_session", Map.of("sessionId", sessionId)));
            assertThat(structured(ended).get("ended")).isEqualTo(true);
            McpSchema.CallToolResult endedAgain = session.client.callTool(
                    call("loom_end_session", Map.of("sessionId", sessionId)));
            assertThat(endedAgain.isError()).isFalse();
            assertThat(structured(endedAgain).get("ended")).isEqualTo(true);
        }
    }

    @Test
    void choiceSeedAndControllerFailureStayOnTheScreenContract() throws Exception {
        TestRuntimeHost host = new TestRuntimeHost(LoomMcpLimits.defaults(), java.util.Set.of("tenant"));
        try (ProtocolSession session = ProtocolSession.start(host.runtime)) {
            session.client.initialize();

            McpSchema.CallToolResult deniedSeed = session.client.callTool(call(
                    "loom_start_session",
                    Map.of("seed", Map.of("session", Map.of("secret", "x")))));
            assertThat(deniedSeed.isError()).isTrue();
            assertThat(deniedSeed.content().get(0).toString()).contains("SEED_DENIED");

            McpSchema.CallToolResult uiSeed = session.client.callTool(call(
                    "loom_start_session",
                    Map.of("seed", Map.of("session", Map.of("__ui.visible.x", true)))));
            assertThat(uiSeed.isError()).isTrue();
            assertThat(uiSeed.content().get(0).toString()).contains("SEED_DENIED");

            McpSchema.CallToolResult started = session.client.callTool(call(
                    "loom_start_session",
                    Map.of("scenarioId", "home", "seed", Map.of("session", Map.of("tenant", "cafe")))));
            String sessionId = structured(started).get("sessionId").toString();
            assertThat(screen(started).get("context").toString()).contains("cafe");

            String pickId = actionId(screen(started), "Pick");
            McpSchema.CallToolResult picked = session.client.callTool(call(
                    "loom_submit",
                    Map.of("sessionId", sessionId, "actionId", pickId)));
            assertThat(screen(picked).get("mode")).isEqualTo("CHOICE");
            McpSchema.CallToolResult chosen = session.client.callTool(call(
                    "loom_submit",
                    Map.of("sessionId", sessionId, "choice", Map.of("value", "a"))));
            assertThat(chosen.isError()).isFalse();
            assertThat(screen(chosen).get("stepId")).isEqualTo("done");

            McpSchema.CallToolResult restarted = session.client.callTool(
                    call("loom_start_session", Map.of("scenarioId", "home")));
            String boomSession = structured(restarted).get("sessionId").toString();
            String boomId = actionId(screen(restarted), "Boom");
            McpSchema.CallToolResult boom = session.client.callTool(call(
                    "loom_submit",
                    Map.of("sessionId", boomSession, "actionId", boomId)));
            assertThat(boom.isError()).isFalse();
            assertThat(boom.content().get(0).toString()).doesNotContain("secret stack");
            assertThat(screen(boom).get("notices").toString()).contains("Something went wrong");
        }
    }

    @Test
    void concurrentSubmitOnOneSessionDoesNotOverlapDispatch() throws Exception {
        TestRuntimeHost host = new TestRuntimeHost();
        try (ProtocolSession session = ProtocolSession.start(host.runtime)) {
            session.client.initialize();
            McpSchema.CallToolResult started = session.client.callTool(
                    call("loom_start_session", Map.of("scenarioId", "home")));
            String sessionId = structured(started).get("sessionId").toString();
            String slowId = actionId(screen(started), "Slow");

            ExecutorService pool = Executors.newFixedThreadPool(2);
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch go = new CountDownLatch(1);
            try {
                Future<McpSchema.CallToolResult> first = pool.submit(() -> submitSlow(session, sessionId, slowId, ready, go));
                Future<McpSchema.CallToolResult> second = pool.submit(() -> submitSlow(session, sessionId, slowId, ready, go));
                assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
                go.countDown();
                McpSchema.CallToolResult a = first.get(10, TimeUnit.SECONDS);
                McpSchema.CallToolResult b = second.get(10, TimeUnit.SECONDS);
                assertThat(a.isError()).isFalse();
                assertThat(b.isError()).isFalse();
                assertThat(host.controller.maxSlow.get()).isEqualTo(1);
            } finally {
                pool.shutdownNow();
            }
        }
    }

    private static McpSchema.CallToolResult submitSlow(
            ProtocolSession session,
            String sessionId,
            String slowId,
            CountDownLatch ready,
            CountDownLatch go
    ) throws InterruptedException {
        ready.countDown();
        go.await(5, TimeUnit.SECONDS);
        return session.client.callTool(call(
                "loom_submit",
                Map.of("sessionId", sessionId, "actionId", slowId)));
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

    private static final class ProtocolSession implements AutoCloseable {
        private final McpSyncServer server;
        private final McpSyncClient client;
        private final InProcessStdioClientTransport transport;

        private ProtocolSession(
                McpSyncServer server,
                McpSyncClient client,
                InProcessStdioClientTransport transport
        ) {
            this.server = server;
            this.client = client;
            this.transport = transport;
        }

        static ProtocolSession start(LoomMcpRuntime runtime) throws Exception {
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
            return new ProtocolSession(server, client, transport);
        }

        @Override
        public void close() {
            client.close();
            transport.close();
            server.close();
        }
    }
}
