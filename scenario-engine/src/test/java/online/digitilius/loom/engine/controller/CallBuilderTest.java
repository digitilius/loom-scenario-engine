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

package online.digitilius.loom.engine.controller;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CallBuilderTest {

    @Test
    void emptyMapDoesNotAllocateAnotherBuilder() {
        CallBuilder call = new CallBuilder("checkout");

        assertSame(call, call.with(null));
        assertSame(call, call.with(Map.of()));
        assertTrue(call.toResult().childSeed().isEmpty());
        assertEquals("checkout", call.toResult().target());
        assertEquals(ControllerResult.Kind.CALL, call.toResult().kind());
    }

    @Test
    void mapSeedMergesAndRejectsUnsupportedValues() {
        CallBuilder call = new CallBuilder("checkout").with("task.id", "1");
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("task.title", "Milk");
        extra.put("qty", 2);

        ControllerResult result = call.with(extra).toResult();

        assertEquals(Map.of("task.id", "1", "task.title", "Milk", "qty", 2), result.childSeed());
        extra.put("task.title", "Changed");
        assertEquals("Milk", result.childSeed().get("task.title"));
        assertThrows(IllegalArgumentException.class, () -> call.with(Map.of("task.title", new BrokenJson())));
    }

    @Test
    void rejectsNullValueInSeed() {
        CallBuilder call = new CallBuilder("checkout");
        assertThrows(IllegalArgumentException.class, () -> call.with("task.id", null));
        Map<String, Object> nullValue = new LinkedHashMap<>();
        nullValue.put("task.id", null);
        assertThrows(IllegalArgumentException.class, () -> call.with(nullValue));
    }

    static final class BrokenJson {
        public String getX() {
            throw new IllegalStateException("x");
        }
    }
}
