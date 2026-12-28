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

import online.digitilius.loom.engine.context.ContextKey;
import online.digitilius.loom.engine.model.ActionInvocation;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReturnContextTest {

    @Test
    void nullDataIsAnEmptyCopyAndDelegatesToTheCallingFrame() {
        ControllerContext calling = ScenarioControllerDispatcher.immutableContext(
                "cart",
                "review",
                new ActionInvocation("go-checkout", null),
                Map.of("user.id", "u1"),
                Map.of("task.title", "Milk"),
                null);
        ReturnContext context = new ReturnContext(calling, "checkout", ReturnOutcome.COMPLETED, null);

        assertEquals("checkout", context.from());
        assertEquals(ReturnOutcome.COMPLETED, context.outcome());
        assertTrue(context.data().isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> context.data().put("id", "1"));
        assertEquals("cart", context.scenarioId());
        assertEquals("review", context.stepId());
        assertEquals("go-checkout", context.action().name());
        assertNull(context.action().argument());
        assertSame(calling.scenarioContext(), context.scenarioContext());
        assertNull(context.adapterContext());
        assertEquals("Milk", context.get("task.title"));
        assertEquals("u1", context.get(ContextKey.session("user.id", String.class)));
        assertTrue(context.isFilled("task.title"));
        assertEquals("Milk", context.getString("task.title"));
        assertEquals(ControllerResult.Kind.STAY, context.stay().kind());
        assertEquals("pay", context.gotoStep("pay").target());
        assertEquals("child", context.call("child").toResult().target());
        assertEquals(ControllerResult.Kind.COMPLETE, context.complete().kind());
        assertEquals(Map.of("id", "1"), context.complete(Map.of("id", "1")).completeData());
        assertEquals(ControllerResult.Kind.EXIT, context.exit().kind());
        assertEquals("nope", context.fail("nope").failMessage());
    }

    @Test
    void dataIsCopied() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("order.id", "9");
        ControllerContext calling = ScenarioControllerDispatcher.immutableContext(
                "cart", "review", Map.of(), Map.of(), null);
        ReturnContext context = new ReturnContext(calling, "checkout", ReturnOutcome.EXITED, data);

        data.put("order.id", "changed");

        assertEquals(ReturnOutcome.EXITED, context.outcome());
        assertEquals("9", context.data().get("order.id"));
        assertThrows(UnsupportedOperationException.class, () -> context.data().put("order.id", "8"));
    }
}
