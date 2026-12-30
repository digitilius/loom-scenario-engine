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

import online.digitilius.loom.engine.model.ScenarioCallDefinition;
import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.model.ScenarioInputDefinition;
import online.digitilius.loom.engine.model.ScenarioStep;
import online.digitilius.loom.engine.model.action.CallScenarioAction;
import online.digitilius.loom.engine.model.dsl.ScenarioButtonItem;
import online.digitilius.loom.engine.model.dsl.ScenarioItem;
import online.digitilius.loom.engine.model.dsl.ScenarioRow;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * L2 checks over a set of parsed scenario documents: duplicate ids and {@code call} /
 * {@code scenario} / {@code details} targets that are not in the set.
 *
 * <p>A single document does not run these checks. One file is not a complete registry, which is
 * the same limit {@link ScenarioYamlLoader#load} has for one stream.
 */
final class ScenarioSetValidator {

    private ScenarioSetValidator() {
    }

    static List<ValidationIssue> validate(List<ParsedScenario> documents) {
        List<ValidationIssue> issues = new ArrayList<>();
        Map<String, ParsedScenario> byId = new LinkedHashMap<>();
        for (ParsedScenario document : documents) {
            ScenarioDefinition definition = document.definition();
            if (definition == null) {
                continue;
            }
            ParsedScenario previous = byId.putIfAbsent(definition.id(), document);
            if (previous != null) {
                issues.add(issue(
                        document.source(),
                        "/id",
                        "Duplicate scenario id: " + definition.id()));
            }
        }
        for (ParsedScenario document : documents) {
            ScenarioDefinition definition = document.definition();
            if (definition == null) {
                continue;
            }
            collectUnknownTargets(issues, document.source(), definition, byId);
        }
        return issues;
    }

    private static void collectUnknownTargets(
            List<ValidationIssue> issues,
            String source,
            ScenarioDefinition definition,
            Map<String, ParsedScenario> byId
    ) {
        String scenarioId = definition.id();
        collectScenarioActions(issues, source, definition.header(), byId, scenarioId, null, "header");
        for (Map.Entry<String, ScenarioStep> entry : definition.steps().entrySet()) {
            ScenarioStep step = entry.getValue();
            String stepId = entry.getKey();
            ScenarioCallDefinition call = step.call();
            if (call != null) {
                requireKnown(
                        issues,
                        source,
                        byId,
                        scenarioId,
                        stepId,
                        call.childScenarioId(),
                        "Call",
                        "steps." + stepId + ".call.id");
            }
            ScenarioInputDefinition input = step.input();
            if (input != null && input.details() != null) {
                requireKnown(
                        issues,
                        source,
                        byId,
                        scenarioId,
                        stepId,
                        input.details().scenarioId(),
                        "Choice details",
                        "steps." + stepId + ".input.details");
            }
            collectScenarioActions(
                    issues, source, step.body(), byId, scenarioId, stepId, "steps." + stepId + ".body");
            collectScenarioActions(
                    issues, source, step.actions(), byId, scenarioId, stepId, "steps." + stepId + ".actions");
        }
    }

    private static void collectScenarioActions(
            List<ValidationIssue> issues,
            String source,
            List<ScenarioRow> rows,
            Map<String, ParsedScenario> byId,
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
                String path = sectionPath + "[" + rowIndex + "].row[" + itemIndex + "].button.action.id";
                requireKnown(issues, source, byId, scenarioId, stepId, action.id(), "Scenario action", path);
            }
        }
    }

    private static void requireKnown(
            List<ValidationIssue> issues,
            String source,
            Map<String, ParsedScenario> byId,
            String scenarioId,
            String stepId,
            String target,
            String label,
            String dottedPath
    ) {
        if (target != null && (target.equals(scenarioId) || byId.containsKey(target))) {
            return;
        }
        String stepClause = stepId == null ? "" : " step=" + stepId;
        issues.add(issue(
                source,
                JsonPointers.fromDottedPath(dottedPath),
                label + " references unknown scenario: " + target
                        + " in scenario=" + scenarioId
                        + stepClause
                        + " path=" + dottedPath));
    }

    private static ValidationIssue issue(String source, String pointer, String message) {
        return ValidationIssue.error(DiagnosticCode.REF_SCENARIO, source, pointer, message, null);
    }

    record ParsedScenario(String source, ScenarioDefinition definition) {
    }
}
