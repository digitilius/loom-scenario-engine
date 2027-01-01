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

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.json.jackson3.JacksonMcpJsonMapper;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.spec.McpSchema;
import online.digitilius.loom.engine.parse.ScenarioDocuments;
import online.digitilius.loom.validate.ValidationJsonFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class LoomMcpAuthoringProtocolTest {

    private static final String VALID = """
            id: demo
            start: main
            steps:
              main:
                body: []
            """;

    private static final Path CAFE_SCENARIOS = Path.of(
            "..", "examples", "cafe", "src", "main", "resources", "scenarios");
    private static final Path COUNT_ON_ACTION = Path.of(
            "..", "scenario-engine", "src", "test", "resources", "dsl-corpus", "invalid", "count-on-action.yaml");

    @TempDir
    Path temp;

    @Test
    void sdkClientInitializesListsToolsCallsValidationAndReadsAResource() throws Exception {
        Path root = temp.resolve("workspace");
        Files.createDirectories(root);
        Path cafe = root.resolve("cafe");
        copyDirectory(CAFE_SCENARIOS, cafe);
        Files.writeString(root.resolve("scenario-demo.yaml"), VALID);
        Files.copy(COUNT_ON_ACTION, root.resolve("count-on-action.yaml"));

        try (ProtocolSession session = ProtocolSession.start(root)) {
            McpSchema.InitializeResult initialized = session.client.initialize();
            assertThat(initialized.protocolVersion()).isNotBlank();
            assertThat(session.client.getServerInfo().name()).isEqualTo("loom-mcp-authoring");

            McpSchema.ListToolsResult tools = session.client.listTools();
            assertThat(tools.tools()).extracting(McpSchema.Tool::name)
                    .containsExactlyInAnyOrder(
                            "validate_yaml",
                            "validate_files",
                            "dry_run",
                            "list_diagnostic_codes",
                            "get_dsl_spec",
                            "get_dsl_schema");
            assertThat(tools.tools())
                    .allMatch(tool -> tool.inputSchema() != null && "object".equals(tool.inputSchema().get("type")));

            McpSchema.CallToolResult valid = session.client.callTool(
                    call("validate_yaml", Map.of("yaml", VALID, "source", "paste.yaml")));
            assertThat(valid.isError()).isFalse();
            assertThat(structured(valid).get("ok")).isEqualTo(true);
            assertThat(structured(valid)).isEqualTo(ValidationJsonFormat.reportMap(
                    ScenarioDocuments.validateYaml("paste.yaml", VALID)));

            String invalidYaml = Files.readString(root.resolve("count-on-action.yaml"));
            McpSchema.CallToolResult invalid = session.client.callTool(
                    call("validate_yaml", Map.of("yaml", invalidYaml, "source", "count-on-action.yaml")));
            assertThat(invalid.isError()).isFalse();
            assertThat(structured(invalid).get("ok")).isEqualTo(false);
            assertThat(structured(invalid).toString()).contains("YAML_UNKNOWN_FIELD");
            assertThat(structured(invalid)).isEqualTo(ValidationJsonFormat.reportMap(
                    ScenarioDocuments.validateYaml("count-on-action.yaml", invalidYaml)));

            McpSchema.CallToolResult files = session.client.callTool(
                    call("validate_files", Map.of("scenarios", List.of("cafe"))));
            assertThat(files.isError()).isFalse();
            assertThat(structured(files)).isEqualTo(ValidationJsonFormat.reportMap(
                    ScenarioDocuments.validate(cafe, null)));

            McpSchema.CallToolResult dryRun = session.client.callTool(
                    call("dry_run", Map.of("scenariosDir", "cafe")));
            assertThat(dryRun.isError()).isFalse();
            assertThat(structured(dryRun).get("ok")).isEqualTo(true);
            assertThat(structured(dryRun).get("dryRun")).isNotNull();

            McpSchema.ReadResourceResult schema = session.client.readResource(
                    McpSchema.ReadResourceRequest.builder(AuthoringResources.SCHEMA_URI).build());
            assertThat(schema.contents()).isNotEmpty();
            McpSchema.TextResourceContents schemaText = (McpSchema.TextResourceContents) schema.contents().get(0);
            assertThat(schemaText.text()).contains("scenario-dsl-2.2.schema.json");

            McpSchema.ReadResourceResult spec = session.client.readResource(
                    McpSchema.ReadResourceRequest.builder(AuthoringResources.SPEC_URI).build());
            McpSchema.TextResourceContents specText = (McpSchema.TextResourceContents) spec.contents().get(0);
            assertThat(specText.text()).contains("DSL version | 2.2");

            McpSchema.CallToolResult codes = session.client.callTool(
                    call("list_diagnostic_codes", Map.of()));
            assertThat(structured(codes).toString()).contains("REF_START", "BIND_LOAD");

            McpSchema.CallToolResult specTool = session.client.callTool(
                    call("get_dsl_spec", Map.of("section", "2.4")));
            assertThat(specTool.isError()).isFalse();
            assertThat(structured(specTool).get("text").toString()).contains("closed");

            McpSchema.CallToolResult schemaTool = session.client.callTool(call("get_dsl_schema", Map.of()));
            assertThat(schemaTool.isError()).isFalse();
            assertThat(structured(schemaTool).get("title").toString()).contains("DSL 2.2");

            McpSchema.ReadResourceResult skill = session.client.readResource(
                    McpSchema.ReadResourceRequest.builder(AuthoringResources.SKILL_URI).build());
            assertThat(((McpSchema.TextResourceContents) skill.contents().get(0)).text())
                    .contains("validate_files");

            McpSchema.GetPromptResult prompt = session.client.getPrompt(
                    McpSchema.GetPromptRequest.builder(AuthoringPrompts.AUTHOR_SCENARIO)
                            .arguments(Map.of("goal", "cafe home"))
                            .build());
            assertThat(prompt.messages()).isNotEmpty();
        }
    }

    @Test
    void validateFilesRejectsAPathOutsideRoot() throws Exception {
        Path root = temp.resolve("workspace");
        Files.createDirectories(root);
        Files.writeString(temp.resolve("outside.yaml"), VALID);

        try (ProtocolSession session = ProtocolSession.start(root)) {
            session.client.initialize();
            McpSchema.CallToolResult denied = session.client.callTool(
                    call("validate_files", Map.of("scenarios", List.of("../outside.yaml"))));
            assertThat(denied.isError()).isTrue();
            assertThat(denied.content().get(0).toString()).contains("PATH_DENIED");
        }
    }

    private static McpSchema.CallToolRequest call(String name, Map<String, Object> arguments) {
        return McpSchema.CallToolRequest.builder(name).arguments(arguments).build();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> structured(McpSchema.CallToolResult result) {
        return (Map<String, Object>) result.structuredContent();
    }

    private static void copyDirectory(Path source, Path target) throws Exception {
        Files.createDirectories(target);
        try (var stream = Files.list(source)) {
            for (Path file : stream.toList()) {
                Files.copy(file, target.resolve(file.getFileName().toString()));
            }
        }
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

        static ProtocolSession start(Path root) throws Exception {
            PipedInputStream clientToServerIn = new PipedInputStream(1024 * 1024);
            PipedOutputStream clientToServerOut = new PipedOutputStream(clientToServerIn);
            PipedInputStream serverToClientIn = new PipedInputStream(1024 * 1024);
            PipedOutputStream serverToClientOut = new PipedOutputStream(serverToClientIn);

            McpSyncServer server = AuthoringMcpServer.start(root, clientToServerIn, serverToClientOut);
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
