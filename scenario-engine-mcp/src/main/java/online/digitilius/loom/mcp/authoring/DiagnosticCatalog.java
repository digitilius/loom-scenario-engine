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

package online.digitilius.loom.mcp.authoring;

import online.digitilius.loom.engine.parse.DiagnosticCode;
import online.digitilius.loom.engine.parse.DiagnosticSeverity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Catalog of stable {@link DiagnosticCode} values for {@code list_diagnostic_codes} and
 * {@code loom://diagnostics/codes}.
 */
final class DiagnosticCatalog {

    private DiagnosticCatalog() {
    }

    static Map<String, Object> catalog(String prefix) {
        String filter = prefix == null ? "" : prefix.trim().toUpperCase(Locale.ROOT);
        List<Map<String, Object>> codes = new ArrayList<>();
        for (DiagnosticCode code : DiagnosticCode.values()) {
            if (!filter.isEmpty() && !code.name().startsWith(filter)) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("code", code.name());
            row.put("hint", code.hint());
            row.put("severityDefault", defaultSeverity(code).wireName());
            codes.add(row);
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("codes", codes);
        return body;
    }

    static String toJson() {
        return JsonSupport.write(catalog(null));
    }

    private static DiagnosticSeverity defaultSeverity(DiagnosticCode code) {
        return code == DiagnosticCode.BIND_INVOKE_UNDECLARED
                ? DiagnosticSeverity.WARNING
                : DiagnosticSeverity.ERROR;
    }
}
