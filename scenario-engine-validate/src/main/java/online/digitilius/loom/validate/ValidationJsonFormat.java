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
public final class ValidationJsonFormat {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {
    };

    private ValidationJsonFormat() {
    }

    /**
     * Encodes the L3/L4 envelope with {@code dryRun} left {@code null}.
     *
     * @param report collect-all validation report
     * @param level {@code document}, {@code set}, or {@code bindings}
     * @param bindings {@code checked} or {@code skipped}
     * @return compact JSON envelope
     */
    public static String envelope(ValidationReport report, String level, String bindings) {
        return envelope(report, level, bindings, null);
    }

    /**
     * Encodes the L3/L4 envelope used by {@code loom-validate} and authoring MCP tools.
     *
     * @param report collect-all validation report
     * @param level {@code document}, {@code set}, or {@code bindings}
     * @param bindings {@code checked} or {@code skipped}
     * @param dryRun L4 result, or {@code null} when dry-run did not run
     * @return compact JSON envelope
     */
    public static String envelope(ValidationReport report, String level, String bindings, DryRunReport dryRun) {
        try {
            return JSON.writeValueAsString(envelopeMap(report, level, bindings, dryRun));
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to encode validation envelope", ex);
        }
    }

    /**
     * Envelope object with the same fields as {@link #envelope(ValidationReport, String, String, DryRunReport)}.
     *
     * @param report collect-all validation report
     * @param level {@code document}, {@code set}, or {@code bindings}
     * @param bindings {@code checked} or {@code skipped}
     * @param dryRun L4 result, or {@code null} when dry-run did not run
     * @return ordered map {@code ok}, {@code dsl}, {@code level}, {@code bindings}, {@code issues},
     *         {@code dryRun}
     */
    public static Map<String, Object> envelopeMap(
            ValidationReport report,
            String level,
            String bindings,
            DryRunReport dryRun
    ) {
        Map<String, Object> parsed = parseReport(report);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", report.ok());
        body.put("dsl", report.dsl());
        body.put("level", level);
        body.put("bindings", bindings);
        body.put("issues", parsed.get("issues"));
        body.put("dryRun", dryRun == null ? null : dryRun.toJsonMap());
        return body;
    }

    /**
     * Parses {@link ValidationReport#toJson()} into a map so MCP {@code structuredContent} matches
     * the facade JSON object.
     *
     * @param report collect-all validation report
     * @return map with {@code ok}, {@code dsl}, and {@code issues}
     */
    public static Map<String, Object> reportMap(ValidationReport report) {
        return parseReport(report);
    }

    private static Map<String, Object> parseReport(ValidationReport report) {
        try {
            return JSON.readValue(report.toJson(), MAP);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to encode validation report", ex);
        }
    }
}
