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
import java.util.LinkedHashSet;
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
 * is shipped. The {@code load} overloads and the accepted YAML are stable. Collect-all validation
 * of documents is {@link ScenarioDocuments}.</p>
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
        ParseContext ctx = ParseContext.failFast(source);
        ScenarioDefinition definition = parseScenario(ctx, YamlValues.castMap(raw), source);
        if (definition == null) {
            throw new IllegalStateException("fail-fast parse produced no definition and no exception");
        }
        return definition;
    }

    /**
     * Collects every issue of one scenario document. Used by {@link ScenarioDocuments} and tests.
     * {@link #load} stays fail-fast and still throws on the first issue.
     */
    ValidationReport collectFromString(String yamlContent) {
        return collectDocumentFromString(yamlContent, STRING_SOURCE).report();
    }

    /**
     * Collects every issue of one scenario document named {@code source}.
     */
    ValidationReport collect(InputStream in, String source) {
        return collectDocument(in, source).report();
    }

    ParsedDocument collectDocumentFromString(String yamlContent, String source) {
        String label = source == null || source.isBlank() ? STRING_SOURCE : source;
        if (yamlContent == null || yamlContent.isBlank()) {
            ParseContext ctx = ParseContext.collect(label);
            ctx.fail(DiagnosticCode.YAML_ROOT, label, label + ": scenario YAML must not be blank");
            return new ParsedDocument(ctx.report(), null);
        }
        return collectDocument(
                new java.io.ByteArrayInputStream(
                        yamlContent.getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                label);
    }

    ParsedDocument collectDocument(InputStream in, String source) {
        ParseContext ctx = ParseContext.collect(source);
        Object loaded;
        try {
            loaded = yaml.load(in);
        } catch (YAMLException ex) {
            ctx.add(ScenarioYamlFactory.invalidYaml(source, ex));
            return new ParsedDocument(ctx.report(), null);
        }
        if (!(loaded instanceof Map<?, ?> raw)) {
            ctx.fail(DiagnosticCode.YAML_ROOT, source, source + ": scenario YAML root must be a mapping");
            return new ParsedDocument(ctx.report(), null);
        }
        ScenarioDefinition definition = parseScenario(ctx, YamlValues.castMap(raw), source);
        return new ParsedDocument(ctx.report(), definition);
    }

    /**
     * Collect-all parse of one document. {@code definition} is present when {@code id},
     * {@code start}, and {@code steps} could be read, even if other issues were recorded.
     */
    record ParsedDocument(ValidationReport report, ScenarioDefinition definition) {
    }

    private ScenarioDefinition parseScenario(ParseContext ctx, Map<String, Object> root, String source) {
        String rootPath = source + ": root";
        YamlValues.rejectUnknown(ctx, root, ROOT_FIELDS, rootPath);
        String id = YamlValues.requireString(ctx, root, "id", rootPath + ".id");
        String start = YamlValues.requireString(ctx, root, "start", rootPath + ".start");
        boolean resumable = false;
        if (root.containsKey("resumable")) {
            resumable = YamlValues.asBoolean(ctx, root.get("resumable"), rootPath + ".resumable")
                    .orElse(false);
        }
        Object stepsRaw = root.get("steps");
        Map<String, ScenarioStep> steps = new LinkedHashMap<>();
        Set<String> declaredSteps = new LinkedHashSet<>();
        boolean stepsUsable = false;
        if (stepsRaw == null) {
            ctx.fail(DiagnosticCode.YAML_REQUIRED, rootPath + ".steps", rootPath + ".steps is required");
        } else if (!(stepsRaw instanceof Map<?, ?> stepsMapRaw)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, rootPath + ".steps", rootPath + ".steps must be a mapping");
        } else {
            stepsUsable = true;
            Map<String, Object> stepsMap = YamlValues.castMap(stepsMapRaw);
            for (Map.Entry<String, Object> entry : stepsMap.entrySet()) {
                declaredSteps.add(entry.getKey());
                ScenarioStep step = parseStep(ctx, entry.getValue(), source + ": steps." + entry.getKey());
                if (step != null) {
                    steps.put(entry.getKey(), step);
                }
            }
        }
        if (stepsUsable && start != null && !declaredSteps.contains(start)) {
            ctx.fail(DiagnosticCode.REF_START, rootPath, rootPath + " start step not found: " + start);
        }
        if (stepsUsable) {
            validateStepNavigation(ctx, steps, declaredSteps, source);
            validateGotoTargets(ctx, steps, declaredSteps, source);
        }
        ParsedHeader parsedHeader = parseHeader(ctx, root.get("header"), source + ": header");
        validateUniqueRowIds(ctx, parsedHeader.rows(), List.of(), source + ": header");
        for (Map.Entry<String, ScenarioStep> entry : steps.entrySet()) {
            validateToastSlots(
                    ctx, parsedHeader.rows(), entry.getValue().body(), source + ": steps." + entry.getKey());
        }
        // Fail-fast already threw on the first issue. Collect keeps a definition whenever the
        // document is structurally usable so L2 can still check call targets.
        if (id == null || start == null || !stepsUsable) {
            return null;
        }
        return new ScenarioDefinition(id, start, resumable, parsedHeader.rows(), parsedHeader.image(), Map.copyOf(steps));
    }

    private record ParsedHeader(List<ScenarioRow> rows, ScenarioStepImage image) {
    }

    private ScenarioStep parseStep(ParseContext ctx, Object raw, String path) {
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
            return null;
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        YamlValues.rejectUnknown(ctx, map, STEP_FIELDS, path);
        List<ScenarioRow> body =
                parseRows(ctx, map.get("body"), path + ".body", false, ScenarioItemParser.Section.BODY);
        List<ScenarioRow> actions =
                parseRows(ctx, map.get("actions"), path + ".actions", true, ScenarioItemParser.Section.ACTIONS);
        if (body == null) {
            body = List.of();
        }
        if (actions == null) {
            actions = List.of();
        }
        validateUniqueRowIds(ctx, body, actions, path);
        validatePollItems(ctx, body, path + ".body");
        ScenarioInputDefinition input = ScenarioInputParser.parse(ctx, map.get("input"), path + ".input");
        String query = null;
        if (map.containsKey("query")) {
            query = YamlValues.asString(ctx, map.get("query"), path + ".query");
        }
        String next = map.containsKey("next")
                ? YamlValues.asNonBlankString(ctx, map.get("next"), path + ".next")
                : null;
        if (input != null && input.details() != null && next != null) {
            ctx.fail(DiagnosticCode.ROW_SHAPE, path + ".next", path + ".next is not allowed when input.details is set");
        }
        ScenarioCallDefinition call = parseCall(ctx, map.get("call"), path + ".call");
        ScenarioStepImage image = parseImage(ctx, map.get("image"), path + ".image");
        ScenarioLoadSpec load = parseLoad(ctx, map.get("load"), path + ".load");
        if (input != null && input.details() != null && input.commit() != null) {
            ctx.fail(DiagnosticCode.ROW_SHAPE, path + ".input.commit", path + ".input.commit is not allowed when input.details is set");
        }
        return new ScenarioStep(body, actions, input, query, next, call, image, load);
    }

    private ScenarioLoadSpec parseLoad(ParseContext ctx, Object raw, String path) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof Map<?, ?>) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a string");
            return null;
        }
        String name = YamlValues.asNonBlankString(ctx, raw, path);
        return name == null ? null : new ScenarioLoadSpec(name);
    }

    private ScenarioStepImage parseImage(ParseContext ctx, Object raw, String path) {
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
            return null;
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        YamlValues.rejectUnknown(ctx, map, IMAGE_FIELDS, path);
        if (!map.containsKey("classpath")) {
            ctx.fail(DiagnosticCode.YAML_REQUIRED, path + ".classpath", path + ".classpath is required");
            return null;
        }
        String classpath = YamlValues.asNonBlankString(ctx, map.get("classpath"), path + ".classpath");
        return classpath == null ? null : new ScenarioStepImage(classpath);
    }

    private void validateStepNavigation(
            ParseContext ctx,
            Map<String, ScenarioStep> steps,
            Set<String> declaredSteps,
            String source
    ) {
        for (Map.Entry<String, ScenarioStep> entry : steps.entrySet()) {
            ScenarioStep step = entry.getValue();
            String path = source + ": steps." + entry.getKey();
            if (step.next() != null && !declaredSteps.contains(step.next())) {
                ctx.fail(DiagnosticCode.REF_STEP, path + ".next", path + ".next references unknown step: " + step.next());
            }
        }
    }

    private void validateGotoTargets(
            ParseContext ctx,
            Map<String, ScenarioStep> steps,
            Set<String> declaredSteps,
            String source
    ) {
        for (Map.Entry<String, ScenarioStep> entry : steps.entrySet()) {
            String path = source + ": steps." + entry.getKey();
            validateGotoTargets(ctx, entry.getValue().body(), declaredSteps, path + ".body");
            validateGotoTargets(ctx, entry.getValue().actions(), declaredSteps, path + ".actions");
        }
    }

    private void validateGotoTargets(
            ParseContext ctx,
            List<ScenarioRow> rows,
            Set<String> declaredSteps,
            String path
    ) {
        for (ScenarioRow row : rows) {
            for (ScenarioItem item : row.items()) {
                if (item instanceof ScenarioButtonItem button
                        && button.action() instanceof GotoAction gotoAction
                        && !declaredSteps.contains(gotoAction.step())) {
                    ctx.fail(DiagnosticCode.REF_STEP, path, path + " goto references unknown step: " + gotoAction.step());
                }
            }
        }
    }

    private ScenarioCallDefinition parseCall(ParseContext ctx, Object raw, String path) {
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
            return null;
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        YamlValues.rejectUnknown(ctx, map, CALL_FIELDS, path);
        String type = YamlValues.requireString(ctx, map, "type", path + ".type");
        if (type != null && !"scenario".equals(type)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path + ".type", path + ".type must be scenario");
        }
        String id = YamlValues.asNonBlankString(ctx, map.get("id"), path + ".id");
        boolean headerInherit = HeaderInheritParser.parse(ctx, map.get("header"), path + ".header");
        List<String> in = InKeysParser.parseOptional(ctx, map.get("in"), path + ".in");
        if (type == null || !"scenario".equals(type) || id == null) {
            return null;
        }
        return new ScenarioCallDefinition(id, headerInherit, in);
    }

    private void validateUniqueRowIds(
            ParseContext ctx,
            List<ScenarioRow> body,
            List<ScenarioRow> actions,
            String path
    ) {
        Set<String> seen = new HashSet<>();
        for (ScenarioRow row : body) {
            registerRowId(ctx, row, seen, path);
        }
        for (ScenarioRow row : actions) {
            registerRowId(ctx, row, seen, path);
        }
    }

    private void registerRowId(ParseContext ctx, ScenarioRow row, Set<String> seen, String path) {
        String id = row.id();
        if (id == null || id.isBlank()) {
            return;
        }
        if (!seen.add(id)) {
            ctx.fail(DiagnosticCode.ROW_ID_DUPLICATE, path, path + " has duplicate row id: " + id);
        }
    }

    private ParsedHeader parseHeader(ParseContext ctx, Object raw, String fieldName) {
        if (raw == null) {
            return new ParsedHeader(List.of(), null);
        }
        if (!(raw instanceof List<?> list)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, fieldName, fieldName + " must be a list");
            return new ParsedHeader(List.of(), null);
        }
        List<ScenarioRow> rows = new ArrayList<>();
        ScenarioStepImage image = null;
        for (int i = 0; i < list.size(); i++) {
            String path = fieldName + "[" + i + "]";
            Object entry = list.get(i);
            if (!(entry instanceof Map<?, ?> mapRaw)) {
                ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
                continue;
            }
            Map<String, Object> map = YamlValues.castMap(mapRaw);
            if (map.size() != 1) {
                ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " must contain exactly one key: row, fragment, or image");
                continue;
            }
            if (map.containsKey("image")) {
                if (image != null) {
                    ctx.fail(DiagnosticCode.ROW_SHAPE, fieldName, fieldName + " must contain at most one image entry");
                    continue;
                }
                image = parseImage(ctx, map.get("image"), path + ".image");
                continue;
            }
            if (map.containsKey("fragment")) {
                List<Map<String, Object>> expanded = expandFragment(
                        ctx, map.get("fragment"), path, ScenarioItemParser.Section.HEADER);
                for (int j = 0; j < expanded.size(); j++) {
                    ScenarioRow row = parseRow(
                            ctx, expanded.get(j), path + ".expanded[" + j + "]", ScenarioItemParser.Section.HEADER);
                    if (row != null) {
                        rows.add(row);
                    }
                }
                continue;
            }
            if (map.containsKey("row")) {
                ScenarioRow row = parseRow(ctx, map, path, ScenarioItemParser.Section.HEADER);
                if (row != null) {
                    rows.add(row);
                }
                continue;
            }
            ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " must contain exactly one key: row, fragment, or image");
        }
        return new ParsedHeader(List.copyOf(rows), image);
    }

    private List<ScenarioRow> parseRows(
            ParseContext ctx,
            Object raw,
            String fieldName,
            boolean optional,
            ScenarioItemParser.Section section
    ) {
        if (raw == null) {
            if (optional) {
                return List.of();
            }
            ctx.fail(DiagnosticCode.YAML_REQUIRED, fieldName, fieldName + " is required");
            return null;
        }
        if (!(raw instanceof List<?> list)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, fieldName, fieldName + " must be a list");
            return null;
        }
        List<ScenarioRow> rows = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            String path = fieldName + "[" + i + "]";
            Object entry = list.get(i);
            if (!(entry instanceof Map<?, ?> mapRaw)) {
                ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
                continue;
            }
            Map<String, Object> map = YamlValues.castMap(mapRaw);
            if (map.size() != 1) {
                ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " must contain exactly one key: row or fragment");
                continue;
            }
            if (map.containsKey("fragment")) {
                List<Map<String, Object>> expanded = expandFragment(ctx, map.get("fragment"), path, section);
                for (int j = 0; j < expanded.size(); j++) {
                    ScenarioRow row = parseRow(ctx, expanded.get(j), path + ".expanded[" + j + "]", section);
                    if (row != null) {
                        rows.add(row);
                    }
                }
                continue;
            }
            if (map.containsKey("row")) {
                ScenarioRow row = parseRow(ctx, map, path, section);
                if (row != null) {
                    rows.add(row);
                }
                continue;
            }
            ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " must contain exactly one key: row or fragment");
        }
        return List.copyOf(rows);
    }

    /**
     * A header row takes the same fragment section as a body row: a fragment file declares
     * {@code body} or {@code actions} and knows nothing about headers.
     */
    private List<Map<String, Object>> expandFragment(
            ParseContext ctx,
            Object raw,
            String path,
            ScenarioItemParser.Section section
    ) {
        if (!(raw instanceof Map<?, ?> fragmentMapRaw)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path + ".fragment", path + ".fragment must be a mapping");
            return List.of();
        }
        FragmentResolver.Section fragmentSection = section == ScenarioItemParser.Section.ACTIONS
                ? FragmentResolver.Section.ACTIONS
                : FragmentResolver.Section.BODY;
        return fragmentResolver.expand(ctx, YamlValues.castMap(fragmentMapRaw), fragmentSection, path + ".fragment");
    }

    private ScenarioRow parseRow(ParseContext ctx, Object raw, String path, ScenarioItemParser.Section section) {
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping with a row key");
            return null;
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        if (map.size() != 1 || !map.containsKey("row")) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " must contain exactly one key: row");
            return null;
        }
        Object rowRaw = map.get("row");
        if (rowRaw instanceof List<?> itemsRaw) {
            return new ScenarioRow(ScenarioItemParser.parseRowItems(ctx, itemsRaw, path + ".row", section));
        }
        if (rowRaw instanceof Map<?, ?> rowMapRaw) {
            return parseMappingRow(ctx, YamlValues.castMap(rowMapRaw), path + ".row", section);
        }
        ctx.fail(DiagnosticCode.YAML_SHAPE, path + ".row", path + ".row must be a list or a mapping");
        return null;
    }

    private ScenarioRow parseMappingRow(
            ParseContext ctx,
            Map<String, Object> rowMap,
            String path,
            ScenarioItemParser.Section section
    ) {
        List<?> itemsList = RowSyntax.requireItems(ctx, rowMap, path);
        RowSyntax.rejectVisibleTogether(ctx, rowMap, path);
        String id = null;
        if (rowMap.containsKey("id")) {
            id = YamlValues.asNonBlankString(ctx, rowMap.get("id"), path + ".id");
        }
        boolean visible = true;
        if (rowMap.containsKey("visible")) {
            visible = YamlValues.asBoolean(ctx, rowMap.get("visible"), path + ".visible").orElse(true);
        }
        VisibleWhen visibleWhen = VisibleWhenParser.parse(ctx, rowMap.get("visibleWhen"), path + ".visibleWhen");
        if (itemsList == null) {
            return null;
        }
        return new ScenarioRow(
                id, visible, visibleWhen, ScenarioItemParser.parseRowItems(ctx, itemsList, path + ".items", section));
    }

    private void validatePollItems(ParseContext ctx, List<ScenarioRow> body, String path) {
        int pollCount = 0;
        for (ScenarioRow row : body) {
            for (ScenarioItem item : row.items()) {
                if (item instanceof ScenarioPollItem || item instanceof ScenarioQuizItem) {
                    pollCount++;
                }
            }
        }
        if (pollCount > 1) {
            ctx.fail(DiagnosticCode.ROW_SHAPE, path, path + " must contain at most one poll or quiz item");
        }
    }

    /**
     * A rendered frame is the scenario header followed by the step body, and it carries at most one
     * inline toast placeholder. The header is counted together with the body even though a header
     * placeholder is already rejected while its row is parsed, so the limit stays a property of the
     * frame rather than of one section.
     */
    private void validateToastSlots(
            ParseContext ctx,
            List<ScenarioRow> headerRows,
            List<ScenarioRow> body,
            String path
    ) {
        int toastCount = countToastSlots(headerRows) + countToastSlots(body);
        if (toastCount > 1) {
            ctx.fail(DiagnosticCode.ROW_SHAPE, path, path + " must contain at most one toast placeholder");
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
