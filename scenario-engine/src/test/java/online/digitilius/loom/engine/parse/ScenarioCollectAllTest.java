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

import online.digitilius.loom.engine.fragment.FragmentRegistry;
import online.digitilius.loom.engine.model.fragment.ScenarioFragment;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScenarioCollectAllTest {

    private static final String THREE_ERRORS = """
            id: demo
            start: missingStart
            steps:
              main:
                body: []
                next: missingNext
                unknownField: true
            """;

    @Test
    void collectAllReportsThreeIndependentIssuesWhileLoadFailsOnTheFirst() {
        ScenarioYamlLoader loader = new ScenarioYamlLoader();
        ValidationReport report = loader.collectFromString(THREE_ERRORS);

        assertFalse(report.ok());
        assertEquals(ValidationReport.DSL, report.dsl());
        assertEquals(3, report.issues().size(), report.issues().toString());
        assertEquals(
                List.of(DiagnosticCode.REF_START, DiagnosticCode.YAML_UNKNOWN_FIELD, DiagnosticCode.REF_STEP),
                report.issues().stream().map(ValidationIssue::code).toList());
        assertEquals(List.of("", "/steps/main", "/steps/main/next"),
                report.issues().stream().map(ValidationIssue::pointer).toList());
        for (ValidationIssue issue : report.issues()) {
            assertEquals("<string>", issue.source());
            assertEquals(DiagnosticSeverity.ERROR, issue.severity());
            assertFalse(issue.message().isBlank());
            assertFalse(issue.hint().isBlank());
        }

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class, () -> loader.loadFromString(THREE_ERRORS));
        assertEquals(DiagnosticCode.YAML_UNKNOWN_FIELD, ex.getCode());
        assertTrue(ex.getMessage().contains("unknown field: unknownField"), ex.getMessage());
        assertEquals("/steps/main", ex.getPointer());
    }

    @Test
    void collectAllKeepsSiblingFieldErrorsWhenOneKeyIsUnknown() {
        ValidationReport report = new ScenarioYamlLoader().collectFromString("""
                extra: true
                start: main
                steps:
                  main:
                    body: []
                """);

        assertEquals(2, report.issues().size(), report.issues().toString());
        assertEquals(
                List.of(DiagnosticCode.YAML_UNKNOWN_FIELD, DiagnosticCode.YAML_REQUIRED),
                report.issues().stream().map(ValidationIssue::code).toList());
        assertEquals(List.of("", "/id"), report.issues().stream().map(ValidationIssue::pointer).toList());
    }

    @Test
    void wrongTypedStepsDoesNotCascadeIntoStartOrRowChecks() {
        ValidationReport report = new ScenarioYamlLoader().collectFromString("""
                id: demo
                start: main
                steps: []
                """);

        assertEquals(1, report.issues().size(), report.issues().toString());
        ValidationIssue issue = report.issues().get(0);
        assertEquals(DiagnosticCode.YAML_TYPE, issue.code());
        assertEquals("/steps", issue.pointer());
        assertTrue(issue.message().contains("must be a mapping"), issue.message());
    }

    @Test
    void syntaxFailureYieldsOneIssueAndStopsTheDocument() {
        ValidationReport report = new ScenarioYamlLoader().collectFromString("id: [unterminated");

        assertEquals(1, report.issues().size(), report.issues().toString());
        assertEquals(DiagnosticCode.YAML_SYNTAX, report.issues().get(0).code());
        ScenarioParseException load = assertThrows(
                ScenarioParseException.class,
                () -> new ScenarioYamlLoader().loadFromString("id: [unterminated"));
        assertEquals(load.getMessage(), report.issues().get(0).message());
    }

    @Test
    void twoFragmentReferencesEachReportTheirOwnError() {
        FragmentRegistry registry = new FragmentRegistry();
        registry.register(new ScenarioFragment(
                "known",
                Set.of(),
                List.of(Map.of("row", List.of(Map.of("text", "ok")))),
                List.of()));
        ValidationReport report = new ScenarioYamlLoader(registry).collectFromString("""
                id: demo
                start: main
                steps:
                  main:
                    body:
                      - fragment:
                          name: missing.one
                      - fragment:
                          name: missing.two
                """);

        assertEquals(2, report.issues().size(), report.issues().toString());
        assertEquals(
                List.of(DiagnosticCode.REF_FRAGMENT, DiagnosticCode.REF_FRAGMENT),
                report.issues().stream().map(ValidationIssue::code).toList());
        assertTrue(report.issues().get(0).message().contains("missing.one"), report.issues().toString());
        assertTrue(report.issues().get(1).message().contains("missing.two"), report.issues().toString());
    }

    @Test
    void validDocumentCollectsAnEmptySuccessfulReport() {
        ValidationReport report = new ScenarioYamlLoader().collectFromString("""
                id: demo
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - text: Hello
                """);

        assertTrue(report.ok());
        assertEquals(List.of(), report.issues());
        assertEquals("demo", new ScenarioYamlLoader().loadFromString("""
                id: demo
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - text: Hello
                """).id());
    }

    @Test
    void blankDocumentCollectsOneRootIssue() {
        ValidationReport report = new ScenarioYamlLoader().collectFromString("  ");
        assertEquals(1, report.issues().size());
        assertEquals(DiagnosticCode.YAML_ROOT, report.issues().get(0).code());
    }
}
