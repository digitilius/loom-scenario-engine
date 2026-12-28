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

import online.digitilius.loom.engine.controller.ContextMutation;
import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.context.ContextKey;
import online.digitilius.loom.engine.context.ContextKeyRegistry;
import online.digitilius.loom.engine.context.ContextScope;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContextWriterTest {

    @Test
    void setCreatesUndeclaredKeyInScenario() {
        ScenarioStack stack = stack();
        ContextWriter writer = new ContextWriter();

        writer.apply(stack, ControllerResult.stay().set("task.title", "Milk"));

        assertEquals("Milk", stack.top().scenarioContext().get("task.title"));
        assertFalse(stack.sessionContext().containsKey("task.title"));
    }

    @Test
    void setUpdatesNearestExistingScope() {
        ScenarioStack stack = stack();
        stack.putSession("role", "adult");
        stack.top().putScenario("role", "child");
        ContextWriter writer = new ContextWriter();

        writer.apply(stack, ControllerResult.stay().set("role", "teen"));

        assertEquals("teen", stack.top().scenarioContext().get("role"));
        assertEquals("adult", stack.sessionContext().get("role"));
    }

    @Test
    void setContextKeyUpdatesExistingScenarioNotDeclaredStep() {
        ContextKeyRegistry registry = new ContextKeyRegistry();
        ContextKey<String> tab = ContextKey.step("list.tab", String.class);
        registry.register(tab);
        ScenarioStack stack = stack();
        stack.top().putScenario("list.tab", "open");

        new ContextWriter(registry).apply(stack, ControllerResult.stay().set(tab, "done"));

        assertEquals("done", stack.top().scenarioContext().get("list.tab"));
        assertFalse(stack.top().stepContext().containsKey("list.tab"));
    }

    @Test
    void setStepAndGotoLandOnTargetStep() {
        ScenarioStack stack = stack();
        stack.top().putStep("list.tab", "open");
        ContextWriter writer = new ContextWriter();
        ControllerResult result = ControllerResult.gotoStep("done").set("list.tab", "done-tab");
        List<ContextMutation> resolved = writer.resolve(stack, result);

        writer.applyNonStepResolved(stack, resolved);
        stack.top().setStepId("done");
        stack.top().clearStep();
        writer.applyStepResolved(stack, resolved);

        assertEquals("done", stack.top().stepId());
        assertEquals("done-tab", stack.top().stepContext().get("list.tab"));
        assertFalse(stack.top().scenarioContext().containsKey("list.tab"));
    }

    @Test
    void unsetRemovesNearestKey() {
        ScenarioStack stack = stack();
        stack.top().putScenario("task.title", "Milk");
        new ContextWriter().apply(stack, ControllerResult.stay().unset("task.title"));
        assertFalse(stack.top().scenarioContext().containsKey("task.title"));
    }

    @Test
    void declaredKeyUsesItsScopeWhenAbsent() {
        ContextKeyRegistry registry = new ContextKeyRegistry();
        ContextKey<Integer> page = ContextKey.step("list.page", Integer.class);
        registry.register(page);
        ScenarioStack stack = stack();

        new ContextWriter(registry).apply(stack, ControllerResult.stay().set(page, 2));

        assertEquals(2, stack.top().stepContext().get("list.page"));
    }

    @Test
    @SuppressWarnings("deprecation")
    void withLocalUuidIsSupported() {
        ControllerResult result = ControllerResult.stay().withLocal("task.id", UUID.randomUUID());
        assertEquals(1, result.localPatch().size());
    }

    @Test
    @SuppressWarnings("deprecation")
    void withLocalUnknownPojoFailsOnCall() {
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> ControllerResult.stay().withLocal("task.raw", new BrokenJson()));
        assertTrue(ex.getMessage().contains("task.raw"));
    }

    @Test
    void failedApplyLeavesStackUnchanged() {
        ContextKeyRegistry registry = new ContextKeyRegistry();
        registry.register(ContextKey.scenario("list.page", Integer.class));
        ScenarioStack stack = stack();
        stack.top().putScenario("keep", "yes");
        ControllerResult result = new ControllerResult(
                ControllerResult.Kind.STAY,
                null,
                Map.of(),
                null,
                Map.of(),
                Map.of(),
                null,
                null,
                List.of(
                        ContextMutation.put(ContextScope.SCENARIO, "ok", "1"),
                        ContextMutation.put(ContextScope.SCENARIO, "list.page", "nope")
                ),
                null);

        assertThrows(IllegalArgumentException.class, () -> new ContextWriter(registry).apply(stack, result));
        assertEquals("yes", stack.top().scenarioContext().get("keep"));
        assertFalse(stack.top().scenarioContext().containsKey("ok"));
        assertFalse(stack.top().scenarioContext().containsKey("list.page"));
    }

    @Test
    void unsetOnGotoKeepsResolvedScope() {
        ScenarioStack stack = stack();
        stack.top().putScenario("task.title", "Milk");
        stack.putSession("role", "adult");
        ContextWriter writer = new ContextWriter();
        var resolved = writer.resolve(stack, ControllerResult.gotoStep("done").unset("task.title").unset("role"));
        writer.applyNonStepResolved(stack, resolved);
        assertFalse(stack.top().scenarioContext().containsKey("task.title"));
        assertFalse(stack.sessionContext().containsKey("role"));
    }

    @Test
    void unsetStepDoesNotRemoveSameNameScenarioKey() {
        ScenarioStack stack = stack();
        stack.top().putScenario("tab", "scenario");
        stack.top().putStep("tab", "step");
        ContextWriter writer = new ContextWriter();
        var resolved = writer.resolve(stack, ControllerResult.gotoStep("done").unset("tab"));
        writer.applyNonStepResolved(stack, resolved);
        stack.top().setStepId("done");
        stack.top().clearStep();
        writer.applyStepResolved(stack, resolved);
        assertEquals("scenario", stack.top().scenarioContext().get("tab"));
        assertFalse(stack.top().stepContext().containsKey("tab"));
    }

    @Test
    @SuppressWarnings("deprecation")
    void visibilityLocalPatchGoesToStep() {
        ScenarioStack stack = stack();
        new ContextWriter().apply(stack, ControllerResult.stay().withLocal("__ui.visible.details", true));
        assertEquals(true, stack.top().stepContext().get("__ui.visible.details"));
    }

    static final class BrokenJson {
        public String getX() {
            throw new IllegalStateException("x");
        }
    }

    private static ScenarioStack stack() {
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("demo", "main", Map.of(), null));
        return stack;
    }
}
