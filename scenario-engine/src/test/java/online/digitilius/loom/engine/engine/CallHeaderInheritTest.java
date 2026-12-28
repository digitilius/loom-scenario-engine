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

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CallHeaderInheritTest {

    @Test
    void callDoesNotCopyParentWhenHeaderInheritEnabled() {
        NavigationExecutor navigationExecutor = new NavigationExecutor();
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("parent", "points", Map.of("task.title", "work"), null));

        navigationExecutor.call(
                stack,
                "child",
                "select",
                "points",
                Map.of(),
                true);

        assertEquals(2, stack.size());
        ScenarioInstance child = stack.top();
        assertEquals("child", child.scenarioId());
        assertTrue(child.headerInherit());
        assertTrue(child.context().isEmpty());
    }
}
