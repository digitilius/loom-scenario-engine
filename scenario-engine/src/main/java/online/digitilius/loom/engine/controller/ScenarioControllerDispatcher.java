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

package online.digitilius.loom.engine.controller;

import online.digitilius.loom.engine.engine.ContextHelper;
import online.digitilius.loom.engine.engine.ScenarioAdapterContext;
import online.digitilius.loom.engine.engine.ScenarioRuntimeException;
import online.digitilius.loom.engine.model.ActionInvocation;
import online.digitilius.loom.engine.registry.ScenarioHandlerMethod;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import org.springframework.stereotype.Component;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Map;

@Component
public class ScenarioControllerDispatcher {

    private final ScenarioHandlerRegistry handlerRegistry;

    public ScenarioControllerDispatcher(ScenarioHandlerRegistry handlerRegistry) {
        this.handlerRegistry = handlerRegistry;
    }

    public ControllerResult onStepEnter(ControllerContext context) {
        return handlerRegistry.findStepEnter(context.scenarioId(), context.stepId())
                .map(handler -> invoke(handler, context))
                .orElse(ControllerResult.stay());
    }

    public ControllerResult onStepExit(ControllerContext context) {
        return handlerRegistry.findStepExit(context.scenarioId(), context.stepId())
                .map(handler -> invoke(handler, context))
                .orElse(ControllerResult.stay());
    }

    public ControllerResult onAction(ActionInvocation action, ControllerContext context) {
        return handlerRegistry.findAction(context.scenarioId(), action.name())
                .map(handler -> invoke(handler, context))
                .orElse(ControllerResult.fail("unknown action: " + action.name()));
    }

    public ControllerResult onReturn(ReturnContext context) {
        return handlerRegistry.findOnReturn(context.scenarioId(), context.stepId(), context.from())
                .map(handler -> invoke(handler, context))
                .orElse(null);
    }

    public static ScenarioControllerDispatcher forTesting(ScenarioHandlerRegistry handlerRegistry) {
        return new ScenarioControllerDispatcher(handlerRegistry);
    }

    public ControllerResult onCommitAction(ActionInvocation action, ControllerContext context, Object commitValue) {
        return handlerRegistry.findAction(context.scenarioId(), action.name())
                .map(handler -> invokeCommit(handler, context, commitValue))
                .orElse(ControllerResult.fail("unknown action: " + action.name()));
    }

    private static ControllerResult invoke(ScenarioHandlerMethod handler, ControllerContext context) {
        Method method = handler.method();
        try {
            Object value = method.invoke(handler.controller(), HandlerMethodSupport.arguments(method, context));
            return toResult(value);
        } catch (IllegalAccessException ex) {
            throw new ScenarioRuntimeException(
                    "Handler " + HandlerMethodSupport.format(method) + " is not accessible", ex);
        } catch (InvocationTargetException ex) {
            Throwable cause = ex.getCause() == null ? ex : ex.getCause();
            if (cause instanceof Error error) {
                // OutOfMemoryError and friends are not a scenario failure; the host must see them.
                throw error;
            }
            return ControllerResult.fail(failureMessage(method, cause), cause);
        }
    }

    private static ControllerResult invokeCommit(
            ScenarioHandlerMethod handler,
            ControllerContext context,
            Object commitValue
    ) {
        Method method = handler.method();
        try {
            Object value = method.invoke(
                    handler.controller(),
                    HandlerMethodSupport.arguments(method, context, commitValue));
            return toResult(value);
        } catch (IllegalAccessException ex) {
            throw new ScenarioRuntimeException(
                    "Handler " + HandlerMethodSupport.format(method) + " is not accessible", ex);
        } catch (InvocationTargetException ex) {
            Throwable cause = ex.getCause() == null ? ex : ex.getCause();
            if (cause instanceof Error error) {
                throw error;
            }
            return ControllerResult.fail(failureMessage(method, cause), cause);
        }
    }

    private static String failureMessage(Method method, Throwable cause) {
        String detail = cause.getMessage();
        if (detail == null || detail.isBlank()) {
            detail = cause.getClass().getSimpleName();
        }
        return "Handler " + HandlerMethodSupport.format(method) + " failed: " + detail;
    }

    private static ControllerResult invoke(ScenarioHandlerMethod handler, ReturnContext context) {
        Method method = handler.method();
        try {
            Object value = method.invoke(handler.controller(), HandlerMethodSupport.arguments(method, context));
            if (value == null) {
                Class<?> returnType = method.getReturnType();
                if (returnType == ControllerResult.class || returnType == CallBuilder.class) {
                    return null;
                }
            }
            return toResult(value);
        } catch (IllegalAccessException ex) {
            throw new ScenarioRuntimeException(
                    "Handler " + HandlerMethodSupport.format(method) + " is not accessible", ex);
        } catch (InvocationTargetException ex) {
            Throwable cause = ex.getCause() == null ? ex : ex.getCause();
            if (cause instanceof Error error) {
                throw error;
            }
            return ControllerResult.fail(failureMessage(method, cause), cause);
        }
    }

    private static ControllerResult toResult(Object value) {
        if (value instanceof CallBuilder builder) {
            return builder.toResult();
        }
        if (value instanceof ControllerResult result) {
            return result;
        }
        return ControllerResult.stay();
    }

    public static ControllerContext immutableContext(String scenarioId,
                                                     String stepId,
                                                     Map<String, Object> globalContext,
                                                     Map<String, Object> localContext,
                                                     ScenarioAdapterContext adapterContext) {
        return immutableContext(scenarioId, stepId, null, globalContext, Map.of(), localContext, adapterContext);
    }

    public static ControllerContext immutableContext(String scenarioId,
                                                     String stepId,
                                                     ActionInvocation action,
                                                     Map<String, Object> globalContext,
                                                     Map<String, Object> localContext,
                                                     ScenarioAdapterContext adapterContext) {
        return immutableContext(scenarioId, stepId, action, globalContext, Map.of(), localContext, adapterContext);
    }

    public static ControllerContext immutableContext(String scenarioId,
                                                     String stepId,
                                                     Map<String, Object> session,
                                                     Map<String, Object> step,
                                                     Map<String, Object> scenario,
                                                     ScenarioAdapterContext adapterContext) {
        return immutableContext(scenarioId, stepId, null, session, step, scenario, adapterContext);
    }

    public static ControllerContext immutableContext(String scenarioId,
                                                     String stepId,
                                                     ActionInvocation action,
                                                     Map<String, Object> session,
                                                     Map<String, Object> step,
                                                     Map<String, Object> scenario,
                                                     ScenarioAdapterContext adapterContext) {
        return new ControllerContext(
                scenarioId,
                stepId,
                action,
                ContextHelper.createContext(
                        Collections.unmodifiableMap(session),
                        Collections.unmodifiableMap(step),
                        Collections.unmodifiableMap(scenario)),
                adapterContext
        );
    }
}
