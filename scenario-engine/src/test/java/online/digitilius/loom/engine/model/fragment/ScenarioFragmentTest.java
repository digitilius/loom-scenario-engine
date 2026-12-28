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

package online.digitilius.loom.engine.model.fragment;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ScenarioFragmentTest {

    @Test
    void mutatingTheSourceRowAfterConstructionDoesNotChangeTheFragment() {
        Map<String, Object> nested = new HashMap<>();
        nested.put("text", "hello");
        Map<String, Object> row = new HashMap<>();
        row.put("message", nested);
        row.put("optional", null);
        List<Map<String, Object>> body = new ArrayList<>();
        body.add(row);

        ScenarioFragment fragment = new ScenarioFragment("quote", Set.of(), body, List.of());
        row.put("message", "mutated");
        nested.put("text", "changed");
        body.add(Map.of("extra", "row"));

        Map<String, Object> stored = fragment.bodyRowsRaw().get(0);
        assertEquals("hello", ((Map<?, ?>) stored.get("message")).get("text"));
        assertNull(stored.get("optional"));
        assertEquals(1, fragment.bodyRowsRaw().size());
        assertThrows(UnsupportedOperationException.class, () -> stored.put("x", "y"));
        assertThrows(UnsupportedOperationException.class, () -> fragment.bodyRowsRaw().add(Map.of()));
    }
}
