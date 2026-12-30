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

import java.util.Map;
import java.util.Set;

/**
 * Reads the {@code header: { inherit: true }} block, which every place that enters a nested
 * scenario accepts: a step {@code call}, a {@code scenario} action, and {@code input.details}.
 */
final class HeaderInheritParser {

    private static final Set<String> HEADER_FIELDS = Set.of("inherit");

    private HeaderInheritParser() {
    }

    static boolean parse(ParseContext ctx, Object raw, String path) {
        if (raw == null) {
            return false;
        }
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
            return false;
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        YamlValues.rejectUnknown(ctx, map, HEADER_FIELDS, path);
        if (!map.containsKey("inherit")) {
            return false;
        }
        return YamlValues.asBoolean(ctx, map.get("inherit"), path + ".inherit").orElse(false);
    }
}
