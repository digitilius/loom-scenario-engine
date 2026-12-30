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

/**
 * Failure while a scenario or fragment document is loaded, bootstrapped, or hot-deployed.
 *
 * <p>{@link #getMessage()} keeps the historical phrase so hosts and tests that match a substring
 * continue to work. Document load, bootstrap, and hot-deploy failures also carry a
 * {@link ValidationIssue}: stable {@link #getCode() code}, {@link #getSource() source},
 * {@link #getPointer() pointer}, and {@link #getHint() hint}.
 */
public class ScenarioParseException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final ValidationIssue issue;

    public ScenarioParseException(String message) {
        this(message, null, null);
    }

    public ScenarioParseException(String message, Throwable cause) {
        this(message, cause, null);
    }

    /**
     * Failure that carries a structured issue. {@code message} is the exception text and is also
     * stored on the issue when the issue message is the same phrase.
     */
    public ScenarioParseException(String message, ValidationIssue issue) {
        this(message, null, issue);
    }

    public ScenarioParseException(String message, Throwable cause, ValidationIssue issue) {
        super(message, cause);
        this.issue = issue;
    }

    /**
     * Builds a load failure whose {@link #getMessage()} is {@code message} unchanged.
     *
     * @param code stable catalog code
     * @param enginePath dotted path already used by the parser, such as {@code home.yaml: steps.ask}
     * @param message historical exception text
     */
    public static ScenarioParseException of(DiagnosticCode code, String enginePath, String message) {
        return of(code, enginePath, message, null);
    }

    /**
     * Same as {@link #of(DiagnosticCode, String, String)} with a cause, used when SnakeYAML fails.
     */
    public static ScenarioParseException of(
            DiagnosticCode code,
            String enginePath,
            String message,
            Throwable cause
    ) {
        DocumentLocation location = DocumentLocation.fromEnginePath(enginePath);
        ValidationIssue issue = ValidationIssue.error(
                code, location.source(), location.pointer(), message, code.hint());
        return new ScenarioParseException(message, cause, issue);
    }

    /**
     * Structured diagnostic, or {@code null} when this failure was raised without a document code
     * (registry bookkeeping such as a frozen or duplicate id).
     */
    public ValidationIssue getIssue() {
        return issue;
    }

    public DiagnosticCode getCode() {
        return issue == null ? null : issue.code();
    }

    public String getSource() {
        return issue == null ? null : issue.source();
    }

    public String getPointer() {
        return issue == null ? null : issue.pointer();
    }

    public String getHint() {
        return issue == null ? null : issue.hint();
    }
}
