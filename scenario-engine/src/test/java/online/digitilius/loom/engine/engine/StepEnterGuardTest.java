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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

class StepEnterGuardTest {

    @Test
    void enterHandlerGoingToItsOwnStepRunsOnce(@TempDir Path tempDir) throws Exception {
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

        SelfGotoStub stub = new SelfGotoStub();
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        handlers.registerStepEnter("demo", "a",
                new ScenarioHandlerMethod(stub, SelfGotoStub.class.getMethod("onAEnter")));
        handlers.freeze();

        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("demo", "a", Map.of(), null));
        ScenarioTransitionAlgorithm algorithm = new ScenarioTransitionAlgorithm(
                registry,
                new NavigationExecutor(),
                ScenarioControllerDispatcher.forTesting(handlers));

        algorithm.bootstrapEnter(stack, null);
        algorithm.bootstrapEnter(stack, null);

        assertEquals("a", stack.top().stepId());
        assertEquals(1, stub.invocations.get(), "goto to the current step must still arm the enter guard");
    }

    public static final class SelfGotoStub {
        final AtomicInteger invocations = new AtomicInteger();

        @OnStepEnter("a")
        public ControllerResult onAEnter() {
            invocations.incrementAndGet();
            return ControllerResult.gotoStep("a");
        }
    }
}
