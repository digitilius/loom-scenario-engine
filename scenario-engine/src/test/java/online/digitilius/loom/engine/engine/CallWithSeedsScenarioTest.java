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

import online.digitilius.loom.engine.controller.CallBuilder;
import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CallWithSeedsScenarioTest {

    @Test
    void withSeedsChildScenarioOnly(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = childRegistry(tempDir);
        ScenarioTransitionAlgorithm algorithm = Stage2Support.algorithm(registry, Map.of());
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("parent", "list", Map.of("keep", "yes"), null));

        algorithm.apply(stack, new CallBuilder("child").with("task.id", "42").toResult(), null);

        assertEquals("42", stack.top().scenarioContext().get("task.id"));
        assertFalse(stack.parentOrNull().scenarioContext().containsKey("task.id"));
        assertEquals("yes", stack.parentOrNull().scenarioContext().get("keep"));
    }

    @Test
    void setScenarioOnCallWritesParent(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = childRegistry(tempDir);
        ScenarioTransitionAlgorithm algorithm = Stage2Support.algorithm(registry, Map.of());
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("parent", "list", Map.of(), null));

        algorithm.apply(stack, ControllerResult.call("child").setScenario("task.title", "Milk"), null);

        assertFalse(stack.top().scenarioContext().containsKey("task.title"));
        assertEquals("Milk", stack.parentOrNull().scenarioContext().get("task.title"));
    }

    @Test
    void callOverDepthDoesNotWriteParent(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = childRegistry(tempDir);
        ScenarioStack stack = new ScenarioStack();
        for (int i = 0; i < ScenarioTransitionAlgorithm.MAX_CALL_DEPTH; i++) {
            stack.push(new ScenarioInstance("parent", "list", Map.of(), null));
        }
        assertThrows(
                ScenarioRuntimeException.class,
                () -> Stage2Support.algorithm(registry, Map.of()).apply(
                        stack,
                        ControllerResult.call("child").setScenario("mark", "yes"),
                        null));
        assertEquals("parent", stack.top().scenarioId());
        assertEquals(ScenarioTransitionAlgorithm.MAX_CALL_DEPTH, stack.size());
        assertFalse(stack.top().scenarioContext().containsKey("mark"));
    }

    @Test
    void unsetOnCallWritesParentBeforePush(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = childRegistry(tempDir);
        ScenarioTransitionAlgorithm algorithm = Stage2Support.algorithm(registry, Map.of());
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("parent", "list", Map.of("role", "adult"), null));

        algorithm.apply(stack, ControllerResult.call("child").unset("role"), null);

        assertEquals("child", stack.top().scenarioId());
        assertFalse(stack.parentOrNull().scenarioContext().containsKey("role"));
    }

    private static ScenarioRegistry childRegistry(Path tempDir) throws Exception {
        return Stage2Support.load(tempDir, Map.of(
                "scenario-parent.yaml", """
                        id: parent
                        start: list
                        steps:
                          list:
                            body: []
                        """,
                "scenario-child.yaml", """
                        id: child
                        start: start
                        steps:
                          start:
                            body: []
                        """));
    }
}
