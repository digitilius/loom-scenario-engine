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

import online.digitilius.loom.engine.choice.ChoiceProvider;
import online.digitilius.loom.engine.choice.ChoiceProviderRegistry;
import online.digitilius.loom.engine.choice.DefaultChoiceOptionsResolver;
import online.digitilius.loom.engine.choice.ListOrEnumCountable;
import online.digitilius.loom.engine.controller.ScenarioControllerDispatcher;
import online.digitilius.loom.engine.input.InputParserRegistry;
import online.digitilius.loom.engine.model.ChoiceOption;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

class ActionCountEngineTest {

    @Test
    void appendsCountWhenScenarioActionRequestsIt(@TempDir Path tempDir) throws IOException {
        writeScenarios(tempDir, true);
        ScenarioEngine engine = engine(tempDir, itemsProvider(12));

        EngineResult result = engine.dispatch(new InputEvent.SystemEvent.Render());
        EngineResult.Render render = assertInstanceOf(EngineResult.Render.class, result);
        assertEquals("Customers (12)", render.model().actions().get(0).text());
    }

    @Test
    void showsZeroWhenListIsEmpty(@TempDir Path tempDir) throws IOException {
        writeScenarios(tempDir, true);
        ScenarioEngine engine = engine(tempDir, context -> List.of());

        EngineResult result = engine.dispatch(new InputEvent.SystemEvent.Render());
        EngineResult.Render render = assertInstanceOf(EngineResult.Render.class, result);
        assertEquals("Customers (0)", render.model().actions().get(0).text());
    }

    @Test
    void leavesLabelWhenCountOmitted(@TempDir Path tempDir) throws IOException {
        writeScenarios(tempDir, false);
        ScenarioEngine engine = engine(tempDir, itemsProvider(12));

        EngineResult result = engine.dispatch(new InputEvent.SystemEvent.Render());
        EngineResult.Render render = assertInstanceOf(EngineResult.Render.class, result);
        assertEquals("Customers", render.model().actions().get(0).text());
    }

    @Test
    void countedActionStillOpensTarget(@TempDir Path tempDir) throws IOException {
        writeScenarios(tempDir, true);
        ScenarioEngine engine = engine(tempDir, itemsProvider(12));

        EngineResult home = engine.dispatch(new InputEvent.SystemEvent.Render());
        EngineResult.Render render = assertInstanceOf(EngineResult.Render.class, home);
        EngineResult list = engine.dispatch(new InputEvent.CallbackInput(render.model().actions().get(0).action()));
        EngineResult.Render listRender = assertInstanceOf(EngineResult.Render.class, list);
        assertEquals("Item 0", listRender.model().input().options().get(0).text());
    }

    private static ScenarioEngine engine(Path tempDir, ChoiceProvider provider) throws IOException {
        ChoiceProviderRegistry providerRegistry = new ChoiceProviderRegistry();
        providerRegistry.register("items", provider);
        providerRegistry.freeze();

        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, tempDir);

        InMemoryScenarioStore store = new InMemoryScenarioStore();
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("home", "main", new HashMap<>(), null));
        store.save("user-1", stack);

        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        handlers.freeze();
        return new ScenarioEngine(
                registry,
                store,
                new ScenarioTransitionAlgorithm(
                        registry,
                        new NavigationExecutor(),
                        ScenarioControllerDispatcher.forTesting(handlers)),
                stubAdapter("user-1"),
                new DefaultChoiceOptionsResolver(providerRegistry),
                InputParserRegistry.createDefault(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)),
                InputValidatorRegistry.createDefault(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)),
                List.of(new ListOrEnumCountable(registry, providerRegistry)));
    }

    private static ChoiceProvider itemsProvider(int count) {
        return context -> {
            java.util.ArrayList<ChoiceOption> options = new java.util.ArrayList<>();
            for (int i = 0; i < count; i++) {
                options.add(new ChoiceOption("v" + i, null, "Item " + i));
            }
            return options;
        };
    }

    private static void writeScenarios(Path tempDir, boolean count) throws IOException {
        String countYaml = count ? "\n                count: true" : "";
        Files.writeString(tempDir.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body: []
                    actions:
                      - row:
                          - button:
                              text: "Customers"
                              action:
                                type: scenario
                                id: customer-list%s
                """.formatted(countYaml));
        Files.writeString(tempDir.resolve("scenario-customer-list.yaml"), """
                id: customer-list
                start: list
                steps:
                  list:
                    body: []
                    input:
                      type: choice
                      target: entity.id
                      source: items
                """);
    }

    private static ScenarioAdapterContext stubAdapter(String instanceId) {
        return new ScenarioAdapterContext() {
            @Override
            public online.digitilius.loom.engine.i18n.ScenarioRenderContext renderContext() {
                return null;
            }

            @Override
            public ScenarioRuntimeContext runtimeContext() {
                return () -> instanceId;
            }
        };
    }
}
