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

package online.digitilius.loom.engine.controller;

import online.digitilius.loom.engine.context.ContextScope;
import online.digitilius.loom.engine.annotation.Action;
import online.digitilius.loom.engine.annotation.OnStepEnter;
import online.digitilius.loom.engine.bootstrap.ScenarioHandlerIndexBuilder;
import online.digitilius.loom.engine.context.ScenarioContext;
import online.digitilius.loom.engine.model.ActionInvocation;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScenarioControllerDispatcherTest {

    @Test
    void invokesFlexibleSignaturesAndTreatsVoidAsStay() {
        SampleController controller = new SampleController();
        ScenarioHandlerRegistry registry = new ScenarioHandlerRegistry();
        ScenarioHandlerIndexBuilder.build(registry, Map.of("home", controller));
        ScenarioControllerDispatcher dispatcher = ScenarioControllerDispatcher.forTesting(registry);

        ControllerResult enter = dispatcher.onStepEnter(ScenarioControllerDispatcher.immutableContext(
                "home", "main", Map.of(), Map.of(), null));
        assertEquals(ControllerResult.Kind.STAY, enter.kind());
        assertEquals(Map.of(), enter.localPatch());

        ControllerResult save = dispatcher.onAction(
                new ActionInvocation("save", "99"),
                ScenarioControllerDispatcher.immutableContext(
                        "home",
                        "main",
                        new ActionInvocation("save", "99"),
                        Map.of(),
                        Map.of("task.title", "Note"),
                        null));

        assertEquals(ControllerResult.Kind.COMPLETE, save.kind());
        assertEquals(Map.of("task.id", "99", "task.title", "Note"), save.completeData());
        assertEquals(1, save.mutations().size());
        assertEquals("saved", save.mutations().get(0).key());
        assertEquals(true, save.mutations().get(0).value());
        assertEquals(ContextScope.SCENARIO, save.mutations().get(0).scope());
    }

    @Test
    void handlerExceptionBecomesFailWithCauseAndMethodName() {
        ScenarioHandlerRegistry registry = new ScenarioHandlerRegistry();
        ScenarioHandlerIndexBuilder.build(registry, Map.of("home", new ThrowingController()));
        ScenarioControllerDispatcher dispatcher = ScenarioControllerDispatcher.forTesting(registry);

        ControllerResult result = dispatcher.onAction(
                new ActionInvocation("explode", null),
                ScenarioControllerDispatcher.immutableContext(
                        "home", "main", new ActionInvocation("explode", null), Map.of(), Map.of(), null));

        assertEquals(ControllerResult.Kind.FAIL, result.kind());
        assertTrue(result.failMessage().contains("boom"), result.failMessage());
        assertTrue(result.failMessage().contains("explode"), result.failMessage());
        assertNotNull(result.failCause());
        assertEquals("boom", result.failCause().getMessage());
    }

    @Test
    void handlerErrorIsRethrown() {
        ScenarioHandlerRegistry registry = new ScenarioHandlerRegistry();
        ScenarioHandlerIndexBuilder.build(registry, Map.of("home", new ThrowingController()));
        ScenarioControllerDispatcher dispatcher = ScenarioControllerDispatcher.forTesting(registry);

        StackOverflowError error = assertThrows(StackOverflowError.class, () -> dispatcher.onAction(
                new ActionInvocation("overflow", null),
                ScenarioControllerDispatcher.immutableContext(
                        "home", "main", new ActionInvocation("overflow", null), Map.of(), Map.of(), null)));

        assertEquals("too deep", error.getMessage());
    }

    static final class ThrowingController {
        @Action("explode")
        ControllerResult explode() {
            throw new IllegalStateException("boom");
        }

        @Action("overflow")
        ControllerResult overflow() {
            throw new StackOverflowError("too deep");
        }
    }

    static final class SampleController {
        @OnStepEnter("main")
        void enter() {
        }

        @Action("save")
        ControllerResult save(ActionInvocation action, ScenarioContext ctx) {
            return ControllerResult.complete(Map.of(
                            "task.id", action.argument(),
                            "task.title", ctx.getString("task.title")))
                    .setScenario("saved", true);
        }
    }
}
