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

import online.digitilius.loom.engine.model.dsl.ResolvableText;
import online.digitilius.loom.engine.model.dsl.TextArg;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Parses the "literal text or message key" pairs of the DSL, such as {@code text}/{@code textKey}
 * and {@code label}/{@code labelKey}, together with their {@code args}.
 */
final class ResolvableTextParser {

    private static final Set<String> SUPPORTED_ARG_FORMATS = Set.of("number", "date", "datetime", "time");
    private static final Set<String> REF_ARG_FIELDS = Set.of("ref", "format");

    private ResolvableTextParser() {
    }

    /**
     * Reads a value that defaults to a message key when written as a plain scalar, which is the
     * convention for prompts, pagination labels, and other operator-facing text.
     */
    static ResolvableText parseMessageValue(ParseContext ctx, Object raw, String path) {
        if (raw instanceof Map<?, ?>) {
            return parseTextMap(ctx, YamlValues.castMap((Map<?, ?>) raw), path, true, true, true);
        }
        String key = YamlValues.asNonBlankString(ctx, raw, path);
        return key == null ? null : ResolvableText.key(key);
    }

    static ResolvableText parsePromptValue(ParseContext ctx, Object raw, String path) {
        if (raw instanceof Map<?, ?>) {
            return parsePromptMap(ctx, YamlValues.castMap((Map<?, ?>) raw), path);
        }
        String key = YamlValues.asNonBlankString(ctx, raw, path);
        return key == null ? null : ResolvableText.key(key);
    }

    private static ResolvableText parsePromptMap(ParseContext ctx, Map<String, Object> map, String path) {
        for (String key : map.keySet()) {
            if ("text".equals(key) || "textKey".equals(key) || "message".equals(key)) {
                continue;
            }
            if ("args".equals(key) || "format".equals(key)) {
                continue;
            }
            ctx.fail(DiagnosticCode.YAML_UNKNOWN_FIELD, path, path + " has unknown field: " + key);
        }
        boolean hasText = map.containsKey("text");
        boolean hasTextKey = map.containsKey("textKey");
        boolean hasMessage = map.containsKey("message");
        int keyCount = (hasText ? 1 : 0) + (hasTextKey ? 1 : 0) + (hasMessage ? 1 : 0);
        if (keyCount > 1) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " must not contain more than one of text, textKey, and message");
            return null;
        }
        if (keyCount == 0) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " requires text, textKey, or message");
            return null;
        }
        List<TextArg> args = map.containsKey("args")
                ? parseArgs(ctx, map.get("args"), path + ".args")
                : List.of();
        if (hasMessage) {
            String message = YamlValues.asNonBlankString(ctx, map.get("message"), path + ".message");
            return message == null ? null : ResolvableText.key(message, args);
        }
        return fromPair(ctx, map, "text", "textKey", path, args);
    }

    /**
     * Rejects a mapping that fills both halves of a text pair, such as {@code label} and
     * {@code labelKey}.
     */
    static void rejectBothForms(
            ParseContext ctx,
            Map<String, Object> map,
            String literalKey,
            String keyKey,
            String path
    ) {
        if (map.containsKey(literalKey) && map.containsKey(keyKey)) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " must not contain both " + literalKey + " and " + keyKey);
        }
    }

    /**
     * Requires exactly one half of a text pair, for the places where the text itself is mandatory.
     *
     * @return {@code false} when the pair is missing or duplicated
     */
    static boolean requireOneForm(
            ParseContext ctx,
            Map<String, Object> map,
            String literalKey,
            String keyKey,
            String path
    ) {
        rejectBothForms(ctx, map, literalKey, keyKey, path);
        if (map.containsKey(literalKey) && map.containsKey(keyKey)) {
            return false;
        }
        if (!map.containsKey(literalKey) && !map.containsKey(keyKey)) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " requires " + literalKey + " or " + keyKey);
            return false;
        }
        return true;
    }

    /**
     * Builds the text from whichever half of the pair the author wrote: the key form is resolved
     * against the message bundle, the literal form is rendered as written.
     */
    static ResolvableText fromPair(
            ParseContext ctx,
            Map<String, Object> map,
            String literalKey,
            String keyKey,
            String path,
            List<TextArg> args
    ) {
        if (map.containsKey(keyKey)) {
            String key = YamlValues.asNonBlankString(ctx, map.get(keyKey), path + "." + keyKey);
            return key == null ? null : ResolvableText.key(key, args);
        }
        if (!map.containsKey(literalKey)) {
            return null;
        }
        String text = YamlValues.asDisplayText(ctx, map.get(literalKey), path + "." + literalKey);
        return text == null ? null : ResolvableText.literal(text, args);
    }

    static ResolvableText parseTextMap(
            ParseContext ctx,
            Map<String, Object> map,
            String path,
            boolean allowArgs,
            boolean allowTextKey
    ) {
        return parseTextMap(ctx, map, path, allowArgs, allowTextKey, false);
    }

    static ResolvableText parseTextMap(
            ParseContext ctx,
            Map<String, Object> map,
            String path,
            boolean allowArgs,
            boolean allowTextKey,
            boolean allowFormat
    ) {
        for (String key : map.keySet()) {
            if ("text".equals(key) || "textKey".equals(key)) {
                continue;
            }
            if (allowArgs && "args".equals(key)) {
                continue;
            }
            if (allowFormat && "format".equals(key)) {
                continue;
            }
            ctx.fail(DiagnosticCode.YAML_UNKNOWN_FIELD, path, path + " has unknown field: " + key);
        }
        boolean oneForm = requireOneForm(ctx, map, "text", "textKey", path);
        if (map.containsKey("textKey") && !allowTextKey) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " does not support textKey");
            return null;
        }
        if (!oneForm) {
            return null;
        }
        List<TextArg> args = allowArgs && map.containsKey("args")
                ? parseArgs(ctx, map.get("args"), path + ".args")
                : List.of();
        return fromPair(ctx, map, "text", "textKey", path, args);
    }

    static List<TextArg> parseArgs(ParseContext ctx, Object raw, String path) {
        if (!(raw instanceof List<?> list)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path, path + " must be a list");
            return List.of();
        }
        List<TextArg> args = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            TextArg arg = parseArg(ctx, list.get(i), path + "[" + i + "]");
            if (arg != null) {
                args.add(arg);
            }
        }
        return List.copyOf(args);
    }

    private static TextArg parseArg(ParseContext ctx, Object raw, String path) {
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " must be a mapping with ref or literal");
            return null;
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        boolean hasRef = map.containsKey("ref");
        boolean hasLiteral = map.containsKey("literal");
        boolean hasFormat = map.containsKey("format");
        if (hasRef == hasLiteral) {
            ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " must contain exactly one of ref or literal");
            return null;
        }
        if (hasLiteral) {
            if (hasFormat || map.size() != 1) {
                ctx.fail(DiagnosticCode.YAML_SHAPE, path, path + " literal argument must contain only literal");
                return null;
            }
            Object literal = map.get("literal");
            if (literal == null) {
                ctx.fail(DiagnosticCode.YAML_TYPE, path + ".literal", path + ".literal must not be null");
                return null;
            }
            if (!(literal instanceof String || literal instanceof Number || literal instanceof Boolean)) {
                ctx.fail(DiagnosticCode.YAML_TYPE, path + ".literal", path + ".literal must be a string, number, or boolean");
                return null;
            }
            return new TextArg.LiteralArg(literal);
        }
        YamlValues.rejectUnknownKey(ctx, map, REF_ARG_FIELDS, path);
        String refPath = YamlValues.asNonBlankString(ctx, map.get("ref"), path + ".ref");
        if (refPath == null) {
            return null;
        }
        if (!hasFormat) {
            return new TextArg.RefArg(refPath);
        }
        String format = YamlValues.asNonBlankString(ctx, map.get("format"), path + ".format");
        if (format == null) {
            return null;
        }
        if (!SUPPORTED_ARG_FORMATS.contains(format)) {
            ctx.fail(DiagnosticCode.YAML_TYPE, path + ".format", path + ".format has unsupported value: " + format);
            return null;
        }
        return new TextArg.RefArg(refPath, format);
    }
}
