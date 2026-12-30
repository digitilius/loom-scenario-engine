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

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScenarioParseExceptionDiagnosticsTest {

    @Test
    void legacyConstructorsKeepMessageAndLeaveIssueEmpty() {
        ScenarioParseException plain = new ScenarioParseException("root.id is required");
        assertEquals("root.id is required", plain.getMessage());
        assertNull(plain.getIssue());
        assertNull(plain.getCode());

        RuntimeException cause = new RuntimeException("boom");
        ScenarioParseException wrapped = new ScenarioParseException("broken", cause);
        assertEquals("broken", wrapped.getMessage());
        assertEquals(cause, wrapped.getCause());
        assertNull(wrapped.getIssue());
    }

    @Test
    void loadKeepsHistoricalMessagesAndAttachesCodes() {
        assertLoad(
                "id: demo\nstart: main\nsteps: []\n",
                DiagnosticCode.YAML_TYPE,
                "root.steps must be a mapping",
                "/steps");
        assertLoad(
                """
                        start: main
                        steps:
                          main:
                            body: []
                        """,
                DiagnosticCode.YAML_REQUIRED,
                "root.id is required",
                "/id");
        assertLoad(
                """
                        id: demo
                        start: missing
                        steps:
                          main:
                            body: []
                        """,
                DiagnosticCode.REF_START,
                "root start step not found: missing",
                "");
        assertLoad(
                """
                        id: demo
                        start: main
                        extra: true
                        steps:
                          main:
                            body: []
                        """,
                DiagnosticCode.YAML_UNKNOWN_FIELD,
                "root has unknown field: extra",
                "");
        assertLoad(
                """
                        id: demo
                        start: main
                        steps:
                          main:
                            next: nowhere
                            body: []
                        """,
                DiagnosticCode.REF_STEP,
                "steps.main.next references unknown step: nowhere",
                "/steps/main/next");
        assertLoad("- not a mapping\n", DiagnosticCode.YAML_ROOT, "scenario YAML root must be a mapping", "");

        ScenarioParseException blank = assertThrows(
                ScenarioParseException.class,
                () -> new ScenarioYamlLoader().loadFromString("  "));
        assertEquals(DiagnosticCode.YAML_ROOT, blank.getCode());
        assertEquals("<string>: scenario YAML must not be blank", blank.getMessage());
        assertEquals("<string>", blank.getSource());
        assertEquals("", blank.getPointer());
    }

    @Test
    void loadClassifiesSnakeYamlFailures() {
        ScenarioParseException syntax = loadFailure("id: [\n");
        assertEquals(DiagnosticCode.YAML_SYNTAX, syntax.getCode());
        assertTrue(syntax.getMessage().contains("not valid YAML"));
        assertEquals("home.yaml", syntax.getSource());
        assertEquals("", syntax.getPointer());
        assertNotNull(syntax.getCause());

        ScenarioParseException duplicate = loadFailure("""
                id: dup
                start: main
                steps:
                  main:
                    body: []
                  main:
                    body: []
                """);
        assertEquals(DiagnosticCode.YAML_DUPLICATE_KEY, duplicate.getCode());
        assertTrue(duplicate.getMessage().contains("duplicate key"));
        assertEquals(duplicate.getMessage(), duplicate.getIssue().message());
        assertEquals(DiagnosticSeverity.ERROR, duplicate.getIssue().severity());
        assertFalseHint(duplicate);
    }

    @Test
    void loadReportsDuplicateRowIdAndShape() {
        assertLoad(
                """
                        id: demo
                        start: main
                        steps:
                          main:
                            body:
                              - row:
                                  id: same
                                  items:
                                    - text: a
                              - row:
                                  id: same
                                  items:
                                    - text: b
                        """,
                DiagnosticCode.ROW_ID_DUPLICATE,
                "has duplicate row id: same",
                "/steps/main");
        assertLoad(
                """
                        id: demo
                        start: main
                        steps:
                          main:
                            body:
                              - text: not-a-row
                        """,
                DiagnosticCode.YAML_SHAPE,
                "must contain exactly one key: row or fragment",
                "/steps/main/body/0");
    }

    private static void assertLoad(String yaml, DiagnosticCode code, String messagePart, String pointer) {
        ScenarioParseException ex = loadFailure(yaml);
        assertEquals(code, ex.getCode(), ex.getMessage());
        assertTrue(ex.getMessage().contains(messagePart), ex.getMessage());
        assertEquals("home.yaml", ex.getSource());
        assertEquals(pointer, ex.getPointer(), ex.getMessage());
        assertEquals(code.hint(), ex.getHint());
        assertEquals(ex.getMessage(), ex.getIssue().message());
        assertEquals(code, ex.getIssue().code());
    }

    private static ScenarioParseException loadFailure(String yaml) {
        byte[] bytes = yaml.getBytes(StandardCharsets.UTF_8);
        return assertThrows(
                ScenarioParseException.class,
                () -> new ScenarioYamlLoader().load(new ByteArrayInputStream(bytes), "home.yaml"));
    }

    private static void assertFalseHint(ScenarioParseException ex) {
        assertNotNull(ex.getHint());
        assertTrue(!ex.getHint().isBlank());
    }
}
