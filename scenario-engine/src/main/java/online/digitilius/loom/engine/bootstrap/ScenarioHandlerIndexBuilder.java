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

import online.digitilius.loom.engine.annotation.Action;
import online.digitilius.loom.engine.annotation.InternalApi;
import online.digitilius.loom.engine.annotation.OnReturn;
import online.digitilius.loom.engine.annotation.OnStepEnter;
import online.digitilius.loom.engine.annotation.OnStepExit;
import online.digitilius.loom.engine.controller.HandlerMethodSupport;
import online.digitilius.loom.engine.parse.DiagnosticCode;
import online.digitilius.loom.engine.parse.ScenarioParseException;
import online.digitilius.loom.engine.registry.ScenarioHandlerMethod;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;

import org.springframework.util.ClassUtils;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Scans controller beans for {@code @OnStepEnter}, {@code @OnStepExit}, {@code @OnReturn},
 * and {@code @Action} methods and publishes them to {@link ScenarioHandlerRegistry}.
 *
 * <p>Bootstrap and {@link ScenarioHotDeployer} are the callers; a host declares handlers with the
 * annotations instead of indexing them itself.</p>
 */
@InternalApi
public final class ScenarioHandlerIndexBuilder {

    private ScenarioHandlerIndexBuilder() {
    }

    public static void build(ScenarioHandlerRegistry handlerRegistry,
                      Map<String, Object> controllersByScenarioId) {
        for (Map.Entry<String, Object> entry : controllersByScenarioId.entrySet()) {
            String scenarioId = entry.getKey();
            scan(entry.getValue(), (kind, key, handler) ->
                    registerUnique(handlerRegistry, scenarioId, key, handler, kind));
        }
    }

    /**
     * Replaces handlers for one scenario after freeze (generated or edited YAML).
     * The whole scenario is published in one call, so a concurrent dispatch never sees it without handlers.
     */
    public static void reindex(ScenarioHandlerRegistry handlerRegistry,
                               String scenarioId,
                               Object controller) {
        IndexedHandlers indexed = collect(scenarioId, controller);
        handlerRegistry.replaceScenario(
                scenarioId, indexed.stepEnter(), indexed.stepExit(), indexed.actions(), indexed.returns());
    }

    /**
     * Scans {@code controller} without publishing. A signature error or a duplicate {@code @OnReturn}
     * throws before any registry is changed.
     */
    static IndexedHandlers collect(String scenarioId, Object controller) {
        Map<String, ScenarioHandlerMethod> stepEnter = new LinkedHashMap<>();
        Map<String, ScenarioHandlerMethod> stepExit = new LinkedHashMap<>();
        Map<String, ScenarioHandlerMethod> actions = new LinkedHashMap<>();
        Map<String, ScenarioHandlerMethod> returns = new LinkedHashMap<>();
        scan(controller, (kind, key, handler) -> {
            switch (kind) {
                case ENTER -> stepEnter.put(key, handler);
                case EXIT -> stepExit.put(key, handler);
                case ACTION -> actions.put(key, handler);
                case RETURN -> {
                    if (returns.containsKey(key)) {
                        throw duplicateOnReturn(scenarioId, key);
                    }
                    returns.put(key, handler);
                }
            }
        });
        return new IndexedHandlers(
                Map.copyOf(stepEnter), Map.copyOf(stepExit), Map.copyOf(actions), Map.copyOf(returns));
    }

    record IndexedHandlers(
            Map<String, ScenarioHandlerMethod> stepEnter,
            Map<String, ScenarioHandlerMethod> stepExit,
            Map<String, ScenarioHandlerMethod> actions,
            Map<String, ScenarioHandlerMethod> returns) {
    }

    /**
     * Collects annotated methods of the whole controller type: the user class behind a possible
     * proxy, its superclasses and the default methods of every implemented interface.
     * <p>
     * An overridden handler is indexed once. The annotation is taken from the most derived
     * declaration that carries it, while the invoked method is the most derived declaration of that
     * signature, so overriding keeps virtual dispatch and does not look like a duplicate handler.
     */
    private static void scan(Object controller, HandlerSink sink) {
        Class<?> userClass = ClassUtils.getUserClass(controller.getClass());
        Map<MethodKey, Method> annotatedBySignature = new LinkedHashMap<>();
        for (Class<?> type : hierarchyOf(userClass)) {
            for (Method method : type.getDeclaredMethods()) {
                if (method.isSynthetic() || !isHandler(method)) {
                    continue;
                }
                annotatedBySignature.putIfAbsent(MethodKey.of(method), method);
            }
        }
        for (Method declared : annotatedBySignature.values()) {
            HandlerMethodSupport.validate(declared);
            Method invoked = ClassUtils.getMostSpecificMethod(declared, userClass);
            ScenarioHandlerMethod handler = new ScenarioHandlerMethod(controller, accessible(invoked));
            OnStepEnter onStepEnter = declared.getAnnotation(OnStepEnter.class);
            if (onStepEnter != null) {
                sink.accept(HandlerKind.ENTER, onStepEnter.value(), handler);
            }
            OnStepExit onStepExit = declared.getAnnotation(OnStepExit.class);
            if (onStepExit != null) {
                sink.accept(HandlerKind.EXIT, onStepExit.value(), handler);
            }
            Action action = declared.getAnnotation(Action.class);
            if (action != null) {
                // Action names are scoped by scenarioId (see ScenarioHandlerRegistry.findAction).
                sink.accept(HandlerKind.ACTION, action.value(), handler);
            }
            OnReturn onReturn = declared.getAnnotation(OnReturn.class);
            if (onReturn != null) {
                sink.accept(
                        HandlerKind.RETURN,
                        ScenarioHandlerRegistry.returnKey(onReturn.step(), onReturn.from()),
                        handler);
            }
        }
    }

    private static boolean isHandler(Method method) {
        return method.isAnnotationPresent(OnStepEnter.class)
                || method.isAnnotationPresent(OnStepExit.class)
                || method.isAnnotationPresent(Action.class)
                || method.isAnnotationPresent(OnReturn.class);
    }

    /**
     * Classes from the most derived one upwards, then the implemented interfaces. Declarations of a
     * class therefore win over a default method of the same signature.
     */
    private static List<Class<?>> hierarchyOf(Class<?> userClass) {
        List<Class<?>> hierarchy = new ArrayList<>();
        for (Class<?> type = userClass; type != null && type != Object.class; type = type.getSuperclass()) {
            hierarchy.add(type);
        }
        hierarchy.addAll(ClassUtils.getAllInterfacesForClassAsSet(userClass));
        return hierarchy;
    }

    /**
     * Identity of a handler declaration for override detection. Static and private methods are never
     * overridden, so they keep their declaring class in the key.
     */
    private record MethodKey(Class<?> declaringClass, String name, List<Class<?>> parameterTypes) {

        static MethodKey of(Method method) {
            boolean overridable = !Modifier.isStatic(method.getModifiers())
                    && !Modifier.isPrivate(method.getModifiers());
            return new MethodKey(
                    overridable ? null : method.getDeclaringClass(),
                    method.getName(),
                    List.of(method.getParameterTypes()));
        }
    }

    private interface HandlerSink {
        void accept(HandlerKind kind, String key, ScenarioHandlerMethod handler);
    }

    private enum HandlerKind {
        ENTER, EXIT, ACTION, RETURN
    }

    private static void registerUnique(ScenarioHandlerRegistry registry,
                                         String scenarioId,
                                         String key,
                                         ScenarioHandlerMethod handler,
                                         HandlerKind kind) {
        switch (kind) {
            case ENTER -> {
                if (registry.findStepEnterExact(scenarioId, key).isPresent()) {
                    throw BootstrapDiagnostics.exception(
                            DiagnosticCode.BIND_STEP_HANDLER,
                            scenarioId,
                            "Duplicate @OnStepEnter for scenario " + scenarioId + " step " + key);
                }
                registry.registerStepEnter(scenarioId, key, handler);
            }
            case EXIT -> {
                if (registry.findStepExitExact(scenarioId, key).isPresent()) {
                    throw BootstrapDiagnostics.exception(
                            DiagnosticCode.BIND_STEP_HANDLER,
                            scenarioId,
                            "Duplicate @OnStepExit for scenario " + scenarioId + " step " + key);
                }
                registry.registerStepExit(scenarioId, key, handler);
            }
            case ACTION -> {
                if (registry.findActionExact(scenarioId, key).isPresent()) {
                    throw BootstrapDiagnostics.exception(
                            DiagnosticCode.BIND_COMMIT,
                            scenarioId,
                            "Duplicate @Action for scenario " + scenarioId + " action " + key);
                }
                registry.registerAction(scenarioId, key, handler);
            }
            case RETURN -> {
                if (registry.findOnReturnExact(scenarioId, key).isPresent()) {
                    throw duplicateOnReturn(scenarioId, key);
                }
                registry.registerOnReturn(scenarioId, key, handler);
            }
        }
    }

    private static ScenarioParseException duplicateOnReturn(String scenarioId, String key) {
        int split = key.indexOf('\u0001');
        String step = split < 0 ? key : key.substring(0, split);
        String from = split < 0 ? "" : key.substring(split + 1);
        return BootstrapDiagnostics.exception(
                DiagnosticCode.BIND_STEP_HANDLER,
                scenarioId,
                "Duplicate @OnReturn for scenario " + scenarioId + " step " + step + " from " + from);
    }

    private static Method accessible(Method method) {
        method.setAccessible(true);
        return method;
    }
}
