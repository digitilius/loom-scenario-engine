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

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ControllerContextTest {

    @Test
    void getAndGetStringDelegateToScenarioContext() {
        ControllerContext context = ScenarioControllerDispatcher.immutableContext(
                "home",
                "main",
                Map.of("global.key", "G"),
                Map.of("local.key", "L"),
                null);

        assertEquals("L", context.get("local.key"));
        assertEquals("G", context.getString("global.key"));
        assertNull(context.get("missing"));
        assertEquals("L", context.get(ContextKey.scenario("local.key", String.class)));
        assertTrue(context.isFilled("local.key"));
        assertFalse(context.isFilled("missing"));
    }

    @Test
    void actionArgumentIsNullForLifecycleContext() {
        ControllerContext context = ScenarioControllerDispatcher.immutableContext(
                "home", "main", Map.of(), Map.of(), null);

        assertNull(context.action());
        assertNull(context.actionArgument());
    }

    @Test
    void actionArgumentReadsInvokePayload() {
        ControllerContext context = ScenarioControllerDispatcher.immutableContext(
                "home",
                "main",
                new ActionInvocation("save", "42"),
                Map.of(),
                Map.of(),
                null);

        assertEquals("42", context.actionArgument());
    }

    @Test
    void navigationFactoriesDelegateToControllerResult() {
        ControllerContext context = ScenarioControllerDispatcher.immutableContext(
                "home", "main", Map.of(), Map.of(), null);

        assertEquals(ControllerResult.Kind.STAY, context.stay().kind());
        assertEquals("next", context.gotoStep("next").target());
        assertEquals("child", context.call("child").toResult().target());
        assertEquals(ControllerResult.Kind.COMPLETE, context.complete().kind());
        assertEquals(Map.of("id", "1"), context.complete(Map.of("id", "1")).completeData());
        assertEquals(ControllerResult.Kind.EXIT, context.exit().kind());
        assertEquals("boom", context.fail("boom").failMessage());
    }
}
