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

import online.digitilius.loom.engine.annotation.OnStepExit;
import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.controller.ScenarioControllerDispatcher;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import online.digitilius.loom.engine.model.action.CancelAction;
import online.digitilius.loom.engine.model.action.ExitAction;
import online.digitilius.loom.engine.parse.ScenarioDirectoryLoader;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerMethod;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Leaving the last frame is one operation, so {@code @OnStepExit} and its side effects must run
 * once. The root paths used to exit the step and then delegate to cancel, which exited it again.
 */
class RootStepExitOnceTest {

    @Test
    void rootCompleteExitsTheStepOnce(@TempDir Path tempDir) throws Exception {
        ExitCountingController controller = new ExitCountingController();
        ScenarioRegistry registry = loadRegistry(tempDir);
        ScenarioStack stack = rootFrame();

        transitionAlgorithm(registry, controller)
                .apply(stack, ControllerResult.complete(), null);

        assertEquals(1, controller.exits);
        assertEquals("home", stack.top().scenarioId());
        assertEquals("main", stack.top().stepId());
    }

    @Test
    void rootExitWithoutDismissExitsTheStepOnce(@TempDir Path tempDir) throws Exception {
        ExitCountingController controller = new ExitCountingController();
        ScenarioRegistry registry = loadRegistry(tempDir);
        ScenarioStack stack = rootFrame();

        transitionAlgorithm(registry, controller)
                .transition(stack, new ExitAction(), stubAdapter());

        assertEquals(1, controller.exits);
        assertEquals("home", stack.top().scenarioId());
    }

    @Test
    void cancelExitsTheStepOnce(@TempDir Path tempDir) throws Exception {
        ExitCountingController controller = new ExitCountingController();
        ScenarioRegistry registry = loadRegistry(tempDir);
        ScenarioStack stack = rootFrame();

        transitionAlgorithm(registry, controller)
                .transition(stack, new CancelAction(), null);

        assertEquals(1, controller.exits);
        assertEquals("home", stack.top().scenarioId());
    }

    @Test
    void failingExitKeepsTheUserOnTheRootStep(@TempDir Path tempDir) throws Exception {
        ExitCountingController controller = new ExitCountingController();
        controller.veto = true;
        ScenarioRegistry registry = loadRegistry(tempDir);
        ScenarioStack stack = rootFrame();

        FrameFeedback feedback = transitionAlgorithm(registry, controller)
                .applyReturningFeedback(stack, ControllerResult.complete(), null);

        assertEquals(1, controller.exits);
        assertEquals("demo", stack.top().scenarioId());
        assertEquals("a", stack.top().stepId());
        assertEquals("not now", feedback.toast().message().text());
        assertFalse(stack.sessionContext().containsKey("error.message"));
    }

    private static ScenarioStack rootFrame() {
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("demo", "a", new HashMap<>(), null));
        return stack;
    }

    private static ScenarioRegistry loadRegistry(Path tempDir) throws IOException {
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
        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, tempDir);
        registry.freeze();
        return registry;
    }

    private static ScenarioTransitionAlgorithm transitionAlgorithm(ScenarioRegistry registry,
                                                                   ExitCountingController controller)
            throws NoSuchMethodException {
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        handlers.registerStepExit("demo", "a", new ScenarioHandlerMethod(
                controller, ExitCountingController.class.getMethod("onExit")));
        handlers.freeze();
        return new ScenarioTransitionAlgorithm(
                registry,
                new NavigationExecutor(),
                ScenarioControllerDispatcher.forTesting(handlers));
    }

    private static ScenarioAdapterContext stubAdapter() {
        return new ScenarioAdapterContext() {
            @Override
            public online.digitilius.loom.engine.i18n.ScenarioRenderContext renderContext() {
                return null;
            }

            @Override
            public ScenarioRuntimeContext runtimeContext() {
                return () -> "user-1";
            }
        };
    }

    public static final class ExitCountingController {

        int exits;
        boolean veto;

        @OnStepExit("a")
        public ControllerResult onExit() {
            exits++;
            return veto ? ControllerResult.fail("not now") : ControllerResult.stay();
        }
    }
}
