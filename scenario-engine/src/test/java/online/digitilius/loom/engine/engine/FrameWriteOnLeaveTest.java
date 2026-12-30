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
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Spec §14.4: {@code complete} and {@code exit} discard the current frame, so
 * {@code step} and {@code scenario} writes on those results are a runtime error.
 * Session writes stay allowed.
 */
class FrameWriteOnLeaveTest {

    private static final String DEMO = """
            id: demo
            start: a
            steps:
              a:
                body: []
            """;

    private static final String PATCH_MESSAGE =
            "Patch on a frame that is being removed at scenario demo step a; use complete(data) or setSession";

    @Test
    void completeWithStepWriteThrows(@TempDir Path tempDir) throws Exception {
        ScenarioStack stack = childFrame();
        ScenarioRuntimeException ex = assertThrows(
                ScenarioRuntimeException.class,
                () -> algorithm(tempDir).apply(stack, ControllerResult.complete().setStep("list.tab", "open"), null));
        assertEquals(PATCH_MESSAGE, ex.getMessage());
        assertUnchangedChild(stack);
        assertFalse(stack.top().stepContext().containsKey("list.tab"));
    }

    @Test
    void exitWithScenarioWriteThrows(@TempDir Path tempDir) throws Exception {
        ScenarioStack stack = childFrame();
        ScenarioRuntimeException ex = assertThrows(
                ScenarioRuntimeException.class,
                () -> algorithm(tempDir).apply(stack, ControllerResult.exit().setScenario("task.title", "x"), null));
        assertEquals(PATCH_MESSAGE, ex.getMessage());
        assertUnchangedChild(stack);
        assertFalse(stack.top().scenarioContext().containsKey("task.title"));
    }

    @Test
    void exitWithStepWriteThrows(@TempDir Path tempDir) throws Exception {
        ScenarioStack stack = childFrame();
        ScenarioRuntimeException ex = assertThrows(
                ScenarioRuntimeException.class,
                () -> algorithm(tempDir).apply(stack, ControllerResult.exit().setStep("list.tab", "open"), null));
        assertEquals(PATCH_MESSAGE, ex.getMessage());
        assertUnchangedChild(stack);
    }

    @Test
    void completeSetThatResolvesToScenarioThrows(@TempDir Path tempDir) throws Exception {
        ScenarioStack stack = childFrame();
        ScenarioRuntimeException ex = assertThrows(
                ScenarioRuntimeException.class,
                () -> algorithm(tempDir).apply(stack, ControllerResult.complete().set("task.title", "x"), null));
        assertEquals(PATCH_MESSAGE, ex.getMessage());
        assertUnchangedChild(stack);
    }

    @Test
    void rootCompleteWithScenarioWriteThrows(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = Stage2Support.load(tempDir, Map.of("scenario-demo.yaml", DEMO));
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("demo", "a", Map.of(), null));

        ScenarioRuntimeException ex = assertThrows(
                ScenarioRuntimeException.class,
                () -> Stage2Support.algorithm(registry, Map.of())
                        .apply(stack, ControllerResult.complete().setScenario("task.title", "x"), null));
        assertEquals(PATCH_MESSAGE, ex.getMessage());
        assertEquals("demo", stack.top().scenarioId());
        assertEquals("a", stack.top().stepId());
        assertFalse(stack.top().scenarioContext().containsKey("task.title"));
    }

    @Test
    void completeWithDataAndScenarioWriteThrows(@TempDir Path tempDir) throws Exception {
        ScenarioStack stack = childFrame();
        ScenarioRuntimeException ex = assertThrows(
                ScenarioRuntimeException.class,
                () -> algorithm(tempDir).apply(
                        stack,
                        ControllerResult.complete(Map.of("task.deleted", true)).setScenario("scratch", "x"),
                        null));
        assertEquals(PATCH_MESSAGE, ex.getMessage());
        assertUnchangedChild(stack);
        assertFalse(stack.parentOrNull().scenarioContext().containsKey("task.deleted"));
    }

    @Test
    void illegalFrameWriteDoesNotRunTheExitHook(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = Stage2Support.load(tempDir, Map.of("scenario-demo.yaml", DEMO));
        ExitFlag exit = new ExitFlag();
        ScenarioStack stack = childFrame();

        assertThrows(
                ScenarioRuntimeException.class,
                () -> Stage2Support.algorithm(registry, exit, "demo")
                        .apply(stack, ControllerResult.complete().setStep("list.tab", "open"), null));
        assertFalse(exit.invoked.get());
        assertUnchangedChild(stack);
    }

    @Test
    void completeSessionWriteStillApplies(@TempDir Path tempDir) throws Exception {
        ScenarioStack stack = childFrame();
        algorithm(tempDir).apply(stack, ControllerResult.complete().setSession("role", "adult"), null);

        assertEquals("home", stack.top().scenarioId());
        assertEquals("adult", stack.sessionContext().get("role"));
    }

    @Test
    void exitSessionWriteStillApplies(@TempDir Path tempDir) throws Exception {
        ScenarioStack stack = childFrame();
        algorithm(tempDir).apply(stack, ControllerResult.exit().setSession("role", "adult"), null);

        assertEquals("home", stack.top().scenarioId());
        assertEquals("adult", stack.sessionContext().get("role"));
    }

    @Test
    void completeSetThatResolvesToSessionStillApplies(@TempDir Path tempDir) throws Exception {
        ScenarioStack stack = childFrame();
        stack.putSession("role", "guest");
        algorithm(tempDir).apply(stack, ControllerResult.complete().set("role", "adult"), null);

        assertEquals("home", stack.top().scenarioId());
        assertEquals("adult", stack.sessionContext().get("role"));
    }

    @Test
    void completeDataStillMergesIntoTheParent(@TempDir Path tempDir) throws Exception {
        ScenarioStack stack = childFrame();
        algorithm(tempDir).apply(stack, ControllerResult.complete(Map.of("task.deleted", true)), null);

        assertEquals("home", stack.top().scenarioId());
        assertEquals(true, stack.top().scenarioContext().get("task.deleted"));
    }

    private static ScenarioTransitionAlgorithm algorithm(Path tempDir) throws Exception {
        ScenarioRegistry registry = Stage2Support.load(tempDir, Map.of("scenario-demo.yaml", DEMO));
        return Stage2Support.algorithm(registry, Map.of());
    }

    private static ScenarioStack childFrame() {
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("home", "main", Map.of(), null));
        stack.push(new ScenarioInstance("demo", "a", Map.of(), "main"));
        return stack;
    }

    private static void assertUnchangedChild(ScenarioStack stack) {
        assertEquals("demo", stack.top().scenarioId());
        assertEquals("a", stack.top().stepId());
        assertEquals("home", stack.parentOrNull().scenarioId());
    }

    public static final class ExitFlag {
        final AtomicBoolean invoked = new AtomicBoolean();

        @OnStepExit("a")
        public ControllerResult onExit() {
            invoked.set(true);
            return ControllerResult.stay();
        }
    }
}
