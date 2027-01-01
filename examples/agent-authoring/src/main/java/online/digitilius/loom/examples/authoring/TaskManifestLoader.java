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

package online.digitilius.loom.examples.authoring;

import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Loads {@code task.yaml} manifests from {@code recorded/<task-id>/}.
 */
public final class TaskManifestLoader {

    private static final Yaml YAML = new Yaml();

    private TaskManifestLoader() {
    }

    public static List<TaskManifest> loadAll(Path recordedRoot) throws IOException {
        if (!Files.isDirectory(recordedRoot)) {
            throw new IOException("Recorded tasks root not found: " + recordedRoot);
        }
        List<TaskManifest> manifests = new ArrayList<>();
        try (Stream<Path> dirs = Files.list(recordedRoot)) {
            List<Path> taskDirs = dirs.filter(Files::isDirectory).sorted().toList();
            for (Path taskDir : taskDirs) {
                Path manifestPath = taskDir.resolve("task.yaml");
                if (!Files.isRegularFile(manifestPath)) {
                    continue;
                }
                manifests.add(load(taskDir.getFileName().toString(), manifestPath));
            }
        }
        return manifests;
    }

    static TaskManifest load(String taskId, Path manifestPath) throws IOException {
        Map<String, Object> root;
        try (InputStream in = Files.newInputStream(manifestPath)) {
            root = YAML.load(in);
        }
        if (root == null) {
            throw new IOException("Empty manifest: " + manifestPath);
        }
        String level = stringField(root, "level", manifestPath);
        String fragments = optionalString(root, "fragments");
        List<AttemptExpectation> attempts = parseAttempts(root.get("attempts"), manifestPath);
        return new TaskManifest(taskId, level, fragments, attempts);
    }

    @SuppressWarnings("unchecked")
    private static List<AttemptExpectation> parseAttempts(Object raw, Path manifestPath) throws IOException {
        if (!(raw instanceof List<?> list)) {
            throw new IOException("Manifest must contain attempts list: " + manifestPath);
        }
        List<AttemptExpectation> attempts = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> map)) {
                throw new IOException("Each attempt must be a mapping in " + manifestPath);
            }
            String label = stringField(map, "id", manifestPath);
            String scenario = optionalString(map, "scenario");
            String scenariosDir = optionalString(map, "scenariosDir");
            boolean fragmentsExplicit = map.containsKey("fragments");
            String fragments = optionalString(map, "fragments");
            boolean expectOk = boolField(map, "expectOk", manifestPath);
            List<String> codes = stringList(map.get("codes"));
            if (scenario == null && scenariosDir == null) {
                throw new IOException("Attempt " + label + " needs scenario or scenariosDir in " + manifestPath);
            }
            if (scenario != null && scenariosDir != null) {
                throw new IOException("Attempt " + label + " cannot set both scenario and scenariosDir");
            }
            attempts.add(new AttemptExpectation(
                    label, scenario, scenariosDir, fragments, fragmentsExplicit, expectOk, codes));
        }
        return attempts;
    }

    private static String stringField(Map<?, ?> map, String key, Path manifestPath) throws IOException {
        Object value = map.get(key);
        if (value == null) {
            throw new IOException("Missing '" + key + "' in " + manifestPath);
        }
        return Objects.toString(value);
    }

    private static boolean boolField(Map<?, ?> map, String key, Path manifestPath) throws IOException {
        Object value = map.get(key);
        if (!(value instanceof Boolean bool)) {
            throw new IOException("Missing or invalid boolean '" + key + "' in " + manifestPath);
        }
        return bool;
    }

    private static String optionalString(Map<?, ?> map, String key) {
        Object value = map.get(key);
        if (value == null) {
            return null;
        }
        String text = Objects.toString(value);
        return text.isBlank() ? null : text;
    }

    @SuppressWarnings("unchecked")
    private static List<String> stringList(Object raw) {
        if (raw == null) {
            return List.of();
        }
        if (!(raw instanceof List<?> list)) {
            throw new IllegalArgumentException("codes must be a YAML list");
        }
        return list.stream().map(Objects::toString).toList();
    }
}