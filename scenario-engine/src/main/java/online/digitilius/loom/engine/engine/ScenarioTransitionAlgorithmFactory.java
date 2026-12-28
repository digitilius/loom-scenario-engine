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
import online.digitilius.loom.engine.registry.ScenarioControllerRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class ScenarioTransitionAlgorithmFactory {

    private final ScenarioRegistry registry;
    private final NavigationExecutor navigationExecutor;
    private final ScenarioControllerDispatcher dispatcher;
    private final ContextKeyRegistry contextKeyRegistry;
    private final ScenarioDiagnostics diagnostics;
    private final ScenarioControllerRegistry controllerRegistry;

    public ScenarioTransitionAlgorithmFactory(ScenarioRegistry registry,
                                                NavigationExecutor navigationExecutor,
                                                ScenarioControllerDispatcher dispatcher,
                                                ContextKeyRegistry contextKeyRegistry) {
        this(registry, navigationExecutor, dispatcher, contextKeyRegistry,
                ScenarioDiagnostics.noop(), null);
    }

    @Autowired
    public ScenarioTransitionAlgorithmFactory(ScenarioRegistry registry,
                                                NavigationExecutor navigationExecutor,
                                                ScenarioControllerDispatcher dispatcher,
                                                ContextKeyRegistry contextKeyRegistry,
                                                ObjectProvider<ScenarioDiagnostics> diagnostics,
                                                ScenarioControllerRegistry controllerRegistry) {
        this(
                registry,
                navigationExecutor,
                dispatcher,
                contextKeyRegistry,
                diagnostics.getIfAvailable(ScenarioDiagnostics::noop),
                controllerRegistry);
    }

    private ScenarioTransitionAlgorithmFactory(ScenarioRegistry registry,
                                               NavigationExecutor navigationExecutor,
                                               ScenarioControllerDispatcher dispatcher,
                                               ContextKeyRegistry contextKeyRegistry,
                                               ScenarioDiagnostics diagnostics,
                                               ScenarioControllerRegistry controllerRegistry) {
        this.registry = registry;
        this.navigationExecutor = navigationExecutor;
        this.dispatcher = dispatcher;
        this.contextKeyRegistry = contextKeyRegistry;
        this.diagnostics = diagnostics == null ? ScenarioDiagnostics.noop() : diagnostics;
        this.controllerRegistry = controllerRegistry;
    }

    public static ScenarioTransitionAlgorithm forTesting(
            ScenarioRegistry registry,
            ScenarioControllerDispatcher dispatcher
    ) {
        return new ScenarioTransitionAlgorithm(registry, new NavigationExecutor(), dispatcher);
    }

    public ScenarioTransitionAlgorithm create() {
        return new ScenarioTransitionAlgorithm(
                registry,
                navigationExecutor,
                dispatcher,
                contextKeyRegistry,
                diagnostics,
                controllerRegistry);
    }
}