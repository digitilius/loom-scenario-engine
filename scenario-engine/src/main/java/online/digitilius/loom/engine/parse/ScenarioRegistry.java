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

package online.digitilius.loom.engine.parse;

import online.digitilius.loom.engine.annotation.InternalApi;
import online.digitilius.loom.engine.bootstrap.DeployedWorld;
import online.digitilius.loom.engine.bootstrap.ScenarioPublications;
import online.digitilius.loom.engine.model.ScenarioDefinition;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Holds scenario definitions. Reads are safe from any thread, including while
 * {@link online.digitilius.loom.engine.bootstrap.ScenarioHotDeployer} replaces a definition after freeze.
 *
 * <p>Hosts inject this bean and read from it - {@link #find}, {@link #require},
 * {@link #requireRoot}, {@link #definitions}, {@link #getRootScenarioId}, {@link #isFrozen}. The
 * mutating methods belong to bootstrap and hot deploy and are marked
 * {@link InternalApi}: writing to the registry from application code races with dispatch and
 * bypasses the validation bootstrap performs.</p>
 */
@Component
public class ScenarioRegistry {

    @Value("${scenario.engine.root:home}")
    private volatile String rootScenarioId = "home";

    private final Map<String, ScenarioDefinition> definitions = new ConcurrentHashMap<>();
    private volatile boolean frozen;
    private ScenarioPublications publications;

    /**
     * Shares the hot-deploy snapshot with this registry. Reads prefer that snapshot once it exists.
     */
    @InternalApi
    public void attachDeployedWorld(ScenarioPublications publications) {
        this.publications = publications;
    }

    /**
     * Installs the bootstrap maps as the first snapshot, when none has been published yet.
     */
    @InternalApi
    public void sealDeployedWorld() {
        if (publications != null) {
            publications.seal();
        }
    }

    /**
     * Runs {@code action} against one deployed snapshot. Nested calls on this thread keep the
     * outer snapshot. The pin is cleared when {@code action} returns or throws.
     */
    @InternalApi
    public <T> T pinDeployed(Supplier<T> action) {
        if (publications == null) {
            return action.get();
        }
        return publications.pin(action);
    }

    @InternalApi
    public void pinDeployed(Runnable action) {
        pinDeployed(() -> {
            action.run();
            return null;
        });
    }

    @InternalApi
    public void register(ScenarioDefinition definition) {
        if (frozen) {
            throw new ScenarioParseException("ScenarioRegistry is frozen; registration is only allowed during bootstrap");
        }
        if (definitions.containsKey(definition.id())) {
            throw new ScenarioParseException("Duplicate scenario id: " + definition.id());
        }
        definitions.put(definition.id(), definition);
    }

    public Optional<ScenarioDefinition> find(String id) {
        DeployedWorld world = deployedWorld();
        if (world != null) {
            return world.findDefinition(id);
        }
        return Optional.ofNullable(definitions.get(id));
    }

    public ScenarioDefinition require(String id) {
        ScenarioDefinition definition = find(id).orElse(null);
        if (definition == null) {
            throw new ScenarioParseException("Scenario not found: " + id);
        }
        return definition;
    }

    public ScenarioDefinition requireRoot() {
        return require(rootScenarioId);
    }

    @InternalApi
    public void freeze() {
        frozen = true;
    }

    public boolean isFrozen() {
        return frozen;
    }

    public String getRootScenarioId() {
        return rootScenarioId;
    }

    @InternalApi
    public void setRootScenarioId(String rootScenarioId) {
        if (frozen) {
            throw new ScenarioParseException(
                    "ScenarioRegistry is frozen; the root scenario id is only settable during bootstrap");
        }
        if (rootScenarioId == null || rootScenarioId.isBlank()) {
            throw new ScenarioParseException("Root scenario id must not be blank");
        }
        this.rootScenarioId = rootScenarioId;
    }

    @InternalApi
    public void replace(String id, ScenarioDefinition definition) {
        if (!definitions.containsKey(id)) {
            throw new ScenarioParseException("Scenario not found for replace: " + id);
        }
        if (!id.equals(definition.id())) {
            throw new ScenarioParseException(
                    "Scenario id mismatch on replace: key=" + id + ", definition=" + definition.id());
        }
        definitions.put(id, definition);
    }

    @InternalApi
    public void replaceOrRegister(ScenarioDefinition definition) {
        definitions.put(definition.id(), definition);
    }

    public Iterable<ScenarioDefinition> definitions() {
        DeployedWorld world = deployedWorld();
        if (world != null) {
            return world.definitions();
        }
        return java.util.List.copyOf(definitions.values());
    }

    private DeployedWorld deployedWorld() {
        return publications == null ? null : publications.current();
    }
}
