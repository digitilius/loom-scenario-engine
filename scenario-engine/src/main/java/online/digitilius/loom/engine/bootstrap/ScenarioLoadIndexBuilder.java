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

import online.digitilius.loom.engine.annotation.ScenarioLoad;
import online.digitilius.loom.engine.load.LoaderContext;
import online.digitilius.loom.engine.load.ScenarioLoadMethod;
import online.digitilius.loom.engine.load.ScenarioLoadRegistry;
import online.digitilius.loom.engine.parse.DiagnosticCode;
import online.digitilius.loom.engine.parse.ScenarioParseException;
import org.springframework.context.ApplicationContext;
import org.springframework.util.ClassUtils;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;

final class ScenarioLoadIndexBuilder {

    private ScenarioLoadIndexBuilder() {
    }

    static void build(ScenarioLoadRegistry registry, ApplicationContext applicationContext) {
        for (String beanName : applicationContext.getBeanDefinitionNames()) {
            Class<?> type = applicationContext.getType(beanName);
            if (type == null || !hasScenarioLoadMethod(type)) {
                continue;
            }
            registerLoaderMethods(registry, applicationContext.getBean(beanName));
        }
    }

    private static boolean hasScenarioLoadMethod(Class<?> type) {
        Class<?> userType = ClassUtils.getUserClass(type);
        for (Method method : userType.getDeclaredMethods()) {
            if (method.isAnnotationPresent(ScenarioLoad.class)) {
                return true;
            }
        }
        return false;
    }

    static Map<String, ScenarioLoadMethod> collect(Object bean) {
        Map<String, ScenarioLoadMethod> found = new LinkedHashMap<>();
        Class<?> type = ClassUtils.getUserClass(bean);
        for (Method method : type.getDeclaredMethods()) {
            ScenarioLoad annotation = method.getAnnotation(ScenarioLoad.class);
            if (annotation == null) {
                continue;
            }
            String name = annotation.value();
            if (name == null || name.isBlank()) {
                throw BootstrapDiagnostics.exception(
                        DiagnosticCode.BIND_LOAD,
                        type.getName(),
                        "@ScenarioLoad value must not be blank on " + type.getName() + "#" + method.getName());
            }
            if (found.containsKey(name)) {
                throw BootstrapDiagnostics.exception(
                        DiagnosticCode.BIND_LOAD, name, "Duplicate @ScenarioLoad name: " + name);
            }
            validateSignature(method);
            method.setAccessible(true);
            found.put(name, new ScenarioLoadMethod(bean, method));
        }
        return Map.copyOf(found);
    }

    private static void registerLoaderMethods(ScenarioLoadRegistry registry, Object bean) {
        for (Map.Entry<String, ScenarioLoadMethod> entry : collect(bean).entrySet()) {
            if (registry.contains(entry.getKey())) {
                throw BootstrapDiagnostics.exception(
                        DiagnosticCode.BIND_LOAD,
                        entry.getKey(),
                        "Duplicate @ScenarioLoad name: " + entry.getKey());
            }
            registry.register(entry.getKey(), entry.getValue());
        }
    }

    private static void validateSignature(Method method) {
        if (method.getParameterCount() != 1 || method.getParameterTypes()[0] != LoaderContext.class) {
            throw BootstrapDiagnostics.exception(
                    DiagnosticCode.BIND_LOAD,
                    method.getDeclaringClass().getName(),
                    "Loader " + method.getDeclaringClass().getName() + "#"
                            + method.getName() + " must accept LoaderContext");
        }
        if (!Map.class.isAssignableFrom(method.getReturnType())) {
            throw BootstrapDiagnostics.exception(
                    DiagnosticCode.BIND_LOAD,
                    method.getDeclaringClass().getName(),
                    "Loader " + method.getDeclaringClass().getName() + "#"
                            + method.getName() + " must return Map");
        }
    }
}
