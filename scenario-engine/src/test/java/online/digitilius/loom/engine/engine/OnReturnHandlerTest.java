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

import online.digitilius.loom.engine.adapter.SimpleAdapterContext;
import online.digitilius.loom.engine.annotation.OnReturn;
import online.digitilius.loom.engine.controller.CallBuilder;
import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.controller.ReturnContext;
import online.digitilius.loom.engine.controller.ReturnOutcome;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import online.digitilius.loom.engine.model.Toast;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import online.digitilius.loom.engine.store.InMemoryScenarioStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class OnReturnHandlerTest {

    @Test
    void matchesFromAndStepAndDoesNotAutoWriteData(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = Stage2Support.load(tempDir, Map.of(
                "scenario-parent.yaml", """
                        id: parent
                        start: list
                        steps:
                          list:
                            body: []
                        """,
                "scenario-child.yaml", """
                        id: task-details
                        start: start
                        steps:
                          start:
                            body: []
                        """));
        ReturnProbe probe = new ReturnProbe();
        ScenarioTransitionAlgorithm algorithm = Stage2Support.algorithm(registry, probe, "parent");
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("parent", "list", Map.of(), null));
        algorithm.apply(stack, ControllerResult.call("task-details"), null);
        FrameFeedback feedback = algorithm.applyReturningFeedback(
                stack,
                ControllerResult.complete(Map.of("task.deleted", true)),
                null);

        assertEquals("parent", stack.top().scenarioId());
        assertEquals("task-details", probe.from.get());
        assertEquals(ReturnOutcome.COMPLETED, probe.outcome.get());
        assertFalse(stack.top().scenarioContext().containsKey("task.deleted"));
        assertSame(Toast.Type.SUCCESS, feedback.toast().type());
    }

    @Test
    void stayRerunsStepLoad(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = Stage2Support.load(tempDir, Map.of(
                "scenario-parent.yaml", """
                        id: parent
                        start: list
                        steps:
                          list:
                            load: items
                            body: []
                        """,
                "scenario-child.yaml", """
                        id: child
                        start: start
                        steps:
                          start:
                            body: []
                        """));
        CountingLoader loader = new CountingLoader();
        online.digitilius.loom.engine.load.ScenarioLoadRegistry loads =
                new online.digitilius.loom.engine.load.ScenarioLoadRegistry();
        loads.register(
                "items",
                new online.digitilius.loom.engine.load.ScenarioLoadMethod(
                        loader, CountingLoader.class.getMethod("load",
                                online.digitilius.loom.engine.load.LoaderContext.class)));
        StayProbe probe = new StayProbe();
        ScenarioTransitionAlgorithm algorithm = Stage2Support.algorithm(registry, Map.of("parent", probe));
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("parent", "list", Map.of(), null));
        stack.top().markEnterExecuted();
        stack.push(new ScenarioInstance("child", "start", Map.of(), "list"));
        algorithm.apply(stack, ControllerResult.complete(), null);
        assertEquals(0, loader.calls);
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        store.save("i", stack);
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        handlers.freeze();
        ScenarioEngine engine = new ScenarioEngine(
                registry,
                store,
                algorithm,
                SimpleAdapterContext.of("i"),
                null,
                online.digitilius.loom.engine.input.InputParserRegistry.createDefault(
                        java.time.Clock.systemUTC()),
                online.digitilius.loom.engine.validation.InputValidatorRegistry.createDefault(
                        java.time.Clock.systemUTC()),
                java.util.List.of(),
                ScenarioDiagnostics.noop(),
                loads);
        engine.dispatch(new InputEvent.SystemEvent.Render());
        assertEquals(1, loader.calls);
        assertEquals("parent", stack.top().scenarioId());
        assertEquals("list", stack.top().stepId());
    }

    @Test
    void matchesMostSpecificOnReturn(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = Stage2Support.load(tempDir, Map.of(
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
        SpecificityProbe probe = new SpecificityProbe();
        StarProbe star = new StarProbe();
        ScenarioTransitionAlgorithm algorithm = Stage2Support.algorithm(
                registry, Map.of("parent", probe, "*", star));
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("parent", "list", Map.of(), null));
        stack.push(new ScenarioInstance("child", "start", Map.of(), "list"));
        algorithm.apply(stack, ControllerResult.complete(), null);
        assertEquals("step+from", probe.matched.get());
        assertNull(star.matched.get());
    }

    @Test
    void nullCallBuilderOnReturnUsesDefaultTable(@TempDir Path tempDir) throws Exception {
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
                        start: start
                        steps:
                          start:
                            body: []
                        """));
        ScenarioTransitionAlgorithm algorithm = Stage2Support.algorithm(
                registry, Map.of("parent", new NullCallBuilderOnCompleted()));
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("parent", "points", Map.of(), null));
        stack.push(new ScenarioInstance("child", "start", Map.of(), "points"));
        algorithm.apply(stack, ControllerResult.complete(Map.of("task.points", "5")), null);
        assertEquals(1, stack.size());
        assertEquals("due-date", stack.top().stepId());
        assertEquals("5", stack.top().scenarioContext().get("task.points").toString());
    }

    @Test
    void nullOnReturnUsesDefaultTable(@TempDir Path tempDir) throws Exception {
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
                        start: start
                        steps:
                          start:
                            body: []
                        """));
        ScenarioTransitionAlgorithm algorithm = Stage2Support.algorithm(
                registry, Map.of("parent", new NullOnCompleted()));
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("parent", "points", Map.of(), null));
        stack.push(new ScenarioInstance("child", "start", Map.of(), "points"));
        algorithm.apply(stack, ControllerResult.complete(Map.of("task.points", "5")), null);
        assertEquals(1, stack.size());
        assertEquals("due-date", stack.top().stepId());
        assertEquals("5", stack.top().scenarioContext().get("task.points").toString());
    }

    public static final class ReturnProbe {
        final AtomicReference<String> from = new AtomicReference<>();
        final AtomicReference<ReturnOutcome> outcome = new AtomicReference<>();

        @OnReturn(step = "list", from = "task-details")
        public ControllerResult onReturn(ReturnContext ctx) {
            from.set(ctx.from());
            outcome.set(ctx.outcome());
            return ctx.stay().withToast(Toast.success("task.deleted"));
        }
    }

    public static final class StayProbe {
        @OnReturn
        public ControllerResult onReturn(ReturnContext ctx) {
            return ctx.stay();
        }
    }

    public static final class CountingLoader {
        private int calls;

        public Map<String, Object> load(online.digitilius.loom.engine.load.LoaderContext context) {
            calls++;
            return Map.of("loaded", calls);
        }
    }

    public static final class SpecificityProbe {
        final AtomicReference<String> matched = new AtomicReference<>();

        @OnReturn(step = "list", from = "child")
        public ControllerResult stepAndFrom(ReturnContext ctx) {
            matched.set("step+from");
            return ctx.stay();
        }

        @OnReturn(from = "child")
        public ControllerResult fromOnly(ReturnContext ctx) {
            matched.set("from");
            return ctx.stay();
        }

        @OnReturn(step = "list")
        public ControllerResult stepOnly(ReturnContext ctx) {
            matched.set("step");
            return ctx.stay();
        }

        @OnReturn
        public ControllerResult neither(ReturnContext ctx) {
            matched.set("neither");
            return ctx.stay();
        }
    }

    public static final class NullOnCompleted {
        @OnReturn(step = "points", from = "child")
        public ControllerResult onReturn(ReturnContext ctx) {
            if (ctx.outcome() == ReturnOutcome.EXITED) {
                return ctx.gotoStep("title");
            }
            return null;
        }
    }

    public static final class NullCallBuilderOnCompleted {
        @OnReturn(step = "points", from = "child")
        public CallBuilder onReturn(ReturnContext ctx) {
            return null;
        }
    }

    public static final class StarProbe {
        final AtomicReference<String> matched = new AtomicReference<>();

        @OnReturn
        public ControllerResult any(ReturnContext ctx) {
            matched.set("star");
            return ctx.stay();
        }
    }
}
