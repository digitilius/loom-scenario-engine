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
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.error.YAMLException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads a fragment YAML document into {@link FragmentRegistry}.
 *
 * <p>Fragments are discovered from the classpath during bootstrap; a host declares them as
 * resources rather than loading them itself.</p>
 */
@InternalApi
public class FragmentYamlLoader {

    private final Yaml yaml = ScenarioYamlFactory.newYaml();

    public void loadInto(FragmentRegistry registry, Path path) throws IOException {
        try (InputStream in = Files.newInputStream(path)) {
            loadInto(registry, in, path.toString());
        }
    }

    public void loadInto(FragmentRegistry registry, InputStream in, String source) {
        ParseContext ctx = ParseContext.failFast(source);
        Object loaded;
        try {
            loaded = yaml.load(in);
        } catch (YAMLException ex) {
            throw ScenarioYamlFactory.invalidYaml(source, ex);
        }
        if (loaded == null) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_ROOT, source, "Fragment YAML is empty in " + source);
        }
        if (!(loaded instanceof Map<?, ?> raw)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_ROOT, source, "Fragment YAML root must be a mapping in " + source);
        }
        Map<String, Object> root = YamlValues.castMap(raw);
        for (String key : root.keySet()) {
            if (!"fragments".equals(key)) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_UNKNOWN_FIELD, source, "Fragment YAML root has unknown field in " + source + ": " + key);
            }
        }
        Object fragmentsRaw = root.get("fragments");
        if (fragmentsRaw == null) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_REQUIRED, source, "fragments is required in " + source);
        }
        if (!(fragmentsRaw instanceof Map<?, ?> fragmentsMapRaw)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, source, "fragments must be a mapping in " + source);
        }
        Map<String, Object> fragmentsMap = YamlValues.castMap(fragmentsMapRaw);
        if (fragmentsMap.isEmpty()) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_ROOT, source, "fragments must not be empty in " + source);
        }
        for (Map.Entry<String, Object> entry : fragmentsMap.entrySet()) {
            registry.register(parseFragment(ctx, entry.getKey(), entry.getValue(), source + ".fragments." + entry.getKey()));
        }
    }

    private ScenarioFragment parseFragment(ParseContext ctx, String name, Object raw, String path) {
        if (name == null || name.isBlank()) {
            throw ScenarioParseException.of(DiagnosticCode.REF_FRAGMENT, path, "Fragment name must not be blank at " + path);
        }
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        for (String key : map.keySet()) {
            if (!"params".equals(key) && !"body".equals(key) && !"actions".equals(key)) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_UNKNOWN_FIELD, path, path + " has unknown field: " + key);
            }
        }
        if (map.containsKey("name")) {
            throw ScenarioParseException.of(
                    DiagnosticCode.YAML_UNKNOWN_FIELD,
                    path,
                    path + " must not contain a name field; name is the map key");
        }

        List<Map<String, Object>> body = parseRawRows(ctx, map.get("body"), path + ".body");
        List<Map<String, Object>> actions = parseRawRows(ctx, map.get("actions"), path + ".actions");
        if (body.isEmpty() && actions.isEmpty()) {
            throw ScenarioParseException.of(DiagnosticCode.REF_FRAGMENT, path, path + " must declare body and/or actions");
        }

        FragmentPlaceholders.rejectNestedFragments(ctx, body, path + ".body");
        FragmentPlaceholders.rejectNestedFragments(ctx, actions, path + ".actions");

        Set<String> declared = parseDeclaredParams(map.get("params"), path + ".params");
        Set<String> used = new LinkedHashSet<>();
        used.addAll(FragmentPlaceholders.collect(ctx, body));
        used.addAll(FragmentPlaceholders.collect(ctx, actions));
        if (!declared.equals(used)) {
            throw ScenarioParseException.of(DiagnosticCode.REF_FRAGMENT, path, path + " params mismatch: declared=" + declared + ", used placeholders=" + used);
        }

        return new ScenarioFragment(name, declared, body, actions);
    }

    private Set<String> parseDeclaredParams(Object raw, String path) {
        if (raw == null) {
            return Set.of();
        }
        if (!(raw instanceof List<?> list)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a list");
        }
        Set<String> params = new LinkedHashSet<>();
        for (int i = 0; i < list.size(); i++) {
            Object item = list.get(i);
            if (!(item instanceof String name) || name.isBlank()) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path + "[" + i + "]", path + "[" + i + "] must be a non-blank string");
            }
            if (!params.add(name)) {
                throw ScenarioParseException.of(DiagnosticCode.REF_FRAGMENT, path, path + " has duplicate parameter: " + name);
            }
        }
        return params;
    }

    private List<Map<String, Object>> parseRawRows(ParseContext ctx, Object raw, String path) {
        if (raw == null) {
            return List.of();
        }
        if (!(raw instanceof List<?> list)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a list");
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            Object item = list.get(i);
            if (!(item instanceof Map<?, ?> mapRaw)) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path + "[" + i + "]", path + "[" + i + "] must be a mapping");
            }
            Map<String, Object> map = YamlValues.castMap(mapRaw);
            if (map.size() != 1 || !map.containsKey("row")) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path + "[" + i + "]", path + "[" + i + "] must contain exactly one key: row");
            }
            Object rowRaw = map.get("row");
            if (rowRaw instanceof List<?>) {
                rows.add(Map.copyOf(map));
                continue;
            }
            if (rowRaw instanceof Map<?, ?> rowMapRaw) {
                Map<String, Object> rowMap = YamlValues.castMap(rowMapRaw);
                RowSyntax.requireItems(ctx, rowMap, path + "[" + i + "].row");
                RowSyntax.rejectVisibleTogether(ctx, rowMap, path + "[" + i + "].row");
                if (rowMap.containsKey("visible") && !(rowMap.get("visible") instanceof Boolean)) {
                    throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path + "[" + i + "]", path + "[" + i + "].row.visible must be a boolean");
                }
                if (rowMap.containsKey("id")) {
                    Object idRaw = rowMap.get("id");
                    if (!(idRaw instanceof String id) || id.isBlank()) {
                        throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path + "[" + i + "]", path + "[" + i + "].row.id must be a non-blank string");
                    }
                }
                rows.add(Map.copyOf(map));
                continue;
            }
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path + "[" + i + "]", path + "[" + i + "].row must be a list or a mapping");
        }
        return List.copyOf(rows);
    }
}
