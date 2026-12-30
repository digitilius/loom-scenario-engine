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
import java.util.List;
import java.util.Objects;

/**
 * Issue collector for one parse of one document. Fail-fast throws on the first
 * {@link #fail}; collect records the issue and returns so the caller can continue.
 */
final class ParseContext {

    private final ParseMode mode;
    private final String source;
    private final List<ValidationIssue> issues = new ArrayList<>();

    private ParseContext(ParseMode mode, String source) {
        this.mode = Objects.requireNonNull(mode, "mode");
        this.source = Objects.requireNonNull(source, "source");
    }

    static ParseContext failFast(String source) {
        return new ParseContext(ParseMode.FAIL_FAST, source);
    }

    static ParseContext collect(String source) {
        return new ParseContext(ParseMode.COLLECT, source);
    }

    String source() {
        return source;
    }

    boolean collecting() {
        return mode == ParseMode.COLLECT;
    }

    /**
     * Records a document issue. Fail-fast throws {@link ScenarioParseException} with the
     * historical message; collect appends the issue in traversal order.
     */
    void fail(DiagnosticCode code, String enginePath, String message) {
        fail(code, enginePath, message, null);
    }

    void fail(DiagnosticCode code, String enginePath, String message, Throwable cause) {
        add(ScenarioParseException.of(code, enginePath, message, cause));
    }

    /**
     * Records an already built failure, used for SnakeYAML errors that carry a cause.
     */
    void add(ScenarioParseException failure) {
        Objects.requireNonNull(failure, "failure");
        if (mode == ParseMode.FAIL_FAST) {
            throw failure;
        }
        ValidationIssue issue = failure.getIssue();
        if (issue == null) {
            throw failure;
        }
        issues.add(issue);
    }

    boolean hasErrors() {
        for (ValidationIssue issue : issues) {
            if (issue.severity() == DiagnosticSeverity.ERROR) {
                return true;
            }
        }
        return false;
    }

    List<ValidationIssue> issues() {
        return List.copyOf(issues);
    }

    ValidationReport report() {
        return ValidationReport.of(issues);
    }
}
