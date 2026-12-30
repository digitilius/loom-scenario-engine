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
import online.digitilius.loom.engine.choice.CountContext;
import online.digitilius.loom.engine.choice.Countable;
import online.digitilius.loom.engine.choice.DefaultChoiceOptionsResolver;
import online.digitilius.loom.engine.controller.ScenarioControllerDispatcher;
import online.digitilius.loom.engine.i18n.ScenarioMessageResolver;
import online.digitilius.loom.engine.i18n.ScenarioRenderContext;
import online.digitilius.loom.engine.input.InputParserRegistry;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import online.digitilius.loom.engine.model.action.ScenarioAction;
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
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Host mistakes must surface as exceptions or localized text instead of a silently unchanged screen.
 */
class ScenarioEngineDiagnosticsTest {

    @Test
    void brokenCountableFailsTheDispatch() {
        ScenarioRegistry registry = countingRegistry();
        Countable broken = new Countable() {
            @Override
            public boolean supports(ScenarioAction action, CountContext ctx) {
                return true;
            }

            @Override
            public long count(ScenarioAction action, CountContext ctx) {
                throw new IllegalStateException("counter backend is down");
            }
        };
        ScenarioEngine engine = engine(registry, store("home", "main"), null, List.of(broken));

        ScenarioRuntimeException ex = assertThrows(
                ScenarioRuntimeException.class,
                () -> engine.dispatch(new InputEvent.SystemEvent.Render()));

        assertTrue(ex.getMessage().contains("scenario home step main"), ex.getMessage());
        assertInstanceOf(IllegalStateException.class, ex.getCause());
    }

    @Test
    void callbackWithoutActionIsRejected(@TempDir Path tempDir) throws IOException {
        ScenarioRegistry registry = loadRegistry(tempDir);
        ScenarioEngine engine = engine(registry, store("home", "main"), null, List.of());

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> engine.dispatch(new InputEvent.CallbackInput(null)));

        assertTrue(ex.getMessage().contains("no action"), ex.getMessage());
    }

    @Test
    void parseErrorUsesTheLocalizedMessageKey(@TempDir Path tempDir) throws IOException {
        writeNumberScenario(tempDir);
        ScenarioRegistry registry = loadRegistry(tempDir);
        InMemoryScenarioStore store = store("amount", "enter");
        ScenarioEngine engine = engine(registry, store, localizedContext(), List.of());

        engine.dispatch(new InputEvent.TextInput("not-a-number"));

        assertEquals(
                "Неверный ввод",
                store.find("user-1").orElseThrow().globalContext().get("error.message"));
    }

    @Test
    void parseErrorFallsBackToTheDefaultWithoutResolver(@TempDir Path tempDir) throws IOException {
        writeNumberScenario(tempDir);
        ScenarioRegistry registry = loadRegistry(tempDir);
        InMemoryScenarioStore store = store("amount", "enter");
        ScenarioEngine engine = engine(registry, store, null, List.of());

        engine.dispatch(new InputEvent.TextInput("not-a-number"));

        assertEquals(
                ScenarioEngine.PARSE_ERROR_MESSAGE,
                store.find("user-1").orElseThrow().globalContext().get("error.message"));
    }

    @Test
    void exhaustedScriptEndsTheRunLoop(@TempDir Path tempDir) throws IOException {
        writeNumberScenario(tempDir);
        ScenarioRegistry registry = loadRegistry(tempDir, "amount");
        ScenarioEngine engine = engine(registry, new InMemoryScenarioStore(), null, List.of());

        ScriptScenarioRenderer renderer = new ScriptScenarioRenderer();

        assertDoesNotThrow(() -> engine.run(renderer));
        assertTrue(renderer.output().contains("MODE:INPUT"), renderer.output());
    }

    private static InMemoryScenarioStore store(String scenarioId, String stepId) {
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance(scenarioId, stepId, new HashMap<>(), null));
        store.save("user-1", stack);
        return store;
    }

    private static ScenarioRegistry loadRegistry(Path tempDir) throws IOException {
        return loadRegistry(tempDir, null);
    }

    private static ScenarioRegistry loadRegistry(Path tempDir, String rootScenarioId) throws IOException {
        Path home = tempDir.resolve("scenario-home.yaml");
        if (!Files.exists(home)) {
            Files.writeString(home, """
                    id: home
                    start: main
                    steps:
                      main:
                        body: []
                    """);
        }
        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, tempDir);
        if (rootScenarioId != null) {
            registry.setRootScenarioId(rootScenarioId);
        }
        registry.freeze();
        return registry;
    }

    private static ScenarioRegistry countingRegistry() {
        ScenarioRegistry registry = new ScenarioRegistry();
        registry.register(new online.digitilius.loom.engine.model.ScenarioDefinition(
                "home",
                "main",
                false,
                Map.of("main", new online.digitilius.loom.engine.model.ScenarioStep(
                        List.of(),
                        List.of(new online.digitilius.loom.engine.model.dsl.ScenarioRow(List.of(
                                new online.digitilius.loom.engine.model.dsl.ScenarioButtonItem(
                                        online.digitilius.loom.engine.model.dsl.ResolvableText.literal("Customers"),
                                        new online.digitilius.loom.engine.model.action.CallScenarioAction(
                                                "customer-list", false, true))))),
                        null))));
        registry.register(new online.digitilius.loom.engine.model.ScenarioDefinition(
                "customer-list",
                "list",
                false,
                Map.of("list", new online.digitilius.loom.engine.model.ScenarioStep(List.of(), List.of(), null))));
        registry.freeze();
        return registry;
    }

    private static void writeNumberScenario(Path tempDir) throws IOException {
        Files.writeString(tempDir.resolve("scenario-amount.yaml"), """
                id: amount
                start: enter
                steps:
                  enter:
                    body: []
                    input:
                      type: number
                      target: order.amount
                """);
    }

    private static ScenarioEngine engine(ScenarioRegistry registry,
                                         InMemoryScenarioStore store,
                                         ScenarioRenderContext renderContext,
                                         List<Countable> countables) {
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
                stubAdapter("user-1", renderContext),
                new DefaultChoiceOptionsResolver(providerRegistry),
                InputParserRegistry.createDefault(clock),
                InputValidatorRegistry.createDefault(clock),
                countables);
    }

    private static ScenarioRenderContext localizedContext() {
        return new ScenarioRenderContext() {
            @Override
            public Locale locale() {
                return Locale.of("ru");
            }

            @Override
            public ScenarioMessageResolver messages() {
                return (key, locale) -> ScenarioEngine.PARSE_ERROR_MESSAGE_KEY.equals(key)
                        ? "Неверный ввод"
                        : key;
            }
        };
    }

    private static ScenarioAdapterContext stubAdapter(String instanceId, ScenarioRenderContext renderContext) {
        return new ScenarioAdapterContext() {
            @Override
            public ScenarioRenderContext renderContext() {
                return renderContext;
            }

            @Override
            public ScenarioRuntimeContext runtimeContext() {
                return () -> instanceId;
            }
        };
    }
}
