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

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Shape of a row written in mapping form, shared by the scenario loader and the fragment loader.
 * Fragments only check the shape and keep the raw maps for later expansion, so both need the same
 * rules about which keys a row may carry.
 */
final class RowSyntax {

    private static final Set<String> ROW_FIELDS = Set.of("id", "visible", "visibleWhen", "items");

    private RowSyntax() {
    }

    /**
     * Rejects unknown row keys and returns the {@code items} list.
     *
     * @param rowPath path of the row mapping itself, so messages read as {@code ....row.items}
     * @return the items list, or {@code null} when collect mode cannot read it
     */
    static List<?> requireItems(ParseContext ctx, Map<String, Object> rowMap, String rowPath) {
        YamlValues.rejectUnknownKey(ctx, rowMap, ROW_FIELDS, rowPath);
        if (!rowMap.containsKey("items")) {
            ctx.fail(DiagnosticCode.YAML_REQUIRED, rowPath + ".items", rowPath + ".items is required");
            return null;
        }
        if (!(rowMap.get("items") instanceof List<?> items)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, rowPath + ".items", rowPath + ".items must be a list");
            return null;
        }
        return items;
    }

    /**
     * A mapping-form row or a button may declare {@code visible} or {@code visibleWhen}, never both.
     */
    static void rejectVisibleTogether(ParseContext ctx, Map<String, Object> map, String path) {
        if (map.containsKey("visible") && map.containsKey("visibleWhen")) {
            ctx.fail(
                    DiagnosticCode.ROW_SHAPE,
                    path,
                    path + " declares both visible and visibleWhen; use one of them");
        }
    }
}
