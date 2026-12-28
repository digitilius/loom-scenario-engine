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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A scenario that never reaches a stable step must fail with a message instead of a {@link StackOverflowError}.
 */
class TransitionDepthTest {

    @Test
    void filledInputStepCycleFailsWithBoundedChain(@TempDir Path tempDir) throws IOException {
        Files.writeString(tempDir.resolve("scenario-loop-input.yaml"), """
                id: loop-input
                start: a
                steps:
                  a:
                    next: b
                    body: []
                    input:
                      type: text
                      target: value.a
                  b:
                    next: a
                    body: []
                    input:
                      type: text
                      target: value.b
                """);
        ScenarioRegistry registry = loadRegistry(tempDir);
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance(
                "loop-input",
                "a",
                Map.of("value.a", "filled", "value.b", "filled"),
                null));

        ScenarioRuntimeException ex = assertThrows(
                ScenarioRuntimeException.class,
                () -> transitionAlgorithm(registry, new ScenarioHandlerRegistry()).bootstrapEnter(stack, null));

        assertTrue(ex.getMessage().contains("Input skip chain"), ex.getMessage());
        assertTrue(ex.getMessage().contains("loop-input"), ex.getMessage());
    }

    @Test
    void mutualGotoBetweenEnterHandlersFailsWithBoundedChain(@TempDir Path tempDir) throws Exception {
        Files.writeString(tempDir.resolve("scenario-ping-pong.yaml"), """
                id: ping-pong
                start: a
                steps:
                  a:
                    body: []
                  b:
                    body: []
                """);
        ScenarioRegistry registry = loadRegistry(tempDir);

        PingPongStub stub = new PingPongStub();
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        handlers.registerStepEnter("ping-pong", "a",
                new ScenarioHandlerMethod(stub, PingPongStub.class.getMethod("onA")));
        handlers.registerStepEnter("ping-pong", "b",
                new ScenarioHandlerMethod(stub, PingPongStub.class.getMethod("onB")));
        handlers.freeze();

        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("ping-pong", "a", Map.of(), null));

        ScenarioRuntimeException ex = assertThrows(
                ScenarioRuntimeException.class,
                () -> transitionAlgorithm(registry, handlers).bootstrapEnter(stack, null));

        assertTrue(ex.getMessage().contains("Transition chain"), ex.getMessage());
        assertTrue(ex.getMessage().contains("ping-pong"), ex.getMessage());
    }

    @Test
    void selfCallingScenarioFailsWithBoundedStack(@TempDir Path tempDir) throws IOException {
        Files.writeString(tempDir.resolve("scenario-self-call.yaml"), """
                id: self-call
                start: main
                steps:
                  main:
                    body: []
                    call:
                      type: scenario
                      id: self-call
                """);
        ScenarioRegistry registry = loadRegistry(tempDir);
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("self-call", "main", Map.of(), null));

        ScenarioRuntimeException ex = assertThrows(
                ScenarioRuntimeException.class,
                () -> transitionAlgorithm(registry, new ScenarioHandlerRegistry()).bootstrapEnter(stack, null));

        assertTrue(ex.getMessage().contains("call depth"), ex.getMessage());
        assertTrue(ex.getMessage().contains("self-call"), ex.getMessage());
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

    private static ScenarioTransitionAlgorithm transitionAlgorithm(ScenarioRegistry registry,
                                                                   ScenarioHandlerRegistry handlers) {
        if (!handlers.isFrozen()) {
            handlers.freeze();
        }
        return new ScenarioTransitionAlgorithm(
                registry,
                new NavigationExecutor(),
                ScenarioControllerDispatcher.forTesting(handlers));
    }

    public static final class PingPongStub {

        @OnStepEnter("a")
        public ControllerResult onA() {
            return ControllerResult.gotoStep("b");
        }

        @OnStepEnter("b")
        public ControllerResult onB() {
            return ControllerResult.gotoStep("a");
        }
    }
}
