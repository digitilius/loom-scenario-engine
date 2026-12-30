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

import online.digitilius.loom.engine.model.ScenarioCallDefinition;
import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.model.ScenarioInputDefinition;
import online.digitilius.loom.engine.model.ScenarioStep;
import online.digitilius.loom.engine.model.action.CallScenarioAction;
import online.digitilius.loom.engine.model.dsl.ScenarioButtonItem;
import online.digitilius.loom.engine.model.dsl.ScenarioItem;
import online.digitilius.loom.engine.model.dsl.ScenarioRow;
import online.digitilius.loom.engine.parse.DiagnosticCode;
import online.digitilius.loom.engine.parse.ScenarioParseException;
import online.digitilius.loom.engine.parse.ScenarioRegistry;

import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Checks that every step {@code call}, {@code scenario} action, and choice {@code input.details}
 * names a scenario that is registered.
 *
 * <p>Unlike the invariants {@link ScenarioModelValidator} checks, a call target is another
 * scenario rather than something inside the definition holding it, so it cannot be resolved while
 * that one definition is being registered: a {@link ScenarioDefinitionContributor} is free to
 * register a caller before the callee, and the descriptor-driven scenarios are registered before
 * any contributor runs. The check therefore happens once the registry is complete, which is also
 * where {@link ChoiceSourceValidator#validateRegistered} looks at the finished registry.</p>
 *
 * <p>The engine resolves a call the moment the calling step is entered, through
 * {@code ScenarioRegistry.require}, so an unregistered target used to surface as a
 * {@code Scenario not found} failure of a live session.</p>
 */
final class ScenarioCallTargetValidator {

    private ScenarioCallTargetValidator() {
    }

    /**
     * Checks every definition in the registry against the registry itself.
     *
     * @param scenarioRegistry registry holding everything bootstrap registered
     * @throws ScenarioParseException if a call names a scenario that was never registered
     */
    public static void validateRegistered(ScenarioRegistry scenarioRegistry) {
        for (ScenarioDefinition definition : scenarioRegistry.definitions()) {
            validateDefinition(scenarioRegistry, definition);
        }
    }

    /**
     * Checks a definition that may not be in the registry yet, which is what lets a hot deploy
     * reject one before it replaces the definition currently serving traffic.
     *
     * <p>A definition counts as available to itself: a step that calls its own scenario id pushes
     * a fresh frame of that scenario, which the engine resolves through the same registry entry
     * the deploy is about to write, so a self-call is accepted whether or not the scenario was
     * registered before. Every other target must already be registered, because a deploy
     * publishes one scenario at a time and the engine resolves the call only when the calling step
     * is entered - deploying the caller before the callee is what a host has to avoid.</p>
     *
     * @param scenarioRegistry registry to resolve call targets against
     * @param definition definition to check
     * @throws ScenarioParseException if a call names a scenario that is not registered
     */
    public static void validateDefinition(ScenarioRegistry scenarioRegistry, ScenarioDefinition definition) {
        validateDefinition(definition, id -> scenarioRegistry.find(id).isPresent());
    }

    static void validateDefinition(ScenarioDefinition definition, Predicate<String> scenarioRegistered) {
        String scenarioId = definition.id();
        validateScenarioActions(definition.header(), scenarioRegistered, scenarioId, null, "header");
        for (Map.Entry<String, ScenarioStep> entry : definition.steps().entrySet()) {
            ScenarioStep step = entry.getValue();
            String stepId = entry.getKey();
            ScenarioCallDefinition call = step.call();
            if (call != null) {
                requireKnownScenario(
                        scenarioRegistered,
                        scenarioId,
                        stepId,
                        call.childScenarioId(),
                        "Call",
                        "steps." + stepId + ".call.id");
            }
            ScenarioInputDefinition input = step.input();
            if (input != null && input.details() != null) {
                requireKnownScenario(
                        scenarioRegistered,
                        scenarioId,
                        stepId,
                        input.details().scenarioId(),
                        "Choice details",
                        "steps." + stepId + ".input.details");
            }
            validateScenarioActions(
                    step.body(), scenarioRegistered, scenarioId, stepId, "steps." + stepId + ".body");
            validateScenarioActions(
                    step.actions(), scenarioRegistered, scenarioId, stepId, "steps." + stepId + ".actions");
        }
    }

    private static void validateScenarioActions(
            List<ScenarioRow> rows,
            Predicate<String> scenarioRegistered,
            String scenarioId,
            String stepId,
            String sectionPath
    ) {
        if (rows == null) {
            return;
        }
        for (int rowIndex = 0; rowIndex < rows.size(); rowIndex++) {
            List<ScenarioItem> items = rows.get(rowIndex).items();
            for (int itemIndex = 0; itemIndex < items.size(); itemIndex++) {
                if (!(items.get(itemIndex) instanceof ScenarioButtonItem button)
                        || !(button.action() instanceof CallScenarioAction action)) {
                    continue;
                }
                String path = BootstrapDiagnostics.rowItemPath(sectionPath, rowIndex, itemIndex)
                        + ".button.action.id";
                requireKnownScenario(
                        scenarioRegistered,
                        scenarioId,
                        stepId,
                        action.id(),
                        "Scenario action",
                        path);
            }
        }
    }

    private static void requireKnownScenario(Predicate<String> scenarioRegistered,
                                              String scenarioId,
                                              String stepId,
                                              String target,
                                              String label,
                                              String path) {
        if (target != null && (target.equals(scenarioId) || scenarioRegistered.test(target))) {
            return;
        }
        String stepClause = stepId == null ? "" : " step=" + stepId;
        throw BootstrapDiagnostics.exception(
                DiagnosticCode.REF_SCENARIO,
                scenarioId,
                path,
                label + " references unknown scenario: " + target
                        + " in scenario=" + scenarioId
                        + stepClause
                        + " path=" + path);
    }
}
