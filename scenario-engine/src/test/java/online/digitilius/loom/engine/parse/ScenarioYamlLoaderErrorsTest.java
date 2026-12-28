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

package online.digitilius.loom.engine.parse;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScenarioYamlLoaderErrorsTest {

    @Test
    void rejectsDuplicateStepIdInOneFile(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("duplicate-step.yaml");
        Files.writeString(file, """
                id: dup
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - text: "first"
                  main:
                    body:
                      - row:
                          - text: "second"
                """);

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> new ScenarioYamlLoader().load(file));
        assertTrue(
                ex.getMessage().contains("duplicate key"),
                () -> "unexpected message: " + ex.getMessage());
        assertTrue(ex.getMessage().contains("duplicate-step.yaml"));
    }

    @Test
    void rejectsDuplicateFieldInOneStep(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("duplicate-next.yaml");
        Files.writeString(file, """
                id: dup
                start: main
                steps:
                  main:
                    next: second
                    next: third
                    body: []
                  second:
                    body: []
                  third:
                    body: []
                """);

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> new ScenarioYamlLoader().load(file));
        assertTrue(
                ex.getMessage().contains("duplicate key"),
                () -> "unexpected message: " + ex.getMessage());
    }

    @Test
    void wrapsMalformedYamlAndNamesTheFile(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("broken.yaml");
        Files.writeString(file, """
                id: broken
                start: main
                steps:
                  main:
                    body: [
                """);

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> new ScenarioYamlLoader().load(file));
        assertTrue(
                ex.getMessage().contains("broken.yaml"),
                () -> "unexpected message: " + ex.getMessage());
        assertTrue(ex.getMessage().contains("not valid YAML"));
        assertNotNull(ex.getCause());
    }

    @Test
    void namesTheFileWhenARequiredFieldIsMissing(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("no-id.yaml");
        Files.writeString(file, """
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - text: "x"
                """);

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> new ScenarioYamlLoader().load(file));
        assertTrue(
                ex.getMessage().contains("no-id.yaml"),
                () -> "unexpected message: " + ex.getMessage());
        assertTrue(ex.getMessage().contains("root.id is required"));
    }

    @Test
    void namesTheFileWhenAStepFieldIsMissing(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("no-body.yaml");
        Files.writeString(file, """
                id: no-body
                start: main
                steps:
                  main:
                    next: main
                """);

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> new ScenarioYamlLoader().load(file));
        assertTrue(
                ex.getMessage().contains("no-body.yaml"),
                () -> "unexpected message: " + ex.getMessage());
        assertTrue(ex.getMessage().contains("steps.main.body is required"));
    }

    @Test
    void namesTheStringSourceForHotDeployedScenarios() {
        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> new ScenarioYamlLoader().loadFromString("""
                        id: broken
                        start: main
                        steps:
                          main:
                            body: [
                        """));
        assertTrue(
                ex.getMessage().contains("<string>"),
                () -> "unexpected message: " + ex.getMessage());
    }
}
