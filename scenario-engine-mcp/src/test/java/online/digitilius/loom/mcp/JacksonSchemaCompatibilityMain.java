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

import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.dialect.Dialects;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.json.jackson3.JacksonMcpJsonMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;

/**
 * Isolated compatibility probe for Jackson plus networknt json-schema-validator.
 * Invoked from Gradle with a detached classpath so the default module graph is
 * left unconstrained.
 */
public final class JacksonSchemaCompatibilityMain {

    private JacksonSchemaCompatibilityMain() {
    }

    public static void main(String[] args) throws Exception {
        String expectedJackson = args.length > 0 ? args[0] : System.getProperty("loom.mcp.expectedJackson");
        String actualJackson = JsonMapper.class.getPackage().getImplementationVersion();
        if (expectedJackson == null || !expectedJackson.equals(actualJackson)) {
            throw new IllegalStateException(
                    "Expected Jackson " + expectedJackson + " but loaded " + actualJackson);
        }

        JacksonMcpJsonMapper mapper = new JacksonMcpJsonMapper(JsonMapper.builder().build());
        String encoded = mapper.writeValueAsString(Map.of("ok", true));
        if (!encoded.contains("\"ok\"")) {
            throw new IllegalStateException("MCP Jackson mapper failed: " + encoded);
        }

        LoomMcpServer.createStdioServerSpec(new ByteArrayInputStream(new byte[0]), new ByteArrayOutputStream());

        var validator = McpJsonDefaults.getSchemaValidator();
        Map<String, Object> schema = Map.of(
                "type", "object",
                "required", List.of("id"),
                "properties", Map.of("id", Map.of("type", "string")));
        if (!validator.validate(schema, Map.of("id", "home")).valid()) {
            throw new IllegalStateException("MCP schema validator rejected a valid document");
        }
        if (validator.validate(schema, Map.of()).valid()) {
            throw new IllegalStateException("MCP schema validator accepted an invalid document");
        }

        SchemaRegistry registry = SchemaRegistry.withDefaultDialect(Dialects.getDraft202012());
        Schema compiled = registry.getSchema("{\"type\":\"object\",\"required\":[\"id\"]}");
        if (!compiled.validate("{\"id\":\"home\"}", InputFormat.JSON).isEmpty()) {
            throw new IllegalStateException("networknt validator rejected a valid document");
        }
        if (compiled.validate("{}", InputFormat.JSON).isEmpty()) {
            throw new IllegalStateException("networknt validator accepted an invalid document");
        }

        System.out.println("Jackson " + actualJackson + " schema compatibility OK");
    }
}
