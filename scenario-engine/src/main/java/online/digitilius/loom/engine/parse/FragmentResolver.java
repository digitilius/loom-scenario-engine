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

import online.digitilius.loom.engine.annotation.InternalApi;
import online.digitilius.loom.engine.fragment.FragmentRegistry;
import online.digitilius.loom.engine.model.fragment.ScenarioFragment;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Expands {@code fragment:} references while a scenario document is being parsed.
 *
 * <p>The {@code fragment:} syntax is part of the DSL; this expansion step is a stage of the loader
 * and is not meant to be driven from host code.</p>
 */
@InternalApi
public final class FragmentResolver {

    /** Part of a scenario document a fragment expands into. */
    public enum Section {
        BODY,
        ACTIONS
    }

    private final FragmentRegistry registry;

    public FragmentResolver(FragmentRegistry registry) {
        this.registry = Objects.requireNonNull(registry, "registry");
    }

    /**
     * Expands a {@code fragment:} list entry into raw {@code row:} maps after parameter substitution.
     * Optional call-site {@code id} / {@code visible} apply when the fragment expands to exactly one row.
     */
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> expand(Map<String, Object> fragmentNode, Section section, String path) {
        Objects.requireNonNull(fragmentNode, "fragmentNode");
        for (String key : fragmentNode.keySet()) {
            if (!"name".equals(key) && !"arguments".equals(key)
                    && !"id".equals(key) && !"visible".equals(key)) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_UNKNOWN_FIELD, path, path + " has unknown field: " + key);
            }
        }
        if (!fragmentNode.containsKey("name")) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_REQUIRED, path + ".name", path + ".name is required");
        }
        Object nameRaw = fragmentNode.get("name");
        if (!(nameRaw instanceof String name) || name.isBlank()) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path + ".name", path + ".name must be a non-blank string");
        }

        String callSiteId = null;
        if (fragmentNode.containsKey("id")) {
            Object idRaw = fragmentNode.get("id");
            if (!(idRaw instanceof String id) || id.isBlank()) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path + ".id", path + ".id must be a non-blank string");
            }
            callSiteId = id;
        }
        Boolean callSiteVisible = null;
        if (fragmentNode.containsKey("visible")) {
            Object visibleRaw = fragmentNode.get("visible");
            if (!(visibleRaw instanceof Boolean visible)) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path + ".visible", path + ".visible must be a boolean");
            }
            callSiteVisible = visible;
        }

        ScenarioFragment fragment = registry.find(name).orElseThrow(() ->
                ScenarioParseException.of(DiagnosticCode.REF_FRAGMENT, path, "Unknown fragment: " + name));
        List<Map<String, Object>> sectionRows = section == Section.BODY
                ? fragment.bodyRowsRaw()
                : fragment.actionsRowsRaw();
        if (sectionRows.isEmpty()) {
            throw ScenarioParseException.of(DiagnosticCode.REF_FRAGMENT, path, path + " references fragment '" + name + "' which has no " + section.name().toLowerCase()
                            + " rows");
        }

        Map<String, String> arguments = parseArguments(fragmentNode.get("arguments"), path + ".arguments");
        Set<String> provided = arguments.keySet();
        Set<String> declared = fragment.declaredParams();
        if (!declared.equals(provided)) {
            throw ScenarioParseException.of(DiagnosticCode.REF_FRAGMENT, path, path + " arguments mismatch for fragment '" + name + "': declared=" + declared
                            + ", provided=" + provided);
        }

        List<Map<String, Object>> expanded = new ArrayList<>(sectionRows.size());
        for (int i = 0; i < sectionRows.size(); i++) {
            Object substituted = FragmentPlaceholders.substitute(
                    deepCopy(sectionRows.get(i)),
                    arguments,
                    path + ".expanded[" + i + "]");
            expanded.add((Map<String, Object>) substituted);
        }
        if (callSiteId != null || callSiteVisible != null) {
            if (expanded.size() != 1) {
                throw ScenarioParseException.of(DiagnosticCode.REF_FRAGMENT, path, path + " id/visible require fragment '" + name + "' to expand to exactly one row");
            }
            expanded.set(0, applyCallSiteRowAttrs(expanded.get(0), callSiteId, callSiteVisible, path));
        }
        return List.copyOf(expanded);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> applyCallSiteRowAttrs(
            Map<String, Object> expandedRow,
            String callSiteId,
            Boolean callSiteVisible,
            String path
    ) {
        Object rowRaw = expandedRow.get("row");
        Map<String, Object> rowMap;
        if (rowRaw instanceof List<?> items) {
            rowMap = new LinkedHashMap<>();
            rowMap.put("items", new ArrayList<>(items));
        } else if (rowRaw instanceof Map<?, ?> existing) {
            rowMap = new LinkedHashMap<>((Map<String, Object>) existing);
        } else {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " expanded row.row must be a list or a mapping");
        }
        if (callSiteId != null) {
            if (rowMap.containsKey("id")) {
                throw ScenarioParseException.of(DiagnosticCode.REF_FRAGMENT, path + ".id", path + ".id conflicts with fragment row id");
            }
            rowMap.put("id", callSiteId);
        }
        if (callSiteVisible != null) {
            if (rowMap.containsKey("visible")) {
                throw ScenarioParseException.of(DiagnosticCode.REF_FRAGMENT, path + ".visible", path + ".visible conflicts with fragment row visible");
            }
            rowMap.put("visible", callSiteVisible);
        }
        Map<String, Object> wrapped = new LinkedHashMap<>();
        wrapped.put("row", rowMap);
        return wrapped;
    }

    private Map<String, String> parseArguments(Object raw, String path) {
        if (raw == null) {
            return Map.of();
        }
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
        }
        Map<String, String> arguments = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : mapRaw.entrySet()) {
            String key = String.valueOf(entry.getKey());
            if (key.isBlank()) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " has blank argument name");
            }
            Object value = entry.getValue();
            if (value == null) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + "." + key + " must not be null");
            }
            if (!(value instanceof String || value instanceof Number || value instanceof Boolean)) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + "." + key + " must be a scalar");
            }
            if (arguments.put(key, Objects.toString(value)) != null) {
                throw ScenarioParseException.of(DiagnosticCode.REF_FRAGMENT, path, path + " has duplicate argument: " + key);
            }
        }
        return Map.copyOf(arguments);
    }

    @SuppressWarnings("unchecked")
    private static Object deepCopy(Object node) {
        if (node instanceof Map<?, ?> map) {
            Map<String, Object> copy = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                copy.put(String.valueOf(entry.getKey()), deepCopy(entry.getValue()));
            }
            return copy;
        }
        if (node instanceof List<?> list) {
            List<Object> copy = new ArrayList<>(list.size());
            for (Object item : list) {
                copy.add(deepCopy(item));
            }
            return copy;
        }
        return node;
    }
}
