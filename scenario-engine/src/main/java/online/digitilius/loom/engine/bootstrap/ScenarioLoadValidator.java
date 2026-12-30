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

import online.digitilius.loom.engine.load.ScenarioLoadRegistry;
import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.model.ScenarioLoadSpec;
import online.digitilius.loom.engine.model.ScenarioStep;
import online.digitilius.loom.engine.parse.DiagnosticCode;
import online.digitilius.loom.engine.parse.ScenarioRegistry;

import java.util.Map;
import java.util.function.Predicate;

final class ScenarioLoadValidator {

    private ScenarioLoadValidator() {
    }

    static void validateRegistered(ScenarioRegistry scenarioRegistry, ScenarioLoadRegistry loadRegistry) {
        for (ScenarioDefinition definition : scenarioRegistry.definitions()) {
            validateDefinition(definition, loadRegistry::contains);
        }
    }

    static void validateDefinition(ScenarioDefinition definition, Predicate<String> loaderKnown) {
        for (Map.Entry<String, ScenarioStep> entry : definition.steps().entrySet()) {
            ScenarioLoadSpec load = entry.getValue().load();
            if (load == null) {
                continue;
            }
            if (!loaderKnown.test(load.name())) {
                throw BootstrapDiagnostics.exception(
                        DiagnosticCode.BIND_LOAD,
                        definition.id(),
                        "steps." + entry.getKey() + ".load",
                        "Load not found: name=" + load.name()
                                + " scenario=" + definition.id()
                                + " step=" + entry.getKey());
            }
        }
    }
}
