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

import online.digitilius.loom.engine.parse.DiagnosticSeverity;
import online.digitilius.loom.engine.parse.ValidationIssue;
import online.digitilius.loom.engine.parse.ValidationReport;

/**
 * Text rendering of a {@link ValidationReport} for {@code loom-validate --format text}.
 */
final class ValidationTextFormat {

    private ValidationTextFormat() {
    }

    static String format(ValidationReport report, int scenarioCount) {
        return format(report, scenarioCount, null);
    }

    static String format(ValidationReport report, int scenarioCount, String bindings) {
        return format(report, scenarioCount, bindings, false, null);
    }

    static String format(
            ValidationReport report,
            int scenarioCount,
            String bindings,
            boolean dryRunRequested,
            DryRunReport dryRun
    ) {
        StringBuilder out = new StringBuilder();
        for (ValidationIssue issue : report.issues()) {
            appendIssue(out, issue);
        }
        out.append("scenarios: ").append(scenarioCount).append('\n');
        if (bindings != null) {
            out.append("bindings: ").append(bindings).append('\n');
        }
        if (dryRunRequested) {
            appendDryRun(out, dryRun);
        }
        out.append("ok: ").append(report.ok()).append('\n');
        out.append("dsl: ").append(report.dsl()).append('\n');
        int errors = 0;
        int warnings = 0;
        for (ValidationIssue issue : report.issues()) {
            if (issue.severity() == DiagnosticSeverity.ERROR) {
                errors++;
            } else if (issue.severity() == DiagnosticSeverity.WARNING) {
                warnings++;
            }
        }
        out.append("issues: ")
                .append(errors)
                .append(errors == 1 ? " error" : " errors")
                .append(", ")
                .append(warnings)
                .append(warnings == 1 ? " warning" : " warnings")
                .append('\n');
        return out.toString();
    }

    private static void appendDryRun(StringBuilder out, DryRunReport dryRun) {
        if (dryRun == null) {
            out.append("dry-run: skipped\n");
            return;
        }
        out.append("dry-run: reachable ")
                .append(dryRun.reachable().size())
                .append(", unreachable ")
                .append(dryRun.unreachable().size())
                .append(", handler-edges ")
                .append(dryRun.handlerEdges().size())
                .append(", truncated ")
                .append(dryRun.truncated())
                .append('\n');
        if (!dryRun.unreachable().isEmpty()) {
            out.append("unreachable: ")
                    .append(String.join(", ", dryRun.unreachable()))
                    .append('\n');
        }
    }

    private static void appendIssue(StringBuilder out, ValidationIssue issue) {
        out.append(issue.severity().wireName())
                .append(' ')
                .append(issue.code().name())
                .append(' ')
                .append(issue.source())
                .append(' ')
                .append(issue.pointer())
                .append('\n');
        out.append("  ").append(issue.message()).append('\n');
        if (issue.hint() != null && !issue.hint().isBlank()) {
            out.append("  ").append(issue.hint()).append('\n');
        }
    }
}