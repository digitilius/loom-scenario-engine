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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VisibleWhenParserTest {

    @Test
    void filledAndEmptyHonorBooleanValues() {
        List<String> warnings = capture(() -> {
            assertEquals(VisibleWhen.Operator.FILLED, parse("filled", Boolean.TRUE, "bool.filled-true").operator());
            assertEquals(VisibleWhen.Operator.EMPTY, parse("filled", Boolean.FALSE, "bool.filled-false").operator());
            assertEquals(VisibleWhen.Operator.EMPTY, parse("empty", Boolean.TRUE, "bool.empty-true").operator());
            assertEquals(VisibleWhen.Operator.FILLED, parse("empty", Boolean.FALSE, "bool.empty-false").operator());
        });
        assertEquals(0, warnings.size(), warnings.toString());
    }

    @Test
    void nullPresenceFlagMeansTrueAndWarnsOnce() {
        List<String> warnings = capture(() -> {
            VisibleWhen filled = parse("filled", null, "null-flag.filled");
            VisibleWhen filledAgain = parse("filled", null, "null-flag.filled");
            assertEquals(VisibleWhen.Operator.FILLED, filled.operator());
            assertEquals(VisibleWhen.Operator.FILLED, filledAgain.operator());

            VisibleWhen empty = parse("empty", null, "null-flag.empty");
            parse("empty", null, "null-flag.empty");
            assertEquals(VisibleWhen.Operator.EMPTY, empty.operator());
        });
        List<String> filledWarnings = warnings.stream()
                .filter(message -> message.contains("null-flag.filled.filled"))
                .toList();
        assertEquals(1, filledWarnings.size(), warnings.toString());
        assertTrue(filledWarnings.get(0).contains("null is treated as true"), filledWarnings.get(0));
        assertTrue(filledWarnings.get(0).contains("filled: true"), filledWarnings.get(0));

        List<String> emptyWarnings = warnings.stream()
                .filter(message -> message.contains("null-flag.empty.empty"))
                .toList();
        assertEquals(1, emptyWarnings.size(), warnings.toString());
        assertTrue(emptyWarnings.get(0).contains("empty: true"), emptyWarnings.get(0));
    }

    @Test
    void nonBooleanPresenceFlagIsRejected() {
        assertBoolean("filled", "true", "bad.filled-string");
        assertBoolean("filled", 1, "bad.filled-number");
        assertBoolean("filled", Map.of("a", 1), "bad.filled-map");
        assertBoolean("filled", List.of(1), "bad.filled-list");
        assertBoolean("empty", "no", "bad.empty-string");
        assertBoolean("empty", 0, "bad.empty-number");
        assertBoolean("empty", Map.of("a", 1), "bad.empty-map");
        assertBoolean("empty", List.of("x"), "bad.empty-list");
    }

    @Test
    void rejectsDeprecatedValueOperators() {
        assertUnknownKey("eq", "ACTIVE", "dep.eq", "eq");
        assertUnknownKey("neq", "OFF", "dep.neq", "neq");
        assertUnknownKey("isTrue", Boolean.FALSE, "dep.isTrue", "isTrue");
        assertUnknownKey("isFalse", null, "dep.isFalse", "isFalse");
    }

    @Test
    void multipleOperatorsFailWithoutAWarning() {
        List<String> warnings = capture(() -> {
            assertExactlyOne(
                    Map.of("key", "user.name", "filled", Boolean.TRUE, "empty", Boolean.TRUE),
                    "multi.both-true");
            Map<String, Object> nulls = new LinkedHashMap<>();
            nulls.put("key", "user.name");
            nulls.put("filled", null);
            nulls.put("empty", null);
            assertExactlyOne(nulls, "multi.both-null");
            assertThrows(
                    ScenarioParseException.class,
                    () -> VisibleWhenParser.parse(ParseContext.failFast("test"),
                            Map.of("key", "user.name", "filled", Boolean.FALSE, "eq", "x"),
                            "multi.filled-false-and-eq"));
        });
        assertEquals(0, warnings.size(), warnings.toString());
    }

    @Test
    void missingKeyAndNonMappingFail() {
        assertNull(VisibleWhenParser.parse(ParseContext.failFast("test"), null, "absent"));
        ScenarioParseException type = assertThrows(
                ScenarioParseException.class,
                () -> VisibleWhenParser.parse(ParseContext.failFast("test"), "filled", "shape.text"));
        assertTrue(type.getMessage().contains("must be a mapping"), type.getMessage());
        ScenarioParseException key = assertThrows(
                ScenarioParseException.class,
                () -> VisibleWhenParser.parse(ParseContext.failFast("test"), Map.of("filled", Boolean.TRUE), "shape.no-key"));
        assertTrue(key.getMessage().contains("shape.no-key.key is required"), key.getMessage());
    }

    private static VisibleWhen parse(String operator, Object value, String path) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("key", "user.name");
        map.put(operator, value);
        return VisibleWhenParser.parse(ParseContext.failFast("test"), map, path);
    }

    private static void assertBoolean(String operator, Object value, String path) {
        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> parse(operator, value, path));
        assertTrue(ex.getMessage().contains(path + "." + operator + " must be a boolean"), ex.getMessage());
    }

    private static void assertUnknownKey(String operator, Object value, String path, String keyName) {
        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> parse(operator, value, path));
        assertTrue(ex.getMessage().contains(path + " has unknown key: " + keyName), ex.getMessage());
    }

    private static void assertExactlyOne(Map<String, Object> map, String path) {
        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> VisibleWhenParser.parse(ParseContext.failFast("test"), map, path));
        assertTrue(ex.getMessage().contains("must contain exactly one operator"), ex.getMessage());
    }

    private static List<String> capture(Runnable action) {
        Logger logger = Logger.getLogger(VisibleWhenParser.class.getName());
        List<String> messages = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record.getMessage() != null) {
                    messages.add(record.getMessage());
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        Level previous = logger.getLevel();
        boolean previousUseParent = logger.getUseParentHandlers();
        logger.setUseParentHandlers(false);
        logger.setLevel(Level.WARNING);
        logger.addHandler(handler);
        try {
            action.run();
        } finally {
            logger.removeHandler(handler);
            logger.setLevel(previous);
            logger.setUseParentHandlers(previousUseParent);
        }
        return messages;
    }
}
