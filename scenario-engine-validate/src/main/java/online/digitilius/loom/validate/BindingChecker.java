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

package online.digitilius.loom.validate;

import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.parse.DiagnosticCode;
import online.digitilius.loom.engine.parse.DiagnosticSeverity;
import online.digitilius.loom.engine.parse.ValidationIssue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * L3 name checks: scenario YAML against a {@link BindingCatalog}. No Spring, no classpath scan,
 * and no enum class loading.
 */
final class BindingChecker {

    private BindingChecker() {
    }

    static List<ValidationIssue> check(String source, ScenarioDefinition definition, BindingCatalog catalog) {
        List<ValidationIssue> issues = new ArrayList<>();
        Optional<ScenarioBindings> declared = catalog.scenario(definition.id());
        if (declared.isEmpty() || !declared.get().controller()) {
            issues.add(ValidationIssue.error(
                    DiagnosticCode.BIND_CONTROLLER,
                    source,
                    "/id",
                    "No controller binding for scenario " + definition.id(),
                    null));
        }
        if (declared.isEmpty()) {
            return issues;
        }
        ScenarioBindings bindings = declared.get();
        ScenarioBindingExtractor.ExtractedBindings extracted = ScenarioBindingExtractor.extract(definition);

        for (ScenarioBindingExtractor.NamedPointer load : extracted.loads()) {
            if (!bindings.loads().contains(load.name())) {
                issues.add(ValidationIssue.error(
                        DiagnosticCode.BIND_LOAD,
                        source,
                        load.pointer(),
                        "Load not found: name=" + load.name() + " scenario=" + definition.id(),
                        null));
            }
        }
        for (ScenarioBindingExtractor.NamedPointer commit : extracted.commits()) {
            if (!bindings.declaresHandler(commit.name())) {
                issues.add(ValidationIssue.error(
                        DiagnosticCode.BIND_COMMIT,
                        source,
                        commit.pointer(),
                        "Commit action not found: name=" + commit.name() + " scenario=" + definition.id(),
                        null));
            }
        }
        for (ScenarioBindingExtractor.NamedPointer invoke : extracted.invokes()) {
            if (!bindings.declaresHandler(invoke.name())) {
                issues.add(warning(
                        DiagnosticCode.BIND_INVOKE_UNDECLARED,
                        source,
                        invoke.pointer(),
                        "Invoke handler not declared: name=" + invoke.name()
                                + " scenario=" + definition.id()));
            }
        }
        for (ScenarioBindingExtractor.NamedPointer provider : extracted.sources()) {
            if (!bindings.sources().contains(provider.name())) {
                issues.add(ValidationIssue.error(
                        DiagnosticCode.BIND_SOURCE,
                        source,
                        provider.pointer(),
                        "Choice provider not found: source=" + provider.name()
                                + " scenario=" + definition.id(),
                        null));
            }
        }
        if (bindings.stepHandlers() != null) {
            for (String stepId : bindings.stepHandlers()) {
                if (!definition.steps().containsKey(stepId)) {
                    issues.add(ValidationIssue.error(
                            DiagnosticCode.BIND_STEP_HANDLER,
                            source,
                            "/steps",
                            "Step handler \"" + stepId + "\" does not match a step of scenario "
                                    + definition.id(),
                            null));
                }
            }
        }
        if (bindings.contextKeys() != null) {
            for (ScenarioBindingExtractor.NamedPointer key : extracted.contextKeys()) {
                if (!bindings.contextKeys().contains(key.name())) {
                    issues.add(ValidationIssue.error(
                            DiagnosticCode.BIND_CONTEXT_KEY,
                            source,
                            key.pointer(),
                            "Context key '" + key.name() + "' is not declared for scenario "
                                    + definition.id(),
                            null));
                }
            }
        }
        return issues;
    }

    private static ValidationIssue warning(DiagnosticCode code, String source, String pointer, String message) {
        return new ValidationIssue(code, DiagnosticSeverity.WARNING, source, pointer, message, code.hint());
    }
}
