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

import online.digitilius.loom.engine.annotation.Action;
import online.digitilius.loom.engine.annotation.InternalApi;
import online.digitilius.loom.engine.annotation.OnReturn;
import online.digitilius.loom.engine.context.ScenarioContext;
import online.digitilius.loom.engine.engine.ScenarioAdapterContext;
import online.digitilius.loom.engine.engine.ScenarioRuntimeException;
import online.digitilius.loom.engine.model.ActionInvocation;
import online.digitilius.loom.engine.parse.ScenarioParseException;

import java.lang.reflect.Method;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/**
 * Bootstrap validation and runtime argument binding for controller handler methods.
 * <p>
 * Allowed parameter types (each at most once, any order, all optional):
 * {@link ControllerContext}, {@link ScenarioContext}, {@link ActionInvocation},
 * {@link ScenarioAdapterContext}, {@link ReturnContext}. {@link ActionInvocation} requires
 * {@link Action}; {@link ReturnContext} requires {@link OnReturn}.
 * <p>
 * {@link Action} handlers MAY declare at most one additional value parameter ({@link String},
 * {@link Long}, {@link LocalDate}, {@link LocalTime}, {@link LocalDateTime}, {@link Boolean},
 * or an enum). Invoke dispatches MUST NOT target such handlers.
 * <p>
 * Return type is {@link ControllerResult}, {@link CallBuilder}, or {@code void}
 * ({@code void}/{@code null} → STAY, except {@code null} from {@code @OnReturn}
 * which applies the default return table).
 * <p>The rules above are the contract; this class is the enforcement detail behind them and is not
 * meant to be called from host code.</p>
 */
@InternalApi
public final class HandlerMethodSupport {

    private HandlerMethodSupport() {
    }

    public static void validate(Method method) {
        boolean action = method.isAnnotationPresent(Action.class);
        Set<Class<?>> seen = new HashSet<>();
        int valueParams = 0;
        for (Class<?> type : method.getParameterTypes()) {
            if (isInjectable(type)) {
                if (!seen.add(type)) {
                    throw new ScenarioParseException("Handler " + format(method)
                            + " declares duplicate parameter type " + type.getSimpleName());
                }
                if (type == ActionInvocation.class && !action) {
                    throw new ScenarioParseException("Handler " + format(method)
                            + " declares parameter type ActionInvocation without @Action;"
                            + " step enter and exit handlers never receive an action");
                }
                if (type == ReturnContext.class && !method.isAnnotationPresent(OnReturn.class)) {
                    throw new ScenarioParseException("Handler " + format(method)
                            + " declares parameter type ReturnContext without @OnReturn");
                }
                continue;
            }
            if (!action) {
                throw new ScenarioParseException("Handler " + format(method)
                        + " declares value parameter type " + type.getName()
                        + "; value parameters are allowed only on @Action methods");
            }
            if (type.isPrimitive()) {
                throw new ScenarioParseException("Handler " + format(method)
                        + " has unsupported value parameter type " + type.getName()
                        + "; use wrapper types such as Long or Boolean");
            }
            if (!isAllowedValueParameterType(type)) {
                throw new ScenarioParseException("Handler " + format(method)
                        + " has unsupported parameter type " + type.getName()
                        + "; allowed: ControllerContext, ScenarioContext, ActionInvocation, "
                        + "ScenarioAdapterContext, ReturnContext, and at most one of String, Long,"
                        + " LocalDate, LocalTime, LocalDateTime, Boolean, or an enum");
            }
            valueParams++;
            if (valueParams > 1) {
                throw new ScenarioParseException("Handler " + format(method)
                        + " declares more than one value parameter;"
                        + " commit handlers accept at most one");
            }
        }
        Class<?> returnType = method.getReturnType();
        if (returnType != ControllerResult.class
                && returnType != CallBuilder.class
                && returnType != void.class) {
            throw new ScenarioParseException("Handler " + format(method)
                    + " must return ControllerResult, CallBuilder, or void");
        }
    }

    public static Optional<Class<?>> valueParameterType(Method method) {
        Class<?> found = null;
        for (Class<?> type : method.getParameterTypes()) {
            if (isInjectable(type)) {
                continue;
            }
            if (found != null) {
                return Optional.empty();
            }
            found = type;
        }
        return Optional.ofNullable(found);
    }

    public static boolean declaresValueParameter(Method method) {
        return valueParameterType(method).isPresent();
    }

    static Object[] arguments(Method method, ControllerContext context) {
        if (declaresValueParameter(method)) {
            throw new ScenarioRuntimeException(
                    "Invoke action references value-parameter handler " + format(method));
        }
        return buildArguments(method, context, null, null);
    }

    static Object[] arguments(Method method, ControllerContext context, Object commitValue) {
        return buildArguments(method, context, commitValue, valueParameterType(method).orElse(null));
    }

    static Object[] arguments(Method method, ReturnContext context) {
        if (declaresValueParameter(method)) {
            throw new ScenarioRuntimeException(
                    "Handler " + format(method) + " declares a value parameter;"
                            + " value parameters are allowed only on @Action methods");
        }
        Class<?>[] types = method.getParameterTypes();
        Object[] args = new Object[types.length];
        for (int i = 0; i < types.length; i++) {
            args[i] = resolve(types[i], context.controllerContext(), context);
        }
        return args;
    }

    private static Object[] buildArguments(
            Method method,
            ControllerContext context,
            Object commitValue,
            Class<?> valueType
    ) {
        Class<?>[] types = method.getParameterTypes();
        Object[] args = new Object[types.length];
        for (int i = 0; i < types.length; i++) {
            Class<?> type = types[i];
            if (isInjectable(type)) {
                args[i] = resolve(type, context, null);
            } else {
                args[i] = bindCommitValue(valueType, commitValue);
            }
        }
        return args;
    }

    static Object bindCommitValue(Class<?> valueType, Object commitValue) {
        if (valueType == null) {
            throw new IllegalStateException("commit value binding without value parameter type");
        }
        if (commitValue == null) {
            return null;
        }
        if (valueType == String.class) {
            return commitValue.toString();
        }
        if (valueType == Long.class) {
            if (commitValue instanceof Long l) {
                return l;
            }
            if (commitValue instanceof Number n) {
                return n.longValue();
            }
        }
        if (valueType == Boolean.class) {
            if (commitValue instanceof Boolean b) {
                return b;
            }
        }
        if (valueType == LocalDate.class && commitValue instanceof LocalDate d) {
            return d;
        }
        if (valueType == LocalTime.class && commitValue instanceof LocalTime t) {
            return t;
        }
        if (valueType == LocalDateTime.class && commitValue instanceof LocalDateTime dt) {
            return dt;
        }
        if (valueType.isEnum()) {
            if (valueType.isInstance(commitValue)) {
                return commitValue;
            }
            if (commitValue instanceof String name) {
                @SuppressWarnings({"unchecked", "rawtypes"})
                Object constant = Enum.valueOf((Class<? extends Enum>) valueType, name);
                return constant;
            }
        }
        if (valueType.isInstance(commitValue)) {
            return commitValue;
        }
        throw new ScenarioRuntimeException("Cannot bind commit value " + commitValue
                + " to parameter type " + valueType.getName());
    }

    static boolean isInjectable(Class<?> type) {
        return type == ControllerContext.class
                || type == ScenarioContext.class
                || type == ActionInvocation.class
                || type == ScenarioAdapterContext.class
                || type == ReturnContext.class;
    }

    static boolean isAllowedValueParameterType(Class<?> type) {
        return type == String.class
                || type == Long.class
                || type == LocalDate.class
                || type == LocalTime.class
                || type == LocalDateTime.class
                || type == Boolean.class
                || type.isEnum();
    }

    private static Object resolve(Class<?> type, ControllerContext context, ReturnContext returnContext) {
        if (type == ControllerContext.class) {
            return context;
        }
        if (type == ReturnContext.class) {
            return returnContext;
        }
        if (type == ScenarioContext.class) {
            return context.scenarioContext();
        }
        if (type == ActionInvocation.class) {
            return context.action();
        }
        if (type == ScenarioAdapterContext.class) {
            return context.adapterContext();
        }
        throw new IllegalStateException("Unsupported handler parameter type: " + type.getName());
    }

    static String format(Method method) {
        return method.getDeclaringClass().getName() + "#" + method.getName();
    }
}