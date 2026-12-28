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

import online.digitilius.loom.engine.bootstrap.ScenarioHandlerIndexBuilder;
import online.digitilius.loom.engine.controller.ScenarioControllerDispatcher;
import online.digitilius.loom.engine.parse.ScenarioDirectoryLoader;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.registry.ScenarioControllerRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

final class Stage2Support {

    private Stage2Support() {
    }

    static ScenarioRegistry load(Path dir, Map<String, String> yamlByFile) throws Exception {
        Files.writeString(dir.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body: []
                """);
        for (Map.Entry<String, String> entry : yamlByFile.entrySet()) {
            Files.writeString(dir.resolve(entry.getKey()), entry.getValue());
        }
        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, dir);
        registry.freeze();
        return registry;
    }

    static ScenarioTransitionAlgorithm algorithm(ScenarioRegistry registry, Object controller, String scenarioId) {
        return algorithm(registry, controller == null ? Map.of() : Map.of(scenarioId, controller));
    }

    static ScenarioTransitionAlgorithm algorithm(ScenarioRegistry registry, Map<String, Object> controllers) {
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        if (controllers != null && !controllers.isEmpty()) {
            ScenarioHandlerIndexBuilder.build(handlers, controllers);
        }
        handlers.freeze();
        ScenarioControllerRegistry controllerRegistry = controllerRegistry(controllers);
        return new ScenarioTransitionAlgorithm(
                registry,
                new NavigationExecutor(),
                ScenarioControllerDispatcher.forTesting(handlers),
                new online.digitilius.loom.engine.context.ContextKeyRegistry(),
                ScenarioDiagnostics.noop(),
                controllerRegistry);
    }

    private static ScenarioControllerRegistry controllerRegistry(Map<String, Object> controllers) {
        ScenarioControllerRegistry registry = new ScenarioControllerRegistry();
        if (controllers != null) {
            controllers.forEach(registry::replaceOrRegister);
        }
        return registry;
    }
}