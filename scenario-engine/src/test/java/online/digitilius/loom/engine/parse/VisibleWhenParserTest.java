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

import online.digitilius.loom.engine.model.dsl.VisibleWhen;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VisibleWhenParserTest {

    @Test
    void operandFilledAndEmptyLoad() {
        VisibleWhen filled = VisibleWhenParser.parse(
                ParseContext.failFast("test"), Map.of("filled", "wish.cost"), "when.filled");
        assertEquals(VisibleWhen.Operator.FILLED, filled.operator());
        assertEquals("wish.cost", filled.key());

        VisibleWhen empty = VisibleWhenParser.parse(
                ParseContext.failFast("test"), Map.of("empty", "wishes.listCount"), "when.empty");
        assertEquals(VisibleWhen.Operator.EMPTY, empty.operator());
        assertEquals("wishes.listCount", empty.key());
    }

    @Test
    void legacyKeyAndBooleanFlagsAreRejected() {
        assertUnknownKey(Map.of("key", "user.name", "filled", Boolean.TRUE), "legacy.filled-true", "key");
        assertUnknownKey(Map.of("key", "user.name", "filled", Boolean.FALSE), "legacy.filled-false", "key");
        Map<String, Object> bare = new LinkedHashMap<>();
        bare.put("key", "user.name");
        bare.put("filled", null);
        assertUnknownKey(bare, "legacy.bare-filled", "key");
        assertType(Map.of("filled", Boolean.TRUE), "legacy.boolean-filled", "filled");
        assertType(Map.of("empty", Boolean.FALSE), "legacy.boolean-empty", "empty");
    }

    @Test
    void nonStringOperandsAreRejected() {
        assertType(Map.of("filled", 1), "bad.filled-number", "filled");
        assertType(Map.of("filled", Map.of("a", 1)), "bad.filled-map", "filled");
        assertType(Map.of("filled", List.of(1)), "bad.filled-list", "filled");
        assertType(Map.of("empty", " "), "bad.empty-blank", "empty");
        ScenarioParseException blank = assertThrows(
                ScenarioParseException.class,
                () -> VisibleWhenParser.parse(
                        ParseContext.failFast("test"), Map.of("empty", " "), "bad.empty-blank"));
        assertTrue(blank.getMessage().contains("must not be blank"), blank.getMessage());
    }

    @Test
    void rejectsDeprecatedValueOperators() {
        assertUnknownKey(Map.of("eq", "ACTIVE"), "dep.eq", "eq");
        assertUnknownKey(Map.of("neq", "OFF"), "dep.neq", "neq");
        assertUnknownKey(Map.of("isTrue", Boolean.FALSE), "dep.isTrue", "isTrue");
        assertUnknownKey(Map.of("isFalse", Boolean.TRUE), "dep.isFalse", "isFalse");
    }

    @Test
    void multipleOrMissingOperatorsFail() {
        assertExactlyOne(Map.of("filled", "user.name", "empty", "user.name"), "multi.both");
        assertExactlyOne(Map.of(), "multi.none");
        ScenarioParseException mixed = assertThrows(
                ScenarioParseException.class,
                () -> VisibleWhenParser.parse(
                        ParseContext.failFast("test"),
                        Map.of("filled", "user.name", "eq", "x"),
                        "multi.filled-and-eq"));
        assertTrue(mixed.getMessage().contains("has unknown key: eq"), mixed.getMessage());
    }

    @Test
    void missingMappingAndForbiddenReadFail() {
        assertNull(VisibleWhenParser.parse(ParseContext.failFast("test"), null, "absent"));
        ScenarioParseException type = assertThrows(
                ScenarioParseException.class,
                () -> VisibleWhenParser.parse(ParseContext.failFast("test"), "filled", "shape.text"));
        assertTrue(type.getMessage().contains("must be a mapping"), type.getMessage());
        ScenarioParseException forbidden = assertThrows(
                ScenarioParseException.class,
                () -> VisibleWhenParser.parse(
                        ParseContext.failFast("test"), Map.of("filled", "error.message"), "when.forbidden"));
        assertEquals(DiagnosticCode.YAML_FORBIDDEN_READ, forbidden.getCode());
        assertTrue(forbidden.getMessage().contains("must not read error.message"), forbidden.getMessage());
    }

    private static void assertUnknownKey(Map<String, Object> map, String path, String keyName) {
        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> VisibleWhenParser.parse(ParseContext.failFast("test"), map, path));
        assertTrue(ex.getMessage().contains(path + " has unknown key: " + keyName), ex.getMessage());
        assertEquals(DiagnosticCode.YAML_UNKNOWN_FIELD, ex.getCode());
    }

    private static void assertType(Map<String, Object> map, String path, String operator) {
        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> VisibleWhenParser.parse(ParseContext.failFast("test"), map, path));
        assertTrue(ex.getMessage().contains(path + "." + operator + " must be a string")
                        || ex.getMessage().contains(path + "." + operator + " must not be blank"),
                ex.getMessage());
    }

    private static void assertExactlyOne(Map<String, Object> map, String path) {
        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> VisibleWhenParser.parse(ParseContext.failFast("test"), map, path));
        assertTrue(ex.getMessage().contains("must contain exactly one operator"), ex.getMessage());
        assertEquals(DiagnosticCode.YAML_SHAPE, ex.getCode());
    }
}
