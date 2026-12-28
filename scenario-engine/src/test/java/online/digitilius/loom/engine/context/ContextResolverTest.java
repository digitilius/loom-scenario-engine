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

package online.digitilius.loom.engine.context;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContextResolverTest {

    @Test
    void readsNearestScopeIncludingBlankOverlay() {
        Map<String, Object> overlay = new HashMap<>();
        overlay.put("task.title", "");
        Map<String, Object> step = Map.of("task.title", "step");
        Map<String, Object> scenario = Map.of("task.title", "scenario");
        Map<String, Object> session = Map.of("task.title", "session");

        assertEquals("", ContextResolver.get(overlay, step, scenario, session, "task.title"));
        assertFalse(ContextResolver.isFilled(overlay, step, scenario, session, "task.title"));
    }

    @Test
    void emptyStepHidesFilledScenario() {
        Map<String, Object> step = Map.of("task.title", "");
        Map<String, Object> scenario = Map.of("task.title", "Buy milk");

        assertEquals("", ContextResolver.get(step, scenario, Map.of(), "task.title"));
        assertFalse(ContextResolver.isFilled(step, scenario, Map.of(), "task.title"));
        assertTrue(ContextResolver.isFilled(Map.of(), scenario, Map.of(), "task.title"));
    }
}
