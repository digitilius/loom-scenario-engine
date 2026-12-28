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

package online.digitilius.loom.engine.engine;

import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.controller.ScenarioControllerDispatcher;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import online.digitilius.loom.engine.parse.ScenarioDirectoryLoader;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class StepNavigationTest {

    @Test
    void skipsFilledInputStepOnEnter(@TempDir Path tempDir) throws IOException {
        writeParentScenario(tempDir);
        writeChildScenario(tempDir);
        ScenarioRegistry registry = loadRegistry(tempDir);

        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance(
                "parent",
                "assignee",
                Map.of("task.assignee", "user-1"),
                null));

        transitionAlgorithm(registry).bootstrapEnter(stack, null);

        assertEquals("title", stack.top().stepId());
    }

    @Test
    void childCompleteAdvancesToParentNext(@TempDir Path tempDir) throws IOException {
        writeParentScenario(tempDir);
        writeChildScenario(tempDir);
        ScenarioRegistry registry = loadRegistry(tempDir);

        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("parent", "points", Map.of(), null));
        stack.push(new ScenarioInstance("child", "select", Map.of(), "points"));

        transitionAlgorithm(registry).apply(
                stack,
                ControllerResult.complete(Map.of("task.points", "5")),
                null);

        assertEquals(1, stack.size());
        assertEquals("due-date", stack.top().stepId());
        assertEquals("5", stack.top().context().get("task.points").toString());
    }

    private static ScenarioRegistry loadRegistry(Path tempDir) throws IOException {
        Files.writeString(tempDir.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body: []
                """);
        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, tempDir);
        registry.freeze();
        return registry;
    }

    private static ScenarioTransitionAlgorithm transitionAlgorithm(ScenarioRegistry registry) {
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        handlers.freeze();
        return new ScenarioTransitionAlgorithm(
                registry,
                new NavigationExecutor(),
                ScenarioControllerDispatcher.forTesting(handlers));
    }

    private static void writeParentScenario(Path tempDir) throws IOException {
        Files.writeString(tempDir.resolve("scenario-parent.yaml"), """
                id: parent
                start: assignee
                steps:
                  assignee:
                    next: title
                    body: []
                    input:
                      type: text
                      target: task.assignee
                  title:
                    next: points
                    body: []
                    input:
                      type: text
                      target: task.title
                  points:
                    next: due-date
                    call:
                      type: scenario
                      id: child
                    body: []
                  due-date:
                    body: []
                """);
    }

    private static void writeChildScenario(Path tempDir) throws IOException {
        Files.writeString(tempDir.resolve("scenario-child.yaml"), """
                id: child
                start: select
                steps:
                  select:
                    body: []
                """);
    }
}
