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

package online.digitilius.loom.engine.model.fragment;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Load-time fragment definition. Content stays as raw YAML until expansion/substitution.
 *
 * <p>The row lists and every nested map or list are copied into unmodifiable wrappers. YAML
 * values may be {@code null}; {@link Map#copyOf} cannot represent that, so the copies use
 * {@link LinkedHashMap} and {@link ArrayList}. Mutating a map after constructing the fragment
 * does not change what expansion sees.</p>
 */
public record ScenarioFragment(
        String name,
        Set<String> declaredParams,
        List<Map<String, Object>> bodyRowsRaw,
        List<Map<String, Object>> actionsRowsRaw
) {
    public ScenarioFragment {
        Objects.requireNonNull(name, "name");
        declaredParams = Set.copyOf(Objects.requireNonNull(declaredParams, "declaredParams"));
        bodyRowsRaw = freezeRows(Objects.requireNonNull(bodyRowsRaw, "bodyRowsRaw"));
        actionsRowsRaw = freezeRows(Objects.requireNonNull(actionsRowsRaw, "actionsRowsRaw"));
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> freezeRows(List<Map<String, Object>> rows) {
        List<Map<String, Object>> copy = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            Objects.requireNonNull(row, "row");
            copy.add((Map<String, Object>) freeze(row));
        }
        return List.copyOf(copy);
    }

    private static Object freeze(Object value) {
        if (value instanceof Map<?, ?> map) {
            LinkedHashMap<String, Object> copy = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                copy.put(String.valueOf(entry.getKey()), freeze(entry.getValue()));
            }
            return Collections.unmodifiableMap(copy);
        }
        if (value instanceof List<?> list) {
            List<Object> copy = new ArrayList<>(list.size());
            for (Object item : list) {
                copy.add(freeze(item));
            }
            return Collections.unmodifiableList(copy);
        }
        return value;
    }
}
