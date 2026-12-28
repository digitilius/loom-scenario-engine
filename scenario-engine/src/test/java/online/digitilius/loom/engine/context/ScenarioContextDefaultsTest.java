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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A host-written {@link ScenarioContext} only has to implement {@link ScenarioContext#get(String)}.
 * The defaults type-check keys, treat a blank as unfilled, and expose empty scope views.
 */
class ScenarioContextDefaultsTest {

    @Test
    void defaultsTypeCheckAndExposeEmptyScopes() {
        ScenarioContext context = key -> switch (key) {
            case "name" -> "Ada";
            case "blank" -> " ";
            case "count" -> 3;
            default -> null;
        };

        assertEquals("Ada", context.get(ContextKey.scenario("name", String.class)));
        assertNull(context.get(ContextKey.scenario("missing", String.class)));
        ClassCastException ex = assertThrows(ClassCastException.class,
                () -> context.get(ContextKey.scenario("count", String.class)));
        assertTrue(ex.getMessage().contains("count"));

        assertTrue(context.isFilled("name"));
        assertTrue(context.isFilled("count"));
        assertFalse(context.isFilled("blank"));
        assertFalse(context.isFilled("missing"));
        assertEquals("Ada", context.getString("name"));
        assertEquals("3", context.getString("count"));
        assertNull(context.getString("missing"));

        assertTrue(context.step().asMap().isEmpty());
        assertTrue(context.scenario().asMap().isEmpty());
        assertTrue(context.session().asMap().isEmpty());
        assertNull(context.step().get("name"));
        assertFalse(context.scenario().contains("name"));
    }
}
