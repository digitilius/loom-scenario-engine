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

import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.model.ScenarioStep;
import online.digitilius.loom.engine.parse.ScenarioParseException;
import online.digitilius.loom.engine.registry.ScenarioHandlerMethod;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ScenarioStepHandlerValidatorTest {

    @Test
    void knownStepDoesNothing() {
        assertDoesNotThrow(() -> ScenarioStepHandlerValidator.validate(
                scenario("order", "prepare"),
                Map.of("prepare", handler("prepare")),
                Map.of("prepare", handler("leave"))));
    }

    @Test
    void unknownEnterStepThrows() {
        Map<String, ScenarioHandlerMethod> enters = new LinkedHashMap<>();
        enters.put("editt", handler("prepare"));

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () ->
                ScenarioStepHandlerValidator.validate(scenario("order", "prepare"), enters, Map.of()));

        assertEquals(
                "@OnStepEnter \"editt\" on "
                        + ScenarioStepHandlerValidatorTest.class.getName()
                        + "#prepare does not match a step of scenario order",
                ex.getMessage());
    }

    @Test
    void genericControllerIsSilent() {
        assertDoesNotThrow(() -> ScenarioStepHandlerValidator.validateRegistered(
                List.of(scenario(ScenarioHandlerRegistry.GENERIC_SCENARIO_ID, "main")),
                Map.of(ScenarioHandlerRegistry.GENERIC_SCENARIO_ID, Map.of("missing", handler("prepare"))),
                Map.of()));
    }

    @Test
    void blankAndStarStepIdsFailWhenNoStepHasThatId() {
        Map<String, ScenarioHandlerMethod> enters = new LinkedHashMap<>();
        enters.put("", handler("prepare"));
        enters.put("*", handler("leave"));

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () ->
                ScenarioStepHandlerValidator.validate(scenario("order", "prepare"), enters, Map.of()));

        assertEquals(
                "@OnStepEnter \"\" on " + ScenarioStepHandlerValidatorTest.class.getName()
                        + "#prepare does not match a step of scenario order",
                ex.getMessage());
    }

    @Test
    void enterIsCheckedBeforeExit() {
        ScenarioHandlerMethod both = handler("both");
        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () ->
                ScenarioStepHandlerValidator.validate(
                        scenario("order", "prepare"),
                        Map.of("missing", both),
                        Map.of("missing", both)));

        assertEquals(
                "@OnStepEnter \"missing\" on " + ScenarioStepHandlerValidatorTest.class.getName()
                        + "#both does not match a step of scenario order",
                ex.getMessage());
    }

    @Test
    void unknownExitStepThrows() {
        Map<String, ScenarioHandlerMethod> exits = Map.of("gone", handler("leave"));

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () ->
                ScenarioStepHandlerValidator.validate(scenario("order", "prepare"), Map.of(), exits));

        assertEquals(
                "@OnStepExit \"gone\" on " + ScenarioStepHandlerValidatorTest.class.getName()
                        + "#leave does not match a step of scenario order",
                ex.getMessage());
    }

    @Test
    void handlersForAnUnknownScenarioAreSkipped() {
        assertDoesNotThrow(() -> ScenarioStepHandlerValidator.validateRegistered(
                List.of(scenario("order", "prepare")),
                Map.of("other", Map.of("missing", handler("prepare"))),
                null));
    }

    private static ScenarioDefinition scenario(String id, String stepId) {
        return new ScenarioDefinition(id, stepId, false, Map.of(
                stepId, new ScenarioStep(List.of(), List.of(), null)));
    }

    private static ScenarioHandlerMethod handler(String name) {
        try {
            Method method = ScenarioStepHandlerValidatorTest.class.getDeclaredMethod(name);
            return new ScenarioHandlerMethod(new ScenarioStepHandlerValidatorTest(), method);
        } catch (NoSuchMethodException ex) {
            throw new IllegalStateException(ex);
        }
    }

    @SuppressWarnings("unused")
    private void prepare() {
    }

    @SuppressWarnings("unused")
    private void leave() {
    }

    @SuppressWarnings("unused")
    private void both() {
    }
}