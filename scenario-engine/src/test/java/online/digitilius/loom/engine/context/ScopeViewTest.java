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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScopeViewTest {

    @Test
    void nullMapIsAnEmptyReadOnlyView() {
        ScopeView view = new ScopeView(null);

        assertNull(view.get("task.title"));
        assertFalse(view.contains("task.title"));
        assertTrue(view.asMap().isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> view.asMap().put("task.title", "x"));
    }

    @Test
    void viewStaysLiveAndRejectsWrites() {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("task.title", "Buy milk");
        ScopeView view = new ScopeView(values);

        values.put("task.title", "Changed");

        assertEquals("Changed", view.get("task.title"));
        assertTrue(view.contains("task.title"));
        assertEquals("Changed", view.asMap().get("task.title"));
        assertThrows(UnsupportedOperationException.class, () -> view.asMap().put("other", 1));
    }

    @Test
    void getWrapsNestedCollectionsReadOnly() {
        List<String> items = new ArrayList<>(List.of("a"));
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("items", items);
        ScopeView view = new ScopeView(values);

        @SuppressWarnings("unchecked")
        List<String> read = (List<String>) view.get("items");
        assertThrows(UnsupportedOperationException.class, () -> read.add("b"));

        items.add("live");
        @SuppressWarnings("unchecked")
        List<String> again = (List<String>) view.get("items");
        assertEquals(List.of("a", "live"), again);
    }
}
