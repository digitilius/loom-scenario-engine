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
import online.digitilius.loom.engine.input.InputParserRegistry;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import online.digitilius.loom.engine.model.action.CancelAction;
import online.digitilius.loom.engine.model.action.ExitAction;
import online.digitilius.loom.engine.parse.ScenarioDirectoryLoader;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import online.digitilius.loom.engine.store.InMemoryScenarioStore;
import online.digitilius.loom.engine.validation.InputValidatorRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * The global context belongs to the session: cancel resets the frames only, while an explicit
 * dismiss on root exit ends the session completely.
 */
class CancelContextTest {

    @Test
    void cancelKeepsGlobalContext(@TempDir Path tempDir) throws IOException {
        ScenarioRegistry registry = loadRegistry(tempDir);
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("demo", "a", Map.of(), null));
        stack.putGlobal("session.user", "user-1");

        transitionAlgorithm(registry).transition(stack, new CancelAction(), null);

        assertEquals("home", stack.top().scenarioId());
        assertEquals("main", stack.top().stepId());
        assertEquals("user-1", stack.globalContext().get("session.user"));
    }

    @Test
    void dismissOnRootExitEndsTheSession(@TempDir Path tempDir) throws IOException {
        ScenarioRegistry registry = loadRegistry(tempDir);
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("demo", "a", new HashMap<>(), null));
        stack.putGlobal("session.user", "user-1");
        store.save("user-1", stack);

        EngineResult result = engine(registry, store, true)
                .dispatch(new InputEvent.CallbackInput(new ExitAction()));

        assertInstanceOf(EngineResult.Done.class, result);
        assertTrue(store.find("user-1").isEmpty());
    }

    @Test
    void unknownStepInPersistedStateFailsLoudly(@TempDir Path tempDir) throws IOException {
        ScenarioRegistry registry = loadRegistry(tempDir);
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("demo", "removed-step", new HashMap<>(), null));
        store.save("user-1", stack);

        ScenarioEngine engine = engine(registry, store, false);

        ScenarioRuntimeException ex = assertThrows(
                ScenarioRuntimeException.class,
                () -> engine.dispatch(new InputEvent.SystemEvent.Render()));

        assertTrue(ex.getMessage().contains("removed-step"), ex.getMessage());
        assertTrue(ex.getMessage().contains("demo"), ex.getMessage());
    }

    private static ScenarioRegistry loadRegistry(Path tempDir) throws IOException {
        Files.writeString(tempDir.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body: []
                """);
        Files.writeString(tempDir.resolve("scenario-demo.yaml"), """
                id: demo
                start: a
                steps:
                  a:
                    body: []
                """);
        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, tempDir);
        registry.freeze();
        return registry;
    }

    private static ScenarioTransitionAlgorithm transitionAlgorithm(ScenarioRegistry registry) {
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        handlers.freeze();
        return new ScenarioTransitionAlgorithm(
                registry,
                new NavigationExecutor(),
                ScenarioControllerDispatcher.forTesting(handlers));
    }

    private static ScenarioEngine engine(ScenarioRegistry registry,
                                         InMemoryScenarioStore store,
                                         boolean dismissOnRootExit) {
        ChoiceProviderRegistry providerRegistry = new ChoiceProviderRegistry();
        providerRegistry.freeze();
        Clock clock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);
        return new ScenarioEngine(
                registry,
                store,
                transitionAlgorithm(registry),
                stubAdapter("user-1", dismissOnRootExit),
                new DefaultChoiceOptionsResolver(providerRegistry),
                InputParserRegistry.createDefault(clock),
                InputValidatorRegistry.createDefault(clock));
    }

    private static ScenarioAdapterContext stubAdapter(String instanceId, boolean dismissOnRootExit) {
        return new ScenarioAdapterContext() {
            @Override
            public online.digitilius.loom.engine.i18n.ScenarioRenderContext renderContext() {
                return null;
            }

            @Override
            public ScenarioRuntimeContext runtimeContext() {
                return new ScenarioRuntimeContext() {
                    @Override
                    public String instanceId() {
                        return instanceId;
                    }

                    @Override
                    public boolean dismissOnRootExit() {
                        return dismissOnRootExit;
                    }
                };
            }
        };
    }
}
