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
import online.digitilius.loom.engine.model.action.CancelAction;
import online.digitilius.loom.engine.model.dsl.ScenarioButtonItem;
import online.digitilius.loom.engine.model.dsl.ScenarioMessageItem;
import online.digitilius.loom.engine.model.dsl.ScenarioRow;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FragmentExpansionTest {

    @Test
    void expandsActionFragmentWithArguments() {
        FragmentRegistry registry = loadFragments("""
                fragments:
                  nav.confirm_cancel:
                    params:
                      - confirmName
                    actions:
                      - row:
                          - button:
                              textKey: nav.confirm
                              action:
                                type: invoke
                                name: ${confirmName}
                      - row:
                          - button:
                              textKey: nav.cancel
                              action:
                                type: cancel
                """);

        ScenarioDefinition withFragment = loadScenario(registry, """
                id: home
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - message: title
                    actions:
                      - fragment:
                          name: nav.confirm_cancel
                          arguments:
                            confirmName: create-task
                """);

        ScenarioDefinition handWritten = new ScenarioYamlLoader().load(stream("""
                id: home
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - message: title
                    actions:
                      - row:
                          - button:
                              textKey: nav.confirm
                              action:
                                type: invoke
                                name: create-task
                      - row:
                          - button:
                              textKey: nav.cancel
                              action:
                                type: cancel
                """));

        assertEquals(handWritten.steps().get("main").actions(), withFragment.steps().get("main").actions());
    }

    @Test
    void expandsBodyFragment() {
        FragmentRegistry registry = loadFragments("""
                fragments:
                  task.summary:
                    body:
                      - row:
                          - message: scenario.label.title
                """);

        ScenarioDefinition definition = loadScenario(registry, """
                id: home
                start: main
                steps:
                  main:
                    body:
                      - fragment:
                          name: task.summary
                """);

        List<ScenarioRow> body = definition.steps().get("main").body();
        assertEquals(1, body.size());
        assertTrue(body.get(0).items().get(0) instanceof ScenarioMessageItem);
    }

    @Test
    void appliesCallSiteIdAndVisibleToSingleRowFragment() {
        FragmentRegistry registry = loadFragments("""
                fragments:
                  ui.separator:
                    body:
                      - row:
                          - separator:
                              symbol: "—"
                              repeat: 16
                """);

        ScenarioDefinition definition = loadScenario(registry, """
                id: home
                start: main
                steps:
                  main:
                    body:
                      - fragment:
                          name: ui.separator
                          id: banner-top
                          visible: false
                      - row:
                          - message: title
                """);

        List<ScenarioRow> body = definition.steps().get("main").body();
        assertEquals(2, body.size());
        assertEquals("banner-top", body.get(0).id());
        assertEquals(false, body.get(0).visible());
    }

    @Test
    void rejectsCallSiteIdOnMultiRowFragment() {
        FragmentRegistry registry = loadFragments("""
                fragments:
                  multi:
                    body:
                      - row:
                          - message: a
                      - row:
                          - message: b
                """);

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () ->
                loadScenario(registry, """
                        id: home
                        start: main
                        steps:
                          main:
                            body:
                              - fragment:
                                  name: multi
                                  id: x
                        """));
        assertTrue(ex.getMessage().contains("exactly one row"));
    }

    @Test
    void rejectsUnknownFragment() {
        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () ->
                loadScenario(new FragmentRegistry(), """
                        id: home
                        start: main
                        steps:
                          main:
                            body:
                              - fragment:
                                  name: missing
                        """));
        assertTrue(ex.getMessage().contains("Unknown fragment"));
    }

    @Test
    void rejectsMissingArgument() {
        FragmentRegistry registry = loadFragments("""
                fragments:
                  nav.nextCancel:
                    params:
                      - next
                    actions:
                      - row:
                          - button:
                              textKey: nav.next
                              action:
                                type: goto
                                step: ${next}
                """);

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () ->
                loadScenario(registry, """
                        id: home
                        start: main
                        steps:
                          main:
                            body:
                              - row:
                                  - message: x
                            actions:
                              - fragment:
                                  name: nav.nextCancel
                        """));
        assertTrue(ex.getMessage().contains("arguments mismatch"));
    }

    @Test
    void rejectsExtraArgument() {
        FragmentRegistry registry = loadFragments("""
                fragments:
                  nav.cancel:
                    actions:
                      - row:
                          - button:
                              textKey: nav.cancel
                              action:
                                type: cancel
                """);

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () ->
                loadScenario(registry, """
                        id: home
                        start: main
                        steps:
                          main:
                            body:
                              - row:
                                  - message: x
                            actions:
                              - fragment:
                                  name: nav.cancel
                                  arguments:
                                    unused: value
                        """));
        assertTrue(ex.getMessage().contains("arguments mismatch"));
    }

    @Test
    void rejectsMissingSection() {
        FragmentRegistry registry = loadFragments("""
                fragments:
                  nav.cancel:
                    actions:
                      - row:
                          - button:
                              textKey: nav.cancel
                              action:
                                type: cancel
                """);

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () ->
                loadScenario(registry, """
                        id: home
                        start: main
                        steps:
                          main:
                            body:
                              - fragment:
                                  name: nav.cancel
                        """));
        assertTrue(ex.getMessage().contains("no body"));
    }

    @Test
    void rejectsFragmentNestedInsideRow() {
        FragmentRegistry registry = loadFragments("""
                fragments:
                  task.summary:
                    body:
                      - row:
                          - message: title
                """);

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () ->
                loadScenario(registry, """
                        id: home
                        start: main
                        steps:
                          main:
                            body:
                              - row:
                                  - fragment:
                                      name: task.summary
                        """));
        assertTrue(ex.getMessage().contains("not allowed inside a row"));
    }

    @Test
    void rejectsExtraKeysOnFragmentEntry() {
        FragmentRegistry registry = loadFragments("""
                fragments:
                  task.summary:
                    body:
                      - row:
                          - message: title
                """);

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () ->
                loadScenario(registry, """
                        id: home
                        start: main
                        steps:
                          main:
                            body:
                              - fragment:
                                  name: task.summary
                                condition: something
                        """));
        assertTrue(ex.getMessage().contains("exactly one key"));
    }

    @Test
    void loadsScenarioWithSiblingFragmentsDirectory(@TempDir Path tempDir) throws IOException {
        Path scenarios = tempDir;
        Path fragments = tempDir.resolve("fragments");
        Files.createDirectories(fragments);
        Files.writeString(fragments.resolve("nav.yaml"), """
                fragments:
                  nav.cancel:
                    actions:
                      - row:
                          - button:
                              textKey: nav.cancel
                              action:
                                type: cancel
                """);
        Files.writeString(scenarios.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - message: home
                    actions:
                      - fragment:
                          name: nav.cancel
                """);

        ScenarioRegistry scenarioRegistry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(scenarioRegistry, scenarios);

        ScenarioButtonItem button = (ScenarioButtonItem) scenarioRegistry.require("home")
                .steps().get("main").actions().get(0).items().get(0);
        assertEquals(new CancelAction(), button.action());
    }

    @Test
    void rejectsEqVisibleWhenOnFragmentRow() {
        FragmentRegistry registry = loadFragments("""
                fragments:
                  with.visible-when:
                    body:
                      - row:
                          visibleWhen:
                            filled: task.id
                            eq: DONE
                          items:
                            - text: "From fragment"
                """);

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> loadScenario(registry, """
                        id: home
                        start: main
                        steps:
                          main:
                            body:
                              - fragment:
                                  name: with.visible-when
                        """));
        assertTrue(ex.getMessage().contains("has unknown key: eq"), ex.getMessage());
    }

    @Test
    void rejectsDuplicateRowIdsAfterFragmentExpansion() {
        FragmentRegistry registry = loadFragments("""
                fragments:
                  with.id:
                    body:
                      - row:
                          id: details
                          items:
                            - text: "From fragment"
                """);

        assertThrows(ScenarioParseException.class, () -> loadScenario(registry, """
                id: home
                start: main
                steps:
                  main:
                    body:
                      - fragment:
                          name: with.id
                      - row:
                          id: details
                          items:
                            - text: "Local"
                """));
    }

    private static FragmentRegistry loadFragments(String yaml) {
        FragmentRegistry registry = new FragmentRegistry();
        new FragmentYamlLoader().loadInto(registry, stream(yaml), "test-fragments");
        registry.freeze();
        return registry;
    }

    private static ScenarioDefinition loadScenario(FragmentRegistry registry, String yaml) {
        return new ScenarioYamlLoader(registry).load(stream(yaml));
    }

    private static ByteArrayInputStream stream(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }
}
