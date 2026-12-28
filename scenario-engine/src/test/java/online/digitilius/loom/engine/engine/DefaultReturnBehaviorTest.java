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
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DefaultReturnBehaviorTest {

    @Test
    void callWithNextCompletedGoesToNext(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = Stage2Support.load(tempDir, Map.of(
                "scenario-parent.yaml", """
                        id: parent
                        start: points
                        steps:
                          points:
                            next: due-date
                            call:
                              type: scenario
                              id: child
                            body: []
                          due-date:
                            body: []
                        """,
                "scenario-child.yaml", """
                        id: child
                        start: select
                        steps:
                          select:
                            body: []
                        """));
        ScenarioStack stack = stacked("parent", "points", "child", "select");
        Stage2Support.algorithm(registry, Map.of())
                .apply(stack, ControllerResult.complete(Map.of("task.points", "5")), null);
        assertEquals(1, stack.size());
        assertEquals("due-date", stack.top().stepId());
        assertEquals("5", stack.top().scenarioContext().get("task.points").toString());
    }

    @Test
    void callWithoutNextCompletedCompletesParent(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = Stage2Support.load(tempDir, Map.of(
                "scenario-parent.yaml", """
                        id: parent
                        start: create
                        steps:
                          create:
                            call:
                              type: scenario
                              id: child
                            body: []
                        """,
                "scenario-child.yaml", """
                        id: child
                        start: select
                        steps:
                          select:
                            body: []
                        """));
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("home", "main", Map.of(), null));
        stack.push(new ScenarioInstance("parent", "create", Map.of(), "main"));
        stack.push(new ScenarioInstance("child", "select", Map.of(), "create"));
        Stage2Support.algorithm(registry, Map.of()).apply(stack, ControllerResult.complete(), null);
        assertEquals(1, stack.size());
        assertEquals("home", stack.top().scenarioId());
    }

    @Test
    void callWithoutNextExitedExitsParent(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = Stage2Support.load(tempDir, Map.of(
                "scenario-parent.yaml", """
                        id: parent
                        start: create
                        steps:
                          create:
                            call:
                              type: scenario
                              id: child
                            body: []
                        """,
                "scenario-child.yaml", """
                        id: child
                        start: select
                        steps:
                          select:
                            body: []
                        """));
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("home", "main", Map.of(), null));
        stack.push(new ScenarioInstance("parent", "create", Map.of(), "main"));
        stack.push(new ScenarioInstance("child", "select", Map.of(), "create"));
        Stage2Support.algorithm(registry, Map.of()).apply(stack, ControllerResult.exit(), null);
        assertEquals(1, stack.size());
        assertEquals("home", stack.top().scenarioId());
    }

    @Test
    void callWithNextCompletedKeepsStepScopedData(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = Stage2Support.load(tempDir, Map.of(
                "scenario-parent.yaml", """
                        id: parent
                        start: points
                        steps:
                          points:
                            next: due-date
                            call:
                              type: scenario
                              id: child
                            body: []
                          due-date:
                            body: []
                        """,
                "scenario-child.yaml", """
                        id: child
                        start: select
                        steps:
                          select:
                            body: []
                        """));
        ScenarioStack stack = stacked("parent", "points", "child", "select");
        stack.parentOrNull().putStep("scratch", "old");
        Stage2Support.algorithm(registry, Map.of())
                .apply(stack, ControllerResult.complete(Map.of("scratch", "new")), null);
        assertEquals(1, stack.size());
        assertEquals("due-date", stack.top().stepId());
        assertEquals("new", stack.top().stepContext().get("scratch"));
    }

    @Test
    void callWithNextExitedExitsParent(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = Stage2Support.load(tempDir, Map.of(
                "scenario-parent.yaml", """
                        id: parent
                        start: points
                        steps:
                          points:
                            next: due-date
                            call:
                              type: scenario
                              id: child
                            body: []
                          due-date:
                            body: []
                        """,
                "scenario-child.yaml", """
                        id: child
                        start: select
                        steps:
                          select:
                            body: []
                        """));
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("home", "main", Map.of(), null));
        stack.push(new ScenarioInstance("parent", "points", Map.of(), "main"));
        stack.push(new ScenarioInstance("child", "select", Map.of(), "points"));
        Stage2Support.algorithm(registry, Map.of()).apply(stack, ControllerResult.exit(), null);
        assertEquals(1, stack.size());
        assertEquals("home", stack.top().scenarioId());
    }

    private static ScenarioStack stacked(String parentId, String parentStep, String childId, String childStep) {
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance(parentId, parentStep, Map.of(), null));
        stack.push(new ScenarioInstance(childId, childStep, Map.of(), parentStep));
        return stack;
    }
}
