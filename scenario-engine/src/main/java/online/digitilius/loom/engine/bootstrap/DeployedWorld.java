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

import online.digitilius.loom.engine.annotation.InternalApi;
import online.digitilius.loom.engine.load.ScenarioLoadMethod;
import online.digitilius.loom.engine.load.ScenarioLoadRegistry;
import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.registry.ScenarioControllerRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerMethod;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Immutable picture of every scenario slot and the global loader map.
 * A hot deploy publishes one of these with a single volatile write.
 */
@InternalApi
public final class DeployedWorld {

    private final Map<String, Slot> scenarios;
    private final Map<String, ScenarioLoadMethod> loaders;

    private DeployedWorld(Map<String, Slot> scenarios, Map<String, ScenarioLoadMethod> loaders) {
        this.scenarios = scenarios;
        this.loaders = loaders;
    }

    static DeployedWorld capture(ScenarioRegistry scenarios,
                                 ScenarioControllerRegistry controllers,
                                 ScenarioHandlerRegistry handlers,
                                 ScenarioLoadRegistry loads) {
        Map<String, Slot> slots = new LinkedHashMap<>();
        for (ScenarioDefinition definition : scenarios.definitions()) {
            slots.put(definition.id(), Slot.bare(definition));
        }
        for (Map.Entry<String, Object> entry : controllers.controllerSnapshot().entrySet()) {
            Slot current = slots.get(entry.getKey());
            if (current == null) {
                current = Slot.bare(null);
            }
            slots.put(entry.getKey(), current.withController(entry.getValue()));
        }
        Map<String, Map<String, ScenarioHandlerMethod>> enters = handlers.stepEnterSnapshot();
        Map<String, Map<String, ScenarioHandlerMethod>> exits = handlers.stepExitSnapshot();
        Map<String, Map<String, ScenarioHandlerMethod>> actions = handlers.actionSnapshot();
        Map<String, Map<String, ScenarioHandlerMethod>> returns = handlers.returnSnapshot();
        Set<String> handlerIds = new LinkedHashSet<>();
        handlerIds.addAll(enters.keySet());
        handlerIds.addAll(exits.keySet());
        handlerIds.addAll(actions.keySet());
        handlerIds.addAll(returns.keySet());
        for (String id : handlerIds) {
            Slot current = slots.get(id);
            if (current == null) {
                current = Slot.bare(null);
            }
            slots.put(id, current.withHandlers(
                    enters.get(id), exits.get(id), actions.get(id), returns.get(id)));
        }
        Map<String, ScenarioLoadMethod> loaderMap = loads == null ? Map.of() : loads.loaderSnapshot();
        return new DeployedWorld(Map.copyOf(slots), loaderMap);
    }

    DeployedWorld replaceDefinition(ScenarioDefinition definition) {
        Slot previous = scenarios.get(definition.id());
        Slot next = previous == null ? Slot.bare(definition) : previous.withDefinition(definition);
        return withSlot(definition.id(), next);
    }

    DeployedWorld replaceScenario(ScenarioDefinition definition,
                                  Object controller,
                                  Map<String, ScenarioHandlerMethod> stepEnter,
                                  Map<String, ScenarioHandlerMethod> stepExit,
                                  Map<String, ScenarioHandlerMethod> actions,
                                  Map<String, ScenarioHandlerMethod> returns) {
        Slot next = Slot.bare(definition)
                .withController(controller)
                .withHandlers(stepEnter, stepExit, actions, returns);
        return withSlot(definition.id(), next);
    }

    DeployedWorld withLoaders(Map<String, ScenarioLoadMethod> nextLoaders) {
        return new DeployedWorld(scenarios, nextLoaders == null ? Map.of() : nextLoaders);
    }

    void mirrorTo(ScenarioRegistry scenarios,
                  ScenarioControllerRegistry controllers,
                  ScenarioHandlerRegistry handlers) {
        for (Map.Entry<String, Slot> entry : this.scenarios.entrySet()) {
            Slot slot = entry.getValue();
            if (slot.definition != null) {
                scenarios.replaceOrRegister(slot.definition);
            }
            if (slot.controller != null) {
                controllers.replaceOrRegister(entry.getKey(), slot.controller);
            }
            handlers.replaceScenario(
                    entry.getKey(), slot.stepEnter, slot.stepExit, slot.actions, slot.returns);
        }
    }

    public Optional<ScenarioDefinition> findDefinition(String id) {
        Slot slot = scenarios.get(id);
        if (slot == null || slot.definition == null) {
            return Optional.empty();
        }
        return Optional.of(slot.definition);
    }

    public Iterable<ScenarioDefinition> definitions() {
        List<ScenarioDefinition> found = new ArrayList<>();
        for (Slot slot : scenarios.values()) {
            if (slot.definition != null) {
                found.add(slot.definition);
            }
        }
        return List.copyOf(found);
    }

    public Optional<Object> findController(String scenarioId) {
        Slot slot = scenarios.get(scenarioId);
        if (slot != null && slot.controller != null) {
            return Optional.of(slot.controller);
        }
        if (!ScenarioControllerRegistry.GENERIC_SCENARIO_ID.equals(scenarioId)) {
            Slot generic = scenarios.get(ScenarioControllerRegistry.GENERIC_SCENARIO_ID);
            if (generic != null && generic.controller != null) {
                return Optional.of(generic.controller);
            }
        }
        return Optional.empty();
    }

    public Map<String, ScenarioHandlerMethod> stepEnter(String scenarioId) {
        return handlers(scenarioId, Kind.ENTER);
    }

    public Map<String, ScenarioHandlerMethod> stepExit(String scenarioId) {
        return handlers(scenarioId, Kind.EXIT);
    }

    public Map<String, ScenarioHandlerMethod> actions(String scenarioId) {
        return handlers(scenarioId, Kind.ACTION);
    }

    public Map<String, ScenarioHandlerMethod> returns(String scenarioId) {
        return handlers(scenarioId, Kind.RETURN);
    }

    public Map<String, ScenarioLoadMethod> loaders() {
        return loaders;
    }

    private DeployedWorld withSlot(String id, Slot slot) {
        Map<String, Slot> copy = new LinkedHashMap<>(scenarios);
        copy.put(id, slot);
        return new DeployedWorld(Map.copyOf(copy), loaders);
    }

    private Map<String, ScenarioHandlerMethod> handlers(String scenarioId, Kind kind) {
        Slot slot = scenarios.get(scenarioId);
        if (slot == null) {
            return null;
        }
        return switch (kind) {
            case ENTER -> slot.stepEnter;
            case EXIT -> slot.stepExit;
            case ACTION -> slot.actions;
            case RETURN -> slot.returns;
        };
    }

    private enum Kind {
        ENTER, EXIT, ACTION, RETURN
    }

    private static final class Slot {
        private final ScenarioDefinition definition;
        private final Object controller;
        private final Map<String, ScenarioHandlerMethod> stepEnter;
        private final Map<String, ScenarioHandlerMethod> stepExit;
        private final Map<String, ScenarioHandlerMethod> actions;
        private final Map<String, ScenarioHandlerMethod> returns;

        private Slot(ScenarioDefinition definition,
                     Object controller,
                     Map<String, ScenarioHandlerMethod> stepEnter,
                     Map<String, ScenarioHandlerMethod> stepExit,
                     Map<String, ScenarioHandlerMethod> actions,
                     Map<String, ScenarioHandlerMethod> returns) {
            this.definition = definition;
            this.controller = controller;
            this.stepEnter = stepEnter;
            this.stepExit = stepExit;
            this.actions = actions;
            this.returns = returns;
        }

        private static Slot bare(ScenarioDefinition definition) {
            return new Slot(definition, null, Map.of(), Map.of(), Map.of(), Map.of());
        }

        private Slot withDefinition(ScenarioDefinition definition) {
            return new Slot(definition, controller, stepEnter, stepExit, actions, returns);
        }

        private Slot withController(Object controller) {
            return new Slot(definition, controller, stepEnter, stepExit, actions, returns);
        }

        private Slot withHandlers(Map<String, ScenarioHandlerMethod> stepEnter,
                                  Map<String, ScenarioHandlerMethod> stepExit,
                                  Map<String, ScenarioHandlerMethod> actions,
                                  Map<String, ScenarioHandlerMethod> returns) {
            return new Slot(
                    definition,
                    controller,
                    copy(stepEnter),
                    copy(stepExit),
                    copy(actions),
                    copy(returns));
        }

        private static Map<String, ScenarioHandlerMethod> copy(Map<String, ScenarioHandlerMethod> handlers) {
            if (handlers == null || handlers.isEmpty()) {
                return Map.of();
            }
            return Map.copyOf(handlers);
        }
    }
}
