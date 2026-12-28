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

import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.model.ScenarioStep;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScenarioRegistryTest {

    private final ScenarioDirectoryLoader directoryLoader = new ScenarioDirectoryLoader();

    @Test
    void rejectsRegistrationAfterFreeze() {
        ScenarioRegistry registry = new ScenarioRegistry();
        registry.register(minimalDefinition("home"));
        registry.freeze();

        assertThrows(ScenarioParseException.class, () -> registry.register(minimalDefinition("other")));
    }

    @Test
    void replaceOrRegisterWorksAfterFreeze() {
        ScenarioRegistry registry = new ScenarioRegistry();
        registry.register(minimalDefinition("home"));
        registry.freeze();

        registry.replaceOrRegister(minimalDefinition("challenge-x"));
        assertEquals("challenge-x", registry.require("challenge-x").id());
    }

    @Test
    void rejectsRootScenarioIdChangeAfterFreeze() {
        ScenarioRegistry registry = new ScenarioRegistry();
        registry.register(minimalDefinition("home"));
        registry.freeze();

        assertThrows(ScenarioParseException.class, () -> registry.setRootScenarioId("other"));
        assertEquals("home", registry.getRootScenarioId());
    }

    @Test
    void loadFromDirectoryRequiresHome(@TempDir Path tempDir) throws IOException {
        Files.writeString(tempDir.resolve("scenario-create-task.yaml"), """
                id: create-task
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - text: "x"
                """);

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> directoryLoader.loadInto(new ScenarioRegistry(), tempDir)
        );
        assertTrue(ex.getMessage().contains("home"));
    }

    @Test
    void loadFromDirectoryLoadsAllScenarios(@TempDir Path tempDir) throws IOException {
        Files.writeString(tempDir.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - text: "Home"
                """);
        Files.writeString(tempDir.resolve("scenario-create-task.yaml"), """
                id: create-task
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - text: "Create"
                """);

        ScenarioRegistry registry = new ScenarioRegistry();
        directoryLoader.loadInto(registry, tempDir);

        assertEquals("home", registry.requireRoot().id());
        assertEquals("create-task", registry.require("create-task").id());
    }

    @Test
    void rejectsDuplicateScenarioIds(@TempDir Path tempDir) throws IOException {
        Files.writeString(tempDir.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - text: "Home"
                """);
        Files.writeString(tempDir.resolve("scenario-home-copy.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - text: "Duplicate"
                """);

        assertThrows(ScenarioParseException.class, () -> directoryLoader.loadInto(new ScenarioRegistry(), tempDir));
    }

    private static ScenarioDefinition minimalDefinition(String id) {
        return new ScenarioDefinition(id, "main", true, Map.of(
                "main", new ScenarioStep(List.of(), List.of(), null)
        ));
    }
}
