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

import online.digitilius.loom.engine.fragment.FragmentRegistry;
import online.digitilius.loom.engine.model.ScenarioCallDefinition;
import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.model.ScenarioInputDefinition;
import online.digitilius.loom.engine.model.ScenarioLoadSpec;
import online.digitilius.loom.engine.model.ScenarioStep;
import online.digitilius.loom.engine.model.ScenarioStepImage;
import online.digitilius.loom.engine.model.action.GotoAction;
import online.digitilius.loom.engine.model.dsl.ScenarioButtonItem;
import online.digitilius.loom.engine.model.dsl.ScenarioItem;
import online.digitilius.loom.engine.model.dsl.ScenarioPollItem;
import online.digitilius.loom.engine.model.dsl.ScenarioQuizItem;
import online.digitilius.loom.engine.model.dsl.ScenarioRow;
import online.digitilius.loom.engine.model.dsl.ScenarioToastSlotItem;
import online.digitilius.loom.engine.model.dsl.VisibleWhen;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.error.YAMLException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Turns scenario YAML into a {@link ScenarioDefinition}.
 *
 * <p>This is the supported entry point for a host that produces definitions itself - a
 * {@link online.digitilius.loom.engine.bootstrap.ScenarioDefinitionContributor} building a
 * scenario from a database row or a template, or a deployment tool validating a document before it
 * is shipped. The {@code load} overloads and the accepted YAML are stable; everything else in this
 * package is engine wiring.</p>
 *
 * <p>Every failure is a {@link ScenarioParseException} naming the document and the path inside it.
 * A loader instance is not thread-safe: create one per load or confine it to one thread.</p>
 *
 * <p>The class is final. Everything below the {@code load} overloads is private, so a subclass has
 * nothing to specialise, and being final also closes the finalizer attack on the partially
 * constructed instance left behind when the constructor rejects its argument.</p>
 */
public final class ScenarioYamlLoader {

    private static final Set<String> ROOT_FIELDS = Set.of("id", "start", "resumable", "steps", "header");
    private static final Set<String> STEP_FIELDS =
            Set.of("body", "actions", "input", "query", "next", "call", "image", "load");
    private static final Set<String> IMAGE_FIELDS = Set.of("classpath");
    private static final Set<String> CALL_FIELDS = Set.of("type", "id", "header", "in");
    private static final String STREAM_SOURCE = "<stream>";
    private static final String STRING_SOURCE = "<string>";

    private final Yaml yaml = ScenarioYamlFactory.newYaml();
    private final FragmentRegistry fragmentRegistry;
    private final FragmentResolver fragmentResolver;

    public ScenarioYamlLoader() {
        this(new FragmentRegistry());
    }

    public ScenarioYamlLoader(FragmentRegistry fragmentRegistry) {
        this.fragmentRegistry = Objects.requireNonNull(fragmentRegistry, "fragmentRegistry");
        this.fragmentResolver = new FragmentResolver(this.fragmentRegistry);
    }

    public ScenarioDefinition load(Path path) throws IOException {
        try (InputStream in = Files.newInputStream(path)) {
            return load(in, path.toString());
        }
    }

    public ScenarioDefinition load(InputStream in) {
        return load(in, STREAM_SOURCE);
    }

    public ScenarioDefinition loadFromString(String yamlContent) {
        if (yamlContent == null || yamlContent.isBlank()) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_ROOT, STRING_SOURCE, STRING_SOURCE + ": scenario YAML must not be blank");
        }
        return load(
                new java.io.ByteArrayInputStream(
                        yamlContent.getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                STRING_SOURCE);
    }

    /**
     * Loads a scenario from {@code in}, naming {@code source} in every error message. Callers that
     * have a file name, classpath location, or similar label should prefer this overload.
     */
    public ScenarioDefinition load(InputStream in, String source) {
        Object loaded;
        try {
            loaded = yaml.load(in);
        } catch (YAMLException ex) {
            throw ScenarioYamlFactory.invalidYaml(source, ex);
        }
        if (!(loaded instanceof Map<?, ?> raw)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_ROOT, source, source + ": scenario YAML root must be a mapping");
        }
        return parseScenario(YamlValues.castMap(raw), source);
    }

    private ScenarioDefinition parseScenario(Map<String, Object> root, String source) {
        String rootPath = source + ": root";
        YamlValues.rejectUnknown(root, ROOT_FIELDS, rootPath);
        String id = YamlValues.requireString(root, "id", rootPath + ".id");
        String start = YamlValues.requireString(root, "start", rootPath + ".start");
        boolean resumable = false;
        if (root.containsKey("resumable")) {
            resumable = YamlValues.asBoolean(root.get("resumable"), rootPath + ".resumable");
        }
        Object stepsRaw = root.get("steps");
        if (stepsRaw == null) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_REQUIRED, rootPath + ".steps", rootPath + ".steps is required");
        }
        if (!(stepsRaw instanceof Map<?, ?> stepsMapRaw)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, rootPath + ".steps", rootPath + ".steps must be a mapping");
        }
        Map<String, Object> stepsMap = YamlValues.castMap(stepsMapRaw);
        Map<String, ScenarioStep> steps = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : stepsMap.entrySet()) {
            steps.put(entry.getKey(), parseStep(entry.getValue(), source + ": steps." + entry.getKey()));
        }
        if (!steps.containsKey(start)) {
            throw ScenarioParseException.of(DiagnosticCode.REF_START, rootPath, rootPath + " start step not found: " + start);
        }
        validateStepNavigation(steps, source);
        validateGotoTargets(steps, source);
        ParsedHeader parsedHeader = parseHeader(root.get("header"), source + ": header");
        validateUniqueRowIds(parsedHeader.rows(), List.of(), source + ": header");
        for (Map.Entry<String, ScenarioStep> entry : steps.entrySet()) {
            validateToastSlots(
                    parsedHeader.rows(), entry.getValue().body(), source + ": steps." + entry.getKey());
        }
        return new ScenarioDefinition(id, start, resumable, parsedHeader.rows(), parsedHeader.image(), Map.copyOf(steps));
    }

    private record ParsedHeader(List<ScenarioRow> rows, ScenarioStepImage image) {
    }

    private ScenarioStep parseStep(Object raw, String path) {
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        YamlValues.rejectUnknown(map, STEP_FIELDS, path);
        List<ScenarioRow> body =
                parseRows(map.get("body"), path + ".body", false, ScenarioItemParser.Section.BODY);
        List<ScenarioRow> actions =
                parseRows(map.get("actions"), path + ".actions", true, ScenarioItemParser.Section.ACTIONS);
        validateUniqueRowIds(body, actions, path);
        validatePollItems(body, path + ".body");
        ScenarioInputDefinition input = ScenarioInputParser.parse(map.get("input"), path + ".input");
        String query = map.containsKey("query") ? YamlValues.asString(map.get("query"), path + ".query") : null;
        String next = map.containsKey("next")
                ? YamlValues.asNonBlankString(map.get("next"), path + ".next")
                : null;
        if (input != null && input.details() != null && next != null) {
            throw ScenarioParseException.of(DiagnosticCode.ROW_SHAPE, path + ".next", path + ".next is not allowed when input.details is set");
        }
        ScenarioCallDefinition call = parseCall(map.get("call"), path + ".call");
        ScenarioStepImage image = parseImage(map.get("image"), path + ".image");
        ScenarioLoadSpec load = parseLoad(map.get("load"), path + ".load");
        if (input != null && input.details() != null && input.commit() != null) {
            throw ScenarioParseException.of(DiagnosticCode.ROW_SHAPE, path + ".input.commit", path + ".input.commit is not allowed when input.details is set");
        }
        return new ScenarioStep(body, actions, input, query, next, call, image, load);
    }

    private ScenarioLoadSpec parseLoad(Object raw, String path) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof Map<?, ?>) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a string");
        }
        return new ScenarioLoadSpec(YamlValues.asNonBlankString(raw, path));
    }

    private ScenarioStepImage parseImage(Object raw, String path) {
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        YamlValues.rejectUnknown(map, IMAGE_FIELDS, path);
        if (!map.containsKey("classpath")) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_REQUIRED, path + ".classpath", path + ".classpath is required");
        }
        return new ScenarioStepImage(YamlValues.asNonBlankString(map.get("classpath"), path + ".classpath"));
    }

    private void validateStepNavigation(Map<String, ScenarioStep> steps, String source) {
        for (Map.Entry<String, ScenarioStep> entry : steps.entrySet()) {
            ScenarioStep step = entry.getValue();
            String path = source + ": steps." + entry.getKey();
            if (step.next() != null && !steps.containsKey(step.next())) {
                throw ScenarioParseException.of(DiagnosticCode.REF_STEP, path + ".next", path + ".next references unknown step: " + step.next());
            }
        }
    }

    private void validateGotoTargets(Map<String, ScenarioStep> steps, String source) {
        Set<String> stepIds = steps.keySet();
        for (Map.Entry<String, ScenarioStep> entry : steps.entrySet()) {
            String path = source + ": steps." + entry.getKey();
            validateGotoTargets(entry.getValue().body(), stepIds, path + ".body");
            validateGotoTargets(entry.getValue().actions(), stepIds, path + ".actions");
        }
    }

    private void validateGotoTargets(List<ScenarioRow> rows, Set<String> stepIds, String path) {
        for (ScenarioRow row : rows) {
            for (ScenarioItem item : row.items()) {
                if (item instanceof ScenarioButtonItem button
                        && button.action() instanceof GotoAction gotoAction
                        && !stepIds.contains(gotoAction.step())) {
                    throw ScenarioParseException.of(DiagnosticCode.REF_STEP, path, path + " goto references unknown step: " + gotoAction.step());
                }
            }
        }
    }

    private ScenarioCallDefinition parseCall(Object raw, String path) {
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        YamlValues.rejectUnknown(map, CALL_FIELDS, path);
        String type = YamlValues.requireString(map, "type", path + ".type");
        if (!"scenario".equals(type)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path + ".type", path + ".type must be scenario");
        }
        String id = YamlValues.asNonBlankString(map.get("id"), path + ".id");
        boolean headerInherit = HeaderInheritParser.parse(map.get("header"), path + ".header");
        List<String> in = InKeysParser.parseOptional(map.get("in"), path + ".in");
        return new ScenarioCallDefinition(id, headerInherit, in);
    }

    private void validateUniqueRowIds(List<ScenarioRow> body, List<ScenarioRow> actions, String path) {
        Set<String> seen = new HashSet<>();
        for (ScenarioRow row : body) {
            registerRowId(row, seen, path);
        }
        for (ScenarioRow row : actions) {
            registerRowId(row, seen, path);
        }
    }

    private void registerRowId(ScenarioRow row, Set<String> seen, String path) {
        String id = row.id();
        if (id == null || id.isBlank()) {
            return;
        }
        if (!seen.add(id)) {
            throw ScenarioParseException.of(DiagnosticCode.ROW_ID_DUPLICATE, path, path + " has duplicate row id: " + id);
        }
    }

    private ParsedHeader parseHeader(Object raw, String fieldName) {
        if (raw == null) {
            return new ParsedHeader(List.of(), null);
        }
        if (!(raw instanceof List<?> list)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, fieldName, fieldName + " must be a list");
        }
        List<ScenarioRow> rows = new ArrayList<>();
        ScenarioStepImage image = null;
        for (int i = 0; i < list.size(); i++) {
            String path = fieldName + "[" + i + "]";
            Object entry = list.get(i);
            if (!(entry instanceof Map<?, ?> mapRaw)) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
            }
            Map<String, Object> map = YamlValues.castMap(mapRaw);
            if (map.size() != 1) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " must contain exactly one key: row, fragment, or image");
            }
            if (map.containsKey("image")) {
                if (image != null) {
                    throw ScenarioParseException.of(DiagnosticCode.ROW_SHAPE, fieldName, fieldName + " must contain at most one image entry");
                }
                image = parseImage(map.get("image"), path + ".image");
                continue;
            }
            if (map.containsKey("fragment")) {
                List<Map<String, Object>> expanded = expandFragment(
                        map.get("fragment"), path, ScenarioItemParser.Section.HEADER);
                for (int j = 0; j < expanded.size(); j++) {
                    rows.add(parseRow(
                            expanded.get(j), path + ".expanded[" + j + "]", ScenarioItemParser.Section.HEADER));
                }
                continue;
            }
            if (map.containsKey("row")) {
                rows.add(parseRow(map, path, ScenarioItemParser.Section.HEADER));
                continue;
            }
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " must contain exactly one key: row, fragment, or image");
        }
        return new ParsedHeader(List.copyOf(rows), image);
    }

    private List<ScenarioRow> parseRows(
            Object raw, String fieldName, boolean optional, ScenarioItemParser.Section section) {
        if (raw == null) {
            if (optional) {
                return List.of();
            }
            throw ScenarioParseException.of(DiagnosticCode.YAML_REQUIRED, fieldName, fieldName + " is required");
        }
        if (!(raw instanceof List<?> list)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, fieldName, fieldName + " must be a list");
        }
        List<ScenarioRow> rows = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            String path = fieldName + "[" + i + "]";
            Object entry = list.get(i);
            if (!(entry instanceof Map<?, ?> mapRaw)) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
            }
            Map<String, Object> map = YamlValues.castMap(mapRaw);
            if (map.size() != 1) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " must contain exactly one key: row or fragment");
            }
            if (map.containsKey("fragment")) {
                List<Map<String, Object>> expanded = expandFragment(map.get("fragment"), path, section);
                for (int j = 0; j < expanded.size(); j++) {
                    rows.add(parseRow(expanded.get(j), path + ".expanded[" + j + "]", section));
                }
                continue;
            }
            if (map.containsKey("row")) {
                rows.add(parseRow(map, path, section));
                continue;
            }
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " must contain exactly one key: row or fragment");
        }
        return List.copyOf(rows);
    }

    /**
     * A header row takes the same fragment section as a body row: a fragment file declares
     * {@code body} or {@code actions} and knows nothing about headers.
     */
    private List<Map<String, Object>> expandFragment(
            Object raw, String path, ScenarioItemParser.Section section) {
        if (!(raw instanceof Map<?, ?> fragmentMapRaw)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path + ".fragment", path + ".fragment must be a mapping");
        }
        FragmentResolver.Section fragmentSection = section == ScenarioItemParser.Section.ACTIONS
                ? FragmentResolver.Section.ACTIONS
                : FragmentResolver.Section.BODY;
        return fragmentResolver.expand(YamlValues.castMap(fragmentMapRaw), fragmentSection, path + ".fragment");
    }

    private ScenarioRow parseRow(Object raw, String path, ScenarioItemParser.Section section) {
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping with a row key");
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        if (map.size() != 1 || !map.containsKey("row")) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " must contain exactly one key: row");
        }
        Object rowRaw = map.get("row");
        if (rowRaw instanceof List<?> itemsRaw) {
            return new ScenarioRow(ScenarioItemParser.parseRowItems(itemsRaw, path + ".row", section));
        }
        if (rowRaw instanceof Map<?, ?> rowMapRaw) {
            return parseMappingRow(YamlValues.castMap(rowMapRaw), path + ".row", section);
        }
        throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path + ".row", path + ".row must be a list or a mapping");
    }

    private ScenarioRow parseMappingRow(
            Map<String, Object> rowMap, String path, ScenarioItemParser.Section section) {
        List<?> itemsList = RowSyntax.requireItems(rowMap, path);
        String id = null;
        if (rowMap.containsKey("id")) {
            id = YamlValues.asNonBlankString(rowMap.get("id"), path + ".id");
        }
        boolean visible = true;
        if (rowMap.containsKey("visible")) {
            visible = YamlValues.asBoolean(rowMap.get("visible"), path + ".visible");
        }
        VisibleWhen visibleWhen = VisibleWhenParser.parse(rowMap.get("visibleWhen"), path + ".visibleWhen");
        return new ScenarioRow(
                id, visible, visibleWhen, ScenarioItemParser.parseRowItems(itemsList, path + ".items", section));
    }

    private void validatePollItems(List<ScenarioRow> body, String path) {
        int pollCount = 0;
        for (ScenarioRow row : body) {
            for (ScenarioItem item : row.items()) {
                if (item instanceof ScenarioPollItem || item instanceof ScenarioQuizItem) {
                    pollCount++;
                }
            }
        }
        if (pollCount > 1) {
            throw ScenarioParseException.of(DiagnosticCode.ROW_SHAPE, path, path + " must contain at most one poll or quiz item");
        }
    }

    /**
     * A rendered frame is the scenario header followed by the step body, and it carries at most one
     * inline toast placeholder. The header is counted together with the body even though a header
     * placeholder is already rejected while its row is parsed, so the limit stays a property of the
     * frame rather than of one section.
     */
    private void validateToastSlots(List<ScenarioRow> headerRows, List<ScenarioRow> body, String path) {
        int toastCount = countToastSlots(headerRows) + countToastSlots(body);
        if (toastCount > 1) {
            throw ScenarioParseException.of(DiagnosticCode.ROW_SHAPE, path, path + " must contain at most one toast placeholder");
        }
    }

    private int countToastSlots(List<ScenarioRow> rows) {
        int count = 0;
        for (ScenarioRow row : rows) {
            for (ScenarioItem item : row.items()) {
                if (item instanceof ScenarioToastSlotItem) {
                    count++;
                }
            }
        }
        return count;
    }
}
