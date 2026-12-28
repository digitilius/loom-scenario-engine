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

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContextHelperTest {

    @Test
    void isFilledIsTrueForABlankTarget() {
        assertTrue(ContextHelper.isFilled(Map.of(), Map.of(), " "));
        assertTrue(ContextHelper.isFilled(Map.of(), Map.of(), null));
    }

    @Test
    void isFilledPrefersANonBlankLocalValue() {
        Map<String, Object> global = Map.of("task.title", "old");
        Map<String, Object> local = Map.of("task.title", "new");

        assertTrue(ContextHelper.isFilled(global, local, "task.title"));
        assertFalse(ContextHelper.isFilled(global, Map.of("task.title", "  "), "other"));
        assertTrue(ContextHelper.isFilled(global, Map.of(), "task.title"));
        assertFalse(ContextHelper.isFilled(Map.of("task.title", "  "), Map.of(), "task.title"));
        assertFalse(ContextHelper.isFilled(global, Map.of("task.title", ""), "task.title"));
    }

    @Test
    void effectiveValuesLetsLocalEntriesShadowGlobalIncludingBlank() {
        Map<String, Object> global = new HashMap<>();
        global.put("task.title", "old");
        global.put("task.note", "keep");
        Map<String, Object> local = new HashMap<>();
        local.put("task.title", "new");
        local.put("task.note", "  ");

        Map<String, Object> merged = ContextHelper.effectiveValues(global, local);

        assertEquals("new", merged.get("task.title"));
        assertEquals("  ", merged.get("task.note"));
    }

    @Test
    void resolveObjectReadsLocalFirstIncludingExplicitNull() {
        Map<String, Object> global = new HashMap<>();
        global.put("task.assignee", "g");
        Map<String, Object> local = new HashMap<>();
        local.put("task.assignee", null);

        assertNull(ContextHelper.resolveObject(global, local, "task.assignee"));
        assertEquals("g", ContextHelper.resolveObject(global, Map.of(), "task.assignee"));
        assertEquals("", ContextHelper.resolveValue(global, local, "task.assignee"));
    }
}
