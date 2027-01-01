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

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/**
 * DSL 2.2 specification, schema, and skill packaged on the module classpath at build time.
 */
final class ClasspathDocs {

    static final String SPEC_RESOURCE = "scenario-dsl-2.2.md";
    static final String SCHEMA_RESOURCE = "scenario-dsl-2.2.schema.json";
    static final String SKILL_RESOURCE = "scenario-dsl-2.2.skill.md";

    private ClasspathDocs() {
    }

    static String spec() {
        return read(SPEC_RESOURCE);
    }

    static String schema() {
        return read(SCHEMA_RESOURCE);
    }

    static String skill() {
        return read(SKILL_RESOURCE);
    }

    private static String read(String name) {
        String path = "/online/digitilius/loom/mcp/authoring/" + name;
        try (InputStream in = ClasspathDocs.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("Missing classpath resource " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to read classpath resource " + path, ex);
        }
    }
}
