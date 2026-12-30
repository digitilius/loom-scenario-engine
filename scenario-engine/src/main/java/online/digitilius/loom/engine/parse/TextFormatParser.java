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

import online.digitilius.loom.engine.model.text.TextStyle;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Parses a whole-string {@code format} list on {@code prompt}, {@code message}, {@code text},
 * {@code emptyState}, and pagination labels.
 */
final class TextFormatParser {

    private TextFormatParser() {
    }

    static List<TextStyle> parseFromValue(Object raw, String path) {
        if (!(raw instanceof Map<?, ?> mapRaw)) {
            return List.of();
        }
        return parseFromMap(YamlValues.castMap(mapRaw), path);
    }

    static List<TextStyle> parseFromMap(Map<String, Object> map, String path) {
        if (!map.containsKey("format")) {
            return List.of();
        }
        return parse(map.get("format"), path + ".format");
    }

    static List<TextStyle> parse(Object raw, String path) {
        if (raw instanceof String token) {
            return validate(List.of(parseToken(token, path)), path);
        }
        if (!(raw instanceof List<?> list)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " must be a style token or a list of style tokens");
        }
        if (list.isEmpty()) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must not be empty");
        }
        List<TextStyle> styles = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            styles.add(parseToken(YamlValues.asString(list.get(i), path + "[" + i + "]"), path + "[" + i + "]"));
        }
        return validate(styles, path);
    }

    private static TextStyle parseToken(String token, String path) {
        return switch (token) {
            case "bold" -> TextStyle.BOLD;
            case "italic" -> TextStyle.ITALIC;
            case "underline" -> TextStyle.UNDERLINE;
            case "strikethrough" -> TextStyle.STRIKETHROUGH;
            case "spoiler" -> TextStyle.SPOILER;
            case "code" -> TextStyle.CODE;
            default -> throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " has unsupported value: " + token);
        };
    }

    private static List<TextStyle> validate(List<TextStyle> styles, String path) {
        if (styles.contains(TextStyle.CODE) && styles.size() > 1) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " code cannot be combined with other styles");
        }
        return List.copyOf(styles);
    }
}
