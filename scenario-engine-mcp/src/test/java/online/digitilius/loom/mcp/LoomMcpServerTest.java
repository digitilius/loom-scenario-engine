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

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.server.McpServer;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class LoomMcpServerTest {

    @Test
    void constructsZeroToolStdioServerSpecWithoutReadingStdin() {
        var stdin = new ByteArrayInputStream(new byte[0]);
        var stdout = new ByteArrayOutputStream();

        var spec = LoomMcpServer.createStdioServerSpec(stdin, stdout);

        assertThat(spec).isNotNull();
        assertThat(stdout.size()).isZero();
        assertThat(Thread.getAllStackTraces().keySet())
                .noneMatch(thread -> thread.getName().startsWith("stdio-inbound"));
    }

    @Test
    void runConstructsTheServerAndReturnsSuccess() {
        var stdin = new ByteArrayInputStream(new byte[0]);
        var stdout = new ByteArrayOutputStream();

        assertThat(LoomMcpServer.run(new String[0], stdin, stdout)).isZero();
        assertThat(LoomMcpServer.run(new String[] {"--ignored"}, stdin, stdout)).isZero();
        assertThat(stdout.size()).isZero();
    }

    @Test
    void mcpSchemaValidatorAcceptsAndRejectsDocuments() {
        var validator = McpJsonDefaults.getSchemaValidator();
        Map<String, Object> schema = Map.of(
                "type", "object",
                "required", List.of("id"),
                "properties", Map.of("id", Map.of("type", "string")));

        assertThat(validator.validate(schema, Map.of("id", "home")).valid()).isTrue();
        assertThat(validator.validate(schema, Map.of()).valid()).isFalse();
    }
}
