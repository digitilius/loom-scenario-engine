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

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

final class VisibleWhenParser {

    private static final Logger LOG = Logger.getLogger(VisibleWhenParser.class.getName());

    private static final Set<String> FIELDS = Set.of("key", "filled", "empty");

    /**
     * One warning per field path for a null {@code filled} or {@code empty} treated as {@code true}.
     */
    private static final Set<String> IMPLICIT_TRUE_WARNED = ConcurrentHashMap.newKeySet();

    private VisibleWhenParser() {
    }

    static VisibleWhen parse(ParseContext ctx, Object raw, String path) {
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
            return null;
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        YamlValues.rejectUnknownKey(ctx, map, FIELDS, path);
        String key = null;
        if (!map.containsKey("key")) {
            ctx.fail(DiagnosticCode.YAML_REQUIRED, path + ".key", path + ".key is required");
        } else {
            key = YamlValues.asNonBlankString(ctx, map.get("key"), path + ".key");
        }
        int operators = 0;
        VisibleWhen.Operator operator = null;
        Presence filled = null;
        Presence empty = null;
        if (map.containsKey("filled")) {
            operators++;
            filled = presenceFlag(ctx, map.get("filled"), path + ".filled");
            if (filled != null) {
                operator = filled.value() ? VisibleWhen.Operator.FILLED : VisibleWhen.Operator.EMPTY;
            }
        }
        if (map.containsKey("empty")) {
            operators++;
            empty = presenceFlag(ctx, map.get("empty"), path + ".empty");
            if (empty != null) {
                operator = empty.value() ? VisibleWhen.Operator.EMPTY : VisibleWhen.Operator.FILLED;
            }
        }
        if (operators != 1) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " must contain exactly one operator");
            return null;
        }
        if (filled != null && filled.implicitTrue()) {
            warnImplicitTrue(path + ".filled", "filled");
        }
        if (empty != null && empty.implicitTrue()) {
            warnImplicitTrue(path + ".empty", "empty");
        }
        if (key == null || operator == null) {
            return null;
        }
        return new VisibleWhen(key, operator);
    }

    /**
     * Reads a presence flag. {@code null} is the historical bare {@code filled:} / {@code empty:}
     * form and means {@code true}. Every other non-boolean is a load error.
     */
    private static Presence presenceFlag(ParseContext ctx, Object value, String path) {
        if (value == null) {
            return new Presence(true, true);
        }
        return YamlValues.asBoolean(ctx, value, path)
                .map(parsed -> new Presence(parsed, false))
                .orElse(null);
    }

    private static void warnImplicitTrue(String fieldPath, String name) {
        if (!IMPLICIT_TRUE_WARNED.add(fieldPath)) {
            return;
        }
        LOG.warning("visibleWhen " + fieldPath
                + " omits an explicit boolean; null is treated as true. Write " + name + ": true.");
    }

    private record Presence(boolean value, boolean implicitTrue) {
    }
}
