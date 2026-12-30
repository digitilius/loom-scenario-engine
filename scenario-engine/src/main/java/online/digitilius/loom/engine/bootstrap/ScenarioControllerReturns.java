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

import online.digitilius.loom.engine.annotation.InternalApi;
import online.digitilius.loom.engine.annotation.ScenarioController;
import online.digitilius.loom.engine.engine.ScenarioRuntimeException;
import online.digitilius.loom.engine.parse.DiagnosticCode;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.util.ClassUtils;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Validates and normalizes {@link ScenarioController#returns()}.
 */
@InternalApi
public final class ScenarioControllerReturns {

    private ScenarioControllerReturns() {
    }

    public static void validateOnBootstrap(Class<?> controllerType, ScenarioController annotation) {
        if (annotation == null) {
            return;
        }
        normalize(controllerType, annotation);
    }

    public static List<String> declaredReturns(Object controllerBean) {
        if (controllerBean == null) {
            return List.of();
        }
        Class<?> type = ClassUtils.getUserClass(controllerBean);
        ScenarioController annotation = AnnotationUtils.findAnnotation(type, ScenarioController.class);
        if (annotation == null) {
            return List.of();
        }
        return normalize(type, annotation);
    }

    public static void validateComplete(String scenarioId, Object controllerBean, Map<String, Object> data) {
        if (data == null || data.isEmpty()) {
            return;
        }
        List<String> declared = declaredReturns(controllerBean);
        if (declared.isEmpty()) {
            return;
        }
        Set<String> allowed = Set.copyOf(declared);
        for (String key : data.keySet()) {
            if (key == null || allowed.contains(key)) {
                continue;
            }
            throw new ScenarioRuntimeException(
                    "Scenario " + scenarioId + " returned undeclared key " + key + "; declared: ["
                            + String.join(", ", declared) + "]");
        }
    }

    static List<String> normalize(Class<?> controllerType, ScenarioController annotation) {
        if (annotation.generic()) {
            return List.of();
        }
        String[] raw = annotation.returns();
        if (raw == null || raw.length == 0) {
            return List.of();
        }
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        for (String key : raw) {
            if (key == null || key.isBlank()) {
                throw BootstrapDiagnostics.exception(
                        DiagnosticCode.BIND_CONTROLLER,
                        controllerType.getName(),
                        "@ScenarioController returns must not be blank on " + controllerType.getName());
            }
            keys.add(key);
        }
        return List.copyOf(keys);
    }
}