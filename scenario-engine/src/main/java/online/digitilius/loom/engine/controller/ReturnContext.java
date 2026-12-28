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
 * Context for {@code @OnReturn} handlers: the calling frame plus the child's id, outcome, and data.
 */
public record ReturnContext(
        ControllerContext controllerContext,
        String from,
        ReturnOutcome outcome,
        Map<String, Object> data
) {

    public ReturnContext {
        ContextWriteMaps.validateWriteMap(data);
        if (data == null || data.isEmpty()) {
            data = Map.of();
        } else {
            java.util.HashMap<String, Object> copy = new java.util.HashMap<>(data.size());
            data.forEach(copy::put);
            data = Map.copyOf(copy);
        }
    }

    public String scenarioId() {
        return controllerContext.scenarioId();
    }

    public String stepId() {
        return controllerContext.stepId();
    }

    public ActionInvocation action() {
        return controllerContext.action();
    }

    public ScenarioContext scenarioContext() {
        return controllerContext.scenarioContext();
    }

    public ScenarioAdapterContext adapterContext() {
        return controllerContext.adapterContext();
    }

    public Object get(String key) {
        return controllerContext.get(key);
    }

    public <T> T get(ContextKey<T> key) {
        return controllerContext.get(key);
    }

    public boolean isFilled(String key) {
        return controllerContext.isFilled(key);
    }

    public String getString(String key) {
        return controllerContext.getString(key);
    }

    public ControllerResult stay() {
        return controllerContext.stay();
    }

    public ControllerResult gotoStep(String targetStepId) {
        return controllerContext.gotoStep(targetStepId);
    }

    public CallBuilder call(String targetScenarioId) {
        return controllerContext.call(targetScenarioId);
    }

    public ControllerResult complete() {
        return controllerContext.complete();
    }

    public ControllerResult complete(Map<String, Object> completeData) {
        return controllerContext.complete(completeData);
    }

    public ControllerResult exit() {
        return controllerContext.exit();
    }

    public ControllerResult fail(String message) {
        return controllerContext.fail(message);
    }
}
