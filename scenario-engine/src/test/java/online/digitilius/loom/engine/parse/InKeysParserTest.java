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

package online.digitilius.loom.engine.parse;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class InKeysParserTest {

    @Test
    void parsesUniqueKeys() {
        assertEquals(List.of("task.id", "task.title"),
                InKeysParser.parseOptional(ParseContext.failFast("test"), List.of("task.id", "task.title"), "call.in"));
    }

    @Test
    void absentIsEmptyList() {
        assertEquals(List.of(), InKeysParser.parseOptional(ParseContext.failFast("test"), null, "call.in"));
    }

    @Test
    void rejectsMapForm() {
        ScenarioParseException ex = assertThrows(ScenarioParseException.class,
                () -> InKeysParser.parseOptional(ParseContext.failFast("test"), Map.of("child", "parent"), "action.in"));
        assertEquals("action.in must be a list of keys, not a mapping", ex.getMessage());
    }

    @Test
    void rejectsNonList() {
        assertThrows(ScenarioParseException.class,
                () -> InKeysParser.parseOptional(ParseContext.failFast("test"), "task.id", "details.in"));
    }

    @Test
    void rejectsNonStringEntry() {
        ScenarioParseException ex = assertThrows(ScenarioParseException.class,
                () -> InKeysParser.parseOptional(ParseContext.failFast("test"), List.of("a", 2), "call.in"));
        assertEquals("call.in[1] must be a string", ex.getMessage());
    }

    @Test
    void rejectsNullEntry() {
        List<Object> entries = new ArrayList<>();
        entries.add("a");
        entries.add(null);
        ScenarioParseException ex = assertThrows(ScenarioParseException.class,
                () -> InKeysParser.parseOptional(ParseContext.failFast("test"), entries, "call.in"));
        assertEquals("call.in[1] must not be null", ex.getMessage());
    }

    @Test
    void rejectsBlankEntry() {
        ScenarioParseException ex = assertThrows(ScenarioParseException.class,
                () -> InKeysParser.parseOptional(ParseContext.failFast("test"), List.of("  "), "call.in"));
        assertEquals("call.in[0] must be a non-blank string", ex.getMessage());
    }

    @Test
    void rejectsDuplicateKey() {
        ScenarioParseException ex = assertThrows(ScenarioParseException.class,
                () -> InKeysParser.parseOptional(ParseContext.failFast("test"), List.of("task.id", "task.id"), "call.in"));
        assertEquals("call.in has duplicate key: task.id", ex.getMessage());
    }
}
