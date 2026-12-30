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
import online.digitilius.loom.engine.parse.DiagnosticCode;
import online.digitilius.loom.engine.parse.ScenarioParseException;
import online.digitilius.loom.engine.registry.ScenarioHandlerMethod;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;

import java.util.Map;

/**
 * Validates that {@code @OnStepEnter} and {@code @OnStepExit} name steps the scenario declares.
 * A generic controller ({@code "*"}) is skipped: its YAML arrives later.
 */
final class ScenarioStepHandlerValidator {

    private ScenarioStepHandlerValidator() {
    }

    static void validateRegistered(
            Iterable<ScenarioDefinition> definitions,
            Map<String, Map<String, ScenarioHandlerMethod>> enters,
            Map<String, Map<String, ScenarioHandlerMethod>> exits
    ) {
        if (definitions == null) {
            return;
        }
        for (ScenarioDefinition definition : definitions) {
            if (definition == null || isGeneric(definition.id())) {
                continue;
            }
            validate(definition, mapFor(enters, definition.id()), mapFor(exits, definition.id()));
        }
    }

    static void validate(
            ScenarioDefinition definition,
            Map<String, ScenarioHandlerMethod> enters,
            Map<String, ScenarioHandlerMethod> exits
    ) {
        if (definition == null || isGeneric(definition.id())) {
            return;
        }
        validateKind("@OnStepEnter", definition, enters);
        validateKind("@OnStepExit", definition, exits);
    }

    private static void validateKind(
            String annotation,
            ScenarioDefinition definition,
            Map<String, ScenarioHandlerMethod> handlers
    ) {
        if (handlers == null || handlers.isEmpty()) {
            return;
        }
        for (Map.Entry<String, ScenarioHandlerMethod> entry : handlers.entrySet()) {
            if (definition.steps().containsKey(entry.getKey())) {
                continue;
            }
            ScenarioHandlerMethod handler = entry.getValue();
            String method = handler == null || handler.method() == null
                    ? "unknown"
                    : handler.method().getDeclaringClass().getName() + "#" + handler.method().getName();
            throw BootstrapDiagnostics.exception(
                    DiagnosticCode.BIND_STEP_HANDLER,
                    definition.id(),
                    annotation + " \"" + entry.getKey() + "\" on " + method
                            + " does not match a step of scenario " + definition.id());
        }
    }

    private static Map<String, ScenarioHandlerMethod> mapFor(
            Map<String, Map<String, ScenarioHandlerMethod>> handlers,
            String scenarioId
    ) {
        if (handlers == null) {
            return null;
        }
        return handlers.get(scenarioId);
    }

    private static boolean isGeneric(String scenarioId) {
        return ScenarioHandlerRegistry.GENERIC_SCENARIO_ID.equals(scenarioId);
    }
}