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

import online.digitilius.loom.engine.model.PollKind;
import online.digitilius.loom.engine.model.action.ScenarioAction;
import online.digitilius.loom.engine.model.dsl.FieldBooleanFormat;
import online.digitilius.loom.engine.model.dsl.FieldValueStyle;
import online.digitilius.loom.engine.model.dsl.MarkdownSource;
import online.digitilius.loom.engine.model.dsl.PollDefinition;
import online.digitilius.loom.engine.model.dsl.ResolvableText;
import online.digitilius.loom.engine.model.dsl.ScenarioButtonItem;
import online.digitilius.loom.engine.model.dsl.ScenarioFieldItem;
import online.digitilius.loom.engine.model.dsl.ScenarioItem;
import online.digitilius.loom.engine.model.dsl.ScenarioMarkdownItem;
import online.digitilius.loom.engine.model.dsl.ScenarioMessageItem;
import online.digitilius.loom.engine.model.dsl.ScenarioPollItem;
import online.digitilius.loom.engine.model.dsl.ScenarioPreItem;
import online.digitilius.loom.engine.model.dsl.ScenarioQuizItem;
import online.digitilius.loom.engine.model.dsl.ScenarioQuoteItem;
import online.digitilius.loom.engine.model.dsl.ScenarioSeparatorItem;
import online.digitilius.loom.engine.model.dsl.ScenarioTextItem;
import online.digitilius.loom.engine.model.dsl.VisibleWhen;
import online.digitilius.loom.engine.model.dsl.ScenarioToastSlotItem;
import online.digitilius.loom.engine.model.dsl.TextArg;
import online.digitilius.loom.engine.model.text.TextStyle;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Parses the items of a row: text, fields, markdown, quotes, preformatted blocks, separators,
 * polls, quizzes, toast placeholders, and buttons.
 *
 * <p>Which items are legal depends on where the row sits, so every entry point takes the
 * {@link Section} of the row and its dotted path.
 */
final class ScenarioItemParser {

    /**
     * Where the row being parsed sits in the document. The section is passed down from the loader
     * rather than guessed from the path, so a step whose id happens to be {@code header} or
     * {@code actions} is parsed as the body it is.
     */
    enum Section {
        HEADER, BODY, ACTIONS
    }

    private static final int MAX_POLL_OPTIONS = 12;
    private static final int DEFAULT_SEPARATOR_REPEAT = 20;
    private static final Set<String> TOAST_SLOT_FIELDS = Set.of("id");
    private static final Set<String> MARKDOWN_FIELDS = Set.of("ref");
    private static final Set<String> SEPARATOR_FIELDS = Set.of("symbol", "repeat");
    private static final Set<String> FIELD_FIELDS =
            Set.of("source", "label", "labelKey", "showLabel", "hideWhenEmpty", "args", "boolean", "valueStyle");
    private static final Set<String> BUTTON_FIELDS = Set.of(
            "text", "textKey", "action", "args", "id", "visible", "visibleWhen");

    private ScenarioItemParser() {
    }

    static List<ScenarioItem> parseRowItems(ParseContext ctx, List<?> itemsRaw, String path, Section section) {
        List<ScenarioItem> items = new ArrayList<>();
        boolean incomplete = false;
        for (int i = 0; i < itemsRaw.size(); i++) {
            ScenarioItem item = parseItem(ctx, itemsRaw.get(i), path + "[" + i + "]", section);
            if (item == null) {
                incomplete = true;
                continue;
            }
            items.add(item);
        }
        if (!incomplete && items.stream().anyMatch(item -> item instanceof ScenarioSeparatorItem
                || item instanceof ScenarioPollItem
                || item instanceof ScenarioQuizItem
                || item instanceof ScenarioQuoteItem
                || item instanceof ScenarioPreItem) && items.size() != 1) {
            ctx.fail(DiagnosticCode.ROW_SHAPE, path, path + " with separator, poll, quiz, quote, or pre must contain only that item");
        }
        return List.copyOf(items);
    }

    private static ScenarioItem parseItem(ParseContext ctx, Object raw, String path, Section section) {
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
            return null;
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        if (map.size() != 1) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " must contain exactly one key");
            return null;
        }
        Map.Entry<String, Object> entry = map.entrySet().iterator().next();
        return switch (entry.getKey()) {
            case "text" -> {
                if (section == Section.ACTIONS) {
                    ctx.fail(
                            DiagnosticCode.ROW_SHAPE,
                            path,
                            "text items are not allowed in actions at " + path);
                    yield null;
                }
                yield parseTextItem(ctx, entry.getValue(), path + ".text");
            }
            case "message" -> {
                if (!requireBody(ctx, section, "message", path)) {
                    yield null;
                }
                yield parseMessageItem(ctx, entry.getValue(), path + ".message");
            }
            case "field" -> {
                if (!requireBody(ctx, section, "field", path)) {
                    yield null;
                }
                yield parseField(ctx, entry.getValue(), path + ".field");
            }
            case "markdown" -> {
                if (!requireBody(ctx, section, "markdown", path)) {
                    yield null;
                }
                MarkdownSource source = parseMarkdownSource(ctx, entry.getValue(), path + ".markdown");
                yield source == null ? null : new ScenarioMarkdownItem(source);
            }
            case "quote" -> {
                if (!requireBody(ctx, section, "quote", path)) {
                    yield null;
                }
                ResolvableText quote = parseQuoteValue(ctx, entry.getValue(), path + ".quote");
                yield quote == null ? null : new ScenarioQuoteItem(quote);
            }
            case "pre" -> {
                if (!requireBody(ctx, section, "pre", path)) {
                    yield null;
                }
                yield parsePre(ctx, entry.getValue(), path + ".pre");
            }
            case "button" -> parseButton(ctx, entry.getValue(), path, section);
            case "separator" -> {
                if (!requireBody(ctx, section, "separator", path)) {
                    yield null;
                }
                yield parseSeparator(ctx, entry.getValue(), path + ".separator");
            }
            case "poll" -> {
                if (!requireStepBody(ctx, section, "poll", path)) {
                    yield null;
                }
                PollDefinition poll = parsePoll(ctx, entry.getValue(), path + ".poll", PollKind.REGULAR);
                yield poll == null ? null : new ScenarioPollItem(poll);
            }
            case "quiz" -> {
                if (!requireStepBody(ctx, section, "quiz", path)) {
                    yield null;
                }
                PollDefinition quiz = parsePoll(ctx, entry.getValue(), path + ".quiz", PollKind.QUIZ);
                yield quiz == null ? null : new ScenarioQuizItem(quiz);
            }
            case "toast" -> {
                if (!requireStepBody(ctx, section, "toast", path)) {
                    yield null;
                }
                yield parseToastSlot(ctx, entry.getValue(), path + ".toast");
            }
            case "fragment" -> {
                ctx.fail(DiagnosticCode.REF_FRAGMENT, path, "fragment references are not allowed inside a row at " + path);
                yield null;
            }
            default -> {
                ctx.fail(DiagnosticCode.YAML_UNKNOWN_FIELD, path, "Unsupported item type at " + path + ": " + entry.getKey());
                yield null;
            }
        };
    }

    private static boolean requireBody(ParseContext ctx, Section section, String item, String path) {
        if (section == Section.ACTIONS) {
            ctx.fail(DiagnosticCode.ROW_SHAPE, path, item + " items are allowed only in body at " + path);
            return false;
        }
        return true;
    }

    /**
     * The stateful items live in a step body only: a header is re-rendered on every transition, and
     * a poll or a toast placeholder cannot be replayed like static text. A toast placeholder in a
     * header would never be filled either, because the engine offers the inline quote to body rows
     * only.
     */
    private static boolean requireStepBody(ParseContext ctx, Section section, String item, String path) {
        if (!requireBody(ctx, section, item, path)) {
            return false;
        }
        if (section == Section.HEADER) {
            ctx.fail(DiagnosticCode.ROW_SHAPE, path, item + " items are not allowed in header at " + path);
            return false;
        }
        return true;
    }

    private static ScenarioToastSlotItem parseToastSlot(ParseContext ctx, Object raw, String path) {
        if (raw instanceof Boolean bool) {
            if (!bool) {
                ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " must be true, {}, or { id: ... }");
                return null;
            }
            return new ScenarioToastSlotItem(null);
        }
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " must be true, {}, or { id: ... }");
            return null;
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        YamlValues.rejectUnknown(ctx, map, TOAST_SLOT_FIELDS, path);
        if (!map.containsKey("id")) {
            return new ScenarioToastSlotItem(null);
        }
        String id = YamlValues.asNonBlankString(ctx, map.get("id"), path + ".id");
        return id == null ? null : new ScenarioToastSlotItem(id);
    }

    private static MarkdownSource parseMarkdownSource(ParseContext ctx, Object raw, String path) {
        if (raw instanceof Map<?, ?> mapRaw) {
            Map<String, Object> map = YamlValues.castMap(mapRaw);
            YamlValues.rejectUnknown(ctx, map, MARKDOWN_FIELDS, path);
            if (!map.containsKey("ref")) {
                ctx.fail(DiagnosticCode.YAML_REQUIRED, path + ".ref", path + ".ref is required");
                return null;
            }
            String ref = YamlValues.asReadKey(ctx, map.get("ref"), path + ".ref");
            return ref == null ? null : new MarkdownSource.Ref(ref);
        }
        String literal = YamlValues.asNonBlankString(ctx, raw, path);
        return literal == null ? null : new MarkdownSource.Literal(literal);
    }

    private static ResolvableText parseQuoteValue(ParseContext ctx, Object raw, String path) {
        if (raw instanceof Map<?, ?> mapRaw) {
            return ResolvableTextParser.parseTextMap(ctx, YamlValues.castMap(mapRaw), path, true, true);
        }
        String text = YamlValues.asDisplayText(ctx, raw, path);
        return text == null ? null : ResolvableText.literal(text);
    }

    private static ScenarioPreItem parsePre(ParseContext ctx, Object raw, String path) {
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            String text = YamlValues.asDisplayText(ctx, raw, path);
            return text == null ? null : new ScenarioPreItem(ResolvableText.literal(text), null);
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        String language = null;
        if (map.containsKey("language")) {
            language = YamlValues.asNonBlankString(ctx, map.get("language"), path + ".language");
        }
        Map<String, Object> textMap = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            if ("language".equals(entry.getKey())) {
                continue;
            }
            textMap.put(entry.getKey(), entry.getValue());
        }
        if (textMap.isEmpty()) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " requires text or textKey");
            return null;
        }
        ResolvableText text = ResolvableTextParser.parseTextMap(ctx, textMap, path, true, true);
        return text == null ? null : new ScenarioPreItem(text, language);
    }

    private static ScenarioMessageItem parseMessageItem(ParseContext ctx, Object raw, String path) {
        ResolvableText text = ResolvableTextParser.parseMessageValue(ctx, raw, path);
        List<TextStyle> format = TextFormatParser.parseFromValue(ctx, raw, path);
        return text == null ? null : new ScenarioMessageItem(text, format);
    }

    private static ScenarioTextItem parseTextItem(ParseContext ctx, Object raw, String path) {
        if (raw instanceof Map<?, ?> mapRaw) {
            Map<String, Object> map = YamlValues.castMap(mapRaw);
            ResolvableText text = ResolvableTextParser.parseTextMap(ctx, map, path, true, false, true);
            List<TextStyle> format = TextFormatParser.parseFromMap(ctx, map, path);
            return text == null ? null : new ScenarioTextItem(text, format);
        }
        String text = YamlValues.asDisplayText(ctx, raw, path);
        return text == null ? null : new ScenarioTextItem(ResolvableText.literal(text));
    }

    private static ScenarioFieldItem parseField(ParseContext ctx, Object raw, String path) {
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
            return null;
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        YamlValues.rejectUnknown(ctx, map, FIELD_FIELDS, path);
        String source = YamlValues.requireString(ctx, map, "source", path + ".source");
        if (source != null) {
            YamlValues.rejectForbiddenRead(ctx, source, path + ".source");
        }
        ResolvableTextParser.rejectBothForms(ctx, map, "label", "labelKey", path);
        boolean hasLabel = map.containsKey("label") || map.containsKey("labelKey");
        boolean hasArgs = map.containsKey("args");
        if (hasArgs && !hasLabel) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path + ".args", path + ".args requires label or labelKey");
        }
        List<TextArg> args = hasArgs ? ResolvableTextParser.parseArgs(ctx, map.get("args"), path + ".args") : List.of();
        ResolvableText labelText = hasLabel && !(map.containsKey("label") && map.containsKey("labelKey"))
                ? ResolvableTextParser.fromPair(ctx, map, "label", "labelKey", path, args)
                : null;
        boolean showLabel = true;
        if (map.containsKey("showLabel")) {
            showLabel = YamlValues.asBoolean(ctx, map.get("showLabel"), path + ".showLabel").orElse(true);
        }
        boolean hideWhenEmpty = false;
        if (map.containsKey("hideWhenEmpty")) {
            hideWhenEmpty = YamlValues.asBoolean(ctx, map.get("hideWhenEmpty"), path + ".hideWhenEmpty")
                    .orElse(false);
        }
        FieldBooleanFormat booleanFormat = map.containsKey("boolean")
                ? parseFieldBooleanFormat(ctx, map.get("boolean"), path + ".boolean")
                : null;
        FieldValueStyle valueStyle = FieldValueStyle.PLAIN;
        if (map.containsKey("valueStyle")) {
            FieldValueStyle parsed = parseFieldValueStyle(ctx, map.get("valueStyle"), path + ".valueStyle");
            if (parsed != null) {
                valueStyle = parsed;
            }
        }
        if (source == null) {
            return null;
        }
        return new ScenarioFieldItem(source, labelText, showLabel, hideWhenEmpty, booleanFormat, valueStyle);
    }

    private static FieldValueStyle parseFieldValueStyle(ParseContext ctx, Object raw, String path) {
        String value = YamlValues.asNonBlankString(ctx, raw, path);
        if (value == null) {
            return null;
        }
        return switch (value) {
            case "plain" -> FieldValueStyle.PLAIN;
            case "bold" -> FieldValueStyle.BOLD;
            case "code" -> FieldValueStyle.CODE;
            case "quote" -> FieldValueStyle.QUOTE;
            default -> {
                ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be plain, bold, code, or quote");
                yield null;
            }
        };
    }

    private static FieldBooleanFormat parseFieldBooleanFormat(ParseContext ctx, Object raw, String path) {
        if (raw instanceof Boolean) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " must be a mapping with yes and no");
            return null;
        }
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " must be a mapping with yes and no");
            return null;
        }
        String yesKey = null;
        String noKey = null;
        boolean unknown = false;
        for (Map.Entry<?, ?> entry : mapRaw.entrySet()) {
            String normalized = normalizeBooleanFormatKey(ctx, entry.getKey(), path);
            if (normalized == null) {
                unknown = true;
                continue;
            }
            if ("yes".equals(normalized)) {
                yesKey = YamlValues.asNonBlankString(ctx, entry.getValue(), path + ".yes");
            } else if ("no".equals(normalized)) {
                noKey = YamlValues.asNonBlankString(ctx, entry.getValue(), path + ".no");
            } else {
                ctx.fail(DiagnosticCode.YAML_UNKNOWN_FIELD, path, path + " has unknown field: " + entry.getKey());
                unknown = true;
            }
        }
        if (yesKey == null || noKey == null) {
            if (!unknown) {
                ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " must contain both yes and no");
            }
            return null;
        }
        return new FieldBooleanFormat(yesKey, noKey);
    }

    /**
     * YAML 1.1 reads bare {@code yes} and {@code no} as booleans, so the keys of this block arrive
     * either as strings or as {@code true}/{@code false}.
     */
    private static String normalizeBooleanFormatKey(ParseContext ctx, Object key, String path) {
        if (key instanceof String stringKey) {
            return stringKey;
        }
        if (Boolean.TRUE.equals(key)) {
            return "yes";
        }
        if (Boolean.FALSE.equals(key)) {
            return "no";
        }
        ctx.fail(DiagnosticCode.YAML_UNKNOWN_FIELD, path, path + " has unknown boolean format key: " + key);
        return null;
    }

    private static ScenarioSeparatorItem parseSeparator(ParseContext ctx, Object raw, String path) {
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " must be a mapping with symbol and/or repeat");
            return null;
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        YamlValues.rejectUnknown(ctx, map, SEPARATOR_FIELDS, path);
        String symbol = "-";
        if (map.containsKey("symbol")) {
            String parsed = YamlValues.asDisplayText(ctx, map.get("symbol"), path + ".symbol");
            if (parsed != null) {
                if (parsed.isEmpty()) {
                    ctx.fail(DiagnosticCode.YAML_TYPE, path + ".symbol", path + ".symbol must not be empty");
                } else {
                    symbol = parsed;
                }
            }
        }
        int repeat = DEFAULT_SEPARATOR_REPEAT;
        if (map.containsKey("repeat")) {
            Integer parsed = YamlValues.asNonNegativeInt(ctx, map.get("repeat"), path + ".repeat");
            if (parsed != null) {
                repeat = parsed;
            }
        }
        return new ScenarioSeparatorItem(symbol, repeat);
    }

    private static PollDefinition parsePoll(ParseContext ctx, Object raw, String path, PollKind kind) {
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
            return null;
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        ResolvableText question = null;
        List<ResolvableText> options = null;
        Boolean isAnonymous = null;
        Boolean allowsMultipleAnswers = null;
        Integer correctOptionNumber = null;
        ResolvableText explanation = null;
        boolean optionsFailed = false;
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            switch (entry.getKey()) {
                case "question" -> question = parsePollQuestion(ctx, entry.getValue(), path + ".question");
                case "options" -> {
                    options = parsePollOptions(ctx, entry.getValue(), path + ".options");
                    optionsFailed = options == null;
                }
                case "isAnonymous" -> isAnonymous = YamlValues.asBoolean(ctx, entry.getValue(), path + ".isAnonymous")
                        .orElse(null);
                case "allowsMultipleAnswers" -> {
                    if (kind != PollKind.REGULAR) {
                        ctx.fail(DiagnosticCode.ROW_SHAPE, path + ".allowsMultipleAnswers", path + ".allowsMultipleAnswers is allowed only for poll");
                    } else {
                        allowsMultipleAnswers = YamlValues.asBoolean(
                                ctx, entry.getValue(), path + ".allowsMultipleAnswers").orElse(null);
                    }
                }
                case "correct" -> {
                    if (kind != PollKind.QUIZ) {
                        ctx.fail(DiagnosticCode.ROW_SHAPE, path + ".correct", path + ".correct is allowed only for quiz");
                    } else {
                        correctOptionNumber = YamlValues.asPositiveInt(ctx, entry.getValue(), path + ".correct");
                    }
                }
                case "explanation" -> {
                    if (kind != PollKind.QUIZ) {
                        ctx.fail(DiagnosticCode.ROW_SHAPE, path + ".explanation", path + ".explanation is allowed only for quiz");
                    } else {
                        explanation = parsePollText(ctx, entry.getValue(), path + ".explanation", true);
                    }
                }
                default -> ctx.fail(DiagnosticCode.YAML_UNKNOWN_FIELD, path, path + " has unknown field: " + entry.getKey());
            }
        }
        if (question == null && !map.containsKey("question")) {
            ctx.fail(DiagnosticCode.YAML_REQUIRED, path + ".question", path + ".question is required");
        }
        if (options == null && !map.containsKey("options")) {
            ctx.fail(DiagnosticCode.YAML_REQUIRED, path + ".options", path + ".options is required");
        }
        if (kind == PollKind.QUIZ && correctOptionNumber == null && !map.containsKey("correct")) {
            ctx.fail(DiagnosticCode.YAML_REQUIRED, path + ".correct", path + ".correct is required for quiz");
        }
        Integer correctOptionIndex = null;
        if (correctOptionNumber != null && options != null && !optionsFailed) {
            if (correctOptionNumber > options.size()) {
                ctx.fail(DiagnosticCode.YAML_TYPE, path + ".correct", path + ".correct must be between 1 and " + options.size());
            } else {
                correctOptionIndex = correctOptionNumber - 1;
            }
        }
        if (question == null || options == null) {
            return null;
        }
        if (kind == PollKind.QUIZ && correctOptionIndex == null) {
            return null;
        }
        try {
            return new PollDefinition(
                    kind,
                    question,
                    options,
                    isAnonymous,
                    allowsMultipleAnswers,
                    correctOptionIndex,
                    explanation);
        } catch (IllegalArgumentException ex) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + ": " + ex.getMessage());
            return null;
        }
    }

    private static ResolvableText parsePollQuestion(ParseContext ctx, Object raw, String path) {
        if (raw instanceof Map<?, ?> mapRaw) {
            return ResolvableTextParser.parseTextMap(ctx, YamlValues.castMap(mapRaw), path, true, true);
        }
        String key = YamlValues.asNonBlankString(ctx, raw, path);
        return key == null ? null : ResolvableText.key(key);
    }

    private static ResolvableText parsePollText(ParseContext ctx, Object raw, String path, boolean allowTextKey) {
        if (raw instanceof Map<?, ?> mapRaw) {
            return ResolvableTextParser.parseTextMap(ctx, YamlValues.castMap(mapRaw), path, true, allowTextKey);
        }
        if (allowTextKey) {
            String key = YamlValues.asNonBlankString(ctx, raw, path);
            return key == null ? null : ResolvableText.key(key);
        }
        String text = YamlValues.asNonBlankString(ctx, raw, path);
        return text == null ? null : ResolvableText.literal(text);
    }

    private static List<ResolvableText> parsePollOptions(ParseContext ctx, Object raw, String path) {
        if (!(raw instanceof List<?> listRaw)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a list");
            return null;
        }
        if (listRaw.isEmpty()) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must contain at least one option");
            return null;
        }
        if (listRaw.size() > MAX_POLL_OPTIONS) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must contain at most " + MAX_POLL_OPTIONS + " options");
            return null;
        }
        List<ResolvableText> options = new ArrayList<>();
        boolean failed = false;
        for (int i = 0; i < listRaw.size(); i++) {
            Object item = listRaw.get(i);
            ResolvableText option;
            if (item instanceof Map<?, ?> itemMapRaw) {
                option = ResolvableTextParser.parseTextMap(
                        ctx, YamlValues.castMap(itemMapRaw), path + "[" + i + "]", true, true);
            } else {
                String text = YamlValues.asNonBlankDisplayText(ctx, item, path + "[" + i + "]");
                option = text == null ? null : ResolvableText.literal(text);
            }
            if (option == null) {
                failed = true;
            } else {
                options.add(option);
            }
        }
        return failed ? null : List.copyOf(options);
    }

    private static ScenarioButtonItem parseButton(ParseContext ctx, Object raw, String path, Section section) {
        if (section != Section.ACTIONS) {
            ctx.fail(DiagnosticCode.ROW_SHAPE, path, "button items are allowed only in actions at " + path);
            return null;
        }
        String buttonPath = path + ".button";
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, buttonPath, buttonPath + " must be a mapping");
            return null;
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        if (map.containsKey("command")) {
            ctx.fail(
                    DiagnosticCode.YAML_UNKNOWN_FIELD,
                    buttonPath + ".command",
                    buttonPath + ".command is not supported; use action");
        }
        YamlValues.rejectUnknown(ctx, map, BUTTON_FIELDS, buttonPath);
        RowSyntax.rejectVisibleTogether(ctx, map, buttonPath);
        boolean oneForm = ResolvableTextParser.requireOneForm(ctx, map, "text", "textKey", buttonPath);
        if (!map.containsKey("action")) {
            ctx.fail(DiagnosticCode.YAML_REQUIRED, buttonPath + ".action", buttonPath + ".action is required");
        }
        List<TextArg> args = map.containsKey("args")
                ? ResolvableTextParser.parseArgs(ctx, map.get("args"), buttonPath + ".args")
                : List.of();
        ResolvableText text = oneForm
                ? ResolvableTextParser.fromPair(ctx, map, "text", "textKey", buttonPath, args)
                : null;
        String id = null;
        if (map.containsKey("id")) {
            id = YamlValues.asNonBlankString(ctx, map.get("id"), buttonPath + ".id");
        }
        boolean visible = true;
        if (map.containsKey("visible")) {
            visible = YamlValues.asBoolean(ctx, map.get("visible"), buttonPath + ".visible").orElse(true);
        }
        VisibleWhen visibleWhen = VisibleWhenParser.parse(ctx, map.get("visibleWhen"), buttonPath + ".visibleWhen");
        ScenarioAction action = map.containsKey("action")
                ? ScenarioActionParser.parse(ctx, map.get("action"), buttonPath + ".action")
                : null;
        if (text == null || action == null) {
            return null;
        }
        return new ScenarioButtonItem(id, visible, visibleWhen, text, action);
    }
}
