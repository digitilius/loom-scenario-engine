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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContextKeyTest {

    @Test
    void factoriesKeepNameTypeAndScope() {
        ContextKey<String> session = ContextKey.session("user.id", String.class);
        ContextKey<Integer> step = ContextKey.step("list.page", Integer.class);
        ContextKey<String> scenario = ContextKey.scenario("task.title", String.class);

        assertEquals("user.id", session.name());
        assertEquals(String.class, session.type());
        assertEquals(ContextScope.SESSION, session.scope());
        assertEquals(ContextScope.STEP, step.scope());
        assertEquals(ContextScope.SCENARIO, scenario.scope());
        assertTrue(session.toString().contains("user.id"));
        assertTrue(session.toString().contains("String"));
        assertTrue(session.toString().contains("SESSION"));
    }

    @Test
    void rejectsBlankNameNullType() {
        assertThrows(IllegalArgumentException.class, () -> ContextKey.step(null, String.class));
        assertThrows(IllegalArgumentException.class, () -> ContextKey.step("  ", String.class));
        assertThrows(NullPointerException.class, () -> ContextKey.scenario("task.title", null));
    }

    @Test
    void collectionKeysMustUseInterfaces() {
        assertThrows(IllegalArgumentException.class, () -> ContextKey.scenario("items", ArrayList.class));
        assertThrows(IllegalArgumentException.class, () -> ContextKey.step("bag", HashMap.class));
        assertThrows(IllegalArgumentException.class, () -> ContextKey.session("tags", HashSet.class));
        assertEquals(List.class, ContextKey.scenario("items", List.class).type());
        assertEquals(Map.class, ContextKey.scenario("bag", Map.class).type());
        assertEquals(Set.class, ContextKey.session("tags", Set.class).type());
    }

    @Test
    void equalityUsesNameTypeAndScope() {
        ContextKey<String> user = ContextKey.session("user.id", String.class);

        assertEquals(user, user);
        assertEquals(user, ContextKey.session("user.id", String.class));
        assertEquals(user.hashCode(), ContextKey.session("user.id", String.class).hashCode());
        assertNotEquals(user, null);
        assertNotEquals(user, "user.id");
        assertNotEquals(user, ContextKey.session("role", String.class));
        assertNotEquals(user, ContextKey.session("user.id", Integer.class));
        assertNotEquals(user, ContextKey.step("user.id", String.class));
        assertNotEquals(user, ContextKey.scenario("user.id", String.class));
    }
}
