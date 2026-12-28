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

package online.digitilius.loom.engine.load;

import online.digitilius.loom.engine.context.ScenarioContext;
import online.digitilius.loom.engine.engine.ContextHelper;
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

class LoaderContextTest {

    @Test
    void contextSnapshotIgnoresLaterMutations() {
        Map<String, Object> session = new LinkedHashMap<>();
        session.put("user.id", null);
        session.put("role", "guest");
        Map<String, Object> step = new LinkedHashMap<>();
        step.put("task.title", "Milk");
        ScenarioContext scenarioContext = ContextHelper.loaderReadContext(step, Map.of(), session);
        LoaderContext context = new LoaderContext("profile", "view", scenarioContext, null);

        session.put("role", "admin");
        step.clear();

        assertEquals("profile", context.scenarioId());
        assertEquals("view", context.stepId());
        assertNull(context.adapter());
        assertNull(context.context().get("user.id"));
        assertFalse(context.context().isFilled("user.id"));
        assertEquals("guest", context.context().get("role"));
        assertEquals("Milk", context.context().get("task.title"));
    }

    @Test
    void emptyScopesAreAccepted() {
        LoaderContext context = new LoaderContext(
                "profile",
                "view",
                ContextHelper.createContext(Map.of(), Map.of(), Map.of(), Map.of()),
                null);

        assertNull(context.context().get("a"));
        assertThrows(UnsupportedOperationException.class,
                () -> context.context().session().asMap().put("a", "b"));
    }

    @Test
    void nestedCollectionsAreDeepFrozenOnRead() {
        List<String> tags = new ArrayList<>(List.of("a"));
        Map<String, Object> step = new LinkedHashMap<>();
        step.put("items", tags);
        LoaderContext context = new LoaderContext(
                "s",
                "step",
                ContextHelper.loaderReadContext(step, Map.of(), Map.of()),
                null);

        tags.add("mutated");

        @SuppressWarnings("unchecked")
        List<String> snapshot = (List<String>) context.context().get("items");
        assertEquals(List.of("a"), snapshot);
        assertThrows(UnsupportedOperationException.class, () -> snapshot.add("b"));
    }
}