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

/**
 * The context handed to a controller is the same read-only deal as the stack accessors: a handler
 * reads through it and writes through a {@code ControllerResult} patch, never through the map.
 */
class DefaultScenarioContextTest {

    @Test
    void globalViewRejectsMutation() {
        Map<String, Object> global = new LinkedHashMap<>();
        global.put("session.user", "user-1");
        DefaultScenarioContext context = new DefaultScenarioContext(global, new LinkedHashMap<>());

        Map<String, Object> view = context.globalContext();

        assertThrows(UnsupportedOperationException.class, () -> view.put("session.user", "user-2"));
        assertThrows(UnsupportedOperationException.class, () -> view.putAll(Map.of("a", "b")));
        assertThrows(UnsupportedOperationException.class, () -> view.remove("session.user"));
        assertThrows(UnsupportedOperationException.class, view::clear);
    }

    @Test
    void localViewRejectsMutation() {
        Map<String, Object> local = new LinkedHashMap<>();
        local.put("task.title", "Buy milk");
        DefaultScenarioContext context = new DefaultScenarioContext(new LinkedHashMap<>(), local);

        Map<String, Object> view = context.localContext();

        assertThrows(UnsupportedOperationException.class, () -> view.put("task.title", "Changed"));
        assertThrows(UnsupportedOperationException.class, view::clear);
    }

    @Test
    void viewsStayLiveOverTheEngineMaps() {
        Map<String, Object> global = new LinkedHashMap<>();
        Map<String, Object> local = new LinkedHashMap<>();
        DefaultScenarioContext context = new DefaultScenarioContext(global, local);

        global.put("session.user", "user-1");
        local.put("task.title", "Buy milk");

        assertEquals("user-1", context.globalContext().get("session.user"));
        assertEquals("Buy milk", context.localContext().get("task.title"));
        assertEquals("Buy milk", context.get("task.title"));
    }

    @Test
    void nullContextValuesSurvive() {
        Map<String, Object> global = new LinkedHashMap<>();
        global.put("session.user", null);
        Map<String, Object> local = new LinkedHashMap<>();
        local.put("task.title", null);

        DefaultScenarioContext context = new DefaultScenarioContext(global, local);

        assertEquals(1, context.globalContext().size());
        assertEquals(1, context.localContext().size());
        assertNull(context.globalContext().get("session.user"));
        assertNull(context.get("task.title"));
    }

    @Test
    void keyOrderIsKept() {
        Map<String, Object> global = new LinkedHashMap<>();
        global.put("third", 3);
        global.put("first", 1);
        global.put("second", 2);

        DefaultScenarioContext context = new DefaultScenarioContext(global, Map.of());

        assertEquals(List.of("third", "first", "second"), List.copyOf(context.globalContext().keySet()));
    }

    @Test
    void nullMapsBecomeEmptyViews() {
        DefaultScenarioContext context = new DefaultScenarioContext(null, null);

        assertTrue(context.globalContext().isEmpty());
        assertTrue(context.localContext().isEmpty());
        assertNull(context.get("task.title"));
    }

    @Test
    void nearerScopeHidesFartherValueIncludingBlank() {
        Map<String, Object> overlay = new LinkedHashMap<>();
        Map<String, Object> step = new LinkedHashMap<>();
        Map<String, Object> scenario = new LinkedHashMap<>();
        Map<String, Object> session = new LinkedHashMap<>();
        step.put("task.title", "  ");
        scenario.put("task.title", "Buy milk");
        session.put("task.title", "from session");
        session.put("user.id", "user-1");
        DefaultScenarioContext context = new DefaultScenarioContext(overlay, step, scenario, session);

        assertEquals("  ", context.get("task.title"));
        assertFalse(context.isFilled("task.title"));
        assertEquals("  ", context.step().get("task.title"));
        assertTrue(context.step().contains("task.title"));
        assertEquals("Buy milk", context.scenario().get("task.title"));
        assertEquals("user-1", context.session().get("user.id"));
        assertFalse(context.step().contains("user.id"));
        assertEquals("from session", context.sessionContext().get("task.title"));
        assertEquals("Buy milk", context.scenarioContext().get("task.title"));

        step.put("task.title", "Fresh");
        assertEquals("Fresh", context.step().get("task.title"));
        assertEquals("Fresh", context.get(ContextKey.scenario("task.title", String.class)));

        overlay.put("task.title", "rendered");
        assertEquals("rendered", context.overlay().get("task.title"));
        assertEquals("rendered", context.get("task.title"));
        assertNull(context.get(ContextKey.session("missing", String.class)));
        ClassCastException ex = assertThrows(ClassCastException.class,
                () -> context.get(ContextKey.scenario("task.title", Integer.class)));
        assertTrue(ex.getMessage().contains("task.title"));

        assertThrows(UnsupportedOperationException.class, () -> context.step().asMap().put("x", 1));
        assertThrows(UnsupportedOperationException.class, () -> context.overlay().put("x", 1));
        assertThrows(UnsupportedOperationException.class, () -> context.stepContext().put("x", 1));
        assertThrows(UnsupportedOperationException.class, () -> context.scenarioContext().put("x", 1));
        assertThrows(UnsupportedOperationException.class, () -> context.sessionContext().put("x", 1));
    }

    @Test
    void fourNullMapsAreEmptyScopes() {
        DefaultScenarioContext context = new DefaultScenarioContext(null, null, null, null);

        assertTrue(context.overlay().isEmpty());
        assertTrue(context.step().asMap().isEmpty());
        assertTrue(context.scenario().asMap().isEmpty());
        assertTrue(context.session().asMap().isEmpty());
        assertFalse(context.isFilled("task.title"));
        assertNull(context.get(ContextKey.step("task.title", String.class)));
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void typedGetAcceptsListInterfaceForStoredArrayList() {
        List<String> items = new ArrayList<>(List.of("one"));
        Map<String, Object> scenario = new LinkedHashMap<>();
        scenario.put("items", items);
        DefaultScenarioContext context = new DefaultScenarioContext(Map.of(), Map.of(), scenario, Map.of());

        List<String> read = context.get(ContextKey.scenario("items", List.class));
        assertEquals(List.of("one"), read);
        assertThrows(UnsupportedOperationException.class, () -> read.add("two"));
    }

    @Test
    void getReturnsReadOnlyNestedCollections() {
        List<String> items = new ArrayList<>(List.of("one"));
        Map<String, Object> scenario = new LinkedHashMap<>();
        scenario.put("items", items);
        DefaultScenarioContext context = new DefaultScenarioContext(Map.of(), Map.of(), scenario, Map.of());

        @SuppressWarnings("unchecked")
        List<String> view = (List<String>) context.get("items");
        assertEquals(List.of("one"), view);
        assertThrows(UnsupportedOperationException.class, () -> view.add("two"));

        items.add("mutated");
        assertEquals(List.of("one", "mutated"), context.get("items"));
    }

    @Test
    void scopeGetReturnsReadOnlyNestedMap() {
        Map<String, Object> nested = new LinkedHashMap<>();
        nested.put("count", 1);
        Map<String, Object> scenario = Map.of("bag", nested);
        DefaultScenarioContext context = new DefaultScenarioContext(Map.of(), Map.of(), scenario, Map.of());

        @SuppressWarnings("unchecked")
        Map<String, Object> view = (Map<String, Object>) context.scenario().get("bag");
        assertEquals(1, view.get("count"));
        assertThrows(UnsupportedOperationException.class, () -> view.put("count", 2));
    }
}
