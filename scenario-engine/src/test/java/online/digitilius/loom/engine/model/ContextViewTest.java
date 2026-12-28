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

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Context accessors hand out read-only live views: hosts read through them and write through the
 * explicit mutators, so no holder of a stack can change engine state behind a transition.
 */
class ContextViewTest {

    @Test
    void globalContextViewRejectsMutation() {
        ScenarioStack stack = new ScenarioStack();

        Map<String, Object> view = stack.globalContext();

        assertThrows(UnsupportedOperationException.class, () -> view.put("session.user", "user-1"));
        assertThrows(UnsupportedOperationException.class, () -> view.putAll(Map.of("a", "b")));
        assertThrows(UnsupportedOperationException.class, view::clear);
        assertThrows(UnsupportedOperationException.class, () -> view.remove("session.user"));
    }

    @Test
    void globalContextViewSeesLaterWrites() {
        ScenarioStack stack = new ScenarioStack();
        Map<String, Object> view = stack.globalContext();

        stack.putGlobal("session.user", "user-1");
        stack.putAllGlobal(Map.of("space.id", "space-1"));

        assertEquals("user-1", view.get("session.user"));
        assertEquals("space-1", view.get("space.id"));
    }

    @Test
    void putAllGlobalIgnoresNullAndEmpty() {
        ScenarioStack stack = new ScenarioStack();

        stack.putAllGlobal(null);
        stack.putAllGlobal(Map.of());

        assertEquals(Map.of(), stack.globalContext());
    }

    @Test
    void frameContextViewRejectsMutation() {
        ScenarioInstance instance = new ScenarioInstance("demo", "main", Map.of(), null);

        Map<String, Object> view = instance.context();

        assertThrows(UnsupportedOperationException.class, () -> view.put("task.title", "Buy milk"));
        assertThrows(UnsupportedOperationException.class, view::clear);
        assertThrows(UnsupportedOperationException.class, () -> view.remove("task.title"));
    }

    @Test
    void removeGlobalDropsAnExistingKey() {
        ScenarioStack stack = new ScenarioStack();
        stack.putGlobal("callback.feedback", "ok");
        stack.putGlobal("session.user", "user-1");

        stack.removeGlobal("callback.feedback");

        assertFalse(stack.globalContext().containsKey("callback.feedback"));
        assertFalse(stack.snapshot().globalContext().containsKey("callback.feedback"));
        assertEquals("user-1", stack.globalContext().get("session.user"));
    }

    @Test
    void removeGlobalIsANoOpForAnAbsentKey() {
        ScenarioStack stack = new ScenarioStack();
        stack.putGlobal("session.user", "user-1");

        stack.removeGlobal("callback.feedback");

        assertEquals(Map.of("session.user", "user-1"), stack.globalContext());
    }

    @Test
    void removeGlobalDropsANullValueRatherThanLeavingTheKey() {
        ScenarioStack stack = new ScenarioStack();
        stack.putGlobal("callback.feedback", null);
        assertTrue(stack.globalContext().containsKey("callback.feedback"));

        stack.removeGlobal("callback.feedback");

        assertFalse(stack.globalContext().containsKey("callback.feedback"));
        assertFalse(stack.snapshot().globalContext().containsKey("callback.feedback"));
    }

    @Test
    void removeLocalDropsAnExistingKey() {
        ScenarioInstance instance = new ScenarioInstance("demo", "main", Map.of(), null);
        instance.putLocal("task.title", "Buy milk");
        instance.putLocal("task.points", 5);

        instance.removeLocal("task.title");

        assertFalse(instance.context().containsKey("task.title"));
        assertFalse(instance.snapshot().context().containsKey("task.title"));
        assertEquals(5, instance.context().get("task.points"));
    }

    @Test
    void removeLocalIsANoOpForAnAbsentKey() {
        ScenarioInstance instance = new ScenarioInstance("demo", "main", Map.of(), null);
        instance.putLocal("task.points", 5);

        instance.removeLocal("task.title");

        assertEquals(Map.of("task.points", 5), instance.context());
    }

    @Test
    void removeLocalDropsANullValueRatherThanLeavingTheKey() {
        ScenarioInstance instance = new ScenarioInstance("demo", "main", Map.of(), null);
        instance.putLocal("task.title", null);
        assertTrue(instance.context().containsKey("task.title"));

        instance.removeLocal("task.title");

        assertFalse(instance.context().containsKey("task.title"));
        assertFalse(instance.snapshot().context().containsKey("task.title"));
    }

    @Test
    void frameContextViewSeesLaterWrites() {
        ScenarioInstance instance = new ScenarioInstance("demo", "main", Map.of(), null);
        Map<String, Object> view = instance.context();

        instance.putLocal("task.title", "Buy milk");
        instance.putAllLocal(Map.of("task.points", 5));

        assertEquals("Buy milk", view.get("task.title"));
        assertEquals(5, view.get("task.points"));
    }

    @Test
    void frameContextIsCopiedFromTheConstructorArgument() {
        Map<String, Object> seed = new HashMap<>();
        seed.put("task.title", "Buy milk");
        ScenarioInstance instance = new ScenarioInstance("demo", "main", seed, null);

        seed.put("task.title", "Changed outside");
        seed.put("task.points", 5);

        assertEquals("Buy milk", instance.context().get("task.title"));
        assertNull(instance.context().get("task.points"));
    }

    @Test
    void frameContextAcceptsNullValues() {
        ScenarioInstance instance = new ScenarioInstance("demo", "main", Map.of(), null);

        instance.putLocal("task.title", null);

        assertNull(instance.context().get("task.title"));
        assertEquals(1, instance.context().size());
        assertNull(instance.snapshot().context().get("task.title"));
    }

    @Test
    void snapshotDoesNotSeeLaterWrites() {
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("demo", "main", Map.of(), null));
        stack.putGlobal("session.user", "user-1");

        StackSnapshot snapshot = stack.snapshot();
        stack.putGlobal("session.user", "user-2");
        stack.top().putLocal("task.title", "Buy milk");

        assertEquals("user-1", snapshot.globalContext().get("session.user"));
        assertNull(snapshot.frames().get(0).context().get("task.title"));
    }
}
