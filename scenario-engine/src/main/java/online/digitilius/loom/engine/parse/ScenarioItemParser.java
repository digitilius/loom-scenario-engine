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

    static List<ScenarioItem> parseRowItems(List<?> itemsRaw, String path, Section section) {
        List<ScenarioItem> items = new ArrayList<>();
        for (int i = 0; i < itemsRaw.size(); i++) {
            items.add(parseItem(itemsRaw.get(i), path + "[" + i + "]", section));
        }
        if (items.stream().anyMatch(item -> item instanceof ScenarioSeparatorItem
                || item instanceof ScenarioPollItem
                || item instanceof ScenarioQuizItem
                || item instanceof ScenarioQuoteItem
                || item instanceof ScenarioPreItem) && items.size() != 1) {
            throw ScenarioParseException.of(DiagnosticCode.ROW_SHAPE, path, path + " with separator, poll, quiz, quote, or pre must contain only that item");
        }
        return List.copyOf(items);
    }

    private static ScenarioItem parseItem(Object raw, String path, Section section) {
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        if (map.size() != 1) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " must contain exactly one key");
        }
        Map.Entry<String, Object> entry = map.entrySet().iterator().next();
        return switch (entry.getKey()) {
            case "text" -> parseTextItem(entry.getValue(), path + ".text");
            case "message" -> {
                requireBody(section, "message", path);
                yield parseMessageItem(entry.getValue(), path + ".message");
            }
            case "field" -> {
                requireBody(section, "field", path);
                yield parseField(entry.getValue(), path + ".field");
            }
            case "markdown" -> {
                requireBody(section, "markdown", path);
                yield new ScenarioMarkdownItem(parseMarkdownSource(entry.getValue(), path + ".markdown"));
            }
            case "quote" -> {
                requireBody(section, "quote", path);
                yield new ScenarioQuoteItem(parseQuoteValue(entry.getValue(), path + ".quote"));
            }
            case "pre" -> {
                requireBody(section, "pre", path);
                yield parsePre(entry.getValue(), path + ".pre");
            }
            case "button" -> parseButton(entry.getValue(), path, section);
            case "separator" -> {
                requireBody(section, "separator", path);
                yield parseSeparator(entry.getValue(), path + ".separator");
            }
            case "poll" -> {
                requireStepBody(section, "poll", path);
                yield new ScenarioPollItem(parsePoll(entry.getValue(), path + ".poll", PollKind.REGULAR));
            }
            case "quiz" -> {
                requireStepBody(section, "quiz", path);
                yield new ScenarioQuizItem(parsePoll(entry.getValue(), path + ".quiz", PollKind.QUIZ));
            }
            case "toast" -> {
                requireStepBody(section, "toast", path);
                yield parseToastSlot(entry.getValue(), path + ".toast");
            }
            case "fragment" -> throw ScenarioParseException.of(DiagnosticCode.REF_FRAGMENT, path, "fragment references are not allowed inside a row at " + path);
            default -> throw ScenarioParseException.of(DiagnosticCode.YAML_UNKNOWN_FIELD, path, "Unsupported item type at " + path + ": " + entry.getKey());
        };
    }

    private static void requireBody(Section section, String item, String path) {
        if (section == Section.ACTIONS) {
            throw ScenarioParseException.of(DiagnosticCode.ROW_SHAPE, path, item + " items are allowed only in body at " + path);
        }
    }

    /**
     * The stateful items live in a step body only: a header is re-rendered on every transition, and
     * a poll or a toast placeholder cannot be replayed like static text. A toast placeholder in a
     * header would never be filled either, because the engine offers the inline quote to body rows
     * only.
     */
    private static void requireStepBody(Section section, String item, String path) {
        requireBody(section, item, path);
        if (section == Section.HEADER) {
            throw ScenarioParseException.of(DiagnosticCode.ROW_SHAPE, path, item + " items are not allowed in header at " + path);
        }
    }

    private static ScenarioToastSlotItem parseToastSlot(Object raw, String path) {
        if (raw instanceof Boolean bool) {
            if (!bool) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " must be true, {}, or { id: ... }");
            }
            return new ScenarioToastSlotItem(null);
        }
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " must be true, {}, or { id: ... }");
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        YamlValues.rejectUnknown(map, TOAST_SLOT_FIELDS, path);
        if (!map.containsKey("id")) {
            return new ScenarioToastSlotItem(null);
        }
        return new ScenarioToastSlotItem(YamlValues.asNonBlankString(map.get("id"), path + ".id"));
    }

    private static MarkdownSource parseMarkdownSource(Object raw, String path) {
        if (raw instanceof Map<?, ?> mapRaw) {
            Map<String, Object> map = YamlValues.castMap(mapRaw);
            YamlValues.rejectUnknown(map, MARKDOWN_FIELDS, path);
            if (!map.containsKey("ref")) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_REQUIRED, path + ".ref", path + ".ref is required");
            }
            return new MarkdownSource.Ref(YamlValues.asNonBlankString(map.get("ref"), path + ".ref"));
        }
        return new MarkdownSource.Literal(YamlValues.asNonBlankString(raw, path));
    }

    private static ResolvableText parseQuoteValue(Object raw, String path) {
        if (raw instanceof Map<?, ?> mapRaw) {
            return ResolvableTextParser.parseTextMap(YamlValues.castMap(mapRaw), path, true, true);
        }
        return ResolvableText.literal(YamlValues.asDisplayText(raw, path));
    }

    private static ScenarioPreItem parsePre(Object raw, String path) {
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            return new ScenarioPreItem(ResolvableText.literal(YamlValues.asDisplayText(raw, path)), null);
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        String language = null;
        if (map.containsKey("language")) {
            language = YamlValues.asNonBlankString(map.get("language"), path + ".language");
        }
        Map<String, Object> textMap = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            if ("language".equals(entry.getKey())) {
                continue;
            }
            textMap.put(entry.getKey(), entry.getValue());
        }
        if (textMap.isEmpty()) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " requires text or textKey");
        }
        return new ScenarioPreItem(ResolvableTextParser.parseTextMap(textMap, path, true, true), language);
    }

    private static ScenarioMessageItem parseMessageItem(Object raw, String path) {
        ResolvableText text = ResolvableTextParser.parseMessageValue(raw, path);
        List<TextStyle> format = TextFormatParser.parseFromValue(raw, path);
        return new ScenarioMessageItem(text, format);
    }

    private static ScenarioTextItem parseTextItem(Object raw, String path) {
        if (raw instanceof Map<?, ?> mapRaw) {
            Map<String, Object> map = YamlValues.castMap(mapRaw);
            ResolvableText text = ResolvableTextParser.parseTextMap(map, path, true, false, true);
            return new ScenarioTextItem(text, TextFormatParser.parseFromMap(map, path));
        }
        return new ScenarioTextItem(ResolvableText.literal(YamlValues.asDisplayText(raw, path)));
    }

    private static ScenarioFieldItem parseField(Object raw, String path) {
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        YamlValues.rejectUnknown(map, FIELD_FIELDS, path);
        String source = YamlValues.requireString(map, "source", path + ".source");
        ResolvableTextParser.rejectBothForms(map, "label", "labelKey", path);
        boolean hasLabel = map.containsKey("label") || map.containsKey("labelKey");
        boolean hasArgs = map.containsKey("args");
        if (hasArgs && !hasLabel) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path + ".args", path + ".args requires label or labelKey");
        }
        List<TextArg> args = hasArgs ? ResolvableTextParser.parseArgs(map.get("args"), path + ".args") : List.of();
        ResolvableText labelText = hasLabel
                ? ResolvableTextParser.fromPair(map, "label", "labelKey", path, args)
                : null;
        boolean showLabel = true;
        if (map.containsKey("showLabel")) {
            showLabel = YamlValues.asBoolean(map.get("showLabel"), path + ".showLabel");
        }
        boolean hideWhenEmpty = false;
        if (map.containsKey("hideWhenEmpty")) {
            hideWhenEmpty = YamlValues.asBoolean(map.get("hideWhenEmpty"), path + ".hideWhenEmpty");
        }
        FieldBooleanFormat booleanFormat = map.containsKey("boolean")
                ? parseFieldBooleanFormat(map.get("boolean"), path + ".boolean")
                : null;
        FieldValueStyle valueStyle = map.containsKey("valueStyle")
                ? parseFieldValueStyle(map.get("valueStyle"), path + ".valueStyle")
                : FieldValueStyle.PLAIN;
        return new ScenarioFieldItem(source, labelText, showLabel, hideWhenEmpty, booleanFormat, valueStyle);
    }

    private static FieldValueStyle parseFieldValueStyle(Object raw, String path) {
        String value = YamlValues.asNonBlankString(raw, path);
        return switch (value) {
            case "plain" -> FieldValueStyle.PLAIN;
            case "bold" -> FieldValueStyle.BOLD;
            case "code" -> FieldValueStyle.CODE;
            case "quote" -> FieldValueStyle.QUOTE;
            default -> throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be plain, bold, code, or quote");
        };
    }

    private static FieldBooleanFormat parseFieldBooleanFormat(Object raw, String path) {
        if (raw instanceof Boolean) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " must be a mapping with yes and no");
        }
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " must be a mapping with yes and no");
        }
        String yesKey = null;
        String noKey = null;
        for (Map.Entry<?, ?> entry : mapRaw.entrySet()) {
            String normalized = normalizeBooleanFormatKey(entry.getKey(), path);
            if ("yes".equals(normalized)) {
                yesKey = YamlValues.asNonBlankString(entry.getValue(), path + ".yes");
            } else if ("no".equals(normalized)) {
                noKey = YamlValues.asNonBlankString(entry.getValue(), path + ".no");
            } else {
                throw ScenarioParseException.of(DiagnosticCode.YAML_UNKNOWN_FIELD, path, path + " has unknown field: " + entry.getKey());
            }
        }
        if (yesKey == null || noKey == null) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " must contain both yes and no");
        }
        return new FieldBooleanFormat(yesKey, noKey);
    }

    /**
     * YAML 1.1 reads bare {@code yes} and {@code no} as booleans, so the keys of this block arrive
     * either as strings or as {@code true}/{@code false}.
     */
    private static String normalizeBooleanFormatKey(Object key, String path) {
        if (key instanceof String stringKey) {
            return stringKey;
        }
        if (Boolean.TRUE.equals(key)) {
            return "yes";
        }
        if (Boolean.FALSE.equals(key)) {
            return "no";
        }
        throw ScenarioParseException.of(DiagnosticCode.YAML_UNKNOWN_FIELD, path, path + " has unknown boolean format key: " + key);
    }

    private static ScenarioSeparatorItem parseSeparator(Object raw, String path) {
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " must be a mapping with symbol and/or repeat");
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        YamlValues.rejectUnknown(map, SEPARATOR_FIELDS, path);
        String symbol = "-";
        if (map.containsKey("symbol")) {
            symbol = YamlValues.asDisplayText(map.get("symbol"), path + ".symbol");
            if (symbol.isEmpty()) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path + ".symbol", path + ".symbol must not be empty");
            }
        }
        int repeat = DEFAULT_SEPARATOR_REPEAT;
        if (map.containsKey("repeat")) {
            repeat = YamlValues.asNonNegativeInt(map.get("repeat"), path + ".repeat");
        }
        return new ScenarioSeparatorItem(symbol, repeat);
    }

    private static PollDefinition parsePoll(Object raw, String path, PollKind kind) {
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        ResolvableText question = null;
        List<ResolvableText> options = null;
        Boolean isAnonymous = null;
        Boolean allowsMultipleAnswers = null;
        Integer correctOptionNumber = null;
        ResolvableText explanation = null;
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            switch (entry.getKey()) {
                case "question" -> question = parsePollQuestion(entry.getValue(), path + ".question");
                case "options" -> options = parsePollOptions(entry.getValue(), path + ".options");
                case "isAnonymous" -> isAnonymous = YamlValues.asBoolean(entry.getValue(), path + ".isAnonymous");
                case "allowsMultipleAnswers" -> {
                    if (kind != PollKind.REGULAR) {
                        throw ScenarioParseException.of(DiagnosticCode.ROW_SHAPE, path + ".allowsMultipleAnswers", path + ".allowsMultipleAnswers is allowed only for poll");
                    }
                    allowsMultipleAnswers =
                            YamlValues.asBoolean(entry.getValue(), path + ".allowsMultipleAnswers");
                }
                case "correct" -> {
                    if (kind != PollKind.QUIZ) {
                        throw ScenarioParseException.of(DiagnosticCode.ROW_SHAPE, path + ".correct", path + ".correct is allowed only for quiz");
                    }
                    correctOptionNumber = YamlValues.asPositiveInt(entry.getValue(), path + ".correct");
                }
                case "explanation" -> {
                    if (kind != PollKind.QUIZ) {
                        throw ScenarioParseException.of(DiagnosticCode.ROW_SHAPE, path + ".explanation", path + ".explanation is allowed only for quiz");
                    }
                    explanation = parsePollText(entry.getValue(), path + ".explanation", true);
                }
                default -> throw ScenarioParseException.of(DiagnosticCode.YAML_UNKNOWN_FIELD, path, path + " has unknown field: " + entry.getKey());
            }
        }
        if (question == null) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_REQUIRED, path + ".question", path + ".question is required");
        }
        if (options == null) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_REQUIRED, path + ".options", path + ".options is required");
        }
        if (kind == PollKind.QUIZ && correctOptionNumber == null) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_REQUIRED, path + ".correct", path + ".correct is required for quiz");
        }
        Integer correctOptionIndex = null;
        if (correctOptionNumber != null) {
            if (correctOptionNumber > options.size()) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path + ".correct", path + ".correct must be between 1 and " + options.size());
            }
            correctOptionIndex = correctOptionNumber - 1;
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
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + ": " + ex.getMessage());
        }
    }

    private static ResolvableText parsePollQuestion(Object raw, String path) {
        if (raw instanceof Map<?, ?> mapRaw) {
            return ResolvableTextParser.parseTextMap(YamlValues.castMap(mapRaw), path, true, true);
        }
        return ResolvableText.key(YamlValues.asNonBlankString(raw, path));
    }

    private static ResolvableText parsePollText(Object raw, String path, boolean allowTextKey) {
        if (raw instanceof Map<?, ?> mapRaw) {
            return ResolvableTextParser.parseTextMap(YamlValues.castMap(mapRaw), path, true, allowTextKey);
        }
        if (allowTextKey) {
            return ResolvableText.key(YamlValues.asNonBlankString(raw, path));
        }
        return ResolvableText.literal(YamlValues.asNonBlankString(raw, path));
    }

    private static List<ResolvableText> parsePollOptions(Object raw, String path) {
        if (!(raw instanceof List<?> listRaw)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a list");
        }
        if (listRaw.isEmpty()) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must contain at least one option");
        }
        if (listRaw.size() > MAX_POLL_OPTIONS) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must contain at most " + MAX_POLL_OPTIONS + " options");
        }
        List<ResolvableText> options = new ArrayList<>();
        for (int i = 0; i < listRaw.size(); i++) {
            Object item = listRaw.get(i);
            if (item instanceof Map<?, ?> itemMapRaw) {
                options.add(ResolvableTextParser.parseTextMap(
                        YamlValues.castMap(itemMapRaw), path + "[" + i + "]", true, true));
            } else {
                options.add(ResolvableText.literal(
                        YamlValues.asNonBlankDisplayText(item, path + "[" + i + "]")));
            }
        }
        return List.copyOf(options);
    }

    private static ScenarioButtonItem parseButton(Object raw, String path, Section section) {
        if (section != Section.ACTIONS) {
            throw ScenarioParseException.of(DiagnosticCode.ROW_SHAPE, path, "button items are allowed only in actions at " + path);
        }
        String buttonPath = path + ".button";
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, buttonPath, buttonPath + " must be a mapping");
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        if (map.containsKey("command")) {
            throw ScenarioParseException.of(
                    DiagnosticCode.YAML_UNKNOWN_FIELD,
                    buttonPath + ".command",
                    buttonPath + ".command is not supported; use action");
        }
        YamlValues.rejectUnknown(map, BUTTON_FIELDS, buttonPath);
        ResolvableTextParser.requireOneForm(map, "text", "textKey", buttonPath);
        if (!map.containsKey("action")) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_REQUIRED, buttonPath + ".action", buttonPath + ".action is required");
        }
        List<TextArg> args = map.containsKey("args")
                ? ResolvableTextParser.parseArgs(map.get("args"), buttonPath + ".args")
                : List.of();
        ResolvableText text = ResolvableTextParser.fromPair(map, "text", "textKey", buttonPath, args);
        String id = null;
        if (map.containsKey("id")) {
            id = YamlValues.asNonBlankString(map.get("id"), buttonPath + ".id");
        }
        boolean visible = true;
        if (map.containsKey("visible")) {
            visible = YamlValues.asBoolean(map.get("visible"), buttonPath + ".visible");
        }
        VisibleWhen visibleWhen = VisibleWhenParser.parse(map.get("visibleWhen"), buttonPath + ".visibleWhen");
        return new ScenarioButtonItem(
                id,
                visible,
                visibleWhen,
                text,
                ScenarioActionParser.parse(map.get("action"), buttonPath + ".action"));
    }
}
