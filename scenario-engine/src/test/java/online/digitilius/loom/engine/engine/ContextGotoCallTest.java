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

import online.digitilius.loom.engine.annotation.OnStepEnter;
import online.digitilius.loom.engine.annotation.OnStepExit;
import online.digitilius.loom.engine.controller.ControllerContext;
import online.digitilius.loom.engine.controller.CallBuilder;
import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.controller.ScenarioControllerDispatcher;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import online.digitilius.loom.engine.parse.ScenarioDirectoryLoader;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerMethod;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContextGotoCallTest {

    @Test
    void gotoSetLandsOnTargetStep(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = load(tempDir, """
                id: demo
                start: a
                steps:
                  a:
                    body: []
                  b:
                    body: []
                """);
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("demo", "a", Map.of(), null));
        stack.top().putStep("list.tab", "open");

        algorithm(registry, frozen()).apply(
                stack,
                ControllerResult.gotoStep("b").set("list.tab", "done-tab"),
                null);

        assertEquals("b", stack.top().stepId());
        assertEquals("done-tab", stack.top().stepContext().get("list.tab"));
        assertFalse(stack.top().scenarioContext().containsKey("list.tab"));
    }

    @Test
    void targetEnterSeesGotoStepPatch(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = load(tempDir, """
                id: demo
                start: a
                steps:
                  a:
                    body: []
                  b:
                    body: []
                """);
        EnterStub stub = new EnterStub();
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        handlers.registerStepEnter("demo", "b",
                new ScenarioHandlerMethod(stub, EnterStub.class.getMethod("onB", ControllerContext.class)));
        handlers.freeze();
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("demo", "a", Map.of(), null));

        algorithm(registry, handlers).apply(
                stack,
                ControllerResult.gotoStep("b").setStep("list.tab", "from-goto"),
                null);

        assertEquals("from-goto", stub.seen.get());
        assertEquals("b", stack.top().stepId());
        assertEquals("from-goto", stack.top().stepContext().get("list.tab"));
    }

    @Test
    void enterGotoDoesNotCarryPriorStepPatch(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = load(tempDir, """
                id: demo
                start: a
                steps:
                  a:
                    body: []
                  b:
                    body: []
                  c:
                    body: []
                """);
        ChainStub stub = new ChainStub();
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        handlers.registerStepEnter("demo", "b",
                new ScenarioHandlerMethod(stub, ChainStub.class.getMethod("onB")));
        handlers.freeze();
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("demo", "a", Map.of(), null));

        algorithm(registry, handlers).apply(
                stack,
                ControllerResult.gotoStep("b").setStep("list.tab", "from-goto"),
                null);

        assertEquals("c", stack.top().stepId());
        assertFalse(stack.top().stepContext().containsKey("list.tab"));
    }

    @Test
    void callWithLocalSeedsChildAndLeavesParent(@TempDir Path tempDir) throws Exception {
        Files.writeString(tempDir.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body: []
                """);
        Files.writeString(tempDir.resolve("scenario-demo.yaml"), """
                id: demo
                start: a
                steps:
                  a:
                    body: []
                """);
        Files.writeString(tempDir.resolve("scenario-child.yaml"), """
                id: child
                start: start
                steps:
                  start:
                    body: []
                """);
        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, tempDir);
        registry.freeze();
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("demo", "a", Map.of("keep", "parent"), null));
        stack.top().putStep("tab", "open");

        algorithm(registry, frozen()).apply(
                stack,
                new CallBuilder("child").with("task.title", "Milk").toResult(),
                null);

        assertEquals("child", stack.top().scenarioId());
        assertEquals("Milk", stack.top().scenarioContext().get("task.title"));
        ScenarioInstance parent = stack.parentOrNull();
        assertEquals("demo", parent.scenarioId());
        assertEquals("parent", parent.scenarioContext().get("keep"));
        assertEquals("open", parent.stepContext().get("tab"));
        assertFalse(parent.scenarioContext().containsKey("task.title"));
    }

    @Test
    void gotoUnsetRemovesScenarioKey(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = load(tempDir, """
                id: demo
                start: a
                steps:
                  a:
                    body: []
                  b:
                    body: []
                """);
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("demo", "a", Map.of("keep", "yes"), null));
        stack.putSession("role", "adult");

        algorithm(registry, frozen()).apply(
                stack,
                ControllerResult.gotoStep("b").unset("keep").unset("role"),
                null);

        assertEquals("b", stack.top().stepId());
        assertFalse(stack.top().scenarioContext().containsKey("keep"));
        assertFalse(stack.sessionContext().containsKey("role"));
    }

    @Test
    void vetoedGotoAppliesNoWrites(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = load(tempDir, """
                id: demo
                start: a
                steps:
                  a:
                    body: []
                  b:
                    body: []
                """);
        VetoStub stub = new VetoStub();
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        handlers.registerStepExit("demo", "a",
                new ScenarioHandlerMethod(stub, VetoStub.class.getMethod("onAExit")));
        handlers.freeze();
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("demo", "a", Map.of("keep", "yes"), null));

        algorithm(registry, handlers).apply(
                stack,
                ControllerResult.gotoStep("b").setScenario("keep", "no").setSession("role", "x"),
                null);

        assertTrue(stub.invoked.get());
        assertEquals("a", stack.top().stepId());
        assertEquals("yes", stack.top().scenarioContext().get("keep"));
        assertFalse(stack.sessionContext().containsKey("role"));
    }

    @Test
    void callSetScenarioWritesParentNotChild(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = loadChild(tempDir);
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("demo", "a", Map.of("keep", "parent"), null));

        algorithm(registry, frozen()).apply(
                stack,
                ControllerResult.call("child").setScenario("task.title", "Milk"),
                null);

        assertEquals("child", stack.top().scenarioId());
        assertFalse(stack.top().scenarioContext().containsKey("task.title"));
        ScenarioInstance parent = stack.parentOrNull();
        assertEquals("Milk", parent.scenarioContext().get("task.title"));
        assertEquals("parent", parent.scenarioContext().get("keep"));
    }

    @Test
    void callUnsetSessionAppliesToParent(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = loadChild(tempDir);
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("demo", "a", Map.of("keep", "parent"), null));
        stack.putSession("role", "adult");

        algorithm(registry, frozen()).apply(
                stack,
                ControllerResult.call("child").unset("role"),
                null);

        assertEquals("child", stack.top().scenarioId());
        assertFalse(stack.sessionContext().containsKey("role"));
        assertEquals("parent", stack.parentOrNull().scenarioContext().get("keep"));
    }

    @Test
    @SuppressWarnings("deprecation")
    void completeWithLocalWarns(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = load(tempDir, """
                id: demo
                start: a
                steps:
                  a:
                    body: []
                """);
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("home", "main", Map.of(), null));
        stack.push(new ScenarioInstance("demo", "a", Map.of(), "main"));

        Logger logger = Logger.getLogger(ContextWriter.class.getName());
        List<String> messages = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                messages.add(record.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        logger.addHandler(handler);
        logger.setLevel(Level.WARNING);
        try {
            algorithm(registry, frozen()).apply(
                    stack,
                    ControllerResult.complete().withLocal("task.title", "x"),
                    null);
        } finally {
            logger.removeHandler(handler);
        }
        assertTrue(messages.stream().anyMatch(message -> message.contains("complete(data)")));
    }

    private static ScenarioRegistry load(Path tempDir, String yaml) throws Exception {
        Files.writeString(tempDir.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body: []
                """);
        Files.writeString(tempDir.resolve("scenario-demo.yaml"), yaml);
        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, tempDir);
        registry.freeze();
        return registry;
    }

    private static ScenarioRegistry loadChild(Path tempDir) throws Exception {
        Files.writeString(tempDir.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body: []
                """);
        Files.writeString(tempDir.resolve("scenario-demo.yaml"), """
                id: demo
                start: a
                steps:
                  a:
                    body: []
                """);
        Files.writeString(tempDir.resolve("scenario-child.yaml"), """
                id: child
                start: start
                steps:
                  start:
                    body: []
                """);
        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, tempDir);
        registry.freeze();
        return registry;
    }

    private static ScenarioHandlerRegistry frozen() {
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        handlers.freeze();
        return handlers;
    }

    private static ScenarioTransitionAlgorithm algorithm(
            ScenarioRegistry registry,
            ScenarioHandlerRegistry handlers
    ) {
        return new ScenarioTransitionAlgorithm(
                registry,
                new NavigationExecutor(),
                ScenarioControllerDispatcher.forTesting(handlers));
    }

    public static final class EnterStub {
        final AtomicReference<Object> seen = new AtomicReference<>();

        @OnStepEnter("b")
        public ControllerResult onB(ControllerContext context) {
            seen.set(context.get("list.tab"));
            return ControllerResult.stay();
        }
    }

    public static final class ChainStub {
        @OnStepEnter("b")
        public ControllerResult onB() {
            return ControllerResult.gotoStep("c");
        }
    }

    public static final class VetoStub {
        final AtomicBoolean invoked = new AtomicBoolean();

        @OnStepExit("a")
        public ControllerResult onAExit() {
            invoked.set(true);
            return ControllerResult.fail("not so fast");
        }
    }
}
