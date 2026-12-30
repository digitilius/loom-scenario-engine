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

import java.io.Serializable;
import java.util.Objects;

/**
 * Public stable API. One diagnostic record. JSON fields are {@code code}, {@code severity},
 * {@code source}, {@code pointer}, {@code message}, and {@code hint}.
 *
 * @param code stable catalog code
 * @param severity {@link DiagnosticSeverity#ERROR} or {@link DiagnosticSeverity#WARNING}
 * @param source document label, the same string passed to {@link ScenarioYamlLoader#load}
 * @param pointer RFC 6901 JSON Pointer; the document root is {@code ""}
 * @param message English text for a person or an agent
 * @param hint English instruction that stays inside DSL 2.2
 */
public record ValidationIssue(
        DiagnosticCode code,
        DiagnosticSeverity severity,
        String source,
        String pointer,
        String message,
        String hint
) implements Serializable {

    public ValidationIssue {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(severity, "severity");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(pointer, "pointer");
        Objects.requireNonNull(message, "message");
        Objects.requireNonNull(hint, "hint");
    }

    /**
     * Builds an error issue. A blank {@code hint} is replaced with the default hint of {@code code}.
     */
    public static ValidationIssue error(
            DiagnosticCode code,
            String source,
            String pointer,
            String message,
            String hint
    ) {
        String resolvedHint = hint == null || hint.isBlank() ? code.hint() : hint;
        return new ValidationIssue(code, DiagnosticSeverity.ERROR, source, pointer, message, resolvedHint);
    }
}
