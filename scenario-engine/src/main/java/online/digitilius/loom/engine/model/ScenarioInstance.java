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

package online.digitilius.loom.engine.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public final class ScenarioInstance {

    private final String scenarioId;
    private String stepId;
    private final Map<String, Object> scenarioContext;
    private final Map<String, Object> scenarioContextView;
    private final Map<String, Object> stepContext;
    private final Map<String, Object> stepContextView;
    private final String callStepId;
    private final boolean headerInherit;
    private String enterExecutedForStepId;

    public ScenarioInstance(String scenarioId, String stepId, Map<String, Object> context, String callStepId) {
        this(scenarioId, stepId, context, Map.of(), callStepId, false);
    }

    public ScenarioInstance(
            String scenarioId,
            String stepId,
            Map<String, Object> context,
            String callStepId,
            boolean headerInherit) {
        this(scenarioId, stepId, context, Map.of(), callStepId, headerInherit);
    }

    public ScenarioInstance(
            String scenarioId,
            String stepId,
            Map<String, Object> scenario,
            Map<String, Object> step,
            String callStepId,
            boolean headerInherit) {
        this.scenarioId = scenarioId;
        this.stepId = stepId;
        this.scenarioContext = new LinkedHashMap<>(scenario == null ? Map.of() : scenario);
        this.scenarioContextView = Collections.unmodifiableMap(this.scenarioContext);
        this.stepContext = new LinkedHashMap<>(step == null ? Map.of() : step);
        this.stepContextView = Collections.unmodifiableMap(this.stepContext);
        this.callStepId = callStepId;
        this.headerInherit = headerInherit;
    }

    public String scenarioId() {
        return scenarioId;
    }

    public String stepId() {
        return stepId;
    }

    public void setStepId(String stepId) {
        this.stepId = stepId;
    }

    /**
     * Returns a read-only live view of the scenario (frame) context. Reads see later writes; every
     * mutating method of the returned map throws {@link UnsupportedOperationException}. Write through
     * {@link #putLocal(String, Object)}, {@link #putAllLocal(Map)}, and {@link #removeLocal(String)}.
     *
     * @return unmodifiable view of the scenario context
     */
    public Map<String, Object> context() {
        return scenarioContextView;
    }

    public Map<String, Object> scenarioContext() {
        return scenarioContextView;
    }

    public Map<String, Object> stepContext() {
        return stepContextView;
    }

    /**
     * Stores one value in the scenario context.
     *
     * @param key context key
     * @param value value to store, may be {@code null}
     */
    public void putLocal(String key, Object value) {
        scenarioContext.put(key, value);
    }

    public void putScenario(String key, Object value) {
        scenarioContext.put(key, value);
    }

    public void putStep(String key, Object value) {
        stepContext.put(key, value);
    }

    /**
     * Copies every entry into the scenario context, keeping entries the argument does not mention.
     *
     * @param values entries to store, ignored when {@code null} or empty
     */
    public void putAllLocal(Map<String, Object> values) {
        putAllScenario(values);
    }

    public void putAllScenario(Map<String, Object> values) {
        if (values == null || values.isEmpty()) {
            return;
        }
        scenarioContext.putAll(values);
    }

    public void putAllStep(Map<String, Object> values) {
        if (values == null || values.isEmpty()) {
            return;
        }
        stepContext.putAll(values);
    }

    /**
     * Drops one key from the scenario context. The map from {@link #context()} is read-only, so this
     * is how a host forgets a key. A stored {@code null} is a present entry and is removed here;
     * writing {@code null} through {@link #putLocal(String, Object)} is a different operation. An
     * absent key is a no-op, as {@link Map#remove(Object)} is.
     *
     * @param key context key
     */
    public void removeLocal(String key) {
        scenarioContext.remove(key);
    }

    public void removeScenario(String key) {
        scenarioContext.remove(key);
    }

    public void removeStep(String key) {
        stepContext.remove(key);
    }

    public void clearStep() {
        stepContext.clear();
    }

    public String callStepId() {
        return callStepId;
    }

    public boolean headerInherit() {
        return headerInherit;
    }

    public String enterExecutedForStepId() {
        return enterExecutedForStepId;
    }

    public void markEnterExecuted() {
        this.enterExecutedForStepId = stepId;
    }

    /**
     * Puts back the guard exactly as it was saved, which is not always the current {@code stepId}:
     * a frame can be persisted between the step change and the {@code @OnStepEnter} that follows.
     * A {@link online.digitilius.loom.engine.store.ScenarioStore} rebuilding a frame from
     * its own storage uses this instead of {@link #markEnterExecuted()}, which would re-arm the
     * guard for the wrong step and silently skip an enter handler.
     *
     * @param enterExecutedForStepId step the guard was recorded for, {@code null} for no guard
     */
    public void restoreEnterGuard(String enterExecutedForStepId) {
        this.enterExecutedForStepId = enterExecutedForStepId;
    }

    public void resetEnterGuard() {
        this.enterExecutedForStepId = null;
    }

    public ScenarioInstance snapshot() {
        ScenarioInstance copy = new ScenarioInstance(
                scenarioId, stepId, scenarioContext, stepContext, callStepId, headerInherit);
        copy.enterExecutedForStepId = enterExecutedForStepId;
        return copy;
    }
}
