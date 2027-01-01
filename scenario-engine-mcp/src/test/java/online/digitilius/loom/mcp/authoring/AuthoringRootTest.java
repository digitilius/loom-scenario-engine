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

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuthoringRootTest {

    @TempDir
    Path temp;

    @Test
    void resolvesARelativePathInsideTheRoot() throws Exception {
        Path root = temp.resolve("root");
        Files.createDirectories(root);
        Path file = root.resolve("scenario-home.yaml");
        Files.writeString(file, "id: home\n");

        AuthoringRoot sandbox = new AuthoringRoot(root);

        assertThat(sandbox.resolve("scenario-home.yaml")).isEqualTo(file.toRealPath());
    }

    @Test
    void rejectsDotDotEscape() throws Exception {
        Path root = temp.resolve("root");
        Files.createDirectories(root);
        Files.writeString(temp.resolve("outside.yaml"), "id: outside\n");
        AuthoringRoot sandbox = new AuthoringRoot(root);

        assertThatThrownBy(() -> sandbox.resolve("../outside.yaml"))
                .isInstanceOf(AuthoringException.class)
                .hasMessageContaining("PATH_DENIED");
    }

    @Test
    void rejectsSymlinkEscape() throws Exception {
        Path root = temp.resolve("root");
        Files.createDirectories(root);
        Path outside = temp.resolve("secret.yaml");
        Files.writeString(outside, "id: secret\n");
        Path link = root.resolve("escape.yaml");
        Files.createSymbolicLink(link, outside);
        AuthoringRoot sandbox = new AuthoringRoot(root);

        assertThatThrownBy(() -> sandbox.resolve("escape.yaml"))
                .isInstanceOf(AuthoringException.class)
                .hasMessageContaining("PATH_DENIED");
    }
}
