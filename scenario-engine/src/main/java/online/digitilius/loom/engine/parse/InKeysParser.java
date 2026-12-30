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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Parses YAML {@code in: [<key>, …]} on step {@code call}, a {@code scenario} action, and
 * {@code input.details}.
 */
final class InKeysParser {

    private InKeysParser() {
    }

    static List<String> parseOptional(Object raw, String path) {
        if (raw == null) {
            return List.of();
        }
        if (raw instanceof Map<?, ?>) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a list of keys, not a mapping");
        }
        if (!(raw instanceof List<?> list)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path, path + " must be a list of keys");
        }
        List<String> keys = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < list.size(); i++) {
            Object entry = list.get(i);
            if (entry == null) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path + "[" + i + "]", path + "[" + i + "] must not be null");
            }
            if (!(entry instanceof String key)) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path + "[" + i + "]", path + "[" + i + "] must be a string");
            }
            if (key.isBlank()) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_TYPE, path + "[" + i + "]", path + "[" + i + "] must be a non-blank string");
            }
            if (!seen.add(key)) {
                throw ScenarioParseException.of(DiagnosticCode.YAML_SHAPE, path, path + " has duplicate key: " + key);
            }
            keys.add(key);
        }
        return List.copyOf(keys);
    }
}