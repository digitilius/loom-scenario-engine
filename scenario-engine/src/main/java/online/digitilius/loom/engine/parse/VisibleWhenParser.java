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

final class VisibleWhenParser {

    private static final Set<String> FIELDS = Set.of("filled", "empty");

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
        boolean hasFilled = map.containsKey("filled");
        boolean hasEmpty = map.containsKey("empty");
        if (hasFilled == hasEmpty) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " must contain exactly one operator");
            if (hasFilled) {
                YamlValues.asReadKey(ctx, map.get("filled"), path + ".filled");
            }
            if (hasEmpty) {
                YamlValues.asReadKey(ctx, map.get("empty"), path + ".empty");
            }
            return null;
        }
        if (hasFilled) {
            String key = YamlValues.asReadKey(ctx, map.get("filled"), path + ".filled");
            return key == null ? null : new VisibleWhen(key, VisibleWhen.Operator.FILLED);
        }
        String key = YamlValues.asReadKey(ctx, map.get("empty"), path + ".empty");
        return key == null ? null : new VisibleWhen(key, VisibleWhen.Operator.EMPTY);
    }
}
