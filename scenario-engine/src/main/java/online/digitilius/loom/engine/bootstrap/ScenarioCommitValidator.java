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

import online.digitilius.loom.engine.controller.HandlerMethodSupport;
import online.digitilius.loom.engine.model.ChoiceSourceSpec;
import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.model.ScenarioInputDefinition;
import online.digitilius.loom.engine.model.ScenarioInputType;
import online.digitilius.loom.engine.model.ScenarioStep;
import online.digitilius.loom.engine.model.action.InvokeAction;
import online.digitilius.loom.engine.model.dsl.ScenarioButtonItem;
import online.digitilius.loom.engine.model.dsl.ScenarioItem;
import online.digitilius.loom.engine.model.dsl.ScenarioRow;
import online.digitilius.loom.engine.parse.DiagnosticCode;
import online.digitilius.loom.engine.parse.ScenarioParseException;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerMethod;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;

import java.lang.reflect.Method;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

final class ScenarioCommitValidator {

    private ScenarioCommitValidator() {
    }

    static void validateRegistered(ScenarioRegistry scenarioRegistry, ScenarioHandlerRegistry handlerRegistry) {
        for (ScenarioDefinition definition : scenarioRegistry.definitions()) {
            validateDefinition(definition, name -> handlerRegistry.findAction(definition.id(), name));
        }
    }

    static void validateDefinition(ScenarioDefinition definition, Function<String, Optional<ScenarioHandlerMethod>> actions) {
        for (Map.Entry<String, ScenarioStep> entry : definition.steps().entrySet()) {
            String stepId = entry.getKey();
            ScenarioStep step = entry.getValue();
            ScenarioInputDefinition input = step.input();
            if (input != null && input.commit() != null && !input.commit().isBlank()) {
                Optional<ScenarioHandlerMethod> handler = actions.apply(input.commit());
                if (handler.isEmpty()) {
                    throw BootstrapDiagnostics.exception(
                            DiagnosticCode.BIND_COMMIT,
                            definition.id(),
                            "steps." + stepId + ".input.commit",
                            "Commit action not found: name=" + input.commit()
                                    + " scenario=" + definition.id()
                                    + " step=" + stepId);
                }
                validateCommitHandler(input, handler.get(), definition.id(), stepId);
            }
            validateInvokeTargets(definition.id(), stepId, step.body(), "steps." + stepId + ".body", actions);
            validateInvokeTargets(definition.id(), stepId, step.actions(), "steps." + stepId + ".actions", actions);
        }
    }

    private static void validateInvokeTargets(
            String scenarioId,
            String stepId,
            List<ScenarioRow> rows,
            String sectionPath,
            Function<String, Optional<ScenarioHandlerMethod>> actions
    ) {
        for (int rowIndex = 0; rowIndex < rows.size(); rowIndex++) {
            List<ScenarioItem> items = rows.get(rowIndex).items();
            for (int itemIndex = 0; itemIndex < items.size(); itemIndex++) {
                if (!(items.get(itemIndex) instanceof ScenarioButtonItem button)
                        || !(button.action() instanceof InvokeAction invoke)) {
                    continue;
                }
                Optional<ScenarioHandlerMethod> handler = actions.apply(invoke.name());
                if (handler.isEmpty()) {
                    continue;
                }
                Method method = handler.get().method();
                if (HandlerMethodSupport.declaresValueParameter(method)) {
                    throw BootstrapDiagnostics.exception(
                            DiagnosticCode.BIND_COMMIT,
                            scenarioId,
                            BootstrapDiagnostics.rowItemPath(sectionPath, rowIndex, itemIndex)
                                    + ".button.action.name",
                            "Invoke action " + invoke.name() + " references value-parameter handler "
                                    + handlerLabel(method)
                                    + ": scenario=" + scenarioId + " step=" + stepId);
                }
            }
        }
    }

    private static void validateCommitHandler(
            ScenarioInputDefinition input,
            ScenarioHandlerMethod handler,
            String scenarioId,
            String stepId
    ) {
        Method method = handler.method();
        Optional<Class<?>> valueType = HandlerMethodSupport.valueParameterType(method);
        String inputTypeLabel = inputTypeLabel(input.type());
        String expected = expectedTypeLabel(input);
        if (valueType.isEmpty()) {
            throw signatureError(method, expected, inputTypeLabel, scenarioId, stepId);
        }
        if (!matchesExpectedValueType(input, valueType.get())) {
            throw signatureError(method, expected, inputTypeLabel, scenarioId, stepId);
        }
    }

    private static boolean matchesExpectedValueType(ScenarioInputDefinition input, Class<?> actual) {
        Set<Class<?>> allowed = expectedValueTypes(input);
        for (Class<?> type : allowed) {
            if (type == actual) {
                return true;
            }
            if (type.isEnum() && type.isAssignableFrom(actual)) {
                return true;
            }
        }
        return false;
    }

    private static Set<Class<?>> expectedValueTypes(ScenarioInputDefinition input) {
        LinkedHashSet<Class<?>> types = new LinkedHashSet<>();
        switch (input.type()) {
            case TEXT -> types.add(String.class);
            case NUMBER -> types.add(Long.class);
            case DATE -> types.add(LocalDate.class);
            case TIME -> types.add(LocalTime.class);
            case DATE_TIME -> types.add(LocalDateTime.class);
            case BOOLEAN -> types.add(Boolean.class);
            case CHOICE -> {
                types.add(String.class);
                ChoiceSourceSpec source = input.source();
                if (source instanceof ChoiceSourceSpec.EnumSource enumSource) {
                    types.add(requireEnumClass(enumSource.className()));
                }
            }
            case NONE -> {
            }
        }
        return types;
    }

    private static String expectedTypeLabel(ScenarioInputDefinition input) {
        List<String> labels = new ArrayList<>();
        for (Class<?> type : expectedValueTypes(input)) {
            labels.add(type.getName());
        }
        return String.join(" or ", labels);
    }

    private static String inputTypeLabel(ScenarioInputType type) {
        return switch (type) {
            case TEXT -> "text";
            case NUMBER -> "number";
            case DATE -> "date";
            case TIME -> "time";
            case DATE_TIME -> "date_time";
            case CHOICE -> "choice";
            case BOOLEAN -> "boolean";
            case NONE -> "none";
        };
    }

    private static ScenarioParseException signatureError(
            Method method,
            String expected,
            String inputType,
            String scenarioId,
            String stepId
    ) {
        return BootstrapDiagnostics.exception(
                DiagnosticCode.BIND_COMMIT,
                scenarioId,
                "steps." + stepId + ".input.commit",
                "Commit handler " + handlerLabel(method)
                        + " must declare exactly one value parameter of type " + expected
                        + " for input type " + inputType
                        + ": scenario=" + scenarioId + " step=" + stepId);
    }

    private static String handlerLabel(Method method) {
        return method.getDeclaringClass().getName() + "#" + method.getName();
    }

    @SuppressWarnings("unchecked")
    private static Class<? extends Enum<?>> requireEnumClass(String className) {
        Class<?> raw;
        try {
            raw = Class.forName(className);
        } catch (ClassNotFoundException ex) {
            throw BootstrapDiagnostics.exception(
                    DiagnosticCode.BIND_SOURCE, className, "Choice enum class not found: " + className);
        }
        if (!raw.isEnum()) {
            throw BootstrapDiagnostics.exception(
                    DiagnosticCode.BIND_SOURCE, className, "Choice source class is not an enum: " + className);
        }
        return (Class<? extends Enum<?>>) raw;
    }
}