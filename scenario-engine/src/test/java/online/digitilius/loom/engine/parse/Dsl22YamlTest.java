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

import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.model.dsl.ScenarioButtonItem;
import online.digitilius.loom.engine.model.dsl.VisibleWhen;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * DSL 2.2 YAML acceptance and rejection for the Phase 0 inventory items Y1–Y8.
 */
class Dsl22YamlTest {

    @Test
    void operandVisibleWhenLoadsOnRowAndButton() {
        ScenarioDefinition definition = load("""
                id: demo
                start: view
                steps:
                  view:
                    body:
                      - row:
                          visibleWhen:
                            filled: wish.cost
                          items:
                            - field:
                                source: wish.cost
                    actions:
                      - row:
                          - button:
                              text: Set cost
                              visibleWhen:
                                empty: wish.cost
                              action:
                                type: goto
                                step: view
                """);
        VisibleWhen rowWhen = definition.steps().get("view").body().get(0).visibleWhen();
        assertEquals(VisibleWhen.Operator.FILLED, rowWhen.operator());
        assertEquals("wish.cost", rowWhen.key());
        ScenarioButtonItem button = (ScenarioButtonItem) definition.steps().get("view").actions().get(0).items().get(0);
        assertEquals(VisibleWhen.Operator.EMPTY, button.visibleWhen().operator());
        assertEquals("wish.cost", button.visibleWhen().key());
    }

    @Test
    void rejectsLegacyVisibleWhenKeyForm() {
        assertRejected(
                DiagnosticCode.YAML_UNKNOWN_FIELD,
                "has unknown key: key",
                "/steps/view/body/0/row/visibleWhen",
                """
                        id: demo
                        start: view
                        steps:
                          view:
                            body:
                              - row:
                                  visibleWhen:
                                    key: user.name
                                    filled: true
                                  items:
                                    - text: "x"
                        """);
    }

    @Test
    void rejectsVisibleTogetherWithVisibleWhen() {
        assertRejected(
                DiagnosticCode.ROW_SHAPE,
                "declares both visible and visibleWhen; use one of them",
                "/steps/view/body/0/row",
                """
                        id: demo
                        start: view
                        steps:
                          view:
                            body:
                              - row:
                                  visible: true
                                  visibleWhen:
                                    filled: user.name
                                  items:
                                    - text: "x"
                        """);
        assertRejected(
                DiagnosticCode.ROW_SHAPE,
                "declares both visible and visibleWhen; use one of them",
                "/steps/view/actions/0/row/0/button",
                """
                        id: demo
                        start: view
                        steps:
                          view:
                            body: []
                            actions:
                              - row:
                                  - button:
                                      text: Go
                                      visible: false
                                      visibleWhen:
                                        empty: user.name
                                      action:
                                        type: goto
                                        step: view
                        """);
    }

    @Test
    void rejectsCountOnScenarioAndInvoke() {
        assertRejected(
                DiagnosticCode.YAML_UNKNOWN_FIELD,
                "has unknown field: count",
                "/steps/main/actions/0/row/0/button/action",
                """
                        id: demo
                        start: main
                        steps:
                          main:
                            body: []
                            actions:
                              - row:
                                  - button:
                                      text: Open
                                      action:
                                        type: scenario
                                        id: child
                                        count: true
                        """);
        assertRejected(
                DiagnosticCode.YAML_UNKNOWN_FIELD,
                "has unknown field: count",
                "/steps/main/actions/0/row/0/button/action",
                """
                        id: demo
                        start: main
                        steps:
                          main:
                            body: []
                            actions:
                              - row:
                                  - button:
                                      text: Save
                                      action:
                                        type: invoke
                                        name: save
                                        count: true
                        """);
    }

    @Test
    void rejectsDetailsGlobalTarget() {
        assertRejected(
                DiagnosticCode.YAML_UNKNOWN_FIELD,
                "has unknown field: globalTarget",
                "/steps/list/input/details",
                """
                        id: demo
                        start: list
                        steps:
                          list:
                            body: []
                            input:
                              type: choice
                              target: task.id
                              source: tasks
                              details:
                                scenario: task-details
                                globalTarget: task.id
                        """);
    }

    @Test
    void rejectsTextItemInActions() {
        assertRejected(
                DiagnosticCode.ROW_SHAPE,
                "text items are not allowed in actions",
                "/steps/main/actions/0/row/0",
                """
                        id: demo
                        start: main
                        steps:
                          main:
                            body: []
                            actions:
                              - row:
                                  - text: "Nope"
                        """);
    }

    @Test
    void rejectsReadsOfErrorMessage() {
        assertRejected(
                DiagnosticCode.YAML_FORBIDDEN_READ,
                "must not read error.message",
                "/steps/main/body/0/row/0/field/source",
                """
                        id: demo
                        start: main
                        steps:
                          main:
                            body:
                              - row:
                                  - field:
                                      source: error.message
                        """);
        assertRejected(
                DiagnosticCode.YAML_FORBIDDEN_READ,
                "must not read error.message",
                "/steps/main/body/0/row/0/text/args/0/ref",
                """
                        id: demo
                        start: main
                        steps:
                          main:
                            body:
                              - row:
                                  - text:
                                      text: "{0}"
                                      args:
                                        - ref: error.message
                        """);
        assertRejected(
                DiagnosticCode.YAML_FORBIDDEN_READ,
                "must not read error.message",
                "/steps/main/body/0/row/0/markdown/ref",
                """
                        id: demo
                        start: main
                        steps:
                          main:
                            body:
                              - row:
                                  - markdown:
                                      ref: error.message
                        """);
        assertRejected(
                DiagnosticCode.YAML_FORBIDDEN_READ,
                "must not read error.message",
                "/steps/main/body/0/row/visibleWhen/filled",
                """
                        id: demo
                        start: main
                        steps:
                          main:
                            body:
                              - row:
                                  visibleWhen:
                                    filled: error.message
                                  items:
                                    - text: "x"
                        """);
    }

    @Test
    void rejectsDurationWithSurroundingWhitespace() {
        assertRejected(
                DiagnosticCode.YAML_TYPE,
                "must be a duration string like 3s, 500ms, 2m, or 1h",
                "/steps/main/actions/0/row/0/button/action/toast/ttl",
                """
                        id: demo
                        start: main
                        steps:
                          main:
                            body: []
                            actions:
                              - row:
                                  - button:
                                      text: Save
                                      action:
                                        type: invoke
                                        name: save
                                        toast:
                                          messageKey: task.saved
                                          ttl: " 3s"
                        """);
    }

    @Test
    void collectAllReportsIndependentDsl22Rejections() {
        ValidationReport report = new ScenarioYamlLoader().collectFromString("""
                id: demo
                start: main
                steps:
                  main:
                    body:
                      - row:
                          visible: true
                          visibleWhen:
                            filled: user.name
                          items:
                            - field:
                                source: error.message
                    actions:
                      - row:
                          - button:
                              text: Open
                              action:
                                type: scenario
                                id: child
                                count: true
                """);
        assertFalse(report.ok());
        List<DiagnosticCode> codes = report.issues().stream().map(ValidationIssue::code).toList();
        assertTrue(codes.contains(DiagnosticCode.ROW_SHAPE), report.issues().toString());
        assertTrue(codes.contains(DiagnosticCode.YAML_FORBIDDEN_READ), report.issues().toString());
        assertTrue(codes.contains(DiagnosticCode.YAML_UNKNOWN_FIELD), report.issues().toString());
        assertEquals(3, report.issues().size(), report.issues().toString());
    }

    private static ScenarioDefinition load(String yaml) {
        return new ScenarioYamlLoader().loadFromString(yaml);
    }

    private static void assertRejected(DiagnosticCode code, String messagePart, String pointer, String yaml) {
        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class, () -> new ScenarioYamlLoader().loadFromString(yaml));
        assertEquals(code, ex.getCode(), ex.getMessage());
        assertTrue(ex.getMessage().contains(messagePart), ex.getMessage());
        assertEquals(pointer, ex.getPointer(), ex.getMessage());

        ValidationReport report = new ScenarioYamlLoader().collectFromString(yaml);
        assertFalse(report.ok(), report.issues().toString());
        assertTrue(
                report.issues().stream().anyMatch(issue ->
                        issue.code() == code
                                && issue.pointer().equals(pointer)
                                && issue.message().contains(messagePart)),
                report.issues().toString());
    }
}
