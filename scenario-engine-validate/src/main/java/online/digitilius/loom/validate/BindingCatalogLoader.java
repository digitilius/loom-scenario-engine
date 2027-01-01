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

package online.digitilius.loom.validate;

import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * SnakeYAML reader for {@link BindingCatalog} files.
 */
final class BindingCatalogLoader {

    private static final Set<String> ROOT_FIELDS = Set.of("scenarios");
    private static final Set<String> SCENARIO_FIELDS = Set.of(
            "controller",
            "actions",
            "commit",
            "loads",
            "sources",
            "enums",
            "stepHandlers",
            "contextKeys");

    private BindingCatalogLoader() {
    }

    static BindingCatalog load(Path file) throws IOException {
        if (!Files.isRegularFile(file)) {
            throw new IOException("Bindings file not found: " + file);
        }
        Object loaded;
        try (InputStream in = Files.newInputStream(file)) {
            loaded = yaml().load(in);
        } catch (YAMLException ex) {
            throw new BindingCatalogException("Invalid bindings YAML " + file + ": " + ex.getMessage());
        }
        if (!(loaded instanceof Map<?, ?> root)) {
            throw new BindingCatalogException("Bindings catalog root must be a mapping: " + file);
        }
        rejectUnknown(root, ROOT_FIELDS, "root");
        Object scenariosNode = root.get("scenarios");
        if (scenariosNode == null) {
            throw new BindingCatalogException("Bindings catalog requires scenarios: " + file);
        }
        if (!(scenariosNode instanceof Map<?, ?> scenariosMap)) {
            throw new BindingCatalogException("Bindings catalog scenarios must be a mapping: " + file);
        }
        Map<String, ScenarioBindings> scenarios = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : scenariosMap.entrySet()) {
            String id = requireName(entry.getKey(), "scenario id");
            if (scenarios.containsKey(id)) {
                throw new BindingCatalogException("Duplicate scenario id in bindings catalog: " + id);
            }
            scenarios.put(id, parseScenario(id, entry.getValue()));
        }
        return new BindingCatalog(scenarios);
    }

    private static ScenarioBindings parseScenario(String id, Object node) {
        if (!(node instanceof Map<?, ?> map)) {
            throw new BindingCatalogException("Bindings for scenario " + id + " must be a mapping");
        }
        rejectUnknown(map, SCENARIO_FIELDS, "scenarios." + id);
        boolean controller = true;
        if (map.containsKey("controller")) {
            Object value = map.get("controller");
            if (!(value instanceof Boolean flag)) {
                throw new BindingCatalogException(
                        "scenarios." + id + ".controller must be a boolean");
            }
            controller = flag;
        }
        return new ScenarioBindings(
                controller,
                stringSet(map, "actions", id),
                stringSet(map, "commit", id),
                stringSet(map, "loads", id),
                stringSet(map, "sources", id),
                stringSet(map, "enums", id),
                map.containsKey("stepHandlers") ? stringList(map.get("stepHandlers"), id, "stepHandlers") : null,
                map.containsKey("contextKeys") ? stringSet(map, "contextKeys", id) : null);
    }

    private static Set<String> stringSet(Map<?, ?> map, String key, String scenarioId) {
        if (!map.containsKey(key) || map.get(key) == null) {
            return Set.of();
        }
        return new LinkedHashSet<>(stringList(map.get(key), scenarioId, key));
    }

    private static List<String> stringList(Object node, String scenarioId, String key) {
        if (!(node instanceof List<?> list)) {
            throw new BindingCatalogException("scenarios." + scenarioId + "." + key + " must be a list");
        }
        List<String> names = new ArrayList<>(list.size());
        Set<String> seen = new LinkedHashSet<>();
        for (Object item : list) {
            String name = requireName(item, "scenarios." + scenarioId + "." + key);
            if (!seen.add(name)) {
                throw new BindingCatalogException(
                        "Duplicate name " + name + " in scenarios." + scenarioId + "." + key);
            }
            names.add(name);
        }
        return names;
    }

    private static String requireName(Object value, String path) {
        if (!(value instanceof String text) || text.isBlank()) {
            throw new BindingCatalogException(path + " must be a non-blank string");
        }
        return text;
    }

    private static void rejectUnknown(Map<?, ?> map, Set<String> allowed, String path) {
        for (Object key : map.keySet()) {
            if (!(key instanceof String name) || !allowed.contains(name)) {
                throw new BindingCatalogException("Unknown field " + key + " in bindings " + path);
            }
        }
    }

    private static Yaml yaml() {
        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        return new Yaml(new SafeConstructor(options));
    }
}
