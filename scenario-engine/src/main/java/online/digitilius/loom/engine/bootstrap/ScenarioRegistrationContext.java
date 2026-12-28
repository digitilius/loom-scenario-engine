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

import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.registry.ScenarioControllerRegistry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class ScenarioRegistrationContext {

    private final ScenarioRegistry scenarioRegistry;
    private final List<ContributedController> controllers = new ArrayList<>();

    public ScenarioRegistrationContext(ScenarioRegistry scenarioRegistry) {
        this.scenarioRegistry = scenarioRegistry;
    }

    public void register(ScenarioDefinition definition) {
        ScenarioModelValidator.validate(definition);
        scenarioRegistry.register(definition);
    }

    public void register(ScenarioDefinition definition, Object controller) {
        register(definition);
        controllers.add(new ContributedController(definition.id(), controller));
    }

    public void registerGeneric(Object controller) {
        controllers.add(new ContributedController(ScenarioControllerRegistry.GENERIC_SCENARIO_ID, controller));
    }

    public List<ContributedController> controllers() {
        return Collections.unmodifiableList(controllers);
    }

    public record ContributedController(String scenarioId, Object controller) {
    }
}
