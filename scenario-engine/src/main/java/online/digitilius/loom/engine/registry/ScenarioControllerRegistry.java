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
import online.digitilius.loom.engine.parse.ScenarioParseException;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Maps a scenario id to the controller bean that serves it.
 */
@InternalApi
@Component
public class ScenarioControllerRegistry {

    public static final String GENERIC_SCENARIO_ID = "*";

    private final Map<String, Object> controllers = new ConcurrentHashMap<>();
    private volatile boolean frozen;
    private ScenarioPublications publications;

    @InternalApi
    public void attachDeployedWorld(ScenarioPublications publications) {
        this.publications = publications;
    }

    /**
     * Controllers as currently stored in this map, without the generic fallback.
     * Snapshot capture reads this; dispatch reads {@link #find(String)}.
     */
    @InternalApi
    public Map<String, Object> controllerSnapshot() {
        return Map.copyOf(controllers);
    }

    public void register(String scenarioId, Object controllerBean) {
        if (frozen) {
            throw new ScenarioParseException("ScenarioControllerRegistry is frozen; registration is only allowed during bootstrap");
        }
        if (controllers.containsKey(scenarioId)) {
            throw new ScenarioParseException("Duplicate scenario controller id: " + scenarioId);
        }
        controllers.put(scenarioId, controllerBean);
    }

    public void replaceOrRegister(String scenarioId, Object controllerBean) {
        controllers.put(scenarioId, controllerBean);
    }

    public Optional<Object> find(String scenarioId) {
        DeployedWorld world = deployedWorld();
        if (world != null) {
            return world.findController(scenarioId);
        }
        Object controller = controllers.get(scenarioId);
        if (controller != null) {
            return Optional.of(controller);
        }
        if (!GENERIC_SCENARIO_ID.equals(scenarioId)) {
            return Optional.ofNullable(controllers.get(GENERIC_SCENARIO_ID));
        }
        return Optional.empty();
    }

    private DeployedWorld deployedWorld() {
        return publications == null ? null : publications.current();
    }

    public Object require(String scenarioId) {
        return find(scenarioId).orElseThrow(() -> new ScenarioParseException("Unknown scenario controller: " + scenarioId));
    }

    public void freeze() {
        frozen = true;
    }

    public boolean isFrozen() {
        return frozen;
    }
}
