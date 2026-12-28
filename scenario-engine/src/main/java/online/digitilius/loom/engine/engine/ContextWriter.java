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

package online.digitilius.loom.engine.engine;

import online.digitilius.loom.engine.controller.ContextMutation;
import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.context.ContextCodec;
import online.digitilius.loom.engine.context.ContextKey;
import online.digitilius.loom.engine.context.ContextKeyRegistry;
import online.digitilius.loom.engine.context.ContextScope;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Applies {@link ControllerResult} writes to session, scenario, and step.
 */
final class ContextWriter {

    private static final Logger LOG = Logger.getLogger(ContextWriter.class.getName());

    private final ContextKeyRegistry registry;

    ContextWriter() {
        this(new ContextKeyRegistry());
    }

    ContextWriter(ContextKeyRegistry registry) {
        this.registry = registry == null ? new ContextKeyRegistry() : registry;
    }

    List<ContextMutation> expand(ControllerResult result) {
        List<ContextMutation> mutations = new ArrayList<>();
        if (result.globalPatch() != null) {
            result.globalPatch().forEach((key, value) -> mutations.add(
                    ContextMutation.put(ContextScope.SESSION, key, value)));
        }
        if (result.localPatch() != null) {
            result.localPatch().forEach((key, value) -> mutations.add(localMutation(key, value)));
        }
        mutations.addAll(result.mutations());
        return mutations;
    }

    /**
     * Expands patches and assigns each write a concrete scope against the current frame,
     * then validates the whole list. The stack is not mutated.
     */
    List<ContextMutation> resolve(ScenarioStack stack, ControllerResult result) {
        List<ContextMutation> expanded = expand(result);
        List<ContextMutation> resolved = new ArrayList<>(expanded.size());
        for (ContextMutation mutation : expanded) {
            ContextScope scope = mutation.scope() != null
                    ? mutation.scope()
                    : resolveAutoScope(
                            stack,
                            mutation.key(),
                            mutation.unset() ? null : mutation.declaredFallback());
            resolved.add(mutation.withScope(scope));
        }
        validate(resolved);
        return resolved;
    }

    void apply(ScenarioStack stack, ControllerResult result) {
        applyResolved(stack, resolve(stack, result));
    }

    void applyResolved(ScenarioStack stack, List<ContextMutation> resolved) {
        applyResolved(stack, resolved, Filter.ALL);
    }

    void applyNonStepResolved(ScenarioStack stack, List<ContextMutation> resolved) {
        applyResolved(stack, resolved, Filter.NON_STEP);
    }

    void applyStepResolved(ScenarioStack stack, List<ContextMutation> resolved) {
        applyResolved(stack, resolved, Filter.STEP);
    }

    void applySessionResolved(ScenarioStack stack, List<ContextMutation> resolved) {
        applyResolved(stack, resolved, Filter.SESSION);
    }

    void warnIfFrameWrites(ScenarioStack stack, List<ContextMutation> resolved) {
        if (!hasFrameWrites(resolved)) {
            return;
        }
        ScenarioInstance top = stack.top();
        String scenarioId = top == null ? "?" : top.scenarioId();
        String stepId = top == null ? "?" : top.stepId();
        LOG.warning("Patch on a frame that is being removed at scenario " + scenarioId
                + " step " + stepId + "; use complete(data) or setSession");
    }

    boolean hasFrameWrites(List<ContextMutation> mutations) {
        for (ContextMutation mutation : mutations) {
            if (mutation.unset()) {
                continue;
            }
            ContextScope scope = mutation.scope();
            if (scope == ContextScope.STEP || scope == ContextScope.SCENARIO) {
                return true;
            }
        }
        return false;
    }

    Map<String, Object> scenarioSeed(List<ContextMutation> resolved) {
        return seed(resolved, ContextScope.SCENARIO);
    }

    Map<String, Object> stepSeed(List<ContextMutation> resolved) {
        return seed(resolved, ContextScope.STEP);
    }

    private static Map<String, Object> seed(List<ContextMutation> resolved, ContextScope scope) {
        Map<String, Object> values = new LinkedHashMap<>();
        for (ContextMutation mutation : resolved) {
            if (!mutation.unset() && mutation.scope() == scope) {
                values.put(mutation.key(), mutation.value());
            }
        }
        return values;
    }

    private void validate(List<ContextMutation> mutations) {
        for (ContextMutation mutation : mutations) {
            if (mutation.unset()) {
                continue;
            }
            ContextCodec.requireSupported(mutation.key(), mutation.value());
            registry.find(mutation.key()).ifPresent(declared -> requireType(declared, mutation.value()));
        }
    }

    private static void requireType(ContextKey<?> declared, Object value) {
        if (value == null) {
            return;
        }
        if (!declared.type().isInstance(value)) {
            throw new IllegalArgumentException(
                    "Context key '" + declared.name() + "' expected " + declared.type().getName()
                            + " but was " + value.getClass().getName());
        }
    }

    private void applyResolved(ScenarioStack stack, List<ContextMutation> mutations, Filter filter) {
        if (stack.isEmpty()) {
            return;
        }
        for (ContextMutation mutation : mutations) {
            if (!filter.accepts(mutation.scope())) {
                continue;
            }
            if (mutation.unset()) {
                unset(stack, mutation.scope(), mutation.key());
                continue;
            }
            write(stack, mutation.scope(), mutation.key(), mutation.value());
        }
    }

    private enum Filter {
        ALL,
        NON_STEP,
        STEP,
        SESSION;

        boolean accepts(ContextScope scope) {
            return switch (this) {
                case ALL -> true;
                case NON_STEP -> scope != ContextScope.STEP;
                case STEP -> scope == ContextScope.STEP;
                case SESSION -> scope == ContextScope.SESSION;
            };
        }
    }

    ContextScope resolveAutoScope(ScenarioStack stack, String key, ContextScope declaredFallback) {
        ScenarioInstance top = stack.top();
        if (top.stepContext().containsKey(key)) {
            return ContextScope.STEP;
        }
        if (top.scenarioContext().containsKey(key)) {
            return ContextScope.SCENARIO;
        }
        if (stack.sessionContext().containsKey(key)) {
            return ContextScope.SESSION;
        }
        if (declaredFallback != null) {
            return declaredFallback;
        }
        return registry.find(key)
                .map(ContextKey::scope)
                .orElse(ContextScope.SCENARIO);
    }

    private void unset(ScenarioStack stack, ContextScope scope, String key) {
        switch (scope) {
            case STEP -> stack.top().removeStep(key);
            case SCENARIO -> stack.top().removeScenario(key);
            case SESSION -> stack.removeSession(key);
            case OVERLAY -> {
            }
        }
    }

    private static void write(ScenarioStack stack, ContextScope scope, String key, Object value) {
        switch (scope) {
            case STEP -> stack.top().putStep(key, value);
            case SCENARIO -> stack.top().putScenario(key, value);
            case SESSION -> stack.putSession(key, value);
            case OVERLAY -> throw new IllegalArgumentException("Cannot persist overlay key '" + key + "'");
        }
    }

    private static ContextMutation localMutation(String key, Object value) {
        if (key != null && key.startsWith(ControllerResult.VISIBILITY_PREFIX)) {
            return ContextMutation.put(ContextScope.STEP, key, value);
        }
        return ContextMutation.put(ContextScope.SCENARIO, key, value);
    }
}
