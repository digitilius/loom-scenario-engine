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

import online.digitilius.loom.engine.choice.ChoiceProviderRegistry;
import online.digitilius.loom.engine.choice.DefaultChoiceOptionsResolver;
import online.digitilius.loom.engine.controller.ScenarioControllerDispatcher;
import online.digitilius.loom.engine.i18n.ScenarioRenderContext;
import online.digitilius.loom.engine.input.InputParserRegistry;
import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import online.digitilius.loom.engine.model.ScenarioStep;
import online.digitilius.loom.engine.model.action.GotoAction;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import online.digitilius.loom.engine.store.InMemoryScenarioStore;
import online.digitilius.loom.engine.validation.InputValidatorRegistry;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The YAML loader rejects a {@code goto} that names no step, so a dangling target can only reach
 * dispatch through a hot deploy or a definition assembled in code. That is a runtime failure of a
 * running session, and it is reported as one rather than as a loading failure.
 */
class DanglingGotoDispatchTest {

    @Test
    void aGotoWithoutATargetStepFailsAtRuntime() {
        ScenarioRegistry registry = new ScenarioRegistry();
        registry.register(new ScenarioDefinition(
                "demo",
                "main",
                false,
                Map.of("main", new ScenarioStep(List.of(), List.of(), null))));
        registry.setRootScenarioId("demo");
        registry.freeze();

        ScenarioEngine engine = engine(registry, store("demo", "main"));

        ScenarioRuntimeException ex = assertThrows(
                ScenarioRuntimeException.class,
                () -> engine.dispatch(new InputEvent.CallbackInput(new GotoAction("gone"))));

        assertTrue(ex.getMessage().contains("gone"), ex.getMessage());
        assertTrue(ex.getMessage().contains("demo"), ex.getMessage());
    }

    private static InMemoryScenarioStore store(String scenarioId, String stepId) {
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance(scenarioId, stepId, new HashMap<>(), null));
        store.save("user-1", stack);
        return store;
    }

    private static ScenarioEngine engine(ScenarioRegistry registry, InMemoryScenarioStore store) {
        ChoiceProviderRegistry providerRegistry = new ChoiceProviderRegistry();
        providerRegistry.freeze();
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        handlers.freeze();
        Clock clock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);
        return new ScenarioEngine(
                registry,
                store,
                new ScenarioTransitionAlgorithm(
                        registry,
                        new NavigationExecutor(),
                        ScenarioControllerDispatcher.forTesting(handlers)),
                stubAdapter(),
                new DefaultChoiceOptionsResolver(providerRegistry),
                InputParserRegistry.createDefault(clock),
                InputValidatorRegistry.createDefault(clock),
                List.of());
    }

    private static ScenarioAdapterContext stubAdapter() {
        return new ScenarioAdapterContext() {
            @Override
            public ScenarioRenderContext renderContext() {
                return null;
            }

            @Override
            public ScenarioRuntimeContext runtimeContext() {
                return () -> "user-1";
            }
        };
    }
}
