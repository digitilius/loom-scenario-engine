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
    static ResolvableText parseMessageValue(Object raw, String path) {
        if (raw instanceof Map<?, ?>) {
            return parseTextMap(YamlValues.castMap((Map<?, ?>) raw), path, true, true, true);
        }
        return ResolvableText.key(YamlValues.asNonBlankString(raw, path));
    }

    static ResolvableText parsePromptValue(Object raw, String path) {
        if (raw instanceof Map<?, ?>) {
            return parsePromptMap(YamlValues.castMap((Map<?, ?>) raw), path);
        }
        return ResolvableText.key(YamlValues.asNonBlankString(raw, path));
    }

    private static ResolvableText parsePromptMap(Map<String, Object> map, String path) {
        for (String key : map.keySet()) {
            if ("text".equals(key) || "textKey".equals(key) || "message".equals(key)) {
                continue;
            }
            if ("args".equals(key) || "format".equals(key)) {
                continue;
            }
            throw ScenarioParseException.of(DiagnosticCode.YAML_UNKNOWN_FIELD, path, path + " has unknown field: " + key);
        }
        boolean hasText = map.containsKey("text");
        boolean hasTextKey = map.containsKey("textKey");
        boolean hasMessage = map.containsKey("message");
        int keyCount = (hasText ? 1 : 0) + (hasTextKey ? 1 : 0) + (hasMessage ? 1 : 0);
        if (keyCount > 1) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " must not contain more than one of text, textKey, and message");
        }
        if (keyCount == 0) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " requires text, textKey, or message");
        }
        List<TextArg> args = map.containsKey("args")
                ? parseArgs(map.get("args"), path + ".args")
                : List.of();
        if (hasMessage) {
            return ResolvableText.key(YamlValues.asNonBlankString(map.get("message"), path + ".message"), args);
        }
        return fromPair(map, "text", "textKey", path, args);
    }

    /**
     * Rejects a mapping that fills both halves of a text pair, such as {@code label} and
     * {@code labelKey}.
     */
    static void rejectBothForms(Map<String, Object> map, String literalKey, String keyKey, String path) {
        if (map.containsKey(literalKey) && map.containsKey(keyKey)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " must not contain both " + literalKey + " and " + keyKey);
        }
    }

    /**
     * Requires exactly one half of a text pair, for the places where the text itself is mandatory.
     */
    static void requireOneForm(Map<String, Object> map, String literalKey, String keyKey, String path) {
        rejectBothForms(map, literalKey, keyKey, path);
        if (!map.containsKey(literalKey) && !map.containsKey(keyKey)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " requires " + literalKey + " or " + keyKey);
        }
    }

    /**
     * Builds the text from whichever half of the pair the author wrote: the key form is resolved
     * against the message bundle, the literal form is rendered as written.
     */
    static ResolvableText fromPair(
            Map<String, Object> map,
            String literalKey,
            String keyKey,
            String path,
            List<TextArg> args
    ) {
        if (map.containsKey(keyKey)) {
            return ResolvableText.key(YamlValues.asNonBlankString(map.get(keyKey), path + "." + keyKey), args);
        }
        return ResolvableText.literal(YamlValues.asDisplayText(map.get(literalKey), path + "." + literalKey), args);
    }

    static ResolvableText parseTextMap(
            Map<String, Object> map,
            String path,
            boolean allowArgs,
            boolean allowTextKey
    ) {
        return parseTextMap(map, path, allowArgs, allowTextKey, false);
    }

    static ResolvableText parseTextMap(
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
            throw ScenarioParseException.of(DiagnosticCode.YAML_UNKNOWN_FIELD, path, path + " has unknown field: " + key);
        }
        requireOneForm(map, "text", "textKey", path);
        if (map.containsKey("textKey") && !allowTextKey) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " does not support textKey");
        }
        List<TextArg> args = allowArgs && map.containsKey("args")
                ? parseArgs(map.get("args"), path + ".args")
                : List.of();
        return fromPair(map, "text", "textKey", path, args);
    }

    static List<TextArg> parseArgs(Object raw, String path) {
        if (!(raw instanceof List<?> list)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a list");
        }
        List<TextArg> args = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            args.add(parseArg(list.get(i), path + "[" + i + "]"));
        }
        return List.copyOf(args);
    }

    private static TextArg parseArg(Object raw, String path) {
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " must be a mapping with ref or literal");
        }
        Map<String, Object> map = YamlValues.castMap(mapRaw);
        boolean hasRef = map.containsKey("ref");
        boolean hasLiteral = map.containsKey("literal");
        boolean hasFormat = map.containsKey("format");
        if (hasRef == hasLiteral) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " must contain exactly one of ref or literal");
        }
        if (hasLiteral) {
            if (hasFormat || map.size() != 1) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " literal argument must contain only literal");
            }
            Object literal = map.get("literal");
            if (literal == null) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path + ".literal", path + ".literal must not be null");
            }
            if (!(literal instanceof String || literal instanceof Number || literal instanceof Boolean)) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path + ".literal", path + ".literal must be a string, number, or boolean");
            }
            return new TextArg.LiteralArg(literal);
        }
        YamlValues.rejectUnknownKey(map, REF_ARG_FIELDS, path);
        String refPath = YamlValues.asNonBlankString(map.get("ref"), path + ".ref");
        if (!hasFormat) {
            return new TextArg.RefArg(refPath);
        }
        String format = YamlValues.asNonBlankString(map.get("format"), path + ".format");
        if (!SUPPORTED_ARG_FORMATS.contains(format)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path + ".format", path + ".format has unsupported value: " + format);
        }
        return new TextArg.RefArg(refPath, format);
    }
}
