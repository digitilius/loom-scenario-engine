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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import online.digitilius.loom.engine.fragment.FragmentRegistry;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Phase 0 P5: parser and JSON Schema must agree on accept/reject for every corpus document unless
 * marked {@code schema: exempt} (see {@code dsl-corpus/README.md}).
 */
class DslSchemaParityTest {

    private static final String CORPUS_ROOT = "dsl-corpus";
    private static final Yaml YAML = ScenarioYamlFactory.newYaml();
    private static final ObjectMapper JSON_MAPPER = new ObjectMapper();
    private static JsonSchema schema;

    @BeforeAll
    static void loadSchema() throws IOException {
        Path schemaPath = Path.of("..", "docs", "spec", "scenario-dsl-2.2.schema.json");
        try (InputStream in = Files.newInputStream(schemaPath)) {
            JsonNode schemaNode = JSON_MAPPER.readTree(in);
            JsonSchemaFactory factory = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012);
            schema = factory.getSchema(schemaNode);
        }
    }

    static Stream<CorpusCase> corpusCases() throws IOException {
        List<CorpusCase> cases = new ArrayList<>();
        ClassLoader cl = DslSchemaParityTest.class.getClassLoader();
        Path corpusBase = Path.of("src", "test", "resources", CORPUS_ROOT);
        addCategoryCases(cases, corpusBase.resolve("valid"), Category.VALID, cl);
        addCategoryCases(cases, corpusBase.resolve("invalid"), Category.INVALID, cl);
        addCategoryCases(cases, corpusBase.resolve("parser-only"), Category.PARSER_ONLY, cl);
        addExternalValidFixtures(cases, cl);
        addRepoExampleFixtures(cases);
        return cases.stream();
    }

    private static void addRepoExampleFixtures(List<CorpusCase> cases) {
        Path quickstart = Path.of("..", "examples", "quickstart", "src", "main", "resources", "scenarios", "scenario-home.yaml");
        if (Files.isRegularFile(quickstart)) {
            cases.add(new CorpusCase(
                    Category.VALID,
                    "examples/quickstart/scenario-home.yaml",
                    quickstart,
                    CorpusMeta.defaults(),
                    List.of()));
        }
        Path cafeDir = Path.of("..", "examples", "cafe", "src", "main", "resources", "scenarios");
        if (Files.isDirectory(cafeDir)) {
            try (Stream<Path> stream = Files.list(cafeDir)) {
                stream.filter(path -> path.toString().endsWith(".yaml"))
                        .sorted()
                        .forEach(path -> cases.add(new CorpusCase(
                                Category.VALID,
                                "examples/cafe/" + path.getFileName(),
                                path,
                                CorpusMeta.defaults(),
                                List.of())));
            } catch (IOException ex) {
                throw new IllegalStateException("Failed to list cafe scenarios", ex);
            }
        }
    }

    private static void addExternalValidFixtures(List<CorpusCase> cases, ClassLoader cl) {
        List<String> classpathResources = List.of(
                "scenarios/scenario-test-home.yaml",
                "scenarios/scenario-test-choice.yaml",
                "scenarios/scenario-test-boolean.yaml",
                "scenarios/scenario-test-default.yaml",
                "scenarios/scenario-test-other.yaml",
                "fragments/nav.yaml");
        for (String resource : classpathResources) {
            cases.add(new CorpusCase(
                    Category.VALID,
                    resource,
                    cl.getResource(resource),
                    readMeta(cl, resource + ".meta"),
                    externalFragments(cl, resource)));
        }
    }

    private static CorpusMeta readMeta(ClassLoader cl, String metaResource) {
        try (InputStream in = cl.getResourceAsStream(metaResource)) {
            if (in == null) {
                return CorpusMeta.defaults();
            }
            Properties properties = new Properties();
            properties.load(in);
            boolean schemaExempt = "exempt".equalsIgnoreCase(properties.getProperty("schema"));
            String reason = properties.getProperty("reason", "");
            String fragments = properties.getProperty("fragments", "");
            return new CorpusMeta(schemaExempt, reason, fragments);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read corpus meta: " + metaResource, ex);
        }
    }

    private static List<String> externalFragments(ClassLoader cl, String scenarioResource) {
        CorpusMeta meta = readMeta(cl, scenarioResource + ".meta");
        if (meta.fragmentsClasspath().isBlank()) {
            return List.of();
        }
        return List.of(meta.fragmentsClasspath());
    }

    private static void addCategoryCases(
            List<CorpusCase> cases, Path categoryDir, Category category, ClassLoader cl) throws IOException {
        if (!Files.isDirectory(categoryDir)) {
            return;
        }
        try (Stream<Path> stream = Files.list(categoryDir)) {
            stream.filter(path -> path.getFileName().toString().endsWith(".yaml"))
                    .sorted()
                    .forEach(path -> {
                        String relative = CORPUS_ROOT + "/" + categoryDir.getFileName() + "/" + path.getFileName();
                        CorpusMeta meta = readMetaForPath(path);
                        cases.add(new CorpusCase(category, relative, path, meta, fragmentPaths(categoryDir, meta)));
                    });
        }
    }

    private static CorpusMeta readMetaForPath(Path yamlPath) {
        Path metaPath = Path.of(yamlPath + ".meta");
        if (!Files.isRegularFile(metaPath)) {
            return CorpusMeta.defaults();
        }
        Properties properties = new Properties();
        try (InputStream in = Files.newInputStream(metaPath)) {
            properties.load(in);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read " + metaPath, ex);
        }
        boolean schemaExempt = "exempt".equalsIgnoreCase(properties.getProperty("schema"));
        String reason = properties.getProperty("reason", "");
        String fragments = properties.getProperty("fragments", "");
        return new CorpusMeta(schemaExempt, reason, fragments);
    }

    private static List<String> fragmentPaths(Path categoryDir, CorpusMeta meta) {
        if (meta.fragmentsClasspath().isBlank()) {
            return List.of();
        }
        return List.of(categoryDir.resolve(meta.fragmentsClasspath()).toString());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("corpusCases")
    void parserAndSchemaAgree(CorpusCase corpusCase) throws IOException {
        String yaml = readYaml(corpusCase);
        String source = corpusCase.displayName();

        boolean schemaValid = validateSchema(yaml);
        ParserOutcome parser = runParser(yaml, source, corpusCase);

        switch (corpusCase.category()) {
            case VALID -> {
                assertTrue(parser.parserAccepted(), () -> parser.detail());
                assertTrue(schemaValid, () -> "schema rejected valid corpus document: " + source);
            }
            case INVALID -> {
                assertFalse(parser.parserAccepted(), () -> "parser accepted invalid document: " + source);
                assertFalse(schemaValid, () -> "schema accepted invalid document: " + source);
            }
            case PARSER_ONLY -> {
                assertFalse(parser.parserAccepted(), () -> "parser must reject parser-only document: " + source);
                if (corpusCase.meta().schemaExempt()) {
                    assertFalse(corpusCase.meta().reason().isBlank(), "exempt entry needs reason: " + source);
                } else {
                    assertFalse(schemaValid, () -> "schema must reject parser-only document without exempt: " + source);
                }
            }
            default -> throw new IllegalStateException("Unhandled category: " + corpusCase.category());
        }
    }

    private static String readYaml(CorpusCase corpusCase) throws IOException {
        if (corpusCase.location() instanceof java.net.URL url) {
            try (InputStream in = url.openStream()) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
        }
        if (corpusCase.location() instanceof Path path) {
            return Files.readString(path);
        }
        throw new IllegalStateException("Unsupported location: " + corpusCase.location());
    }

    private static boolean validateSchema(String yamlText) throws IOException {
        Object loaded;
        try {
            loaded = YAML.load(yamlText);
        } catch (Exception ex) {
            return false;
        }
        if (!(loaded instanceof Map<?, ?> root)) {
            return false;
        }
        Map<String, Object> normalized = normalizeBooleanFormatKeys(YamlValues.castMap(root));
        JsonNode node = JSON_MAPPER.valueToTree(normalized);
        Set<ValidationMessage> messages = schema.validate(node);
        return messages.isEmpty();
    }

    /**
     * Mirrors engine normalisation for {@code field.boolean} keys (spec §2.6.1, schema-notes §1).
     */
    @SuppressWarnings("unchecked")
    static Map<String, Object> normalizeBooleanFormatKeys(Map<String, Object> map) {
        Map<String, Object> copy = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            Object value = entry.getValue();
            if ("boolean".equals(entry.getKey()) && value instanceof Map<?, ?> booleanMap) {
                copy.put(entry.getKey(), normalizeBooleanKeyMap(booleanMap));
            } else {
                copy.put(entry.getKey(), normalizeValue(value));
            }
        }
        return copy;
    }

    private static Map<String, Object> normalizeBooleanKeyMap(Map<?, ?> booleanMap) {
        Map<String, Object> normalized = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : booleanMap.entrySet()) {
            String key;
            if (entry.getKey() instanceof String stringKey) {
                key = stringKey;
            } else if (Boolean.TRUE.equals(entry.getKey())) {
                key = "yes";
            } else if (Boolean.FALSE.equals(entry.getKey())) {
                key = "no";
            } else {
                key = String.valueOf(entry.getKey());
            }
            normalized.put(key, normalizeValue(entry.getValue()));
        }
        return normalized;
    }

  @SuppressWarnings("unchecked")
    private static Object normalizeValue(Object value) {
        if (value instanceof Map<?, ?> map) {
            return normalizeBooleanFormatKeys(YamlValues.castMap(map));
        }
        if (value instanceof List<?> list) {
            List<Object> normalized = new ArrayList<>(list.size());
            for (Object element : list) {
                normalized.add(normalizeValue(element));
            }
            return normalized;
        }
        return value;
    }

    private static ParserOutcome runParser(String yaml, String source, CorpusCase corpusCase) {
        try {
            if (isFragmentDocument(yaml, source)) {
                FragmentRegistry registry = new FragmentRegistry();
                new FragmentYamlLoader().loadInto(
                        registry,
                        new java.io.ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)),
                        source);
                return ParserOutcome.ok();
            }
            FragmentRegistry fragments = new FragmentRegistry();
            for (String fragmentPath : corpusCase.fragmentPaths()) {
                if (fragmentPath.isBlank()) {
                    continue;
                }
                Path path = Path.of(fragmentPath);
                if (Files.isRegularFile(path)) {
                    new FragmentYamlLoader().loadInto(fragments, path);
                } else {
                    try (InputStream in = DslSchemaParityTest.class.getClassLoader().getResourceAsStream(fragmentPath)) {
                        if (in != null) {
                            new FragmentYamlLoader().loadInto(fragments, in, fragmentPath);
                        }
                    }
                }
            }
            ValidationReport report = ScenarioDocuments.validateYaml(source, yaml, fragments);
            if (corpusCase.category() == Category.VALID) {
                if (!report.ok()) {
                    return ParserOutcome.fail(report.issues().toString());
                }
                new ScenarioYamlLoader(fragments).loadFromString(yaml);
                return ParserOutcome.ok();
            }
            if (!report.ok()) {
                return ParserOutcome.fail(report.issues().toString());
            }
            new ScenarioYamlLoader(fragments).loadFromString(yaml);
            return ParserOutcome.ok();
        } catch (ScenarioParseException ex) {
            return ParserOutcome.fail(ex.getMessage());
        } catch (IOException ex) {
            return ParserOutcome.fail(ex.getMessage());
        }
    }

    private static boolean isFragmentDocument(String yaml, String source) {
        Object loaded;
        try {
            loaded = YAML.load(yaml);
        } catch (RuntimeException ex) {
            throw ScenarioParseException.of(
                    ScenarioYamlFactory.classifyYamlFailure(
                            ex instanceof org.yaml.snakeyaml.error.YAMLException yamlEx
                                    ? yamlEx
                                    : new org.yaml.snakeyaml.error.YAMLException(ex.getMessage(), ex)),
                    source,
                    source + " is not valid YAML: " + ex.getMessage());
        }
        return loaded instanceof Map<?, ?> map && map.containsKey("fragments");
    }

    enum Category {
        VALID,
        INVALID,
        PARSER_ONLY
    }

    record CorpusMeta(boolean schemaExempt, String reason, String fragmentsClasspath) {
        static CorpusMeta defaults() {
            return new CorpusMeta(false, "", "");
        }
    }

    record CorpusCase(
            Category category,
            String displayName,
            Object location,
            CorpusMeta meta,
            List<String> fragmentPaths) {
        @Override
        public String toString() {
            return displayName;
        }
    }

    private record ParserOutcome(boolean parserAccepted, String detail) {
        static ParserOutcome ok() {
            return new ParserOutcome(true, "accepted");
        }

        static ParserOutcome fail(String detail) {
            return new ParserOutcome(false, detail);
        }
    }
}