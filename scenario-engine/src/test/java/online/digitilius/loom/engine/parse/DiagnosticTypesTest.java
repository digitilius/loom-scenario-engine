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

import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiagnosticTypesTest {

    private static final Set<String> CATALOG = Set.of(
            "YAML_SYNTAX",
            "YAML_DUPLICATE_KEY",
            "YAML_LIMIT",
            "YAML_ROOT",
            "YAML_UNKNOWN_FIELD",
            "YAML_TYPE",
            "YAML_REQUIRED",
            "YAML_SHAPE",
            "YAML_FORBIDDEN_READ",
            "REF_START",
            "REF_STEP",
            "REF_SCENARIO",
            "REF_FRAGMENT",
            "ROW_ID_DUPLICATE",
            "ROW_SHAPE",
            "BIND_CONTROLLER",
            "BIND_LOAD",
            "BIND_COMMIT",
            "BIND_SOURCE",
            "BIND_STEP_HANDLER",
            "BIND_CONTEXT_KEY",
            "BIND_INVOKE_UNDECLARED");

    @Test
    void catalogMatchesPhase0CodesAndHintsStayInsideDsl() {
        assertEquals(CATALOG, EnumSet.allOf(DiagnosticCode.class).stream()
                .map(Enum::name)
                .collect(Collectors.toSet()));
        for (DiagnosticCode code : DiagnosticCode.values()) {
            assertEquals(code.name(), code.name());
            assertFalse(code.hint().isBlank(), code.name());
            assertFalse(code.hint().contains("nextBy"), code.name());
            assertFalse(code.hint().contains("error.message") && code != DiagnosticCode.YAML_FORBIDDEN_READ,
                    code.name());
        }
        assertEquals("error", DiagnosticSeverity.ERROR.wireName());
        assertEquals("warning", DiagnosticSeverity.WARNING.wireName());
    }

    @Test
    void issueRequiresEveryJsonField() {
        ValidationIssue issue = ValidationIssue.error(
                DiagnosticCode.YAML_UNKNOWN_FIELD,
                "scenarios/home.yaml",
                "/steps/welcome/actions/0",
                "unknown field: count",
                "Remove count.");
        assertEquals(DiagnosticCode.YAML_UNKNOWN_FIELD, issue.code());
        assertEquals(DiagnosticSeverity.ERROR, issue.severity());
        assertEquals("scenarios/home.yaml", issue.source());
        assertEquals("/steps/welcome/actions/0", issue.pointer());
        assertEquals("unknown field: count", issue.message());
        assertEquals("Remove count.", issue.hint());

        ValidationIssue defaultHint = ValidationIssue.error(
                DiagnosticCode.YAML_REQUIRED, "home.yaml", "/id", "root.id is required", " ");
        assertEquals(DiagnosticCode.YAML_REQUIRED.hint(), defaultHint.hint());

        assertThrows(NullPointerException.class, () -> new ValidationIssue(
                null, DiagnosticSeverity.ERROR, "s", "", "m", "h"));
    }

    @Test
    void reportSortsBySourcePointerThenCodeAndIgnoresWarningsForOk() {
        ValidationIssue later = ValidationIssue.error(
                DiagnosticCode.YAML_TYPE, "b.yaml", "/id", "bad type", "fix");
        ValidationIssue earlierPointer = ValidationIssue.error(
                DiagnosticCode.YAML_REQUIRED, "a.yaml", "/start", "missing", "fix");
        ValidationIssue earlierCode = ValidationIssue.error(
                DiagnosticCode.REF_START, "a.yaml", "/start", "unknown start", "fix");
        ValidationIssue warning = new ValidationIssue(
                DiagnosticCode.YAML_UNKNOWN_FIELD,
                DiagnosticSeverity.WARNING,
                "a.yaml",
                "/legacy",
                "deprecated",
                "remove");

        ValidationReport report = ValidationReport.of(List.of(later, earlierCode, warning, earlierPointer));

        assertEquals(ValidationReport.DSL, report.dsl());
        assertFalse(report.ok());
        assertEquals(
                List.of(warning, earlierCode, earlierPointer, later),
                report.issues());

        ValidationReport warningsOnly = ValidationReport.of(List.of(warning));
        assertTrue(warningsOnly.ok());
        assertTrue(ValidationReport.success().ok());
        assertEquals(List.of(), ValidationReport.success().issues());
        assertTrue(report.toJson().contains("\"dsl\":\"2.2\""));
        assertTrue(warningsOnly.toJson().contains("\"severity\":\"warning\""));
    }

    @Test
    void jsonPointerEscapesReservedCharactersAndDropsRoot() {
        assertEquals("", JsonPointers.fromDottedPath("root"));
        assertEquals("/steps/welcome/body/0/row", JsonPointers.fromDottedPath("steps.welcome.body[0].row"));
        assertEquals("/a~1b/c~0d", JsonPointers.fromDottedPath("a/b.c~d"));
        DocumentLocation location = DocumentLocation.fromEnginePath("home.yaml: root.id");
        assertEquals("home.yaml", location.source());
        assertEquals("/id", location.pointer());
        DocumentLocation fragment = DocumentLocation.fromEnginePath("fragments.yaml.fragments.menu.body[1]");
        assertEquals("fragments.yaml", fragment.source());
        assertEquals("/fragments/menu/body/1", fragment.pointer());
    }
}
