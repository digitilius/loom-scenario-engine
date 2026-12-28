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
import online.digitilius.loom.engine.model.dsl.ScenarioTextItem;
import online.digitilius.loom.engine.validation.InputValidationRules;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScenarioYamlLoaderStrictTest {

    @Test
    void rejectsMisspelledRootField() {
        ScenarioParseException ex = expectFailure("""
                id: typo
                start: main
                resumeable: true
                steps:
                  main:
                    body:
                      - row:
                          - text: "x"
                """);
        assertTrue(
                ex.getMessage().contains("root has unknown field: resumeable"),
                () -> "unexpected message: " + ex.getMessage());
    }

    @Test
    void rejectsMisspelledStepField() {
        ScenarioParseException ex = expectFailure("""
                id: typo
                start: main
                steps:
                  main:
                    nxt: done
                    body:
                      - row:
                          - text: "x"
                  done:
                    body: []
                """);
        assertTrue(
                ex.getMessage().contains("steps.main has unknown field: nxt"),
                () -> "unexpected message: " + ex.getMessage());
    }

    @Test
    void rejectsMisspelledInputField() {
        ScenarioParseException ex = expectFailure("""
                id: typo
                start: main
                steps:
                  main:
                    body: []
                    input:
                      type: text
                      target: form.name
                      validaton:
                        maxLength: 10
                """);
        assertTrue(
                ex.getMessage().contains("steps.main.input has unknown field: validaton"),
                () -> "unexpected message: " + ex.getMessage());
    }

    @Test
    void rejectsUnknownPaginationField() {
        ScenarioParseException ex = expectFailure("""
                id: typo
                start: main
                steps:
                  main:
                    body: []
                    input:
                      type: choice
                      target: item.id
                      source: items
                      pagination:
                        page: items.page
                        pageSize: 5
                        first: nav.first_page
                        prev: nav.prev_page
                        next: nav.next_page
                        last: nav.last_page
                """);
        assertTrue(
                ex.getMessage().contains("input.pagination has unknown field: pageSize"),
                () -> "unexpected message: " + ex.getMessage());
    }

    @Test
    void rejectsUnknownToastMessageField() {
        ScenarioParseException ex = expectFailure("""
                id: typo
                start: main
                steps:
                  main:
                    body: []
                    actions:
                      - row:
                          - button:
                              text: "Save"
                              action:
                                type: invoke
                                name: save
                                toast:
                                  message:
                                    textKey: saved
                                    locale: en
                """);
        assertTrue(
                ex.getMessage().contains("toast.message has unknown field: locale"),
                () -> "unexpected message: " + ex.getMessage());
    }

    @Test
    void rejectsGotoToUnknownStep() {
        ScenarioParseException ex = expectFailure("""
                id: nav
                start: main
                steps:
                  main:
                    body: []
                    actions:
                      - row:
                          - button:
                              text: "Go"
                              action:
                                type: goto
                                step: missing
                """);
        assertTrue(
                ex.getMessage().contains("goto references unknown step: missing"),
                () -> "unexpected message: " + ex.getMessage());
    }

    @Test
    void acceptsGotoToKnownStep() {
        ScenarioDefinition definition = load("""
                id: nav
                start: main
                steps:
                  main:
                    body: []
                    actions:
                      - row:
                          - button:
                              text: "Go"
                              action:
                                type: goto
                                step: second
                  second:
                    body: []
                """);

        assertTrue(definition.steps().containsKey("second"));
    }

    @Test
    void rejectsNumericScenarioId() {
        ScenarioParseException ex = expectFailure("""
                id: 123
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - text: "x"
                """);
        assertTrue(
                ex.getMessage().contains("root.id must be a string"),
                () -> "unexpected message: " + ex.getMessage());
    }

    @Test
    void rejectsBooleanScenarioId() {
        ScenarioParseException ex = expectFailure("""
                id: true
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - text: "x"
                """);
        assertTrue(
                ex.getMessage().contains("root.id must be a string"),
                () -> "unexpected message: " + ex.getMessage());
    }

    @Test
    void rejectsNumericRowId() {
        ScenarioParseException ex = expectFailure("""
                id: rows
                start: main
                steps:
                  main:
                    body:
                      - row:
                          id: 7
                          items:
                            - text: "x"
                """);
        assertTrue(
                ex.getMessage().contains("must be a string"),
                () -> "unexpected message: " + ex.getMessage());
    }

    @Test
    void keepsNumericLiteralsInRenderedText() {
        ScenarioDefinition definition = load("""
                id: numbers
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - text: 42
                """);

        ScenarioTextItem item = (ScenarioTextItem) definition.steps().get("main").body().get(0).items().get(0);
        assertEquals("42", item.text().text());
    }

    @Test
    void rejectsButtonInBody() {
        ScenarioParseException ex = expectFailure("""
                id: buttons
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - button:
                              text: "Go"
                              action:
                                type: goto
                                step: main
                """);
        assertTrue(
                ex.getMessage().contains("button items are allowed only in actions"),
                () -> "unexpected message: " + ex.getMessage());
    }

    @Test
    void rejectsPollAndQuizInSameStep() {
        ScenarioParseException ex = expectFailure("""
                id: survey
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - poll:
                              question: q.one
                              options: [A, B]
                      - row:
                          - quiz:
                              question: q.two
                              options: [A, B]
                              correct: 1
                """);
        assertTrue(
                ex.getMessage().contains("at most one poll or quiz"),
                () -> "unexpected message: " + ex.getMessage());
    }

    @Test
    void rejectsFractionalNumberBound() {
        ScenarioParseException ex = expectFailure(numberBounds("min: 1.5"));
        assertTrue(
                ex.getMessage().contains("steps.main.input.validation.min must be an integer"),
                () -> "unexpected message: " + ex.getMessage());
    }

    @Test
    void rejectsQuotedNumberBound() {
        ScenarioParseException ex = expectFailure(numberBounds("max: \"10\""));
        assertTrue(
                ex.getMessage().contains("steps.main.input.validation.max must be an integer"),
                () -> "unexpected message: " + ex.getMessage());
    }

    @Test
    void rejectsStepNextByAsUnknownField() {
        ScenarioParseException ex = expectFailure("""
                id: schedule
                start: preset
                steps:
                  preset:
                    body: []
                    nextBy:
                      WEEKLY: weekly
                  weekly:
                    body: []
                """);
        assertTrue(ex.getMessage().contains("<stream>: steps.preset has unknown field: nextBy"), ex.getMessage());
    }

    @Test
    void rejectsStepClearAsUnknownField() {
        ScenarioParseException ex = expectFailure("""
                id: edit
                start: title
                steps:
                  title:
                    body: []
                    clear:
                      - task.titleDraft
                """);
        assertTrue(ex.getMessage().contains("<stream>: steps.title has unknown field: clear"), ex.getMessage());
    }

    @Test
    @SuppressWarnings("deprecation")
    void loadsDetailsScenarioWithoutResolvingIt() {
        ScenarioDefinition definition = load("""
                id: list
                start: main
                steps:
                  main:
                    body: []
                    input:
                      type: choice
                      target: task.id
                      source:
                        options:
                          - value: a
                            text: A
                      details:
                        scenario: missing-scenario
                        globalTarget: task.id
                """);

        assertEquals("missing-scenario", definition.steps().get("main").input().details().scenarioId());
        assertEquals("task.id", definition.steps().get("main").input().details().globalTarget());
    }

    @Test
    void loadsDetailsAsWithoutResolvingIt() {
        ScenarioDefinition definition = load("""
                id: list
                start: main
                steps:
                  main:
                    body: []
                    input:
                      type: choice
                      target: task.id
                      source:
                        options:
                          - value: a
                            text: A
                      details:
                        scenario: missing-scenario
                        as: task.id
                """);

        assertEquals("missing-scenario", definition.steps().get("main").input().details().scenarioId());
        assertEquals("task.id", definition.steps().get("main").input().details().as());
    }

    @Test
    void keepsWholeNumberBounds() {
        ScenarioDefinition definition = load("""
                id: bounds
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - text: "x"
                    input:
                      type: number
                      target: task.points
                      validation:
                        min: 1
                        max: 10
                """);

        InputValidationRules.Number rules =
                (InputValidationRules.Number) definition.steps().get("main").input().validation();
        assertEquals(1L, rules.min());
        assertEquals(10L, rules.max());
    }

    private static String numberBounds(String validation) {
        return """
                id: bounds
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - text: "x"
                    input:
                      type: number
                      target: task.points
                      validation:
                        %s
                """.formatted(validation);
    }

    private static ScenarioParseException expectFailure(String yaml) {
        return assertThrows(ScenarioParseException.class, () -> load(yaml));
    }

    private static ScenarioDefinition load(String yaml) {
        return new ScenarioYamlLoader().load(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));
    }
}
