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
import java.util.Optional;
import java.util.Set;

/**
 * Scalar and mapping accessors shared by every parser of the scenario DSL.
 *
 * <p>Each accessor takes the dotted {@code path} of the value it reads so that a failure names the
 * exact place in the document instead of only its type. On failure the accessor reports through
 * {@link ParseContext}: fail-fast throws, collect returns {@code null} so the caller can keep
 * checking neighbouring keys.
 */
final class YamlValues {

    private YamlValues() {
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> castMap(Map<?, ?> raw) {
        return (Map<String, Object>) raw;
    }

    static void rejectUnknown(ParseContext ctx, Map<String, Object> map, Set<String> allowed, String path) {
        for (String key : map.keySet()) {
            if (!allowed.contains(key)) {
                ctx.fail(DiagnosticCode.YAML_UNKNOWN_FIELD, path, path + " has unknown field: " + key);
            }
        }
    }

    /**
     * Variant of {@link #rejectUnknown} for the blocks whose message has always said "key" rather
     * than "field". The wording is part of the published error text, so it stays as it is.
     */
    static void rejectUnknownKey(ParseContext ctx, Map<String, Object> map, Set<String> allowed, String path) {
        for (String key : map.keySet()) {
            if (!allowed.contains(key)) {
                ctx.fail(DiagnosticCode.YAML_UNKNOWN_FIELD, path, path + " has unknown key: " + key);
            }
        }
    }

    static String requireString(ParseContext ctx, Map<String, Object> map, String key, String path) {
        if (!map.containsKey(key)) {
            ctx.fail(DiagnosticCode.YAML_REQUIRED, path, path + " is required");
            return null;
        }
        return asString(ctx, map.get(key), path);
    }

    static String asString(ParseContext ctx, Object value, String path) {
        if (!(value instanceof String text)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a string");
            return null;
        }
        return text;
    }

    static String asNonBlankString(ParseContext ctx, Object value, String path) {
        String text = asString(ctx, value, path);
        if (text == null) {
            return null;
        }
        if (text.isBlank()) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must not be blank");
            return null;
        }
        return text;
    }

    /**
     * Reads a context key that the document is allowed to read. {@code error.message} is rejected
     * because a 2.2 engine does not write that key.
     */
    static String asReadKey(ParseContext ctx, Object value, String path) {
        String text = asNonBlankString(ctx, value, path);
        if (text == null) {
            return null;
        }
        return rejectForbiddenRead(ctx, text, path) ? null : text;
    }

    /**
     * @return {@code true} when {@code key} is the forbidden {@code error.message} read
     */
    static boolean rejectForbiddenRead(ParseContext ctx, String key, String path) {
        if (!"error.message".equals(key)) {
            return false;
        }
        ctx.fail(DiagnosticCode.YAML_FORBIDDEN_READ, path, path + " must not read error.message");
        return true;
    }

    /**
     * Reads a scalar that ends up in rendered output, where an unquoted number or boolean is a
     * reasonable thing for a scenario author to write. Identifiers and message keys use
     * {@link #asString} instead, so a typo like {@code id: 123} stays an error.
     */
    static String asDisplayText(ParseContext ctx, Object value, String path) {
        if (value instanceof String text) {
            return text;
        }
        if (value instanceof Number || value instanceof Boolean) {
            return value.toString();
        }
        ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a string, number, or boolean");
        return null;
    }

    static String asNonBlankDisplayText(ParseContext ctx, Object value, String path) {
        String text = asDisplayText(ctx, value, path);
        if (text == null) {
            return null;
        }
        if (text.isBlank()) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must not be blank");
            return null;
        }
        return text;
    }

    static Optional<Boolean> asBoolean(ParseContext ctx, Object value, String path) {
        if (value instanceof Boolean bool) {
            return Optional.of(bool);
        }
        ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a boolean");
        return Optional.empty();
    }

    static Integer asNonNegativeInt(ParseContext ctx, Object value, String path) {
        Integer parsed = asInt(ctx, value, path, "a non-negative integer");
        if (parsed == null) {
            return null;
        }
        if (parsed < 0) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a non-negative integer");
            return null;
        }
        return parsed;
    }

    static Integer asPositiveInt(ParseContext ctx, Object value, String path) {
        Integer parsed = asInt(ctx, value, path, "a positive integer");
        if (parsed == null) {
            return null;
        }
        if (parsed <= 0) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a positive integer");
            return null;
        }
        return parsed;
    }

    /**
     * Reads a bound that the DSL documents as an integer. Rejects a quoted number and a fractional
     * one alike: a truncated {@code 1.5} would silently validate against a bound the author never
     * wrote.
     */
    static Long asLong(ParseContext ctx, Object value, String path) {
        if (!(value instanceof Number number) || !isWholeNumber(number)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be an integer");
            return null;
        }
        if (number instanceof BigInteger big && big.bitLength() >= Long.SIZE) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must fit in a 64-bit integer");
            return null;
        }
        return number.longValue();
    }

    /**
     * Reads a count that the DSL documents as a number. A quoted {@code "30"} is rejected the same
     * way as a word would be: the counts are written unquoted everywhere, so a quoted one is a slip
     * worth reporting rather than a form to support.
     */
    private static Integer asInt(ParseContext ctx, Object value, String path, String requirement) {
        if (!(value instanceof Number number)
                || !isWholeNumber(number)
                || number.longValue() != number.intValue()) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be " + requirement);
            return null;
        }
        return number.intValue();
    }

    private static boolean isWholeNumber(Number number) {
        return !(number instanceof Double || number instanceof Float || number instanceof BigDecimal);
    }
}
