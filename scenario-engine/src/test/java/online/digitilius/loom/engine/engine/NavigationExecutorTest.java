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

import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NavigationExecutorTest {

    private final NavigationExecutor executor = new NavigationExecutor();

    @Test
    void gotoStepReplacesTheCurrentStepId() {
        ScenarioStack stack = stackWith("home", "main");

        executor.gotoStep(stack, "next");

        assertEquals("next", stack.top().stepId());
    }

    @Test
    void callPushesAChildFrameWithCopiedContext() {
        ScenarioStack stack = stackWith("home", "main");
        Map<String, Object> initial = new HashMap<>();
        initial.put("task.id", "t-1");

        executor.call(stack, "child", "start", "main", initial, true);
        initial.put("task.id", "mutated");

        assertEquals(2, stack.size());
        assertEquals("child", stack.top().scenarioId());
        assertEquals("start", stack.top().stepId());
        assertEquals("t-1", stack.top().context().get("task.id"));
        assertTrue(stack.top().headerInherit());
    }

    @Test
    void exitFromTheRootIsANoOp() {
        ScenarioStack stack = stackWith("home", "main");

        executor.exit(stack);

        assertEquals(1, stack.size());
        assertEquals("main", stack.top().stepId());
    }

    @Test
    void exitRestoresTheParentToTheCallStep() {
        ScenarioStack stack = stackWith("home", "pick");
        executor.call(stack, "child", "start", "pick");

        executor.exit(stack);

        assertEquals(1, stack.size());
        assertEquals("pick", stack.top().stepId());
    }

    @Test
    void completeMatchesExitWhenLeavingAChild() {
        ScenarioStack stack = stackWith("home", "pick");
        executor.call(stack, "child", "start", "pick");

        executor.complete(stack);

        assertEquals(1, stack.size());
        assertEquals("pick", stack.top().stepId());
    }

    @Test
    void goHomeClearsFramesAndOpensTheHomeScenario() {
        ScenarioStack stack = stackWith("home", "pick");
        stack.putGlobal("session.user", "u-1");
        executor.call(stack, "child", "start", "pick");

        executor.goHome(stack, "home", "main");

        assertEquals(1, stack.size());
        assertEquals("home", stack.top().scenarioId());
        assertEquals("main", stack.top().stepId());
        assertTrue(stack.top().context().isEmpty());
        assertEquals("u-1", stack.globalContext().get("session.user"));
    }

    private static ScenarioStack stackWith(String scenarioId, String stepId) {
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance(scenarioId, stepId, new HashMap<>(), null));
        return stack;
    }
}
