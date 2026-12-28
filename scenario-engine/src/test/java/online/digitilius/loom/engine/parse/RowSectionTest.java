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
import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.model.dsl.ScenarioToastSlotItem;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Where a row sits decides which items it may hold. The section comes from the loader, so an id
 * that reads like a section name must not change how a step is parsed.
 */
class RowSectionTest {

    @Test
    void rejectsToastSlotInHeader() {
        ScenarioParseException ex = expectFailure("""
                id: header-toast
                start: main
                header:
                  - row:
                      - toast: true
                steps:
                  main:
                    body:
                      - row:
                          - text: "x"
                """);
        assertTrue(
                ex.getMessage().contains("toast items are not allowed in header"),
                () -> "unexpected message: " + ex.getMessage());
    }

    @Test
    void rejectsToastSlotInHeaderWhenBodyAlsoHasOne() {
        ScenarioParseException ex = expectFailure("""
                id: two-slots
                start: main
                header:
                  - row:
                      - toast: true
                steps:
                  main:
                    body:
                      - row:
                          - toast: true
                """);
        assertTrue(
                ex.getMessage().contains("toast items are not allowed in header"),
                () -> "unexpected message: " + ex.getMessage());
    }

    @Test
    void rejectsToastSlotExpandedFromHeaderFragment() {
        FragmentRegistry registry = new FragmentRegistry();
        new FragmentYamlLoader().loadInto(registry, stream("""
                fragments:
                  feedback.slot:
                    body:
                      - row:
                          - toast: true
                """), "test-fragments");
        registry.freeze();

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () ->
                new ScenarioYamlLoader(registry).load(stream("""
                        id: header-fragment-toast
                        start: main
                        header:
                          - fragment:
                              name: feedback.slot
                        steps:
                          main:
                            body:
                              - row:
                                  - text: "x"
                        """)));
        assertTrue(
                ex.getMessage().contains("toast items are not allowed in header"),
                () -> "unexpected message: " + ex.getMessage());
    }

    @Test
    void acceptsToastSlotInStepNamedHeader() {
        ScenarioDefinition definition = load("""
                id: step-named-header
                start: header
                steps:
                  header:
                    body:
                      - row:
                          - toast: true
                """);

        assertInstanceOf(
                ScenarioToastSlotItem.class,
                definition.steps().get("header").body().get(0).items().get(0));
    }

    @Test
    void acceptsPollInStepNamedHeader() {
        ScenarioDefinition definition = load("""
                id: poll-named-header
                start: header
                steps:
                  header:
                    body:
                      - row:
                          - poll:
                              question: q.one
                              options: [A, B]
                """);

        assertTrue(definition.steps().containsKey("header"));
    }

    @Test
    void rejectsButtonInStepNamedActions() {
        ScenarioParseException ex = expectFailure("""
                id: step-named-actions
                start: actions
                steps:
                  actions:
                    body:
                      - row:
                          - button:
                              text: "Go"
                              action:
                                type: goto
                                step: actions
                """);
        assertTrue(
                ex.getMessage().contains("button items are allowed only in actions"),
                () -> "unexpected message: " + ex.getMessage());
    }

    @Test
    void acceptsBodyItemsInStepNamedActions() {
        ScenarioDefinition definition = load("""
                id: body-named-actions
                start: actions
                steps:
                  actions:
                    body:
                      - row:
                          - field:
                              source: user.name
                """);

        assertTrue(definition.steps().containsKey("actions"));
    }

    private static ScenarioParseException expectFailure(String yaml) {
        return assertThrows(ScenarioParseException.class, () -> load(yaml));
    }

    private static ScenarioDefinition load(String yaml) {
        return new ScenarioYamlLoader().load(stream(yaml));
    }

    private static ByteArrayInputStream stream(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }
}
