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

package online.digitilius.loom.engine.registry;

import online.digitilius.loom.engine.annotation.InternalApi;
import online.digitilius.loom.engine.bootstrap.DeployedWorld;
import online.digitilius.loom.engine.bootstrap.ScenarioPublications;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Indexes handler methods by scenario. The outer maps are concurrent and the per-scenario maps are
 * immutable snapshots, so a hot deploy publishes a whole scenario at once while dispatch threads read.
 */
@InternalApi
@Component
public class ScenarioHandlerRegistry {

    public static final String GENERIC_SCENARIO_ID = "*";

    private final Map<String, Map<String, ScenarioHandlerMethod>> stepEnterHandlers = new ConcurrentHashMap<>();
    private final Map<String, Map<String, ScenarioHandlerMethod>> stepExitHandlers = new ConcurrentHashMap<>();
    private final Map<String, Map<String, ScenarioHandlerMethod>> actionHandlers = new ConcurrentHashMap<>();
    private final Map<String, Map<String, ScenarioHandlerMethod>> returnHandlers = new ConcurrentHashMap<>();
    private volatile boolean frozen;
    private ScenarioPublications publications;

    @InternalApi
    public void attachDeployedWorld(ScenarioPublications publications) {
        this.publications = publications;
    }

    @InternalApi
    public Map<String, Map<String, ScenarioHandlerMethod>> stepEnterSnapshot() {
        return Map.copyOf(stepEnterHandlers);
    }

    @InternalApi
    public Map<String, Map<String, ScenarioHandlerMethod>> stepExitSnapshot() {
        return Map.copyOf(stepExitHandlers);
    }

    @InternalApi
    public Map<String, Map<String, ScenarioHandlerMethod>> actionSnapshot() {
        return Map.copyOf(actionHandlers);
    }

    @InternalApi
    public Map<String, Map<String, ScenarioHandlerMethod>> returnSnapshot() {
        return Map.copyOf(returnHandlers);
    }

    public void registerStepEnter(String scenarioId, String stepId, ScenarioHandlerMethod handler) {
        register(stepEnterHandlers, scenarioId, stepId, handler);
    }

    public void registerStepExit(String scenarioId, String stepId, ScenarioHandlerMethod handler) {
        register(stepExitHandlers, scenarioId, stepId, handler);
    }

    public void registerAction(String scenarioId, String actionName, ScenarioHandlerMethod handler) {
        register(actionHandlers, scenarioId, actionName, handler);
    }

    public void registerOnReturn(String scenarioId, String key, ScenarioHandlerMethod handler) {
        register(returnHandlers, scenarioId, key, handler);
    }

    public static String returnKey(String step, String from) {
        String stepId = step == null ? "" : step;
        String fromId = from == null ? "" : from;
        return stepId + "\u0001" + fromId;
    }

    public Optional<ScenarioHandlerMethod> findStepEnter(String scenarioId, String stepId) {
        return findWithFallback(stepEnterHandlers, scenarioId, stepId);
    }

    public Optional<ScenarioHandlerMethod> findStepEnterExact(String scenarioId, String stepId) {
        return find(stepEnterHandlers, scenarioId, stepId);
    }

    public Optional<ScenarioHandlerMethod> findStepExit(String scenarioId, String stepId) {
        return findWithFallback(stepExitHandlers, scenarioId, stepId);
    }

    public Optional<ScenarioHandlerMethod> findStepExitExact(String scenarioId, String stepId) {
        return find(stepExitHandlers, scenarioId, stepId);
    }

    public Optional<ScenarioHandlerMethod> findAction(String scenarioId, String actionName) {
        Optional<ScenarioHandlerMethod> specific = findActionIn(handlersOf(actionHandlers, scenarioId), actionName);
        if (specific.isPresent()) {
            return specific;
        }
        if (!GENERIC_SCENARIO_ID.equals(scenarioId)) {
            return findActionIn(handlersOf(actionHandlers, GENERIC_SCENARIO_ID), actionName);
        }
        return Optional.empty();
    }

    public Optional<ScenarioHandlerMethod> findActionExact(String scenarioId, String actionName) {
        return findActionIn(handlersOf(actionHandlers, scenarioId), actionName);
    }

    public Optional<ScenarioHandlerMethod> findOnReturn(String scenarioId, String stepId, String from) {
        Optional<ScenarioHandlerMethod> found = findOnReturnIn(scenarioId, stepId, from);
        if (found.isPresent()) {
            return found;
        }
        if (!GENERIC_SCENARIO_ID.equals(scenarioId)) {
            return findOnReturnIn(GENERIC_SCENARIO_ID, stepId, from);
        }
        return Optional.empty();
    }

    public Optional<ScenarioHandlerMethod> findOnReturnExact(String scenarioId, String key) {
        return find(returnHandlers, scenarioId, key);
    }

    public void clearScenario(String scenarioId) {
        stepEnterHandlers.remove(scenarioId);
        stepExitHandlers.remove(scenarioId);
        actionHandlers.remove(scenarioId);
        returnHandlers.remove(scenarioId);
    }

    public void freeze() {
        frozen = true;
    }

    public boolean isFrozen() {
        return frozen;
    }

    private void register(Map<String, Map<String, ScenarioHandlerMethod>> store,
                          String scenarioId,
                          String key,
                          ScenarioHandlerMethod handler) {
        if (frozen) {
            throw new IllegalStateException("ScenarioHandlerRegistry is frozen");
        }
        put(store, scenarioId, key, handler);
    }

    public void replaceStepEnter(String scenarioId, String stepId, ScenarioHandlerMethod handler) {
        put(stepEnterHandlers, scenarioId, stepId, handler);
    }

    public void replaceStepExit(String scenarioId, String stepId, ScenarioHandlerMethod handler) {
        put(stepExitHandlers, scenarioId, stepId, handler);
    }

    public void replaceAction(String scenarioId, String actionName, ScenarioHandlerMethod handler) {
        put(actionHandlers, scenarioId, actionName, handler);
    }

    /**
     * Publishes every handler of one scenario in a single step, so readers never observe a scenario
     * whose handlers have already been dropped but not yet re-registered.
     */
    public void replaceScenario(String scenarioId,
                                Map<String, ScenarioHandlerMethod> stepEnter,
                                Map<String, ScenarioHandlerMethod> stepExit,
                                Map<String, ScenarioHandlerMethod> actions) {
        replaceScenario(scenarioId, stepEnter, stepExit, actions, Map.of());
    }

    public void replaceScenario(String scenarioId,
                                Map<String, ScenarioHandlerMethod> stepEnter,
                                Map<String, ScenarioHandlerMethod> stepExit,
                                Map<String, ScenarioHandlerMethod> actions,
                                Map<String, ScenarioHandlerMethod> returns) {
        replaceAll(stepEnterHandlers, scenarioId, stepEnter);
        replaceAll(stepExitHandlers, scenarioId, stepExit);
        replaceAll(actionHandlers, scenarioId, actions);
        replaceAll(returnHandlers, scenarioId, returns);
    }

    private static void replaceAll(Map<String, Map<String, ScenarioHandlerMethod>> store,
                                   String scenarioId,
                                   Map<String, ScenarioHandlerMethod> handlers) {
        if (handlers.isEmpty()) {
            store.remove(scenarioId);
        } else {
            store.put(scenarioId, Map.copyOf(handlers));
        }
    }

    private static void put(Map<String, Map<String, ScenarioHandlerMethod>> store,
                            String scenarioId,
                            String key,
                            ScenarioHandlerMethod handler) {
        store.compute(scenarioId, (ignored, existing) -> {
            Map<String, ScenarioHandlerMethod> updated =
                    existing == null ? new LinkedHashMap<>() : new LinkedHashMap<>(existing);
            updated.put(key, handler);
            return Map.copyOf(updated);
        });
    }

    private Optional<ScenarioHandlerMethod> findWithFallback(
            Map<String, Map<String, ScenarioHandlerMethod>> store,
            String scenarioId,
            String key) {
        Optional<ScenarioHandlerMethod> specific = find(store, scenarioId, key);
        if (specific.isPresent()) {
            return specific;
        }
        if (!GENERIC_SCENARIO_ID.equals(scenarioId)) {
            return find(store, GENERIC_SCENARIO_ID, key);
        }
        return Optional.empty();
    }

    private Optional<ScenarioHandlerMethod> findOnReturnIn(String scenarioId, String stepId, String from) {
        Map<String, ScenarioHandlerMethod> handlers = handlersOf(returnHandlers, scenarioId);
        if (handlers == null || handlers.isEmpty()) {
            return Optional.empty();
        }
        String step = stepId == null ? "" : stepId;
        String child = from == null ? "" : from;
        ScenarioHandlerMethod exact = handlers.get(returnKey(step, child));
        if (exact != null) {
            return Optional.of(exact);
        }
        if (!child.isEmpty()) {
            ScenarioHandlerMethod fromOnly = handlers.get(returnKey("", child));
            if (fromOnly != null) {
                return Optional.of(fromOnly);
            }
        }
        if (!step.isEmpty()) {
            ScenarioHandlerMethod stepOnly = handlers.get(returnKey(step, ""));
            if (stepOnly != null) {
                return Optional.of(stepOnly);
            }
        }
        return Optional.ofNullable(handlers.get(returnKey("", "")));
    }

    @InternalApi
    public static Optional<ScenarioHandlerMethod> findActionIn(Map<String, ScenarioHandlerMethod> handlers,
                                                               String actionName) {
        if (handlers == null) {
            return Optional.empty();
        }
        ScenarioHandlerMethod exact = handlers.get(actionName);
        if (exact != null) {
            return Optional.of(exact);
        }
        int colon = actionName.indexOf(':');
        if (colon > 0) {
            return Optional.ofNullable(handlers.get(actionName.substring(0, colon)));
        }
        return Optional.empty();
    }

    private Optional<ScenarioHandlerMethod> find(Map<String, Map<String, ScenarioHandlerMethod>> store,
                                                 String scenarioId,
                                                 String key) {
        Map<String, ScenarioHandlerMethod> handlers = handlersOf(store, scenarioId);
        if (handlers == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(handlers.get(key));
    }

    private Map<String, ScenarioHandlerMethod> handlersOf(
            Map<String, Map<String, ScenarioHandlerMethod>> store,
            String scenarioId) {
        DeployedWorld world = deployedWorld();
        if (world != null) {
            if (store == stepEnterHandlers) {
                return world.stepEnter(scenarioId);
            }
            if (store == stepExitHandlers) {
                return world.stepExit(scenarioId);
            }
            if (store == actionHandlers) {
                return world.actions(scenarioId);
            }
            return world.returns(scenarioId);
        }
        return store.get(scenarioId);
    }

    private DeployedWorld deployedWorld() {
        return publications == null ? null : publications.current();
    }

    Map<String, Map<String, ScenarioHandlerMethod>> stepEnterHandlersView() {
        return Collections.unmodifiableMap(stepEnterHandlers);
    }
}
