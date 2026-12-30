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

package online.digitilius.loom.engine.bootstrap;

import online.digitilius.loom.engine.parse.DiagnosticCode;
import online.digitilius.loom.engine.parse.ScenarioParseException;

/**
 * Fail-fast bootstrap and hot-deploy failures that carry the same {@link DiagnosticCode} and
 * RFC 6901 pointer as document validation. {@link ScenarioParseException#getMessage()} keeps the
 * historical phrase.
 */
final class BootstrapDiagnostics {

    private BootstrapDiagnostics() {
    }

    static ScenarioParseException exception(
            DiagnosticCode code,
            String source,
            String dottedPath,
            String message
    ) {
        String label = source == null ? "" : source;
        if (dottedPath == null || dottedPath.isBlank()) {
            return ScenarioParseException.of(code, label, message);
        }
        return ScenarioParseException.of(code, label + ": " + dottedPath, message);
    }

    static ScenarioParseException exception(DiagnosticCode code, String source, String message) {
        return exception(code, source, "", message);
    }

    /**
     * YAML list-form item path used after parse, when the original mapping-or-list row shape is
     * no longer on the model. Matches pointers such as
     * {@code /steps/welcome/actions/0/row/1/button/action/id}.
     */
    static String rowItemPath(String sectionPath, int rowIndex, int itemIndex) {
        return sectionPath + "[" + rowIndex + "].row[" + itemIndex + "]";
    }
}
