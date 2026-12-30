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
import online.digitilius.loom.engine.choice.EnumChoiceSources;
import online.digitilius.loom.engine.model.ChoiceOption;
import online.digitilius.loom.engine.model.ChoiceSourceSpec;
import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.model.ScenarioInputDefinition;
import online.digitilius.loom.engine.model.ScenarioInputType;
import online.digitilius.loom.engine.model.ScenarioStep;
import online.digitilius.loom.engine.parse.DiagnosticCode;
import online.digitilius.loom.engine.parse.ScenarioParseException;
import online.digitilius.loom.engine.parse.ScenarioRegistry;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

final class ChoiceSourceValidator {

    private ChoiceSourceValidator() {
    }

    public static void validateRegistered(ScenarioRegistry scenarioRegistry, ChoiceProviderRegistry choiceRegistry) {
        for (ScenarioDefinition definition : scenarioRegistry.definitions()) {
            validateScenario(scenarioRegistry, choiceRegistry, definition.id());
        }
    }

    public static void validateScenario(ScenarioRegistry scenarioRegistry,
                                        ChoiceProviderRegistry choiceRegistry,
                                        String scenarioId) {
        validateDefinition(choiceRegistry, scenarioRegistry.require(scenarioId));
    }

    /**
     * Validates a definition that is not in a registry yet, which is what lets a hot deploy reject
     * a document before it replaces the one currently serving traffic.
     */
    public static void validateDefinition(ChoiceProviderRegistry choiceRegistry, ScenarioDefinition definition) {
        for (Map.Entry<String, ScenarioStep> entry : definition.steps().entrySet()) {
            ScenarioInputDefinition input = entry.getValue().input();
            if (input == null || input.type() != ScenarioInputType.CHOICE) {
                continue;
            }
            ChoiceSourceSpec source = input.source();
            if (source == null) {
                throw sourceError(
                        definition.id(),
                        entry.getKey(),
                        "Choice input requires source in scenario=" + definition.id() + " step=" + entry.getKey());
            }
            validateSource(source, definition.id(), entry.getKey(), choiceRegistry);
        }
    }

    private static void validateSource(
            ChoiceSourceSpec source,
            String scenarioId,
            String stepId,
            ChoiceProviderRegistry choiceRegistry
    ) {
        if (source instanceof ChoiceSourceSpec.ProviderId provider) {
            if (!choiceRegistry.contains(provider.id())) {
                throw sourceError(
                        scenarioId,
                        stepId,
                        "Choice provider not found: source=" + provider.id()
                                + " scenario=" + scenarioId
                                + " step=" + stepId);
            }
            return;
        }
        if (source instanceof ChoiceSourceSpec.EnumSource enumSource) {
            try {
                EnumChoiceSources.validate(enumSource);
            } catch (ScenarioParseException ex) {
                throw sourceError(scenarioId, stepId, ex.getMessage());
            }
            return;
        }
        if (source instanceof ChoiceSourceSpec.StaticOptions staticOptions) {
            validateStaticOptions(staticOptions, scenarioId, stepId);
            return;
        }
        throw sourceError(
                scenarioId,
                stepId,
                "Unsupported choice source in scenario=" + scenarioId + " step=" + stepId);
    }

    private static void validateStaticOptions(
            ChoiceSourceSpec.StaticOptions staticOptions,
            String scenarioId,
            String stepId
    ) {
        if (staticOptions.options().isEmpty()) {
            throw sourceError(
                    scenarioId,
                    stepId,
                    "Choice options must not be empty in scenario=" + scenarioId + " step=" + stepId);
        }
        Set<String> seen = new HashSet<>();
        for (ChoiceOption option : staticOptions.options()) {
            if (option.value() == null || option.value().isBlank()) {
                throw sourceError(
                        scenarioId,
                        stepId,
                        "Choice option value must not be blank in scenario=" + scenarioId + " step=" + stepId);
            }
            if (!seen.add(option.value())) {
                throw sourceError(
                        scenarioId,
                        stepId,
                        "Duplicate choice option value " + option.value()
                                + " in scenario=" + scenarioId
                                + " step=" + stepId);
            }
        }
    }

    private static ScenarioParseException sourceError(String scenarioId, String stepId, String message) {
        return BootstrapDiagnostics.exception(
                DiagnosticCode.BIND_SOURCE,
                scenarioId,
                "steps." + stepId + ".input.source",
                message);
    }
}
