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

import online.digitilius.loom.engine.model.Sticker;
import online.digitilius.loom.engine.model.StickerSource;
import online.digitilius.loom.engine.model.Toast;
import online.digitilius.loom.engine.model.action.CancelAction;
import online.digitilius.loom.engine.model.action.ExitAction;
import online.digitilius.loom.engine.model.action.GotoAction;
import online.digitilius.loom.engine.model.action.InvokeAction;
import online.digitilius.loom.engine.model.action.ScenarioAction;
import online.digitilius.loom.engine.model.action.CallScenarioAction;
import online.digitilius.loom.engine.model.dsl.ResolvableText;

import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ScenarioActionParser {

    private static final Set<String> GOTO_FIELDS = Set.of("type", "step");
    private static final Set<String> SCENARIO_FIELDS = Set.of("type", "id", "header", "count", "in");
    private static final Set<String> INVOKE_FIELDS = Set.of("type", "name", "argument", "count", "toast", "sticker");
    private static final Set<String> EMPTY_FIELDS = Set.of("type");
    private static final Set<String> TOAST_FIELDS = Set.of("type", "message", "messageKey", "channel", "ttl", "persist");
    private static final Set<String> TOAST_MESSAGE_FIELDS = Set.of("text", "textKey");
    private static final Set<String> STICKER_FIELDS = Set.of("pool", "source", "ttl");
    private static final Set<String> STICKER_SOURCE_FIELDS = Set.of("type", "value", "path");
    private static final Pattern DURATION_PATTERN = Pattern.compile("^(\\d+)(ms|s|m|h)$", Pattern.CASE_INSENSITIVE);

    private ScenarioActionParser() {
    }

    static ScenarioAction parse(Object raw, String path) {
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        if (!map.containsKey("type")) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_REQUIRED, path + ".type", path + ".type is required");
        }
        Object typeRaw = map.get("type");
        if (!(typeRaw instanceof String type) || type.isBlank()) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path + ".type", path + ".type must be a non-blank string");
        }
        return switch (type) {
            case "goto" -> parseGoto(map, path);
            case "scenario" -> parseScenario(map, path);
            case "invoke" -> parseInvoke(map, path);
            case "cancel" -> parseEmpty(map, path, EMPTY_FIELDS, new CancelAction());
            case "exit" -> parseEmpty(map, path, EMPTY_FIELDS, new ExitAction());
            default -> throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " has unknown action type: " + type);
        };
    }

    private static ScenarioAction parseGoto(Map<String, Object> map, String path) {
        YamlValues.rejectUnknown(map, GOTO_FIELDS, path);
        return new GotoAction(requireNonBlankString(map.get("step"), path + ".step"));
    }

    private static ScenarioAction parseScenario(Map<String, Object> map, String path) {
        YamlValues.rejectUnknown(map, SCENARIO_FIELDS, path);
        String id = requireNonBlankString(map.get("id"), path + ".id");
        boolean headerInherit = HeaderInheritParser.parse(map.get("header"), path + ".header");
        List<String> in = InKeysParser.parseOptional(map.get("in"), path + ".in");
        return new CallScenarioAction(id, headerInherit, parseCount(map, path), in);
    }

    private static ScenarioAction parseInvoke(Map<String, Object> map, String path) {
        YamlValues.rejectUnknown(map, INVOKE_FIELDS, path);
        String name = requireNonBlankString(map.get("name"), path + ".name");
        boolean count = parseCount(map, path);
        String argument = null;
        if (map.containsKey("argument") && map.get("argument") != null) {
            Object argumentRaw = map.get("argument");
            if (!(argumentRaw instanceof String arg)) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path + ".argument", path + ".argument must be a string");
            }
            argument = arg;
        }
        Toast toast = map.containsKey("toast") ? parseToast(map.get("toast"), path + ".toast") : null;
        Sticker sticker = map.containsKey("sticker") ? parseSticker(map.get("sticker"), path + ".sticker") : null;
        return new InvokeAction(name, argument, count, toast, sticker);
    }

    static Toast parseToast(Object raw, String path) {
        if (raw instanceof String shortForm) {
            if (shortForm.isBlank()) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must not be blank");
            }
            return Toast.info(ResolvableText.key(shortForm));
        }
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " must be a string or mapping");
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        YamlValues.rejectUnknown(map, TOAST_FIELDS, path);

        Toast.Type type = Toast.Type.INFO;
        if (map.containsKey("type")) {
            type = parseToastType(map.get("type"), path + ".type");
        }

        ResolvableText message = parseToastMessage(map, path);
        Toast.Channel channel = null;
        if (map.containsKey("channel")) {
            channel = parseToastChannel(map.get("channel"), path + ".channel");
        }

        boolean persist = false;
        if (map.containsKey("persist")) {
            Object persistRaw = map.get("persist");
            if (!(persistRaw instanceof Boolean bool)) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path + ".persist", path + ".persist must be a boolean");
            }
            persist = bool;
        }

        Duration ttl = null;
        if (map.containsKey("ttl")) {
            ttl = parseDuration(map.get("ttl"), path + ".ttl");
        }

        return new Toast(type, message, channel, ttl, persist);
    }

    static Sticker parseSticker(Object raw, String path) {
        if (raw instanceof String shortForm) {
            if (shortForm.isBlank()) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must not be blank");
            }
            return Sticker.pool(shortForm);
        }
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " must be a string or mapping");
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        YamlValues.rejectUnknown(map, STICKER_FIELDS, path);

        boolean hasPool = map.containsKey("pool");
        boolean hasSource = map.containsKey("source");
        if (hasPool == hasSource) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " requires exactly one of pool or source");
        }

        Duration ttl = map.containsKey("ttl")
                ? parseDuration(map.get("ttl"), path + ".ttl")
                : Sticker.DEFAULT_TTL;

        if (hasPool) {
            return new Sticker(requireNonBlankString(map.get("pool"), path + ".pool"), null, ttl);
        }
        return new Sticker(null, parseStickerSource(map.get("source"), path + ".source"), ttl);
    }

    private static StickerSource parseStickerSource(Object raw, String path) {
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        YamlValues.rejectUnknown(map, STICKER_SOURCE_FIELDS, path);
        String type = requireNonBlankString(map.get("type"), path + ".type").toLowerCase(Locale.ROOT);
        return switch (type) {
            case "emoji" -> {
                if (!map.containsKey("value")) {
                    throw ScenarioParseException.of(DiagnosticCode.YAML_REQUIRED, path + ".value", path + ".value is required for emoji");
                }
                yield new StickerSource.Emoji(requireNonBlankString(map.get("value"), path + ".value"));
            }
            case "file" -> {
                if (!map.containsKey("path")) {
                    throw ScenarioParseException.of(DiagnosticCode.YAML_REQUIRED, path + ".path", path + ".path is required for file");
                }
                yield new StickerSource.File(requireNonBlankString(map.get("path"), path + ".path"));
            }
            default -> throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path + ".type", path + ".type must be emoji or file");
        };
    }

    private static ResolvableText parseToastMessage(Map<String, Object> map, String path) {
        boolean hasMessage = map.containsKey("message");
        boolean hasMessageKey = map.containsKey("messageKey");
        if (hasMessage && hasMessageKey) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " must not contain both message and messageKey");
        }
        if (!hasMessage && !hasMessageKey) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " requires message or messageKey");
        }
        if (hasMessageKey) {
            return ResolvableText.key(requireNonBlankString(map.get("messageKey"), path + ".messageKey"));
        }
        Object messageRaw = map.get("message");
        if (messageRaw instanceof String text) {
            if (text.isBlank()) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path + ".message", path + ".message must not be blank");
            }
            // Short semantic: message: key-or-literal treated as textKey (DSL convention for toast.message)
            return ResolvableText.key(text);
        }
        if (messageRaw instanceof Map<?, ?> messageMapRaw) {
            Map<String, Object> messageMap = YamlValues.castMap(messageMapRaw);
            YamlValues.rejectUnknown(messageMap, TOAST_MESSAGE_FIELDS, path + ".message");
            boolean hasText = messageMap.containsKey("text");
            boolean hasTextKey = messageMap.containsKey("textKey");
            if (hasText == hasTextKey) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path + ".message", path + ".message requires exactly one of text or textKey");
            }
            if (hasTextKey) {
                return ResolvableText.key(requireNonBlankString(messageMap.get("textKey"), path + ".message.textKey"));
            }
            return ResolvableText.literal(requireNonBlankString(messageMap.get("text"), path + ".message.text"));
        }
        throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path + ".message", path + ".message must be a string or mapping");
    }

    private static Toast.Type parseToastType(Object raw, String path) {
        String value = requireNonBlankString(raw, path).toUpperCase(Locale.ROOT);
        try {
            return Toast.Type.valueOf(value);
        } catch (IllegalArgumentException ex) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be one of info, success, warning, error");
        }
    }

    private static Toast.Channel parseToastChannel(Object raw, String path) {
        String value = requireNonBlankString(raw, path).toLowerCase(Locale.ROOT);
        return switch (value) {
            case "inline" -> Toast.Channel.INLINE;
            case "bubble" -> Toast.Channel.BUBBLE;
            case "callback" -> Toast.Channel.CALLBACK;
            default -> throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be inline, bubble, or callback");
        };
    }

    static Duration parseDuration(Object raw, String path) {
        if (raw instanceof Number number) {
            long millis = number.longValue();
            if (millis < 0) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a non-negative duration");
            }
            return Duration.ofMillis(millis);
        }
        if (!(raw instanceof String text) || text.isBlank()) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a duration string like 3s");
        }
        Matcher matcher = DURATION_PATTERN.matcher(text.trim());
        if (!matcher.matches()) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a duration string like 3s, 500ms, 2m, or 1h");
        }
        long amount = Long.parseLong(matcher.group(1));
        String unit = matcher.group(2).toLowerCase(Locale.ROOT);
        return switch (unit) {
            case "ms" -> Duration.ofMillis(amount);
            case "s" -> Duration.ofSeconds(amount);
            case "m" -> Duration.ofMinutes(amount);
            case "h" -> Duration.ofHours(amount);
            default -> throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " has unknown duration unit");
        };
    }

    private static ScenarioAction parseEmpty(Map<String, Object> map, String path, Set<String> allowed, ScenarioAction action) {
        YamlValues.rejectUnknown(map, allowed, path);
        return action;
    }

    private static boolean parseCount(Map<String, Object> map, String path) {
        if (!map.containsKey("count")) {
            return false;
        }
        Object raw = map.get("count");
        if (!(raw instanceof Boolean bool)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path + ".count", path + ".count must be a boolean");
        }
        return bool;
    }

    private static String requireNonBlankString(Object value, String path) {
        if (!(value instanceof String text) || text.isBlank()) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a non-blank string");
        }
        return text;
    }
}
