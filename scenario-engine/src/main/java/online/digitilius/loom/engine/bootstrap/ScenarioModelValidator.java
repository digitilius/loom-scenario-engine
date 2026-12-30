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
import online.digitilius.loom.engine.model.ScenarioInputDefinition;
import online.digitilius.loom.engine.model.ScenarioStep;
import online.digitilius.loom.engine.model.action.GotoAction;
import online.digitilius.loom.engine.model.dsl.ScenarioButtonItem;
import online.digitilius.loom.engine.model.dsl.ScenarioItem;
import online.digitilius.loom.engine.model.dsl.ScenarioPollItem;
import online.digitilius.loom.engine.model.dsl.ScenarioQuizItem;
import online.digitilius.loom.engine.model.dsl.ScenarioRow;
import online.digitilius.loom.engine.model.dsl.ScenarioToastSlotItem;
import online.digitilius.loom.engine.parse.DiagnosticCode;
import online.digitilius.loom.engine.parse.ScenarioParseException;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Checks the invariants a {@link ScenarioDefinition} must hold whatever produced it: navigation
 * targets that exist, a frame that carries at most one toast placeholder, in a place where it
 * can be filled, and the layout rules that the YAML loader already enforces while parsing a
 * document.
 *
 * <p>The YAML loader already rejects every one of these while it parses a document, and it keeps
 * doing so: its messages name the document and the path inside it, which this validator cannot
 * reconstruct from a finished model. What this validator adds is the same guarantee for a
 * definition assembled in code - by a {@link ScenarioDefinitionContributor}, by
 * {@link ScenarioHotDeployer#deploy(ScenarioDefinition)}, or by a host building the record
 * directly - which until now reached the registry unchecked and failed later, at render or at
 * dispatch. On the YAML path this runs as a second gate that finds nothing left to reject, so the
 * loader's wording is what a host keeps seeing.</p>
 *
 * <p>A {@code call.id} names another scenario, which may be registered later in the same bootstrap,
 * so that check is not part of {@link #validate(ScenarioDefinition)}. A later pass over the
 * registry, and over one definition plus the registry on a hot deploy, resolves those targets.</p>
 *
 * <p>Purely syntactic rules of the document - an unknown key, a non-string key, a duplicate key,
 * a value of the wrong YAML type - are not invariants of the model and stay in the loader. A
 * header image is a single optional field on the finished model, so the YAML rule of at most
 * one image entry in {@code header} has no second representation to reject here.</p>
 */
final class ScenarioModelValidator {

    private enum RowKind {
        HEADER, BODY, ACTIONS
    }

    private ScenarioModelValidator() {
    }

    /**
     * Validates a definition that is not in a registry yet, so a caller that rejects one leaves
     * whatever is already registered untouched.
     *
     * @param definition definition to check
     * @throws ScenarioParseException if the definition breaks a model invariant
     */
    static void validate(ScenarioDefinition definition) {
        String scenarioId = definition.id();
        if (scenarioId == null || scenarioId.isBlank()) {
            throw fail(DiagnosticCode.YAML_REQUIRED, "", "id", "Scenario id must not be blank");
        }
        Map<String, ScenarioStep> steps = definition.steps();
        validateStart(definition.startStepId(), steps, scenarioId);
        validateRows(definition.header(), scenarioId, null, "header", RowKind.HEADER);
        for (Map.Entry<String, ScenarioStep> entry : steps.entrySet()) {
            validateStep(entry.getKey(), entry.getValue(), steps.keySet(), scenarioId);
        }
    }

    private static void validateStart(String start, Map<String, ScenarioStep> steps, String scenarioId) {
        if (start == null || start.isBlank()) {
            throw fail(
                    DiagnosticCode.YAML_REQUIRED,
                    scenarioId,
                    "start",
                    "Start step id must not be blank in scenario=" + scenarioId + " path=start");
        }
        if (!steps.containsKey(start)) {
            throw fail(
                    DiagnosticCode.REF_START,
                    scenarioId,
                    "start",
                    "Start step not found: " + start + " in scenario=" + scenarioId + " path=start");
        }
    }

    private static void validateStep(String stepId,
                                     ScenarioStep step,
                                     Set<String> stepIds,
                                     String scenarioId) {
        String stepPath = "steps." + stepId;
        String next = step.next();
        if (next != null && !stepIds.contains(next)) {
            throw fail(
                    DiagnosticCode.REF_STEP,
                    scenarioId,
                    stepPath + ".next",
                    "Step next references unknown step: " + next
                            + " in scenario=" + scenarioId
                            + " step=" + stepId
                            + " path=" + stepPath + ".next");
        }
        ScenarioInputDefinition input = step.input();
        if (input != null && input.details() != null && next != null) {
            throw fail(
                    DiagnosticCode.ROW_SHAPE,
                    scenarioId,
                    stepPath + ".next",
                    "Step next is not allowed when input.details is set in scenario=" + scenarioId
                            + " step=" + stepId
                            + " path=" + stepPath + ".next");
        }
        validateGotoTargets(step.body(), stepIds, scenarioId, stepId, stepPath + ".body");
        validateGotoTargets(step.actions(), stepIds, scenarioId, stepId, stepPath + ".actions");
        validateRows(step.body(), scenarioId, stepId, stepPath + ".body", RowKind.BODY);
        validateRows(step.actions(), scenarioId, stepId, stepPath + ".actions", RowKind.ACTIONS);
        if (countToastSlots(step.body()) > 1) {
            throw fail(
                    DiagnosticCode.ROW_SHAPE,
                    scenarioId,
                    stepPath + ".body",
                    "Frame must contain at most one toast placeholder in scenario=" + scenarioId
                            + " step=" + stepId
                            + " path=" + stepPath + ".body");
        }
    }

    private static void validateGotoTargets(List<ScenarioRow> rows,
                                            Set<String> stepIds,
                                            String scenarioId,
                                            String stepId,
                                            String path) {
        for (int rowIndex = 0; rowIndex < rows.size(); rowIndex++) {
            List<ScenarioItem> items = rows.get(rowIndex).items();
            for (int itemIndex = 0; itemIndex < items.size(); itemIndex++) {
                if (!(items.get(itemIndex) instanceof ScenarioButtonItem button)
                        || !(button.action() instanceof GotoAction gotoAction)
                        || stepIds.contains(gotoAction.step())) {
                    continue;
                }
                throw fail(
                        DiagnosticCode.REF_STEP,
                        scenarioId,
                        path + "[" + rowIndex + "].items[" + itemIndex + "]",
                        "Button goto references unknown step: " + gotoAction.step()
                                + " in scenario=" + scenarioId
                                + " step=" + stepId
                                + " path=" + path + "[" + rowIndex + "].items[" + itemIndex + "]");
            }
        }
    }

    /**
     * A header is re-rendered on every transition and the engine offers the inline toast to body
     * rows only, so a placeholder put in a header would stay empty forever. Rejecting it here also
     * means the frame limit above needs to count the step body alone. Buttons belong in
     * {@code actions}; a poll or quiz is a body item and the only item of its row, and a step body
     * carries at most one of them.
     */
    private static void validateRows(List<ScenarioRow> rows,
                                     String scenarioId,
                                     String stepId,
                                     String path,
                                     RowKind kind) {
        int pollCount = 0;
        for (int rowIndex = 0; rowIndex < rows.size(); rowIndex++) {
            List<ScenarioItem> items = rows.get(rowIndex).items();
            boolean pollOrQuizRow = false;
            for (int itemIndex = 0; itemIndex < items.size(); itemIndex++) {
                ScenarioItem item = items.get(itemIndex);
                String itemPath = path + "[" + rowIndex + "].items[" + itemIndex + "]";
                if (item instanceof ScenarioButtonItem && kind != RowKind.ACTIONS) {
                    throw fail(
                            DiagnosticCode.ROW_SHAPE,
                            scenarioId,
                            itemPath,
                            "Button items are allowed only in actions"
                                    + location(scenarioId, stepId)
                                    + " path=" + itemPath);
                }
                if (item instanceof ScenarioToastSlotItem && kind == RowKind.HEADER) {
                    throw fail(
                            DiagnosticCode.ROW_SHAPE,
                            scenarioId,
                            itemPath,
                            "Toast placeholder is not allowed in header in scenario=" + scenarioId
                                    + " path=" + itemPath);
                }
                if (item instanceof ScenarioPollItem || item instanceof ScenarioQuizItem) {
                    if (kind == RowKind.HEADER) {
                        throw fail(
                                DiagnosticCode.ROW_SHAPE,
                                scenarioId,
                                itemPath,
                                "Poll and quiz items are not allowed in header in scenario=" + scenarioId
                                        + " path=" + itemPath);
                    }
                    if (kind != RowKind.BODY) {
                        throw fail(
                                DiagnosticCode.ROW_SHAPE,
                                scenarioId,
                                itemPath,
                                "Poll and quiz items are allowed only in body"
                                        + location(scenarioId, stepId)
                                        + " path=" + itemPath);
                    }
                    pollOrQuizRow = true;
                    pollCount++;
                }
            }
            if (pollOrQuizRow && items.size() != 1) {
                throw fail(
                        DiagnosticCode.ROW_SHAPE,
                        scenarioId,
                        path + "[" + rowIndex + "].items",
                        "Poll or quiz must be the only item in its row"
                                + location(scenarioId, stepId)
                                + " path=" + path + "[" + rowIndex + "].items");
            }
        }
        if (kind == RowKind.BODY && pollCount > 1) {
            throw fail(
                    DiagnosticCode.ROW_SHAPE,
                    scenarioId,
                    path,
                    "Step body must contain at most one poll or quiz item"
                            + location(scenarioId, stepId)
                            + " path=" + path);
        }
    }

    private static ScenarioParseException fail(
            DiagnosticCode code,
            String source,
            String dottedPath,
            String message
    ) {
        return BootstrapDiagnostics.exception(code, source, dottedPath, message);
    }

    private static String location(String scenarioId, String stepId) {
        if (stepId == null) {
            return " in scenario=" + scenarioId;
        }
        return " in scenario=" + scenarioId + " step=" + stepId;
    }

    private static int countToastSlots(List<ScenarioRow> rows) {
        int count = 0;
        for (ScenarioRow row : rows) {
            for (ScenarioItem item : row.items()) {
                if (item instanceof ScenarioToastSlotItem) {
                    count++;
                }
            }
        }
        return count;
    }
}
