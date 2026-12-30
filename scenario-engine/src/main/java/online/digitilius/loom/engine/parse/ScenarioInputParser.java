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

import online.digitilius.loom.engine.model.ChoiceDetailsDefinition;
import online.digitilius.loom.engine.model.ChoiceOption;
import online.digitilius.loom.engine.model.ChoicePaginationDefinition;
import online.digitilius.loom.engine.model.ChoiceSourceSpec;
import online.digitilius.loom.engine.model.ExpressionDefaultValue;
import online.digitilius.loom.engine.model.InputDefaultValue;
import online.digitilius.loom.engine.model.LiteralDefaultValue;
import online.digitilius.loom.engine.model.ScenarioInputDefinition;
import online.digitilius.loom.engine.model.ScenarioInputType;
import online.digitilius.loom.engine.model.dsl.ResolvableText;
import online.digitilius.loom.engine.model.text.TextStyle;
import online.digitilius.loom.engine.validation.DateBoundarySyntax;
import online.digitilius.loom.engine.validation.InputValidationRules;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * Parses the {@code input} block of a step: its type, binding, validation rules, default value, and
 * the choice-only sub-blocks {@code pagination} and {@code details}.
 */
final class ScenarioInputParser {

    private static final Logger LOG = Logger.getLogger(ScenarioInputParser.class.getName());

    /** One warning per {@code details} path that uses deprecated {@code globalTarget}. */
    private static final Set<String> DEPRECATED_GLOBAL_TARGET_WARNED = ConcurrentHashMap.newKeySet();

    private static final Set<String> INPUT_FIELDS = Set.of(
            "type", "target", "source", "validation", "default", "emptyState", "prompt", "pagination", "details",
            "commit");
    private static final Set<String> PAGINATION_FIELDS =
            Set.of("page", "pageSizeKey", "first", "prev", "next", "last", "inactiveLabel");
    private static final Set<String> DETAILS_FIELDS = Set.of("scenario", "as", "globalTarget", "header", "in");

    private ScenarioInputParser() {
    }

    static ScenarioInputDefinition parse(Object raw, String path) {
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        if (map.containsKey("next")) {
            throw ScenarioParseException.of(
                    DiagnosticCode.YAML_UNKNOWN_FIELD,
                    path + ".next",
                    path + ".next is not supported; use step-level next instead");
        }
        YamlValues.rejectUnknown(map, INPUT_FIELDS, path);
        String typeValue = YamlValues.requireString(map, "type", path + ".type");
        ScenarioInputType type = switch (typeValue) {
            case "text" -> ScenarioInputType.TEXT;
            case "number" -> ScenarioInputType.NUMBER;
            case "date" -> ScenarioInputType.DATE;
            case "time" -> ScenarioInputType.TIME;
            case "date_time", "datetime" -> ScenarioInputType.DATE_TIME;
            case "choice" -> ScenarioInputType.CHOICE;
            case "boolean" -> ScenarioInputType.BOOLEAN;
            case "none" -> ScenarioInputType.NONE;
            default -> throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, "Unsupported input type at " + path + ": " + typeValue);
        };
        if (type == ScenarioInputType.BOOLEAN) {
            rejectBooleanUnsupportedKeys(map, path);
        }
        if (type != ScenarioInputType.CHOICE && map.containsKey("emptyState")) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path + ".emptyState", path + ".emptyState is supported only for input type choice");
        }
        if (type != ScenarioInputType.CHOICE && map.containsKey("pagination")) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path + ".pagination", path + ".pagination is supported only for input type choice");
        }
        if (type != ScenarioInputType.CHOICE && map.containsKey("details")) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path + ".details", path + ".details is supported only for input type choice");
        }
        String target = map.containsKey("target") ? YamlValues.asString(map.get("target"), path + ".target") : null;
        if (type != ScenarioInputType.NONE && (target == null || target.isBlank())) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_REQUIRED, path + ".target", path + ".target is required when type is not none");
        }
        ChoiceSourceSpec source = map.containsKey("source")
                ? parseChoiceSource(map.get("source"), path + ".source")
                : null;
        if (type == ScenarioInputType.CHOICE && source == null) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_REQUIRED, path + ".source", path + ".source is required when type is choice");
        }
        InputValidationRules validation = parseValidation(map.get("validation"), type, path + ".validation");
        InputDefaultValue defaultValue = parseDefaultValue(map.get("default"), type, path + ".default");
        ResolvableText emptyState = type == ScenarioInputType.CHOICE && map.containsKey("emptyState")
                ? ResolvableTextParser.parseMessageValue(map.get("emptyState"), path + ".emptyState")
                : null;
        List<TextStyle> emptyStateFormat = type == ScenarioInputType.CHOICE && map.containsKey("emptyState")
                ? TextFormatParser.parseFromValue(map.get("emptyState"), path + ".emptyState")
                : List.of();
        if (type == ScenarioInputType.NONE && map.containsKey("prompt")) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path + ".prompt", path + ".prompt is not supported when type is none");
        }
        if (type == ScenarioInputType.NONE && map.containsKey("commit")) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path + ".commit", path + ".commit is not supported when type is none");
        }
        ResolvableText prompt = type != ScenarioInputType.NONE && map.containsKey("prompt")
                ? ResolvableTextParser.parsePromptValue(map.get("prompt"), path + ".prompt")
                : null;
        List<TextStyle> promptFormat = type != ScenarioInputType.NONE && map.containsKey("prompt")
                ? TextFormatParser.parseFromValue(map.get("prompt"), path + ".prompt")
                : List.of();
        ChoicePaginationDefinition pagination = type == ScenarioInputType.CHOICE && map.containsKey("pagination")
                ? parsePagination(map.get("pagination"), path + ".pagination")
                : null;
        ChoiceDetailsDefinition details = type == ScenarioInputType.CHOICE && map.containsKey("details")
                ? parseDetails(map.get("details"), path + ".details")
                : null;
        String commit = map.containsKey("commit")
                ? YamlValues.asNonBlankString(map.get("commit"), path + ".commit")
                : null;
        if (details != null && commit != null) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path + ".commit", path + ".commit is not allowed when input.details is set");
        }
        return new ScenarioInputDefinition(
                type,
                target,
                source,
                validation,
                defaultValue,
                emptyState,
                emptyStateFormat,
                prompt,
                promptFormat,
                pagination,
                details,
                commit);
    }

    /**
     * Parses {@code input.details}. Prefer YAML key {@code as}; {@code globalTarget} remains
     * supported with a deprecation warning (issue #27).
     */
    @SuppressWarnings("deprecation")
    private static ChoiceDetailsDefinition parseDetails(Object raw, String path) {
        if (raw instanceof String scenarioId) {
            return new ChoiceDetailsDefinition(YamlValues.asNonBlankString(scenarioId, path), null);
        }
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " must be a scenario id string or a mapping");
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        YamlValues.rejectUnknown(map, DETAILS_FIELDS, path);
        if (!map.containsKey("scenario")) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_REQUIRED, path + ".scenario", path + ".scenario is required");
        }
        String scenarioId = YamlValues.asNonBlankString(map.get("scenario"), path + ".scenario");
        boolean hasAs = map.containsKey("as");
        boolean hasGlobalTarget = map.containsKey("globalTarget");
        if (hasAs && hasGlobalTarget) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " must not contain both as and globalTarget");
        }
        String seedKey = null;
        if (hasAs) {
            seedKey = YamlValues.asNonBlankString(map.get("as"), path + ".as");
        } else if (hasGlobalTarget) {
            seedKey = YamlValues.asNonBlankString(map.get("globalTarget"), path + ".globalTarget");
            warnDeprecatedGlobalTarget(path);
        }
        boolean headerInherit = HeaderInheritParser.parse(map.get("header"), path + ".header");
        List<String> in = InKeysParser.parseOptional(map.get("in"), path + ".in");
        return new ChoiceDetailsDefinition(scenarioId, seedKey, headerInherit, in);
    }

    private static void warnDeprecatedGlobalTarget(String path) {
        if (!DEPRECATED_GLOBAL_TARGET_WARNED.add(path)) {
            return;
        }
        LOG.warning("details " + path + " uses deprecated key globalTarget; use as instead."
                + " See issue #27.");
    }

    private static ChoicePaginationDefinition parsePagination(Object raw, String path) {
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        YamlValues.rejectUnknown(map, PAGINATION_FIELDS, path);
        String pageKey = YamlValues.asNonBlankString(map.get("page"), path + ".page");
        String pageSizeKey = map.containsKey("pageSizeKey")
                ? YamlValues.asNonBlankString(map.get("pageSizeKey"), path + ".pageSizeKey")
                : ChoicePaginationDefinition.DEFAULT_PAGE_SIZE_KEY;
        StyledLabel first = parsePaginationLabel(requirePaginationField(map, path, "first"), path + ".first");
        StyledLabel prev = parsePaginationLabel(requirePaginationField(map, path, "prev"), path + ".prev");
        StyledLabel next = parsePaginationLabel(requirePaginationField(map, path, "next"), path + ".next");
        StyledLabel last = parsePaginationLabel(requirePaginationField(map, path, "last"), path + ".last");
        StyledLabel inactiveLabel = map.containsKey("inactiveLabel")
                ? parsePaginationLabel(map.get("inactiveLabel"), path + ".inactiveLabel")
                : new StyledLabel(ChoicePaginationDefinition.DEFAULT_INACTIVE_LABEL, List.of());
        return new ChoicePaginationDefinition(
                pageKey,
                pageSizeKey,
                first.text(),
                prev.text(),
                next.text(),
                last.text(),
                inactiveLabel.text(),
                first.format(),
                prev.format(),
                next.format(),
                last.format(),
                inactiveLabel.format());
    }

    private static StyledLabel parsePaginationLabel(Object raw, String path) {
        return new StyledLabel(
                ResolvableTextParser.parseMessageValue(raw, path),
                TextFormatParser.parseFromValue(raw, path));
    }

    private record StyledLabel(ResolvableText text, List<TextStyle> format) {
    }

    private static Object requirePaginationField(Map<String, Object> map, String path, String key) {
        if (!map.containsKey(key)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_REQUIRED, path, path + "." + key + " is required");
        }
        return map.get(key);
    }

    private static ChoiceSourceSpec parseChoiceSource(Object raw, String path) {
        if (raw instanceof String) {
            return new ChoiceSourceSpec.ProviderId(YamlValues.asNonBlankString(raw, path));
        }
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " must be a provider id string or a mapping");
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        boolean hasEnum = map.containsKey("enum");
        boolean hasOptions = map.containsKey("options");
        if (hasEnum && hasOptions) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " must not contain both enum and options");
        }
        if (hasEnum) {
            for (String key : map.keySet()) {
                if (!"enum".equals(key) && !"values".equals(key) && !"textKeyPattern".equals(key)) {
                    throw ScenarioParseException.of(DiagnosticCode.YAML_UNKNOWN_FIELD, path, path + " has unknown field: " + key);
                }
            }
            String className = YamlValues.asNonBlankString(map.get("enum"), path + ".enum");
            List<String> values = map.containsKey("values")
                    ? parseEnumValues(map.get("values"), path + ".values")
                    : List.of();
            String textKeyPattern = map.containsKey("textKeyPattern")
                    ? YamlValues.asNonBlankString(map.get("textKeyPattern"), path + ".textKeyPattern")
                    : null;
            return new ChoiceSourceSpec.EnumSource(className, values, textKeyPattern);
        }
        if (hasOptions) {
            for (String key : map.keySet()) {
                if (!"options".equals(key)) {
                    throw ScenarioParseException.of(DiagnosticCode.YAML_UNKNOWN_FIELD, path, path + " has unknown field: " + key);
                }
            }
            return new ChoiceSourceSpec.StaticOptions(parseStaticOptions(map.get("options"), path + ".options"));
        }
        throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " mapping requires enum or options");
    }

    private static List<String> parseEnumValues(Object raw, String path) {
        if (!(raw instanceof List<?> list)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a list");
        }
        if (list.isEmpty()) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must not be empty");
        }
        List<String> values = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            values.add(YamlValues.asNonBlankString(list.get(i), path + "[" + i + "]"));
        }
        return List.copyOf(values);
    }

    private static List<ChoiceOption> parseStaticOptions(Object raw, String path) {
        if (!(raw instanceof List<?> list)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a list");
        }
        if (list.isEmpty()) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must not be empty");
        }
        List<ChoiceOption> options = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            options.add(parseStaticOption(list.get(i), path + "[" + i + "]"));
        }
        return List.copyOf(options);
    }

    private static ChoiceOption parseStaticOption(Object raw, String path) {
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        for (String key : map.keySet()) {
            if (!"value".equals(key) && !"textKey".equals(key) && !"text".equals(key)) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_UNKNOWN_FIELD, path, path + " has unknown field: " + key);
            }
        }
        if (!map.containsKey("value")) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_REQUIRED, path + ".value", path + ".value is required");
        }
        boolean hasText = map.containsKey("text");
        boolean hasTextKey = map.containsKey("textKey");
        if (hasText && hasTextKey) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " must not contain both text and textKey");
        }
        if (!hasText && !hasTextKey) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " requires text or textKey");
        }
        String value = YamlValues.asNonBlankString(map.get("value"), path + ".value");
        if (hasTextKey) {
            return new ChoiceOption(value, YamlValues.asNonBlankString(map.get("textKey"), path + ".textKey"));
        }
        return new ChoiceOption(value, null, YamlValues.asString(map.get("text"), path + ".text"));
    }

    private static void rejectBooleanUnsupportedKeys(Map<String, Object> map, String path) {
        for (String key : List.of("source", "validation", "emptyState")) {
            if (map.containsKey(key)) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + "." + key + " is not supported for input type boolean");
            }
        }
    }

    private static InputDefaultValue parseDefaultValue(Object raw, ScenarioInputType type, String path) {
        if (raw == null) {
            return null;
        }
        if (type == ScenarioInputType.DATE) {
            return parseDateDefaultValue(raw, path);
        }
        if (raw instanceof String || raw instanceof Number || raw instanceof Boolean) {
            return new LiteralDefaultValue(raw);
        }
        throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a string, number, or boolean");
    }

    private static InputDefaultValue parseDateDefaultValue(Object raw, String path) {
        if (!(raw instanceof String text) || text.isBlank()) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a date boundary expression or ISO date string");
        }
        if (DateBoundarySyntax.isValid(text)) {
            return new ExpressionDefaultValue(text);
        }
        try {
            return new LiteralDefaultValue(LocalDate.parse(text));
        } catch (DateTimeParseException ex) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " has invalid date default: " + text);
        }
    }

    private static InputValidationRules parseValidation(Object raw, ScenarioInputType type, String path) {
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        if (map.isEmpty()) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must not be empty");
        }
        return switch (type) {
            case TEXT -> parseTextValidation(map, path);
            case NUMBER -> parseNumberValidation(map, path);
            case DATE -> parseDateValidation(map, path);
            case TIME, DATE_TIME, CHOICE, BOOLEAN, NONE ->
                    throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, "validation is not supported for input type " + type + " at " + path);
        };
    }

    private static InputValidationRules.Text parseTextValidation(Map<String, Object> map, String path) {
        Integer minLength = null;
        Integer maxLength = null;
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            String key = entry.getKey();
            switch (key) {
                case "minLength" -> minLength = YamlValues.asNonNegativeInt(entry.getValue(), path + ".minLength");
                case "maxLength" -> maxLength = YamlValues.asNonNegativeInt(entry.getValue(), path + ".maxLength");
                default -> throw ScenarioParseException.of(DiagnosticCode.YAML_UNKNOWN_FIELD, path, "Unknown validation key at " + path + ": " + key);
            }
        }
        if (minLength != null && maxLength != null && minLength > maxLength) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path + ".minLength", path + ".minLength must not be greater than maxLength");
        }
        return new InputValidationRules.Text(minLength, maxLength);
    }

    private static InputValidationRules.Number parseNumberValidation(Map<String, Object> map, String path) {
        Long min = null;
        Long max = null;
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            String key = entry.getKey();
            switch (key) {
                case "min" -> min = YamlValues.asLong(entry.getValue(), path + ".min");
                case "max" -> max = YamlValues.asLong(entry.getValue(), path + ".max");
                default -> throw ScenarioParseException.of(DiagnosticCode.YAML_UNKNOWN_FIELD, path, "Unknown validation key at " + path + ": " + key);
            }
        }
        if (min != null && max != null && min > max) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path + ".min", path + ".min must not be greater than max");
        }
        return new InputValidationRules.Number(min, max);
    }

    private static InputValidationRules.Date parseDateValidation(Map<String, Object> map, String path) {
        String minDate = null;
        String maxDate = null;
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            String key = entry.getKey();
            switch (key) {
                case "minDate" -> minDate = parseDateBoundaryToken(entry.getValue(), path + ".minDate");
                case "maxDate" -> maxDate = parseDateBoundaryToken(entry.getValue(), path + ".maxDate");
                default -> throw ScenarioParseException.of(DiagnosticCode.YAML_UNKNOWN_FIELD, path, "Unknown validation key at " + path + ": " + key);
            }
        }
        return new InputValidationRules.Date(minDate, maxDate);
    }

    private static String parseDateBoundaryToken(Object value, String path) {
        if (value instanceof Date || value instanceof Calendar) {
            throw ScenarioParseException.of(
                    DiagnosticCode.YAML_TYPE,
                    path,
                    path + " must be a quoted date boundary expression such as"
                            + " \"today\", \"+7d\", or \"-1m\"; an unquoted 2026-07-12 is read as a YAML timestamp");
        }
        String token = YamlValues.asNonBlankString(value, path);
        if (!DateBoundarySyntax.isValid(token)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " has invalid date boundary expression: " + token);
        }
        return token;
    }
}
