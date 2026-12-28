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

import online.digitilius.loom.engine.context.ContextKey;
import online.digitilius.loom.engine.context.ScenarioContext;
import online.digitilius.loom.engine.engine.ScenarioAdapterContext;
import online.digitilius.loom.engine.model.ActionInvocation;

import java.util.Map;

/**
 * Context passed to scenario controller handlers.
 * <p>
 * {@link #action()} is non-null for {@code @Action} handlers and {@code null}
 * for {@code @OnStepEnter} / {@code @OnStepExit} lifecycle callbacks.
 * <p>
 * Supported accessors: {@link #get(String)} / {@link #getString(String)} for
 * scenario state, {@link #actionArgument()} for invoke payload, and
 * {@link #adapterContext()} for platform-specific runtime identity.
 * Navigation factories other than {@link #call(String)} return {@link ControllerResult},
 * so a handler can write {@code return ctx.gotoStep("x").setScenario("k", v)}.
 * {@link #call(String)} returns a {@link CallBuilder}. Call {@link CallBuilder#toResult()}
 * when the handler is declared to return {@link ControllerResult};
 * {@code with(key, value)} seeds the child scenario scope first.
 * A handler may also be declared to return {@link CallBuilder}; the dispatcher
 * calls {@code toResult()} itself.
 */
public record ControllerContext(
        String scenarioId,
        String stepId,
        ActionInvocation action,
        ScenarioContext scenarioContext,
        ScenarioAdapterContext adapterContext
) {

    public Object get(String key) {
        return scenarioContext.get(key);
    }

    public <T> T get(ContextKey<T> key) {
        return scenarioContext.get(key);
    }

    public boolean isFilled(String key) {
        return scenarioContext.isFilled(key);
    }

    public String getString(String key) {
        return scenarioContext.getString(key);
    }

    /**
     * Invoke argument, or {@code null} when this is a lifecycle callback or the
     * action has no payload.
     */
    public String actionArgument() {
        return action == null ? null : action.argument();
    }

    public ControllerResult stay() {
        return ControllerResult.stay();
    }

    public ControllerResult gotoStep(String targetStepId) {
        return ControllerResult.gotoStep(targetStepId);
    }

    public CallBuilder call(String targetScenarioId) {
        return new CallBuilder(targetScenarioId);
    }

    public ControllerResult complete() {
        return ControllerResult.complete();
    }

    public ControllerResult complete(Map<String, Object> data) {
        return ControllerResult.complete(data);
    }

    public ControllerResult exit() {
        return ControllerResult.exit();
    }

    public ControllerResult fail(String message) {
        return ControllerResult.fail(message);
    }
}
