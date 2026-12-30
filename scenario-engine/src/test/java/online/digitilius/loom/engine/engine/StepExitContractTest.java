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
import online.digitilius.loom.engine.controller.ControllerContext;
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

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Documents DSL v1.1 contract: {@code @OnStepExit} may patch context, but navigation kinds are ignored.
 */
class StepExitContractTest {

    @Test
    void exitGotoIsIgnored_patchesApply_applyNavigationWins(@TempDir Path tempDir) throws Exception {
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
                    next: b
                    body: []
                  b:
                    body: []
                """);
        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, tempDir);
        registry.freeze();

        ExitStub stub = new ExitStub();
        Method exitMethod = ExitStub.class.getMethod("onAExit", ControllerContext.class);
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        handlers.registerStepExit("demo", "a", new ScenarioHandlerMethod(stub, exitMethod));
        handlers.freeze();

        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("demo", "a", Map.of(), null));

        new ScenarioTransitionAlgorithm(
                registry,
                new NavigationExecutor(),
                ScenarioControllerDispatcher.forTesting(handlers))
                .apply(stack, ControllerResult.gotoStep("b"), null);

        assertTrue(stub.invoked.get(), "exit handler should run");
        assertEquals("b", stack.top().stepId(), "step follows apply() target, not exit goto");
        assertEquals("from-exit", stack.top().context().get("marker"), "exit local patch must apply");
    }

    @Test
    void exitFailKeepsStepAndReportsMessage(@TempDir Path tempDir) throws Exception {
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
                    next: b
                    body: []
                  b:
                    body: []
                """);
        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, tempDir);
        registry.freeze();

        FailingExitStub stub = new FailingExitStub();
        Method exitMethod = FailingExitStub.class.getMethod("onAExit");
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        handlers.registerStepExit("demo", "a", new ScenarioHandlerMethod(stub, exitMethod));
        handlers.freeze();

        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("demo", "a", Map.of(), null));

        FrameFeedback feedback = new ScenarioTransitionAlgorithm(
                registry,
                new NavigationExecutor(),
                ScenarioControllerDispatcher.forTesting(handlers))
                .applyReturningFeedback(stack, ControllerResult.gotoStep("b"), null);

        assertTrue(stub.invoked.get(), "exit handler should run");
        assertEquals("a", stack.top().stepId(), "fail() from @OnStepExit must veto the transition");
        assertEquals("not so fast", feedback.toast().message().text());
        assertFalse(stack.sessionContext().containsKey("error.message"));
    }

    public static final class ExitStub {
        final AtomicBoolean invoked = new AtomicBoolean();

        @OnStepExit("a")
        public ControllerResult onAExit(ControllerContext context) {
            invoked.set(true);
            return ControllerResult.gotoStep("elsewhere").setScenario(Map.of("marker", "from-exit"));
        }
    }

    public static final class FailingExitStub {
        final AtomicBoolean invoked = new AtomicBoolean();

        @OnStepExit("a")
        public ControllerResult onAExit() {
            invoked.set(true);
            return ControllerResult.fail("not so fast");
        }
    }
}
