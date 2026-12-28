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

import online.digitilius.loom.engine.context.ContextKeyRegistry;
import online.digitilius.loom.engine.controller.ScenarioControllerDispatcher;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class ScenarioTransitionAlgorithmFactoryTest {

    @Test
    void createWiresEveryDependency() {
        ScenarioRegistry registry = new ScenarioRegistry();
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        handlers.freeze();
        ContextKeyRegistry keys = new ContextKeyRegistry();
        keys.freeze();

        ScenarioTransitionAlgorithmFactory factory = new ScenarioTransitionAlgorithmFactory(
                registry,
                new NavigationExecutor(),
                ScenarioControllerDispatcher.forTesting(handlers),
                keys);

        ScenarioTransitionAlgorithm algorithm = factory.create();

        assertNotNull(algorithm);
        assertInstanceOf(ScenarioTransitionAlgorithm.class, algorithm);
    }
}