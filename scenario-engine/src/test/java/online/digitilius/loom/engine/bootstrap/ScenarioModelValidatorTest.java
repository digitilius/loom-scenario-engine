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

package online.digitilius.loom.engine.bootstrap;

import online.digitilius.loom.engine.choice.ChoiceProviderRegistry;
import online.digitilius.loom.engine.fragment.FragmentRegistry;
import online.digitilius.loom.engine.model.ChoiceDetailsDefinition;
import online.digitilius.loom.engine.model.ChoiceSourceSpec;
import online.digitilius.loom.engine.model.PollKind;
import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.model.ScenarioInputDefinition;
import online.digitilius.loom.engine.model.ScenarioInputType;
import online.digitilius.loom.engine.model.ScenarioStep;
import online.digitilius.loom.engine.model.action.ExitAction;
import online.digitilius.loom.engine.model.action.GotoAction;
import online.digitilius.loom.engine.model.action.ScenarioAction;
import online.digitilius.loom.engine.model.dsl.PollDefinition;
import online.digitilius.loom.engine.model.dsl.ResolvableText;
import online.digitilius.loom.engine.model.dsl.ScenarioButtonItem;
import online.digitilius.loom.engine.model.dsl.ScenarioItem;
import online.digitilius.loom.engine.model.dsl.ScenarioPollItem;
import online.digitilius.loom.engine.model.dsl.ScenarioQuizItem;
import online.digitilius.loom.engine.model.dsl.ScenarioRow;
import online.digitilius.loom.engine.model.dsl.ScenarioSeparatorItem;
import online.digitilius.loom.engine.model.dsl.ScenarioTextItem;
import online.digitilius.loom.engine.model.dsl.ScenarioToastSlotItem;
import online.digitilius.loom.engine.parse.ScenarioParseException;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.registry.ScenarioControllerRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers {@link ScenarioModelValidator} on definitions assembled in code, with no YAML involved:
 * one case per invariant, plus the entry points that now run it.
 */
class ScenarioModelValidatorTest {

    @Test
    void acceptsACorrectDefinition() {
        Map<String, ScenarioStep> steps = new LinkedHashMap<>();
        steps.put("main", step(
                List.of(
                        row(new ScenarioTextItem(ResolvableText.literal("Hello")), new ScenarioToastSlotItem(null)),
                        row(new ScenarioSeparatorItem("-", 20)),
                        row(poll("Which one?"))),
                List.of(row(button("go", new GotoAction("second")))),
                "second"));
        steps.put("second", step(List.of(row(new ScenarioTextItem(ResolvableText.literal("Bye")))), List.of(), null));
        ScenarioDefinition definition = new ScenarioDefinition(
                "demo", "main", false, List.of(row(new ScenarioTextItem(ResolvableText.literal("Title")))), steps);

        assertDoesNotThrow(() -> ScenarioModelValidator.validate(definition));
    }

    @Test
    void rejectsAButtonOutsideTheActionsSection() {
        ScenarioDefinition definition = single("demo", "main", step(
                List.of(row(button("go", new ExitAction()))), List.of(), null));

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class, () -> ScenarioModelValidator.validate(definition));
        assertTrue(ex.getMessage().contains("Button items are allowed only in actions"), ex.getMessage());
        assertTrue(ex.getMessage().contains("scenario=demo"), ex.getMessage());
        assertTrue(ex.getMessage().contains("step=main"), ex.getMessage());
        assertTrue(ex.getMessage().contains("path=steps.main.body[0].items[0]"), ex.getMessage());
    }

    @Test
    void rejectsAButtonInTheHeader() {
        ScenarioDefinition definition = new ScenarioDefinition(
                "demo",
                "main",
                false,
                List.of(row(button("go", new ExitAction()))),
                Map.of("main", step(List.of(), List.of(), null)));

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class, () -> ScenarioModelValidator.validate(definition));
        assertTrue(ex.getMessage().contains("Button items are allowed only in actions"), ex.getMessage());
        assertTrue(ex.getMessage().contains("path=header[0].items[0]"), ex.getMessage());
    }

    @Test
    void rejectsAPollThatSharesItsRowWithAnotherItem() {
        ScenarioDefinition definition = single("demo", "main", step(
                List.of(row(poll("Which one?"), new ScenarioTextItem(ResolvableText.literal("Hint")))),
                List.of(),
                null));

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class, () -> ScenarioModelValidator.validate(definition));
        assertTrue(
                ex.getMessage().contains("Poll or quiz must be the only item in its row"),
                ex.getMessage());
        assertTrue(ex.getMessage().contains("scenario=demo"), ex.getMessage());
        assertTrue(ex.getMessage().contains("step=main"), ex.getMessage());
        assertTrue(ex.getMessage().contains("path=steps.main.body[0]"), ex.getMessage());
    }

    @Test
    void rejectsTwoPollsInOneStepBody() {
        ScenarioDefinition definition = single("demo", "main", step(
                List.of(row(poll("First?")), row(quiz("Second?"))), List.of(), null));

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class, () -> ScenarioModelValidator.validate(definition));
        assertTrue(
                ex.getMessage().contains("Step body must contain at most one poll or quiz item"),
                ex.getMessage());
        assertTrue(ex.getMessage().contains("scenario=demo"), ex.getMessage());
        assertTrue(ex.getMessage().contains("path=steps.main.body"), ex.getMessage());
    }

    @Test
    void rejectsAPollInTheHeader() {
        ScenarioDefinition definition = new ScenarioDefinition(
                "demo",
                "main",
                false,
                List.of(row(poll("Which one?"))),
                Map.of("main", step(List.of(), List.of(), null)));

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class, () -> ScenarioModelValidator.validate(definition));
        assertTrue(
                ex.getMessage().contains("Poll and quiz items are not allowed in header"), ex.getMessage());
        assertTrue(ex.getMessage().contains("path=header[0].items[0]"), ex.getMessage());
    }

    @Test
    void rejectsAQuizInTheActionsSection() {
        ScenarioDefinition definition = single("demo", "main", step(
                List.of(), List.of(row(quiz("Which one?"))), null));

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class, () -> ScenarioModelValidator.validate(definition));
        assertTrue(
                ex.getMessage().contains("Poll and quiz items are allowed only in body"), ex.getMessage());
        assertTrue(ex.getMessage().contains("step=main"), ex.getMessage());
        assertTrue(ex.getMessage().contains("path=steps.main.actions[0].items[0]"), ex.getMessage());
    }

    @Test
    void rejectsANextTogetherWithChoiceDetails() {
        Map<String, ScenarioStep> steps = new LinkedHashMap<>();
        steps.put("main", new ScenarioStep(
                List.of(),
                List.of(),
                new ScenarioInputDefinition(
                        ScenarioInputType.CHOICE,
                        "form.value",
                        new ChoiceSourceSpec.ProviderId("colors"),
                        null,
                        null,
                        null,
                        null,
                        null,
                        new ChoiceDetailsDefinition("details-scenario", null, false)),
                null,
                "second",
                null));
        steps.put("second", step(List.of(), List.of(), null));
        ScenarioDefinition definition = new ScenarioDefinition("demo", "main", false, steps);

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class, () -> ScenarioModelValidator.validate(definition));
        assertTrue(
                ex.getMessage().contains("Step next is not allowed when input.details is set"),
                ex.getMessage());
        assertTrue(ex.getMessage().contains("scenario=demo"), ex.getMessage());
        assertTrue(ex.getMessage().contains("step=main"), ex.getMessage());
        assertTrue(ex.getMessage().contains("path=steps.main.next"), ex.getMessage());
    }

    @Test
    void rejectsTwoToastPlaceholdersInOneFrame() {
        ScenarioDefinition definition = single("demo", "main", step(
                List.of(row(new ScenarioToastSlotItem(null)), row(new ScenarioToastSlotItem("feedback"))),
                List.of(),
                null));

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class, () -> ScenarioModelValidator.validate(definition));
        assertTrue(ex.getMessage().contains("at most one toast placeholder"), ex.getMessage());
        assertTrue(ex.getMessage().contains("scenario=demo"), ex.getMessage());
        assertTrue(ex.getMessage().contains("step=main"), ex.getMessage());
        assertTrue(ex.getMessage().contains("path=steps.main.body"), ex.getMessage());
    }

    @Test
    void rejectsAToastPlaceholderInTheHeader() {
        ScenarioDefinition definition = new ScenarioDefinition(
                "demo",
                "main",
                false,
                List.of(row(new ScenarioToastSlotItem(null))),
                Map.of("main", step(List.of(), List.of(), null)));

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class, () -> ScenarioModelValidator.validate(definition));
        assertTrue(ex.getMessage().contains("Toast placeholder is not allowed in header"), ex.getMessage());
        assertTrue(ex.getMessage().contains("scenario=demo"), ex.getMessage());
        assertTrue(ex.getMessage().contains("path=header[0].items[0]"), ex.getMessage());
    }

    @Test
    void rejectsAGotoWithoutATargetStepAndNamesWhereItSits() {
        ScenarioDefinition definition = single("demo", "main", step(
                List.of(), List.of(row(button("go", new GotoAction("gone")))), null));

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class, () -> ScenarioModelValidator.validate(definition));
        assertTrue(ex.getMessage().contains("Button goto references unknown step: gone"), ex.getMessage());
        assertTrue(ex.getMessage().contains("scenario=demo"), ex.getMessage());
        assertTrue(ex.getMessage().contains("step=main"), ex.getMessage());
        assertTrue(ex.getMessage().contains("path=steps.main.actions[0].items[0]"), ex.getMessage());
    }

    @Test
    void rejectsAStartStepThatIsNotInTheStepMap() {
        ScenarioDefinition definition = single("demo", "missing", step(List.of(), List.of(), null));

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class, () -> ScenarioModelValidator.validate(definition));
        assertTrue(ex.getMessage().contains("Start step not found: missing"), ex.getMessage());
        assertTrue(ex.getMessage().contains("scenario=demo"), ex.getMessage());
        assertTrue(ex.getMessage().contains("path=start"), ex.getMessage());
    }

    @Test
    void rejectsABlankStartStepId() {
        ScenarioDefinition definition = new ScenarioDefinition(
                "demo", "  ", false, Map.of("main", step(List.of(), List.of(), null)));

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class, () -> ScenarioModelValidator.validate(definition));
        assertTrue(ex.getMessage().contains("Start step id must not be blank"), ex.getMessage());
        assertTrue(ex.getMessage().contains("scenario=demo"), ex.getMessage());
    }

    @Test
    void rejectsABlankScenarioId() {
        ScenarioDefinition definition = new ScenarioDefinition(
                "  ", "main", false, Map.of("main", step(List.of(), List.of(), null)));

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class, () -> ScenarioModelValidator.validate(definition));
        assertTrue(ex.getMessage().contains("Scenario id must not be blank"), ex.getMessage());
    }

    @Test
    void rejectsANextThatNamesNoStep() {
        ScenarioDefinition definition = single("demo", "main", step(List.of(), List.of(), "gone"));

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class, () -> ScenarioModelValidator.validate(definition));
        assertTrue(ex.getMessage().contains("Step next references unknown step: gone"), ex.getMessage());
        assertTrue(ex.getMessage().contains("scenario=demo"), ex.getMessage());
        assertTrue(ex.getMessage().contains("step=main"), ex.getMessage());
        assertTrue(ex.getMessage().contains("path=steps.main.next"), ex.getMessage());
    }

    /**
     * A dangling {@code goto} used to reach the registry through a contributor and fail later, at
     * dispatch. It is now refused while the contributor runs, so nothing is registered.
     */
    @Test
    void aContributorCannotRegisterADefinitionThatBreaksAnInvariant() {
        ScenarioRegistry registry = new ScenarioRegistry();
        ScenarioRegistrationContext context = new ScenarioRegistrationContext(registry);
        ScenarioDefinition definition = single("demo", "main", step(
                List.of(), List.of(row(button("go", new GotoAction("gone")))), null));

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class, () -> context.register(definition, new Object()));

        assertTrue(ex.getMessage().contains("Button goto references unknown step: gone"), ex.getMessage());
        assertTrue(registry.find("demo").isEmpty());
        assertTrue(context.controllers().isEmpty());
    }

    @Test
    void aRejectedProgrammaticDeployLeavesThePreviousDefinitionServing() {
        ScenarioRegistry registry = new ScenarioRegistry();
        ScenarioControllerRegistry controllers = new ScenarioControllerRegistry();
        ScenarioHotDeployer deployer = deployer(registry, controllers);
        ScenarioDefinition working = single("demo", "main", step(List.of(), List.of(), null));
        deployer.deploy(working);

        ScenarioDefinition broken = single("demo", "main", step(
                List.of(row(new ScenarioToastSlotItem(null)), row(new ScenarioToastSlotItem(null))),
                List.of(),
                null));
        Object replacement = new Object();
        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class, () -> deployer.deploy(broken, replacement));

        assertTrue(ex.getMessage().contains("at most one toast placeholder"), ex.getMessage());
        assertSame(working, registry.require("demo"));
        assertFalse(controllers.find("demo").isPresent());
    }

    /**
     * The loader checks every one of these invariants before the model validator sees the
     * definition, so a YAML host keeps getting the loader's wording - the document path included -
     * and not the model validator's.
     */
    @Test
    void theYamlPathStillReportsTheLoaderWording() {
        ScenarioHotDeployer deployer = deployer(new ScenarioRegistry(), new ScenarioControllerRegistry());

        assertYamlFailure(deployer, """
                id: bad
                start: missing
                steps:
                  main:
                    body:
                      - row:
                          - text: "x"
                """, "start step not found");

        assertYamlFailure(deployer, """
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
                """, "goto references unknown step: missing");

        assertYamlFailure(deployer, """
                id: toast-dup
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - toast: true
                      - row:
                          - toast: {}
                """, "at most one toast placeholder");

        assertYamlFailure(deployer, """
                id: toast-header
                start: main
                header:
                  - row:
                      - toast: true
                steps:
                  main:
                    body: []
                """, "toast items are not allowed in header");

        assertYamlFailure(deployer, """
                id: button-body
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - button:
                              text: "Go"
                              action:
                                type: exit
                """, "button items are allowed only in actions");

        assertYamlFailure(deployer, """
                id: shared-row
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - separator: {}
                          - text: "x"
                """, "with separator, poll, quiz, quote, or pre must contain only that item");

        assertYamlFailure(deployer, """
                id: two-polls
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - poll:
                              question: "First?"
                              options: ["Yes", "No"]
                      - row:
                          - poll:
                              question: "Second?"
                              options: ["Yes", "No"]
                """, "must contain at most one poll or quiz item");

        assertYamlFailure(deployer, """
                id: details-next
                start: main
                steps:
                  main:
                    body: []
                    input:
                      type: choice
                      target: form.value
                      source: colors
                      details: details-scenario
                    next: second
                  second:
                    body: []
                """, ".next is not allowed when input.details is set");

        assertYamlFailure(deployer, """
                id: two-images
                start: main
                header:
                  - image:
                      classpath: /first.png
                  - image:
                      classpath: /second.png
                steps:
                  main:
                    body: []
                """, "must contain at most one image entry");
    }

    private static void assertYamlFailure(ScenarioHotDeployer deployer, String yaml, String expected) {
        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class, () -> deployer.deployYaml(yaml));
        assertTrue(ex.getMessage().contains(expected), ex.getMessage());
        assertFalse(ex.getMessage().contains("scenario="), ex.getMessage());
    }

    private static ScenarioHotDeployer deployer(ScenarioRegistry registry, ScenarioControllerRegistry controllers) {
        return new ScenarioHotDeployer(
                registry,
                controllers,
                new ScenarioHandlerRegistry(),
                new FragmentRegistry(),
                new ChoiceProviderRegistry());
    }

    private static ScenarioDefinition single(String scenarioId, String startStepId, ScenarioStep step) {
        return new ScenarioDefinition(scenarioId, startStepId, false, Map.of("main", step));
    }

    private static ScenarioStep step(List<ScenarioRow> body, List<ScenarioRow> actions, String next) {
        return new ScenarioStep(body, actions, null, null, next, null);
    }

    private static ScenarioRow row(ScenarioItem... items) {
        return new ScenarioRow(List.of(items));
    }

    private static ScenarioButtonItem button(String text, ScenarioAction action) {
        return new ScenarioButtonItem(null, true, ResolvableText.literal(text), action);
    }

    private static ScenarioPollItem poll(String question) {
        return new ScenarioPollItem(pollDefinition(PollKind.REGULAR, question, null));
    }

    private static ScenarioQuizItem quiz(String question) {
        return new ScenarioQuizItem(pollDefinition(PollKind.QUIZ, question, 0));
    }

    private static PollDefinition pollDefinition(PollKind kind, String question, Integer correctOptionIndex) {
        return new PollDefinition(
                kind,
                ResolvableText.literal(question),
                List.of(ResolvableText.literal("Yes"), ResolvableText.literal("No")),
                null,
                null,
                correctOptionIndex,
                null);
    }
}
