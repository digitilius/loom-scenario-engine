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
import java.util.Optional;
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

    static ScenarioAction parse(ParseContext ctx, Object raw, String path) {
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
            return null;
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        if (!map.containsKey("type")) {
            ctx.fail(DiagnosticCode.YAML_REQUIRED, path + ".type", path + ".type is required");
            return null;
        }
        Object typeRaw = map.get("type");
        if (!(typeRaw instanceof String type) || type.isBlank()) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path + ".type", path + ".type must be a non-blank string");
            return null;
        }
        return switch (type) {
            case "goto" -> parseGoto(ctx, map, path);
            case "scenario" -> parseScenario(ctx, map, path);
            case "invoke" -> parseInvoke(ctx, map, path);
            case "cancel" -> parseEmpty(ctx, map, path, EMPTY_FIELDS, new CancelAction());
            case "exit" -> parseEmpty(ctx, map, path, EMPTY_FIELDS, new ExitAction());
            default -> {
                ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " has unknown action type: " + type);
                yield null;
            }
        };
    }

    private static ScenarioAction parseGoto(ParseContext ctx, Map<String, Object> map, String path) {
        YamlValues.rejectUnknown(ctx, map, GOTO_FIELDS, path);
        String step = requireNonBlankString(ctx, map.get("step"), path + ".step");
        return step == null ? null : new GotoAction(step);
    }

    private static ScenarioAction parseScenario(ParseContext ctx, Map<String, Object> map, String path) {
        YamlValues.rejectUnknown(ctx, map, SCENARIO_FIELDS, path);
        String id = requireNonBlankString(ctx, map.get("id"), path + ".id");
        boolean headerInherit = HeaderInheritParser.parse(ctx, map.get("header"), path + ".header");
        List<String> in = InKeysParser.parseOptional(ctx, map.get("in"), path + ".in");
        Optional<Boolean> count = parseCount(ctx, map, path);
        if (id == null || count.isEmpty()) {
            return null;
        }
        return new CallScenarioAction(id, headerInherit, count.get(), in);
    }

    private static ScenarioAction parseInvoke(ParseContext ctx, Map<String, Object> map, String path) {
        YamlValues.rejectUnknown(ctx, map, INVOKE_FIELDS, path);
        String name = requireNonBlankString(ctx, map.get("name"), path + ".name");
        Optional<Boolean> count = parseCount(ctx, map, path);
        String argument = null;
        if (map.containsKey("argument") && map.get("argument") != null) {
            Object argumentRaw = map.get("argument");
            if (!(argumentRaw instanceof String arg)) {
                ctx.fail(DiagnosticCode.YAML_TYPE, path + ".argument", path + ".argument must be a string");
            } else {
                argument = arg;
            }
        }
        Toast toast = map.containsKey("toast") ? parseToast(ctx, map.get("toast"), path + ".toast") : null;
        Sticker sticker = map.containsKey("sticker") ? parseSticker(ctx, map.get("sticker"), path + ".sticker") : null;
        if (name == null || count.isEmpty()) {
            return null;
        }
        if (map.containsKey("toast") && toast == null) {
            return null;
        }
        if (map.containsKey("sticker") && sticker == null) {
            return null;
        }
        return new InvokeAction(name, argument, count.get(), toast, sticker);
    }

    static Toast parseToast(ParseContext ctx, Object raw, String path) {
        if (raw instanceof String shortForm) {
            if (shortForm.isBlank()) {
                ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must not be blank");
                return null;
            }
            return Toast.info(ResolvableText.key(shortForm));
        }
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " must be a string or mapping");
            return null;
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        YamlValues.rejectUnknown(ctx, map, TOAST_FIELDS, path);

        Toast.Type type = Toast.Type.INFO;
        if (map.containsKey("type")) {
            Toast.Type parsedType = parseToastType(ctx, map.get("type"), path + ".type");
            if (parsedType != null) {
                type = parsedType;
            }
        }

        ResolvableText message = parseToastMessage(ctx, map, path);
        Toast.Channel channel = null;
        if (map.containsKey("channel")) {
            channel = parseToastChannel(ctx, map.get("channel"), path + ".channel");
        }

        boolean persist = false;
        if (map.containsKey("persist")) {
            Object persistRaw = map.get("persist");
            if (!(persistRaw instanceof Boolean bool)) {
                ctx.fail(DiagnosticCode.YAML_TYPE, path + ".persist", path + ".persist must be a boolean");
            } else {
                persist = bool;
            }
        }

        Duration ttl = null;
        if (map.containsKey("ttl")) {
            ttl = parseDuration(ctx, map.get("ttl"), path + ".ttl");
        }

        if (message == null) {
            return null;
        }
        return new Toast(type, message, channel, ttl, persist);
    }

    static Sticker parseSticker(ParseContext ctx, Object raw, String path) {
        if (raw instanceof String shortForm) {
            if (shortForm.isBlank()) {
                ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must not be blank");
                return null;
            }
            return Sticker.pool(shortForm);
        }
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " must be a string or mapping");
            return null;
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        YamlValues.rejectUnknown(ctx, map, STICKER_FIELDS, path);

        boolean hasPool = map.containsKey("pool");
        boolean hasSource = map.containsKey("source");
        if (hasPool == hasSource) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " requires exactly one of pool or source");
            return null;
        }

        Duration ttl = map.containsKey("ttl")
                ? parseDuration(ctx, map.get("ttl"), path + ".ttl")
                : Sticker.DEFAULT_TTL;
        if (ttl == null) {
            ttl = Sticker.DEFAULT_TTL;
        }

        if (hasPool) {
            String pool = requireNonBlankString(ctx, map.get("pool"), path + ".pool");
            return pool == null ? null : new Sticker(pool, null, ttl);
        }
        StickerSource source = parseStickerSource(ctx, map.get("source"), path + ".source");
        return source == null ? null : new Sticker(null, source, ttl);
    }

    private static StickerSource parseStickerSource(ParseContext ctx, Object raw, String path) {
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a mapping");
            return null;
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        YamlValues.rejectUnknown(ctx, map, STICKER_SOURCE_FIELDS, path);
        String type = requireNonBlankString(ctx, map.get("type"), path + ".type");
        if (type == null) {
            return null;
        }
        type = type.toLowerCase(Locale.ROOT);
        return switch (type) {
            case "emoji" -> {
                if (!map.containsKey("value")) {
                    ctx.fail(DiagnosticCode.YAML_REQUIRED, path + ".value", path + ".value is required for emoji");
                    yield null;
                }
                String value = requireNonBlankString(ctx, map.get("value"), path + ".value");
                yield value == null ? null : new StickerSource.Emoji(value);
            }
            case "file" -> {
                if (!map.containsKey("path")) {
                    ctx.fail(DiagnosticCode.YAML_REQUIRED, path + ".path", path + ".path is required for file");
                    yield null;
                }
                String filePath = requireNonBlankString(ctx, map.get("path"), path + ".path");
                yield filePath == null ? null : new StickerSource.File(filePath);
            }
            default -> {
                ctx.fail(DiagnosticCode.YAML_TYPE, path + ".type", path + ".type must be emoji or file");
                yield null;
            }
        };
    }

    private static ResolvableText parseToastMessage(ParseContext ctx, Map<String, Object> map, String path) {
        boolean hasMessage = map.containsKey("message");
        boolean hasMessageKey = map.containsKey("messageKey");
        if (hasMessage && hasMessageKey) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " must not contain both message and messageKey");
            return null;
        }
        if (!hasMessage && !hasMessageKey) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " requires message or messageKey");
            return null;
        }
        if (hasMessageKey) {
            String key = requireNonBlankString(ctx, map.get("messageKey"), path + ".messageKey");
            return key == null ? null : ResolvableText.key(key);
        }
        Object messageRaw = map.get("message");
        if (messageRaw instanceof String text) {
            if (text.isBlank()) {
                ctx.fail(DiagnosticCode.YAML_TYPE, path + ".message", path + ".message must not be blank");
                return null;
            }
            // Short semantic: message: key-or-literal treated as textKey (DSL convention for toast.message)
            return ResolvableText.key(text);
        }
        if (messageRaw instanceof Map<?, ?> messageMapRaw) {
            Map<String, Object> messageMap = YamlValues.castMap(messageMapRaw);
            YamlValues.rejectUnknown(ctx, messageMap, TOAST_MESSAGE_FIELDS, path + ".message");
            boolean hasText = messageMap.containsKey("text");
            boolean hasTextKey = messageMap.containsKey("textKey");
            if (hasText == hasTextKey) {
                ctx.fail(DiagnosticCode.YAML_SHAPE, path + ".message", path + ".message requires exactly one of text or textKey");
                return null;
            }
            if (hasTextKey) {
                String key = requireNonBlankString(ctx, messageMap.get("textKey"), path + ".message.textKey");
                return key == null ? null : ResolvableText.key(key);
            }
            String text = requireNonBlankString(ctx, messageMap.get("text"), path + ".message.text");
            return text == null ? null : ResolvableText.literal(text);
        }
        ctx.fail(DiagnosticCode.YAML_SHAPE, path + ".message", path + ".message must be a string or mapping");
        return null;
    }

    private static Toast.Type parseToastType(ParseContext ctx, Object raw, String path) {
        String value = requireNonBlankString(ctx, raw, path);
        if (value == null) {
            return null;
        }
        try {
            return Toast.Type.valueOf(value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be one of info, success, warning, error");
            return null;
        }
    }

    private static Toast.Channel parseToastChannel(ParseContext ctx, Object raw, String path) {
        String value = requireNonBlankString(ctx, raw, path);
        if (value == null) {
            return null;
        }
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "inline" -> Toast.Channel.INLINE;
            case "bubble" -> Toast.Channel.BUBBLE;
            case "callback" -> Toast.Channel.CALLBACK;
            default -> {
                ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be inline, bubble, or callback");
                yield null;
            }
        };
    }

    static Duration parseDuration(ParseContext ctx, Object raw, String path) {
        if (raw instanceof Number number) {
            long millis = number.longValue();
            if (millis < 0) {
                ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a non-negative duration");
                return null;
            }
            return Duration.ofMillis(millis);
        }
        if (!(raw instanceof String text) || text.isBlank()) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a duration string like 3s");
            return null;
        }
        Matcher matcher = DURATION_PATTERN.matcher(text.trim());
        if (!matcher.matches()) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a duration string like 3s, 500ms, 2m, or 1h");
            return null;
        }
        long amount = Long.parseLong(matcher.group(1));
        String unit = matcher.group(2).toLowerCase(Locale.ROOT);
        return switch (unit) {
            case "ms" -> Duration.ofMillis(amount);
            case "s" -> Duration.ofSeconds(amount);
            case "m" -> Duration.ofMinutes(amount);
            case "h" -> Duration.ofHours(amount);
            default -> {
                ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " has unknown duration unit");
                yield null;
            }
        };
    }

    private static ScenarioAction parseEmpty(
            ParseContext ctx,
            Map<String, Object> map,
            String path,
            Set<String> allowed,
            ScenarioAction action
    ) {
        YamlValues.rejectUnknown(ctx, map, allowed, path);
        return action;
    }

    private static Optional<Boolean> parseCount(ParseContext ctx, Map<String, Object> map, String path) {
        if (!map.containsKey("count")) {
            return Optional.of(Boolean.FALSE);
        }
        Object raw = map.get("count");
        if (!(raw instanceof Boolean bool)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path + ".count", path + ".count must be a boolean");
            return Optional.empty();
        }
        return Optional.of(bool);
    }

    private static String requireNonBlankString(ParseContext ctx, Object value, String path) {
        if (!(value instanceof String text) || text.isBlank()) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a non-blank string");
            return null;
        }
        return text;
    }
}
