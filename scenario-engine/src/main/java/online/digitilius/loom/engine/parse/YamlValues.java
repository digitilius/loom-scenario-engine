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

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Map;
import java.util.Set;

/**
 * Scalar and mapping accessors shared by every parser of the scenario DSL.
 *
 * <p>Each accessor takes the dotted {@code path} of the value it reads so that a failure names the
 * exact place in the document instead of only its type.
 */
final class YamlValues {

    private YamlValues() {
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> castMap(Map<?, ?> raw) {
        return (Map<String, Object>) raw;
    }

    static void rejectUnknown(Map<String, Object> map, Set<String> allowed, String path) {
        for (String key : map.keySet()) {
            if (!allowed.contains(key)) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_UNKNOWN_FIELD, path, path + " has unknown field: " + key);
            }
        }
    }

    /**
     * Variant of {@link #rejectUnknown} for the blocks whose message has always said "key" rather
     * than "field". The wording is part of the published error text, so it stays as it is.
     */
    static void rejectUnknownKey(Map<String, Object> map, Set<String> allowed, String path) {
        for (String key : map.keySet()) {
            if (!allowed.contains(key)) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_UNKNOWN_FIELD, path, path + " has unknown key: " + key);
            }
        }
    }

    static String requireString(Map<String, Object> map, String key, String path) {
        if (!map.containsKey(key)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_REQUIRED, path, path + " is required");
        }
        return asString(map.get(key), path);
    }

    static String asString(Object value, String path) {
        if (!(value instanceof String text)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a string");
        }
        return text;
    }

    static String asNonBlankString(Object value, String path) {
        String text = asString(value, path);
        if (text.isBlank()) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must not be blank");
        }
        return text;
    }

    /**
     * Reads a scalar that ends up in rendered output, where an unquoted number or boolean is a
     * reasonable thing for a scenario author to write. Identifiers and message keys use
     * {@link #asString} instead, so a typo like {@code id: 123} stays an error.
     */
    static String asDisplayText(Object value, String path) {
        if (value instanceof String text) {
            return text;
        }
        if (value instanceof Number || value instanceof Boolean) {
            return value.toString();
        }
        throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a string, number, or boolean");
    }

    static String asNonBlankDisplayText(Object value, String path) {
        String text = asDisplayText(value, path);
        if (text.isBlank()) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must not be blank");
        }
        return text;
    }

    static boolean asBoolean(Object value, String path) {
        if (value instanceof Boolean bool) {
            return bool;
        }
        throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a boolean");
    }

    static int asNonNegativeInt(Object value, String path) {
        int parsed = asInt(value, path, "a non-negative integer");
        if (parsed < 0) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a non-negative integer");
        }
        return parsed;
    }

    static int asPositiveInt(Object value, String path) {
        int parsed = asInt(value, path, "a positive integer");
        if (parsed <= 0) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a positive integer");
        }
        return parsed;
    }

    /**
     * Reads a bound that the DSL documents as an integer. Rejects a quoted number and a fractional
     * one alike: a truncated {@code 1.5} would silently validate against a bound the author never
     * wrote.
     */
    static long asLong(Object value, String path) {
        if (!(value instanceof Number number) || !isWholeNumber(number)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be an integer");
        }
        if (number instanceof BigInteger big && big.bitLength() >= Long.SIZE) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must fit in a 64-bit integer");
        }
        return number.longValue();
    }

    /**
     * Reads a count that the DSL documents as a number. A quoted {@code "30"} is rejected the same
     * way as a word would be: the counts are written unquoted everywhere, so a quoted one is a slip
     * worth reporting rather than a form to support.
     */
    private static int asInt(Object value, String path, String requirement) {
        if (!(value instanceof Number number)
                || !isWholeNumber(number)
                || number.longValue() != number.intValue()) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be " + requirement);
        }
        return number.intValue();
    }

    private static boolean isWholeNumber(Number number) {
        return !(number instanceof Double || number instanceof Float || number instanceof BigDecimal);
    }
}
