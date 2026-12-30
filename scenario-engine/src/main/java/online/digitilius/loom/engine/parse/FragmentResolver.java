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
    public List<Map<String, Object>> expand(Map<String, Object> fragmentNode, Section section, String path) {
        return expand(ParseContext.failFast(path), fragmentNode, section, path);
    }

    /**
     * Same expansion as {@link #expand(Map, Section, String)}, reporting issues through {@code ctx}.
     * Collect mode returns an empty list when this reference cannot expand, so neighbouring
     * fragment references of the same document still run.
     */
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> expand(
            ParseContext ctx,
            Map<String, Object> fragmentNode,
            Section section,
            String path
    ) {
        Objects.requireNonNull(fragmentNode, "fragmentNode");
        for (String key : fragmentNode.keySet()) {
            if (!"name".equals(key) && !"arguments".equals(key)
                    && !"id".equals(key) && !"visible".equals(key)) {
                ctx.fail(DiagnosticCode.YAML_UNKNOWN_FIELD, path, path + " has unknown field: " + key);
            }
        }
        String name = null;
        if (!fragmentNode.containsKey("name")) {
            ctx.fail(DiagnosticCode.YAML_REQUIRED, path + ".name", path + ".name is required");
        } else {
            Object nameRaw = fragmentNode.get("name");
            if (!(nameRaw instanceof String text) || text.isBlank()) {
                ctx.fail(DiagnosticCode.YAML_TYPE, path + ".name", path + ".name must be a non-blank string");
            } else {
                name = text;
            }
        }

        String callSiteId = null;
        if (fragmentNode.containsKey("id")) {
            Object idRaw = fragmentNode.get("id");
            if (!(idRaw instanceof String id) || id.isBlank()) {
                ctx.fail(DiagnosticCode.YAML_TYPE, path + ".id", path + ".id must be a non-blank string");
            } else {
                callSiteId = id;
            }
        }
        Boolean callSiteVisible = null;
        if (fragmentNode.containsKey("visible")) {
            Object visibleRaw = fragmentNode.get("visible");
            if (!(visibleRaw instanceof Boolean visible)) {
                ctx.fail(DiagnosticCode.YAML_TYPE, path + ".visible", path + ".visible must be a boolean");
            } else {
                callSiteVisible = visible;
            }
        }

        if (name == null) {
            if (ctx.collecting()) {
                parseArguments(ctx, fragmentNode.get("arguments"), path + ".arguments");
            }
            return List.of();
        }
        ScenarioFragment fragment = registry.find(name).orElse(null);
        if (fragment == null) {
            ctx.fail(DiagnosticCode.REF_FRAGMENT, path, "Unknown fragment: " + name);
            if (ctx.collecting()) {
                parseArguments(ctx, fragmentNode.get("arguments"), path + ".arguments");
            }
            return List.of();
        }
        List<Map<String, Object>> sectionRows = section == Section.BODY
                ? fragment.bodyRowsRaw()
                : fragment.actionsRowsRaw();
        if (sectionRows.isEmpty()) {
            ctx.fail(DiagnosticCode.REF_FRAGMENT, path, path + " references fragment '" + name + "' which has no " + section.name().toLowerCase()
                            + " rows");
            if (ctx.collecting()) {
                parseArguments(ctx, fragmentNode.get("arguments"), path + ".arguments");
            }
            return List.of();
        }

        Map<String, String> arguments = parseArguments(ctx, fragmentNode.get("arguments"), path + ".arguments");
        Set<String> provided = arguments.keySet();
        Set<String> declared = fragment.declaredParams();
        if (!declared.equals(provided)) {
            ctx.fail(DiagnosticCode.REF_FRAGMENT, path, path + " arguments mismatch for fragment '" + name + "': declared=" + declared
                            + ", provided=" + provided);
            return List.of();
        }

        List<Map<String, Object>> expanded = new ArrayList<>(sectionRows.size());
        for (int i = 0; i < sectionRows.size(); i++) {
            Object substituted = FragmentPlaceholders.substitute(
                    ctx,
                    deepCopy(sectionRows.get(i)),
                    arguments,
                    path + ".expanded[" + i + "]");
            expanded.add((Map<String, Object>) substituted);
        }
        if (callSiteId != null || callSiteVisible != null) {
            if (expanded.size() != 1) {
                ctx.fail(DiagnosticCode.REF_FRAGMENT, path, path + " id/visible require fragment '" + name + "' to expand to exactly one row");
                return List.copyOf(expanded);
            }
            Map<String, Object> attributed = applyCallSiteRowAttrs(ctx, expanded.get(0), callSiteId, callSiteVisible, path);
            if (attributed == null) {
                return List.of();
            }
            expanded.set(0, attributed);
        }
        return List.copyOf(expanded);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> applyCallSiteRowAttrs(
            ParseContext ctx,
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
            ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " expanded row.row must be a list or a mapping");
            return null;
        }
        if (callSiteId != null) {
            if (rowMap.containsKey("id")) {
                ctx.fail(DiagnosticCode.REF_FRAGMENT, path + ".id", path + ".id conflicts with fragment row id");
                return null;
            }
            rowMap.put("id", callSiteId);
        }
        if (callSiteVisible != null) {
            if (rowMap.containsKey("visible")) {
                ctx.fail(DiagnosticCode.REF_FRAGMENT, path + ".visible", path + ".visible conflicts with fragment row visible");
                return null;
            }
            rowMap.put("visible", callSiteVisible);
        }
        Map<String, Object> wrapped = new LinkedHashMap<>();
        wrapped.put("row", rowMap);
        return wrapped;
    }

    private Map<String, String> parseArguments(ParseContext ctx, Object raw, String path) {
        if (raw == null) {
            return Map.of();
        }
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
            return Map.of();
        }
        Map<String, String> arguments = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : mapRaw.entrySet()) {
            String key = String.valueOf(entry.getKey());
            if (key.isBlank()) {
                ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " has blank argument name");
                continue;
            }
            Object value = entry.getValue();
            if (value == null) {
                ctx.fail(DiagnosticCode.YAML_TYPE, path, path + "." + key + " must not be null");
                continue;
            }
            if (!(value instanceof String || value instanceof Number || value instanceof Boolean)) {
                ctx.fail(DiagnosticCode.YAML_TYPE, path, path + "." + key + " must be a scalar");
                continue;
            }
            if (arguments.put(key, Objects.toString(value)) != null) {
                ctx.fail(DiagnosticCode.REF_FRAGMENT, path, path + " has duplicate argument: " + key);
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
