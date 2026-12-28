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

package online.digitilius.loom.engine.engine;

import online.digitilius.loom.engine.model.dsl.ScenarioRow;
import online.digitilius.loom.engine.model.dsl.VisibleWhen;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Internal render helper: resolves effective row/button visibility from YAML
 * {@code visible}/{@code visibleWhen} and local {@code __ui.visible.<id>} Boolean overrides.
 */
final class RowVisibility {

    static final String KEY_PREFIX = online.digitilius.loom.engine.controller.ControllerResult.VISIBILITY_PREFIX;

    private RowVisibility() {
    }

    static String key(String id) {
        return KEY_PREFIX + id;
    }

    static boolean isVisible(ScenarioRow row, Map<String, Object> globalContext, Map<String, Object> localContext) {
        return isVisible(row.id(), row.visible(), row.visibleWhen(), globalContext, localContext);
    }

    static boolean isVisible(ScenarioRow row, RenderScope scope) {
        return isVisible(row.id(), row.visible(), row.visibleWhen(), scope);
    }

    static boolean isVisible(
            String id,
            boolean defaultVisible,
            VisibleWhen visibleWhen,
            Map<String, Object> globalContext,
            Map<String, Object> localContext
    ) {
        if (id != null && !id.isBlank() && localContext != null && localContext.containsKey(key(id))) {
            Object raw = localContext.get(key(id));
            if (!(raw instanceof Boolean bool)) {
                throw new IllegalStateException(
                        "Visibility override " + key(id) + " must be Boolean, got "
                                + (raw == null ? "null" : raw.getClass().getName()));
            }
            return bool;
        }
        if (visibleWhen != null) {
            return matches(visibleWhen, globalContext, localContext);
        }
        return defaultVisible;
    }

    static boolean isVisible(
            String id,
            boolean defaultVisible,
            VisibleWhen visibleWhen,
            RenderScope scope
    ) {
        if (scope != null && scope.hasVisibilityOverride(id)) {
            Object raw = scope.visibilityOverride(id);
            if (!(raw instanceof Boolean bool)) {
                throw new IllegalStateException(
                        "Visibility override " + key(id) + " must be Boolean, got "
                                + (raw == null ? "null" : raw.getClass().getName()));
            }
            return bool;
        }
        if (visibleWhen != null) {
            return matches(visibleWhen, scope);
        }
        return defaultVisible;
    }

    static boolean isVisible(String id, boolean defaultVisible, Map<String, Object> localContext) {
        return isVisible(id, defaultVisible, null, Map.of(), localContext);
    }

    static List<ScenarioRow> visibleRows(
            List<ScenarioRow> rows,
            Map<String, Object> globalContext,
            Map<String, Object> localContext
    ) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<ScenarioRow> visible = new ArrayList<>(rows.size());
        for (ScenarioRow row : rows) {
            if (isVisible(row, globalContext, localContext)) {
                visible.add(row);
            }
        }
        return List.copyOf(visible);
    }

    static List<ScenarioRow> visibleRows(List<ScenarioRow> rows, RenderScope scope) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<ScenarioRow> visible = new ArrayList<>(rows.size());
        for (ScenarioRow row : rows) {
            if (isVisible(row, scope)) {
                visible.add(row);
            }
        }
        return List.copyOf(visible);
    }

    static boolean matches(VisibleWhen when, RenderScope scope) {
        Object raw = scope == null ? null : scope.get(when.key());
        return switch (when.operator()) {
            case FILLED -> !ContextHelper.isBlank(raw);
            case EMPTY -> ContextHelper.isBlank(raw);
        };
    }

    static boolean matches(VisibleWhen when, Map<String, Object> globalContext, Map<String, Object> localContext) {
        Map<String, Object> global = globalContext == null ? Map.of() : globalContext;
        Map<String, Object> local = localContext == null ? Map.of() : localContext;
        Object raw = ContextHelper.resolveObject(global, local, when.key());
        return switch (when.operator()) {
            case FILLED -> !ContextHelper.isBlank(raw);
            case EMPTY -> ContextHelper.isBlank(raw);
        };
    }
}
