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
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Result of validating one or more scenario documents. JSON fields are {@code ok}, {@code dsl},
 * and {@code issues}.
 *
 * <p>{@code ok} is {@code false} only when at least one issue has severity {@code error}.
 * Issues are ordered by {@code source}, then {@code pointer}, then {@code code}.
 *
 * @param ok {@code true} when no issue is an error
 * @param dsl DSL version of the report, {@value #DSL}
 * @param issues diagnostics in report order
 */
public record ValidationReport(boolean ok, String dsl, List<ValidationIssue> issues) {

    /** DSL version written into every report. */
    public static final String DSL = "2.2";

    private static final Comparator<ValidationIssue> ORDER = Comparator
            .comparing(ValidationIssue::source)
            .thenComparing(ValidationIssue::pointer)
            .thenComparing(issue -> issue.code().name());

    public ValidationReport {
        Objects.requireNonNull(dsl, "dsl");
        Objects.requireNonNull(issues, "issues");
        issues = List.copyOf(issues);
    }

    /**
     * Builds a DSL 2.2 report: copies {@code issues}, sorts them, and sets {@code ok} from
     * whether any issue is an error.
     */
    public static ValidationReport of(List<ValidationIssue> issues) {
        Objects.requireNonNull(issues, "issues");
        List<ValidationIssue> sorted = new ArrayList<>(issues);
        sorted.sort(ORDER);
        boolean ok = sorted.stream().noneMatch(issue -> issue.severity() == DiagnosticSeverity.ERROR);
        return new ValidationReport(ok, DSL, sorted);
    }

    /**
     * Empty successful report.
     */
    public static ValidationReport success() {
        return new ValidationReport(true, DSL, List.of());
    }
}
