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
import online.digitilius.loom.engine.annotation.OnStepExit;
import online.digitilius.loom.engine.controller.ControllerContext;
import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.controller.ScenarioControllerDispatcher;
import online.digitilius.loom.engine.input.InputParserRegistry;
import online.digitilius.loom.engine.load.LoaderContext;
import online.digitilius.loom.engine.load.ScenarioLoadMethod;
import online.digitilius.loom.engine.load.ScenarioLoadRegistry;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.store.InMemoryScenarioStore;
import online.digitilius.loom.engine.validation.InputValidatorRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OnReturnResumeVetoTest {

    private static final Clock CLOCK = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);

    @Test
    void vetoOnResumeGotoLoadsOnRender(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = parentWithLoad(tempDir);
        CountingLoader loader = registerLoader();
        ScenarioStack stack = parentChildStack();

        transition(registry).apply(stack, ControllerResult.complete(), null);

        assertEquals(1, stack.size());
        assertEquals("points", stack.top().stepId());
        assertEquals(0, loader.calls);
        render(registry, loader.loads, stack);
        assertEquals(1, loader.calls);
    }

    @Test
    void ordinaryGotoVetoDoesNotLoadUntilRender(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = parentWithLoad(tempDir);
        CountingLoader loader = registerLoader();
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("parent", "points", Map.of(), null));
        stack.top().markEnterExecuted();

        transition(registry).apply(stack, ControllerResult.gotoStep("due-date"), null);

        assertEquals("points", stack.top().stepId());
        assertEquals(0, loader.calls);
        render(registry, loader.loads, stack);
        assertEquals(1, loader.calls);
    }

    @Test
    void vetoOnResumeExitLoadsOnRender(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = parentWithLoad(tempDir);
        CountingLoader loader = registerLoader();
        ScenarioStack stack = parentChildStack();

        transition(registry).apply(stack, ControllerResult.exit(), null);

        assertEquals(1, stack.size());
        assertEquals("points", stack.top().stepId());
        assertEquals(0, loader.calls);
        render(registry, loader.loads, stack);
        assertEquals(1, loader.calls);
    }

    private static ScenarioStack parentChildStack() {
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("parent", "points", Map.of(), null));
        stack.top().markEnterExecuted();
        stack.push(new ScenarioInstance("child", "select", Map.of(), "points"));
        return stack;
    }

    private static ScenarioRegistry parentWithLoad(Path tempDir) throws Exception {
        return Stage2Support.load(tempDir, Map.of(
                "scenario-parent.yaml", """
                        id: parent
                        start: points
                        steps:
                          points:
                            next: due-date
                            load: items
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
    }

    private static ScenarioTransitionAlgorithm transition(ScenarioRegistry registry) {
        return Stage2Support.algorithm(registry, Map.of("parent", new VetoExit()));
    }

    private static void render(ScenarioRegistry registry, ScenarioLoadRegistry loads, ScenarioStack stack) {
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        store.save("i", stack);
        ScenarioEngine engine = new ScenarioEngine(
                registry,
                store,
                transition(registry),
                SimpleAdapterContext.of("i"),
                null,
                InputParserRegistry.createDefault(CLOCK),
                InputValidatorRegistry.createDefault(CLOCK),
                List.of(),
                ScenarioDiagnostics.noop(),
                loads);
        engine.dispatch(new InputEvent.SystemEvent.Render());
    }

    private static CountingLoader registerLoader() throws Exception {
        CountingLoader loader = new CountingLoader();
        loader.loads = new ScenarioLoadRegistry();
        loader.loads.register(
                "items",
                new ScenarioLoadMethod(loader, CountingLoader.class.getMethod("load", LoaderContext.class)));
        return loader;
    }

    public static final class VetoExit {
        @OnStepExit("points")
        public ControllerResult onExit(ControllerContext context) {
            return ControllerResult.fail("stay");
        }
    }

    public static final class CountingLoader {
        int calls;
        ScenarioLoadRegistry loads;

        public Map<String, Object> load(LoaderContext context) {
            calls++;
            return Map.of("n", calls);
        }
    }
}