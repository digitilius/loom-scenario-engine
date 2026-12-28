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

import online.digitilius.loom.engine.annotation.OnReturn;
import online.digitilius.loom.engine.annotation.ScenarioController;
import online.digitilius.loom.engine.bootstrap.ScenarioHotDeployer;
import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.controller.ReturnContext;
import online.digitilius.loom.engine.fragment.FragmentRegistry;
import online.digitilius.loom.engine.load.ScenarioLoadRegistry;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import online.digitilius.loom.engine.parse.ScenarioParseException;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.choice.ChoiceProviderRegistry;
import online.digitilius.loom.engine.registry.ScenarioControllerRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScenarioControllerReturnsEngineTest {

    @Test
    void childCompleteWithDeclaredKeySucceeds(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = loadParentChild(tempDir);
        ChildWithReturns child = new ChildWithReturns();
        ScenarioStack stack = stacked("parent", "list", "child", "start");
        Stage2Support.algorithm(registry, Map.of("parent", new ParentController(), "child", child))
                .apply(stack, ControllerResult.complete(Map.of("task.points", "5")), null);
        assertEquals(1, stack.size());
        assertEquals("5", stack.top().scenarioContext().get("task.points").toString());
    }

    @Test
    void rootCompleteWithDeclaredKeySucceeds(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = loadParentChild(tempDir);
        RootWithReturns root = new RootWithReturns();
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("root-only", "main", Map.of(), null));
        Stage2Support.algorithm(registry, Map.of("root-only", root))
                .apply(stack, ControllerResult.complete(Map.of("result.key", "ok")), null);
    }

    @Test
    void undeclaredKeyFailsBeforeOnReturnAndDoesNotMutateParent(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = loadParentChild(tempDir);
        ParentOnReturnProbe parent = new ParentOnReturnProbe();
        ChildWithReturns child = new ChildWithReturns();
        ScenarioStack stack = stacked("parent", "list", "child", "start");
        stack.parentOrNull().putLocal("marker", "keep");
        ScenarioRuntimeException ex = assertThrows(
                ScenarioRuntimeException.class,
                () -> Stage2Support.algorithm(registry, Map.of("parent", parent, "child", child))
                        .apply(stack, ControllerResult.complete(Map.of("unexpected", true)), null));
        assertEquals(
                "Scenario child returned undeclared key unexpected; declared: [task.points]",
                ex.getMessage());
        assertEquals(2, stack.size());
        assertEquals("child", stack.top().scenarioId());
        assertFalse(parent.onReturnInvoked.get());
        assertEquals("keep", stack.parentOrNull().scenarioContext().get("marker"));
        assertFalse(stack.top().scenarioContext().containsKey("unexpected"));
    }

    @Test
    void emptyReturnsIsOpenContract(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = loadParentChild(tempDir);
        ChildOpenReturns child = new ChildOpenReturns();
        ScenarioStack stack = stacked("parent", "list", "child", "start");
        Stage2Support.algorithm(registry, Map.of("parent", new ParentController(), "child", child))
                .apply(stack, ControllerResult.complete(Map.of("anything", 1)), null);
        assertEquals(1, stack.size());
        assertEquals(1, stack.top().scenarioContext().get("anything"));
    }

    @Test
    void onReturnPropagatedCompleteValidatedAgainstParentReturns(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = loadParentChild(tempDir);
        ParentPropagatingComplete parent = new ParentPropagatingComplete();
        ChildWithReturns child = new ChildWithReturns();
        ScenarioStack stack = stacked("parent", "list", "child", "start");
        ScenarioRuntimeException ex = assertThrows(
                ScenarioRuntimeException.class,
                () -> Stage2Support.algorithm(registry, Map.of("parent", parent, "child", child))
                        .apply(stack, ControllerResult.complete(Map.of("task.points", "1")), null));
        assertEquals(
                "Scenario parent returned undeclared key rogue; declared: [task.points]",
                ex.getMessage());
        assertEquals(1, stack.size());
        assertEquals("list", stack.top().stepId());
    }

    @Test
    void genericControllerIgnoresReturns(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = loadParentChild(tempDir);
        GenericWithReturns generic = new GenericWithReturns();
        ScenarioStack stack = stacked("parent", "list", "child", "start");
        Map<String, Object> controllers = Map.of(
                "parent", new ParentController(),
                "*", generic);
        Stage2Support.algorithm(registry, controllers)
                .apply(stack, ControllerResult.complete(Map.of("not.declared", 42)), null);
        assertEquals(1, stack.size());
        assertEquals(42, stack.top().scenarioContext().get("not.declared"));
    }

    @Test
    void hotDeployRejectsBlankReturnKey(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = new ScenarioRegistry();
        registry.register(loadParentChild(tempDir).require("parent"));
        registry.freeze();
        ScenarioHotDeployer deployer = new ScenarioHotDeployer(
                registry,
                new ScenarioControllerRegistry(),
                new ScenarioHandlerRegistry(),
                new FragmentRegistry(),
                new ChoiceProviderRegistry());
        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> deployer.deploy(
                        registry.require("parent"),
                        new BlankDeployReturns()));
        assertTrue(ex.getMessage().contains("@ScenarioController returns must not be blank on "
                + BlankDeployReturns.class.getName()), ex.getMessage());
    }

    private static ScenarioRegistry loadParentChild(Path tempDir) throws Exception {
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
                        """,
                "scenario-root.yaml", """
                        id: root-only
                        start: main
                        steps:
                          main:
                            body: []
                        """));
    }

    private static ScenarioStack stacked(String... ids) {
        ScenarioStack stack = new ScenarioStack();
        for (int i = 0; i < ids.length; i += 2) {
            stack.push(new ScenarioInstance(ids[i], ids[i + 1], Map.of(), null));
        }
        return stack;
    }

    static class ParentController {
    }

    @ScenarioController(id = "child", returns = {"task.points"})
    static class ChildWithReturns {
    }

    @ScenarioController(id = "child", returns = {})
    static class ChildOpenReturns {
    }

    @ScenarioController(id = "root-only", returns = {"result.key"})
    static class RootWithReturns {
    }

    static class ParentOnReturnProbe {
        final AtomicBoolean onReturnInvoked = new AtomicBoolean();

        @OnReturn(from = "child")
        ControllerResult onChild(ReturnContext ctx) {
            onReturnInvoked.set(true);
            return ControllerResult.stay();
        }
    }

    @ScenarioController(id = "parent", returns = {"task.points"})
    static class ParentPropagatingComplete {
        @OnReturn(from = "child")
        ControllerResult onChild(ReturnContext ctx) {
            return ControllerResult.complete(Map.of("task.points", "1", "rogue", "x"));
        }
    }

    @ScenarioController(id = "parent", returns = {" ", "task.points"})
    static class BlankDeployReturns {
    }

    @ScenarioController(generic = true, returns = {"only.allowed"})
    static class GenericWithReturns {
    }
}