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

package online.digitilius.loom.engine.model;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * The step-enter guard records which step {@code @OnStepEnter} already ran for, which is not
 * necessarily the step the frame points at now. Save and load must keep the two apart, otherwise
 * a restored session can skip an enter handler it never ran.
 */
class EnterGuardRoundTripTest {

    @Test
    void restoreKeepsAGuardThatPointsAtAnEarlierStep() {
        ScenarioStack stack = new ScenarioStack();
        ScenarioInstance frame = new ScenarioInstance("demo", "main", Map.of(), null);
        stack.push(frame);
        frame.markEnterExecuted();
        frame.setStepId("second");

        StackSnapshot snapshot = stack.snapshot();
        ScenarioStack restored = new ScenarioStack();
        restored.restore(snapshot);

        assertEquals("second", restored.top().stepId());
        assertEquals("main", restored.top().enterExecutedForStepId());
    }

    @Test
    void restoreKeepsAGuardThatMatchesTheCurrentStep() {
        ScenarioStack stack = new ScenarioStack();
        ScenarioInstance frame = new ScenarioInstance("demo", "main", Map.of(), null);
        stack.push(frame);
        frame.markEnterExecuted();

        ScenarioStack restored = new ScenarioStack();
        restored.restore(stack.snapshot());

        assertEquals("main", restored.top().stepId());
        assertEquals("main", restored.top().enterExecutedForStepId());
    }

    @Test
    void restoreKeepsAnUnsetGuardUnset() {
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("demo", "main", Map.of(), null));

        ScenarioStack restored = new ScenarioStack();
        restored.restore(stack.snapshot());

        assertNull(restored.top().enterExecutedForStepId());
    }

    @Test
    void restoreKeepsEveryFrameGuardInOrder() {
        ScenarioStack stack = new ScenarioStack();
        ScenarioInstance bottom = new ScenarioInstance("demo", "main", Map.of(), null);
        stack.push(bottom);
        bottom.markEnterExecuted();
        bottom.setStepId("waiting");
        ScenarioInstance top = new ScenarioInstance("child", "start", Map.of(), "waiting");
        stack.push(top);
        top.markEnterExecuted();

        ScenarioStack restored = new ScenarioStack();
        restored.restore(stack.snapshot());

        assertEquals("start", restored.top().enterExecutedForStepId());
        assertEquals("main", restored.parentOrNull().enterExecutedForStepId());
        assertEquals("waiting", restored.parentOrNull().stepId());
    }
}
