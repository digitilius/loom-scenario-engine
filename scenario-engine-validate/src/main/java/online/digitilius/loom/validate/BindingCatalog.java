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

package online.digitilius.loom.validate;

import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.parse.ValidationIssue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Host binding names for L3 checks. The catalog lists controllers, action and commit
 * handlers, loaders, choice providers, optional enum class names, step handlers, and
 * context keys. It does not load Java classes or start Spring.
 *
 * <p>Load a YAML file with {@link #load(Path)}. Scenario entries are keyed by scenario id.
 */
public final class BindingCatalog {

    private final Map<String, ScenarioBindings> scenarios;

    BindingCatalog(Map<String, ScenarioBindings> scenarios) {
        this.scenarios = Collections.unmodifiableMap(new LinkedHashMap<>(scenarios));
    }

    /**
     * Reads a BindingCatalog YAML file.
     *
     * @param file catalog path
     * @return parsed catalog
     * @throws IOException when the file cannot be read
     * @throws BindingCatalogException when the YAML is not a valid catalog
     */
    public static BindingCatalog load(Path file) throws IOException {
        return BindingCatalogLoader.load(file);
    }

    /**
     * Binding names declared for {@code scenarioId}, if the catalog lists that scenario.
     *
     * @param scenarioId scenario id from YAML {@code id}
     * @return declared names, or empty when the scenario is absent
     */
    public Optional<ScenarioBindings> scenario(String scenarioId) {
        Objects.requireNonNull(scenarioId, "scenarioId");
        return Optional.ofNullable(scenarios.get(scenarioId));
    }

    /**
     * Scenario bindings keyed by scenario id, in file order.
     *
     * @return unmodifiable map of scenario id to declared names
     */
    public Map<String, ScenarioBindings> scenarios() {
        return scenarios;
    }

    /**
     * L3 name checks for one loaded scenario. Does not load host classes.
     *
     * @param source document label written into every issue
     * @param definition parsed scenario
     * @return catalog issues for {@code definition}
     */
    public List<ValidationIssue> check(String source, ScenarioDefinition definition) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(definition, "definition");
        return BindingChecker.check(source, definition, this);
    }
}
