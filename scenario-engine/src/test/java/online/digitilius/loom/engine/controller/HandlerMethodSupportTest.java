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
import online.digitilius.loom.engine.annotation.OnStepEnter;
import online.digitilius.loom.engine.context.ScenarioContext;
import online.digitilius.loom.engine.engine.ScenarioAdapterContext;
import online.digitilius.loom.engine.model.ActionInvocation;
import online.digitilius.loom.engine.parse.ScenarioParseException;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HandlerMethodSupportTest {

    @Test
    void acceptsVoidNoArgsAndInjectableTypes() throws Exception {
        assertDoesNotThrow(() -> HandlerMethodSupport.validate(method("enter")));
        assertDoesNotThrow(() -> HandlerMethodSupport.validate(method("save")));
        assertDoesNotThrow(() -> HandlerMethodSupport.validate(method("legacy")));
    }

    @Test
    void rejectsValueParameterOnNonActionHandler() throws Exception {
        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> HandlerMethodSupport.validate(method("badParam")));
        assertTrue(ex.getMessage().contains("value parameters are allowed only on @Action"));
    }

    @Test
    void rejectsPrimitiveValueParameterOnAction() throws Exception {
        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> HandlerMethodSupport.validate(method("primitiveParam")));
        assertTrue(ex.getMessage().contains("use wrapper types such as Long or Boolean"));
    }

    @Test
    void rejectsDuplicateParameterType() throws Exception {
        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> HandlerMethodSupport.validate(method("duplicateContext")));
        assertTrue(ex.getMessage().contains("duplicate parameter type"));
    }

    @Test
    void rejectsActionInvocationWithoutActionAnnotation() throws Exception {
        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> HandlerMethodSupport.validate(method("enterWithAction")));
        assertTrue(ex.getMessage().contains("ActionInvocation without @Action"));
        assertTrue(ex.getMessage().contains("enterWithAction"));
    }

    @Test
    void rejectsNonResultReturnType() throws Exception {
        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> HandlerMethodSupport.validate(method("stringReturn")));
        assertTrue(ex.getMessage().contains("must return ControllerResult, CallBuilder, or void"));
    }

    @Test
    void resolvesArgumentsByTypeIndependentOfOrder() throws Exception {
        ControllerContext context = ScenarioControllerDispatcher.immutableContext(
                "home",
                "main",
                new ActionInvocation("save", "42"),
                Map.of(),
                Map.of("task.title", "Hi"),
                null);
        Method method = method("save");

        Object[] args = HandlerMethodSupport.arguments(method, context);

        assertArrayEquals(new Object[] {context.action(), context.scenarioContext()}, args);
    }

    private static Method method(String name) throws Exception {
        for (Method method : Sample.class.getDeclaredMethods()) {
            if (method.getName().equals(name)) {
                return method;
            }
        }
        throw new AssertionError("missing method " + name);
    }

    static final class Sample {
        void enter() {
        }

        @Action("save")
        ControllerResult save(ActionInvocation action, ScenarioContext ctx) {
            return ControllerResult.stay();
        }

        @OnStepEnter("main")
        ControllerResult enterWithAction(ActionInvocation action) {
            return ControllerResult.stay();
        }

        ControllerResult legacy(ControllerContext context) {
            return ControllerResult.stay();
        }

        ControllerResult badParam(String value) {
            return ControllerResult.stay();
        }

        @Action("primitive")
        ControllerResult primitiveParam(long value) {
            return ControllerResult.stay();
        }

        ControllerResult duplicateContext(ControllerContext a, ControllerContext b) {
            return ControllerResult.stay();
        }

        String stringReturn(ControllerContext context) {
            return "nope";
        }

        ControllerResult withAdapter(ScenarioAdapterContext adapter) {
            return ControllerResult.stay();
        }
    }
}
