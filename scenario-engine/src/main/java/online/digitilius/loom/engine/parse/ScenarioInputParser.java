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

    static ScenarioInputDefinition parse(ParseContext ctx, Object raw, String path) {
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
            return null;
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        if (map.containsKey("next")) {
            ctx.fail(
                    DiagnosticCode.YAML_UNKNOWN_FIELD,
                    path + ".next",
                    path + ".next is not supported; use step-level next instead");
        }
        YamlValues.rejectUnknown(ctx, map, INPUT_FIELDS, path);
        String typeValue = YamlValues.requireString(ctx, map, "type", path + ".type");
        ScenarioInputType type = parseType(ctx, typeValue, path);
        if (type == null) {
            parseIndependentInputFields(ctx, map, path);
            return null;
        }
        if (type == ScenarioInputType.BOOLEAN) {
            rejectBooleanUnsupportedKeys(ctx, map, path);
        }
        if (type != ScenarioInputType.CHOICE && map.containsKey("emptyState")) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path + ".emptyState", path + ".emptyState is supported only for input type choice");
        }
        if (type != ScenarioInputType.CHOICE && map.containsKey("pagination")) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path + ".pagination", path + ".pagination is supported only for input type choice");
        }
        if (type != ScenarioInputType.CHOICE && map.containsKey("details")) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path + ".details", path + ".details is supported only for input type choice");
        }
        String target = map.containsKey("target") ? YamlValues.asString(ctx, map.get("target"), path + ".target") : null;
        if (type != ScenarioInputType.NONE && (target == null || target.isBlank())) {
            if (!map.containsKey("target") || (target != null && target.isBlank())) {
                ctx.fail(DiagnosticCode.YAML_REQUIRED, path + ".target", path + ".target is required when type is not none");
            }
        }
        ChoiceSourceSpec source = map.containsKey("source")
                ? parseChoiceSource(ctx, map.get("source"), path + ".source")
                : null;
        if (type == ScenarioInputType.CHOICE && source == null && !map.containsKey("source")) {
            ctx.fail(DiagnosticCode.YAML_REQUIRED, path + ".source", path + ".source is required when type is choice");
        }
        InputValidationRules validation = parseValidation(ctx, map.get("validation"), type, path + ".validation");
        InputDefaultValue defaultValue = parseDefaultValue(ctx, map.get("default"), type, path + ".default");
        ResolvableText emptyState = type == ScenarioInputType.CHOICE && map.containsKey("emptyState")
                ? ResolvableTextParser.parseMessageValue(ctx, map.get("emptyState"), path + ".emptyState")
                : null;
        List<TextStyle> emptyStateFormat = type == ScenarioInputType.CHOICE && map.containsKey("emptyState")
                ? TextFormatParser.parseFromValue(ctx, map.get("emptyState"), path + ".emptyState")
                : List.of();
        if (type == ScenarioInputType.NONE && map.containsKey("prompt")) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path + ".prompt", path + ".prompt is not supported when type is none");
        }
        if (type == ScenarioInputType.NONE && map.containsKey("commit")) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path + ".commit", path + ".commit is not supported when type is none");
        }
        ResolvableText prompt = type != ScenarioInputType.NONE && map.containsKey("prompt")
                ? ResolvableTextParser.parsePromptValue(ctx, map.get("prompt"), path + ".prompt")
                : null;
        List<TextStyle> promptFormat = type != ScenarioInputType.NONE && map.containsKey("prompt")
                ? TextFormatParser.parseFromValue(ctx, map.get("prompt"), path + ".prompt")
                : List.of();
        ChoicePaginationDefinition pagination = type == ScenarioInputType.CHOICE && map.containsKey("pagination")
                ? parsePagination(ctx, map.get("pagination"), path + ".pagination")
                : null;
        ChoiceDetailsDefinition details = type == ScenarioInputType.CHOICE && map.containsKey("details")
                ? parseDetails(ctx, map.get("details"), path + ".details")
                : null;
        String commit = map.containsKey("commit")
                ? YamlValues.asNonBlankString(ctx, map.get("commit"), path + ".commit")
                : null;
        if (details != null && commit != null) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path + ".commit", path + ".commit is not allowed when input.details is set");
        }
        if (type != ScenarioInputType.NONE && (target == null || target.isBlank())) {
            return null;
        }
        if (type == ScenarioInputType.CHOICE && source == null) {
            return null;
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

    private static ScenarioInputType parseType(ParseContext ctx, String typeValue, String path) {
        if (typeValue == null) {
            return null;
        }
        return switch (typeValue) {
            case "text" -> ScenarioInputType.TEXT;
            case "number" -> ScenarioInputType.NUMBER;
            case "date" -> ScenarioInputType.DATE;
            case "time" -> ScenarioInputType.TIME;
            case "date_time", "datetime" -> ScenarioInputType.DATE_TIME;
            case "choice" -> ScenarioInputType.CHOICE;
            case "boolean" -> ScenarioInputType.BOOLEAN;
            case "none" -> ScenarioInputType.NONE;
            default -> {
                ctx.fail(DiagnosticCode.YAML_TYPE, path, "Unsupported input type at " + path + ": " + typeValue);
                yield null;
            }
        };
    }

    /**
     * When {@code type} is missing or invalid, still inspect neighbouring keys that do not depend
     * on the type, without running type-specific child checks.
     */
    private static void parseIndependentInputFields(ParseContext ctx, Map<String, Object> map, String path) {
        if (map.containsKey("target")) {
            YamlValues.asString(ctx, map.get("target"), path + ".target");
        }
        if (map.containsKey("source")) {
            parseChoiceSource(ctx, map.get("source"), path + ".source");
        }
        if (map.containsKey("default")) {
            parseDefaultValue(ctx, map.get("default"), ScenarioInputType.TEXT, path + ".default");
        }
        if (map.containsKey("prompt")) {
            ResolvableTextParser.parsePromptValue(ctx, map.get("prompt"), path + ".prompt");
            TextFormatParser.parseFromValue(ctx, map.get("prompt"), path + ".prompt");
        }
        if (map.containsKey("commit")) {
            YamlValues.asNonBlankString(ctx, map.get("commit"), path + ".commit");
        }
    }

    /**
     * Parses {@code input.details}. Prefer YAML key {@code as}; {@code globalTarget} remains
     * supported with a deprecation warning (issue #27).
     */
    @SuppressWarnings("deprecation")
    private static ChoiceDetailsDefinition parseDetails(ParseContext ctx, Object raw, String path) {
        if (raw instanceof String scenarioId) {
            String id = YamlValues.asNonBlankString(ctx, scenarioId, path);
            return id == null ? null : new ChoiceDetailsDefinition(id, null);
        }
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " must be a scenario id string or a mapping");
            return null;
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        YamlValues.rejectUnknown(ctx, map, DETAILS_FIELDS, path);
        String scenarioId = null;
        if (!map.containsKey("scenario")) {
            ctx.fail(DiagnosticCode.YAML_REQUIRED, path + ".scenario", path + ".scenario is required");
        } else {
            scenarioId = YamlValues.asNonBlankString(ctx, map.get("scenario"), path + ".scenario");
        }
        boolean hasAs = map.containsKey("as");
        boolean hasGlobalTarget = map.containsKey("globalTarget");
        if (hasAs && hasGlobalTarget) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " must not contain both as and globalTarget");
        }
        String seedKey = null;
        if (hasAs && !hasGlobalTarget) {
            seedKey = YamlValues.asNonBlankString(ctx, map.get("as"), path + ".as");
        } else if (hasGlobalTarget && !hasAs) {
            seedKey = YamlValues.asNonBlankString(ctx, map.get("globalTarget"), path + ".globalTarget");
            warnDeprecatedGlobalTarget(path);
        }
        boolean headerInherit = HeaderInheritParser.parse(ctx, map.get("header"), path + ".header");
        List<String> in = InKeysParser.parseOptional(ctx, map.get("in"), path + ".in");
        if (scenarioId == null) {
            return null;
        }
        return new ChoiceDetailsDefinition(scenarioId, seedKey, headerInherit, in);
    }

    private static void warnDeprecatedGlobalTarget(String path) {
        if (!DEPRECATED_GLOBAL_TARGET_WARNED.add(path)) {
            return;
        }
        LOG.warning("details " + path + " uses deprecated key globalTarget; use as instead."
                + " See issue #27.");
    }

    private static ChoicePaginationDefinition parsePagination(ParseContext ctx, Object raw, String path) {
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
            return null;
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        YamlValues.rejectUnknown(ctx, map, PAGINATION_FIELDS, path);
        String pageKey = YamlValues.asNonBlankString(ctx, map.get("page"), path + ".page");
        String pageSizeKey = map.containsKey("pageSizeKey")
                ? YamlValues.asNonBlankString(ctx, map.get("pageSizeKey"), path + ".pageSizeKey")
                : ChoicePaginationDefinition.DEFAULT_PAGE_SIZE_KEY;
        StyledLabel first = parsePaginationLabel(ctx, requirePaginationField(ctx, map, path, "first"), path + ".first");
        StyledLabel prev = parsePaginationLabel(ctx, requirePaginationField(ctx, map, path, "prev"), path + ".prev");
        StyledLabel next = parsePaginationLabel(ctx, requirePaginationField(ctx, map, path, "next"), path + ".next");
        StyledLabel last = parsePaginationLabel(ctx, requirePaginationField(ctx, map, path, "last"), path + ".last");
        StyledLabel inactiveLabel = map.containsKey("inactiveLabel")
                ? parsePaginationLabel(ctx, map.get("inactiveLabel"), path + ".inactiveLabel")
                : new StyledLabel(ChoicePaginationDefinition.DEFAULT_INACTIVE_LABEL, List.of());
        if (pageKey == null || first == null || prev == null || next == null || last == null || inactiveLabel == null) {
            return null;
        }
        return new ChoicePaginationDefinition(
                pageKey,
                pageSizeKey == null ? ChoicePaginationDefinition.DEFAULT_PAGE_SIZE_KEY : pageSizeKey,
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

    private static StyledLabel parsePaginationLabel(ParseContext ctx, Object raw, String path) {
        if (raw == null) {
            return null;
        }
        ResolvableText text = ResolvableTextParser.parseMessageValue(ctx, raw, path);
        List<TextStyle> format = TextFormatParser.parseFromValue(ctx, raw, path);
        return text == null ? null : new StyledLabel(text, format);
    }

    private record StyledLabel(ResolvableText text, List<TextStyle> format) {
    }

    private static Object requirePaginationField(ParseContext ctx, Map<String, Object> map, String path, String key) {
        if (!map.containsKey(key)) {
            ctx.fail(DiagnosticCode.YAML_REQUIRED, path, path + "." + key + " is required");
            return null;
        }
        return map.get(key);
    }

    private static ChoiceSourceSpec parseChoiceSource(ParseContext ctx, Object raw, String path) {
        if (raw instanceof String) {
            String id = YamlValues.asNonBlankString(ctx, raw, path);
            return id == null ? null : new ChoiceSourceSpec.ProviderId(id);
        }
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " must be a provider id string or a mapping");
            return null;
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        boolean hasEnum = map.containsKey("enum");
        boolean hasOptions = map.containsKey("options");
        if (hasEnum && hasOptions) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " must not contain both enum and options");
            return null;
        }
        if (hasEnum) {
            for (String key : map.keySet()) {
                if (!"enum".equals(key) && !"values".equals(key) && !"textKeyPattern".equals(key)) {
                    ctx.fail(DiagnosticCode.YAML_UNKNOWN_FIELD, path, path + " has unknown field: " + key);
                }
            }
            String className = YamlValues.asNonBlankString(ctx, map.get("enum"), path + ".enum");
            List<String> values = map.containsKey("values")
                    ? parseEnumValues(ctx, map.get("values"), path + ".values")
                    : List.of();
            String textKeyPattern = map.containsKey("textKeyPattern")
                    ? YamlValues.asNonBlankString(ctx, map.get("textKeyPattern"), path + ".textKeyPattern")
                    : null;
            if (className == null || values == null) {
                return null;
            }
            return new ChoiceSourceSpec.EnumSource(className, values, textKeyPattern);
        }
        if (hasOptions) {
            for (String key : map.keySet()) {
                if (!"options".equals(key)) {
                    ctx.fail(DiagnosticCode.YAML_UNKNOWN_FIELD, path, path + " has unknown field: " + key);
                }
            }
            List<ChoiceOption> options = parseStaticOptions(ctx, map.get("options"), path + ".options");
            return options == null ? null : new ChoiceSourceSpec.StaticOptions(options);
        }
        ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " mapping requires enum or options");
        return null;
    }

    private static List<String> parseEnumValues(ParseContext ctx, Object raw, String path) {
        if (!(raw instanceof List<?> list)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a list");
            return null;
        }
        if (list.isEmpty()) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must not be empty");
            return null;
        }
        List<String> values = new ArrayList<>(list.size());
        boolean failed = false;
        for (int i = 0; i < list.size(); i++) {
            String value = YamlValues.asNonBlankString(ctx, list.get(i), path + "[" + i + "]");
            if (value == null) {
                failed = true;
            } else {
                values.add(value);
            }
        }
        return failed ? null : List.copyOf(values);
    }

    private static List<ChoiceOption> parseStaticOptions(ParseContext ctx, Object raw, String path) {
        if (!(raw instanceof List<?> list)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a list");
            return null;
        }
        if (list.isEmpty()) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must not be empty");
            return null;
        }
        List<ChoiceOption> options = new ArrayList<>(list.size());
        boolean failed = false;
        for (int i = 0; i < list.size(); i++) {
            ChoiceOption option = parseStaticOption(ctx, list.get(i), path + "[" + i + "]");
            if (option == null) {
                failed = true;
            } else {
                options.add(option);
            }
        }
        return failed ? null : List.copyOf(options);
    }

    private static ChoiceOption parseStaticOption(ParseContext ctx, Object raw, String path) {
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
            return null;
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        for (String key : map.keySet()) {
            if (!"value".equals(key) && !"textKey".equals(key) && !"text".equals(key)) {
                ctx.fail(DiagnosticCode.YAML_UNKNOWN_FIELD, path, path + " has unknown field: " + key);
            }
        }
        String value = null;
        if (!map.containsKey("value")) {
            ctx.fail(DiagnosticCode.YAML_REQUIRED, path + ".value", path + ".value is required");
        } else {
            value = YamlValues.asNonBlankString(ctx, map.get("value"), path + ".value");
        }
        boolean hasText = map.containsKey("text");
        boolean hasTextKey = map.containsKey("textKey");
        if (hasText && hasTextKey) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " must not contain both text and textKey");
            return null;
        }
        if (!hasText && !hasTextKey) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " requires text or textKey");
            return null;
        }
        if (value == null) {
            if (hasTextKey) {
                YamlValues.asNonBlankString(ctx, map.get("textKey"), path + ".textKey");
            } else {
                YamlValues.asString(ctx, map.get("text"), path + ".text");
            }
            return null;
        }
        if (hasTextKey) {
            String textKey = YamlValues.asNonBlankString(ctx, map.get("textKey"), path + ".textKey");
            return textKey == null ? null : new ChoiceOption(value, textKey);
        }
        String text = YamlValues.asString(ctx, map.get("text"), path + ".text");
        return text == null ? null : new ChoiceOption(value, null, text);
    }

    private static void rejectBooleanUnsupportedKeys(ParseContext ctx, Map<String, Object> map, String path) {
        for (String key : List.of("source", "validation", "emptyState")) {
            if (map.containsKey(key)) {
                ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + "." + key + " is not supported for input type boolean");
            }
        }
    }

    private static InputDefaultValue parseDefaultValue(
            ParseContext ctx,
            Object raw,
            ScenarioInputType type,
            String path
    ) {
        if (raw == null) {
            return null;
        }
        if (type == ScenarioInputType.DATE) {
            return parseDateDefaultValue(ctx, raw, path);
        }
        if (raw instanceof String || raw instanceof Number || raw instanceof Boolean) {
            return new LiteralDefaultValue(raw);
        }
        ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a string, number, or boolean");
        return null;
    }

    private static InputDefaultValue parseDateDefaultValue(ParseContext ctx, Object raw, String path) {
        if (!(raw instanceof String text) || text.isBlank()) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a date boundary expression or ISO date string");
            return null;
        }
        if (DateBoundarySyntax.isValid(text)) {
            return new ExpressionDefaultValue(text);
        }
        try {
            return new LiteralDefaultValue(LocalDate.parse(text));
        } catch (DateTimeParseException ex) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " has invalid date default: " + text);
            return null;
        }
    }

    private static InputValidationRules parseValidation(
            ParseContext ctx,
            Object raw,
            ScenarioInputType type,
            String path
    ) {
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
            return null;
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        if (map.isEmpty()) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must not be empty");
            return null;
        }
        return switch (type) {
            case TEXT -> parseTextValidation(ctx, map, path);
            case NUMBER -> parseNumberValidation(ctx, map, path);
            case DATE -> parseDateValidation(ctx, map, path);
            case TIME, DATE_TIME, CHOICE, BOOLEAN, NONE -> {
                ctx.fail(DiagnosticCode.YAML_SHAPE, path, "validation is not supported for input type " + type + " at " + path);
                yield null;
            }
        };
    }

    private static InputValidationRules.Text parseTextValidation(ParseContext ctx, Map<String, Object> map, String path) {
        Integer minLength = null;
        Integer maxLength = null;
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            String key = entry.getKey();
            switch (key) {
                case "minLength" -> minLength = YamlValues.asNonNegativeInt(ctx, entry.getValue(), path + ".minLength");
                case "maxLength" -> maxLength = YamlValues.asNonNegativeInt(ctx, entry.getValue(), path + ".maxLength");
                default -> ctx.fail(DiagnosticCode.YAML_UNKNOWN_FIELD, path, "Unknown validation key at " + path + ": " + key);
            }
        }
        if (minLength != null && maxLength != null && minLength > maxLength) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path + ".minLength", path + ".minLength must not be greater than maxLength");
        }
        return new InputValidationRules.Text(minLength, maxLength);
    }

    private static InputValidationRules.Number parseNumberValidation(
            ParseContext ctx,
            Map<String, Object> map,
            String path
    ) {
        Long min = null;
        Long max = null;
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            String key = entry.getKey();
            switch (key) {
                case "min" -> min = YamlValues.asLong(ctx, entry.getValue(), path + ".min");
                case "max" -> max = YamlValues.asLong(ctx, entry.getValue(), path + ".max");
                default -> ctx.fail(DiagnosticCode.YAML_UNKNOWN_FIELD, path, "Unknown validation key at " + path + ": " + key);
            }
        }
        if (min != null && max != null && min > max) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path + ".min", path + ".min must not be greater than max");
        }
        return new InputValidationRules.Number(min, max);
    }

    private static InputValidationRules.Date parseDateValidation(ParseContext ctx, Map<String, Object> map, String path) {
        String minDate = null;
        String maxDate = null;
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            String key = entry.getKey();
            switch (key) {
                case "minDate" -> minDate = parseDateBoundaryToken(ctx, entry.getValue(), path + ".minDate");
                case "maxDate" -> maxDate = parseDateBoundaryToken(ctx, entry.getValue(), path + ".maxDate");
                default -> ctx.fail(DiagnosticCode.YAML_UNKNOWN_FIELD, path, "Unknown validation key at " + path + ": " + key);
            }
        }
        return new InputValidationRules.Date(minDate, maxDate);
    }

    private static String parseDateBoundaryToken(ParseContext ctx, Object value, String path) {
        if (value instanceof Date || value instanceof Calendar) {
            ctx.fail(
                    DiagnosticCode.YAML_TYPE,
                    path,
                    path + " must be a quoted date boundary expression such as"
                            + " \"today\", \"+7d\", or \"-1m\"; an unquoted 2026-07-12 is read as a YAML timestamp");
            return null;
        }
        String token = YamlValues.asNonBlankString(ctx, value, path);
        if (token == null) {
            return null;
        }
        if (!DateBoundarySyntax.isValid(token)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " has invalid date boundary expression: " + token);
            return null;
        }
        return token;
    }
}
