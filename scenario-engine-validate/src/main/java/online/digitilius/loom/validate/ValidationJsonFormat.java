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

package online.digitilius.loom.validate;

import online.digitilius.loom.engine.parse.ValidationReport;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * JSON envelope for L3 and L4 CLI output. L0–L2 without {@code --bindings} or {@code --dry-run}
 * still prints {@link ValidationReport#toJson()} unchanged.
 */
final class ValidationJsonFormat {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {
    };

    private ValidationJsonFormat() {
    }

    static String envelope(ValidationReport report, String level, String bindings) {
        return envelope(report, level, bindings, null);
    }

    static String envelope(ValidationReport report, String level, String bindings, DryRunReport dryRun) {
        Map<String, Object> parsed;
        try {
            parsed = JSON.readValue(report.toJson(), MAP);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to encode validation report", ex);
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", report.ok());
        body.put("dsl", report.dsl());
        body.put("level", level);
        body.put("bindings", bindings);
        body.put("issues", parsed.get("issues"));
        body.put("dryRun", dryRun == null ? null : dryRun.toJsonMap());
        try {
            return JSON.writeValueAsString(body);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to encode validation envelope", ex);
        }
    }
}
