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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LoomMcpAuthoringServerTest {

    @TempDir
    Path root;

    @Test
    void parseRootDefaultsToTheWorkingDirectory() {
        assertThat(LoomMcpAuthoringServer.parseRoot(new String[0]))
                .isEqualTo(Path.of("").toAbsolutePath());
    }

    @Test
    void parseRootReadsTheFlag() {
        assertThat(LoomMcpAuthoringServer.parseRoot(new String[] {"--root", root.toString()}))
                .isEqualTo(root);
    }

    @Test
    void unknownOptionIsAStartupError() {
        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        int code = LoomMcpAuthoringServer.run(
                new String[] {"--listen", "8080"},
                new ByteArrayInputStream(new byte[0]),
                stdout);

        assertThat(code).isEqualTo(2);
        assertThat(stdout.size()).isZero();
    }

    @Test
    void missingRootValueIsRejected() {
        assertThatThrownBy(() -> LoomMcpAuthoringServer.parseRoot(new String[] {"--root"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("--root");
    }
}
