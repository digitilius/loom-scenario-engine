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
import online.digitilius.loom.engine.controller.ScenarioControllerDispatcher;
import online.digitilius.loom.engine.engine.EngineResult;
import online.digitilius.loom.engine.input.InputParserRegistry;
import online.digitilius.loom.engine.model.ChoiceOption;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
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
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChoiceDetailsEngineTest {

    @Test
    void choiceSelectCallsDetailsScenario(@TempDir Path tempDir) throws IOException {
        writeScenarios(tempDir, null);
        TestHarness harness = createHarness(tempDir);

        harness.engine.dispatch(new InputEvent.ChoiceInput("entity.id", "e1"));

        ScenarioStack stack = harness.store.find("user-1").orElseThrow();
        assertEquals(2, stack.size());
        assertEquals("details-child", stack.top().scenarioId());
        assertEquals("e1", stack.top().scenarioContext().get("entity.id"));
        assertNull(stack.globalContext().get("entity.id"));
        assertFalse(ContextHelper.isFilled(Map.of(), stack.parentOrNull().context(), "entity.id"));
        assertEquals("list", stack.parentOrNull().stepId());
    }

    @Test
    void choiceSelectRemapsGlobalTarget(@TempDir Path tempDir) throws IOException {
        writeScenarios(tempDir, "globalTarget");
        TestHarness harness = createHarness(tempDir);

        harness.engine.dispatch(new InputEvent.ChoiceInput("attention.entityId", "e1"));

        ScenarioStack stack = harness.store.find("user-1").orElseThrow();
        assertEquals("e1", stack.top().scenarioContext().get("task.id"));
        assertNull(stack.globalContext().get("task.id"));
        assertNull(stack.globalContext().get("attention.entityId"));
        assertFalse(ContextHelper.isFilled(Map.of(), stack.parentOrNull().context(), "attention.entityId"));
    }

    @Test
    void choiceSelectRemapsAs(@TempDir Path tempDir) throws IOException {
        writeScenarios(tempDir, "as");
        TestHarness harness = createHarness(tempDir);

        harness.engine.dispatch(new InputEvent.ChoiceInput("attention.entityId", "e1"));

        ScenarioStack stack = harness.store.find("user-1").orElseThrow();
        assertEquals("e1", stack.top().scenarioContext().get("task.id"));
        assertNull(stack.globalContext().get("task.id"));
        assertNull(stack.globalContext().get("attention.entityId"));
        assertFalse(ContextHelper.isFilled(Map.of(), stack.parentOrNull().context(), "attention.entityId"));
    }

    @Test
    void choiceSelectInheritsParentHeader(@TempDir Path tempDir) throws IOException {
        writeScenariosWithHeaderInherit(tempDir);
        TestHarness harness = createHarness(tempDir);

        EngineResult result = harness.engine.dispatch(new InputEvent.ChoiceInput("entity.id", "e1"));

        ScenarioStack stack = harness.store.find("user-1").orElseThrow();
        assertTrue(stack.top().headerInherit());
        assertTrue(result instanceof EngineResult.Render);
        String text = ((EngineResult.Render) result).model().textBlocks().stream()
                .filter(online.digitilius.loom.engine.model.RenderTextBlock.Plain.class::isInstance)
                .map(block -> ((online.digitilius.loom.engine.model.RenderTextBlock.Plain) block).text())
                .reduce("", (a, b) -> a + "\n" + b);
        assertTrue(text.contains("Parent header"), text);
        assertTrue(text.contains("Child header"), text);
    }

    @Test
    void nestedHeaderInheritKeepsGrandparentHeader(@TempDir Path tempDir) throws IOException {
        writeScenariosWithNestedHeaderInherit(tempDir);
        TestHarness harness = createHarnessForScenario(tempDir, "home", "main", null);

        harness.engine.dispatch(new InputEvent.CallbackInput(
                new online.digitilius.loom.engine.model.action.CallScenarioAction("entity-list", true)));
        EngineResult result = harness.engine.dispatch(new InputEvent.ChoiceInput("entity.id", "e1"));

        ScenarioStack stack = harness.store.find("user-1").orElseThrow();
        assertEquals(3, stack.size());
        assertEquals("details-child", stack.top().scenarioId());
        assertTrue(result instanceof EngineResult.Render);
        String text = ((EngineResult.Render) result).model().textBlocks().stream()
                .filter(online.digitilius.loom.engine.model.RenderTextBlock.Plain.class::isInstance)
                .map(block -> ((online.digitilius.loom.engine.model.RenderTextBlock.Plain) block).text())
                .reduce("", (a, b) -> a + "\n" + b);
        assertTrue(text.contains("Bot title"), text);
        assertTrue(text.contains("Parent header"), text);
        assertTrue(text.contains("Child header"), text);
    }

    private static void writeScenariosWithHeaderInherit(Path tempDir) throws IOException {
        Files.writeString(tempDir.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body: []
                """);
        Files.writeString(tempDir.resolve("scenario-details-child.yaml"), """
                id: details-child
                start: details
                header:
                  - row:
                      - message: Child header
                steps:
                  details:
                    body: []
                """);
        Files.writeString(tempDir.resolve("scenario-entity-list.yaml"), """
                id: entity-list
                start: list
                header:
                  - row:
                      - message: Parent header
                steps:
                  list:
                    body: []
                    input:
                      type: choice
                      target: entity.id
                      source: entities
                      details:
                        scenario: details-child
                        header:
                          inherit: true
                """);
    }

    private static void writeScenariosWithNestedHeaderInherit(Path tempDir) throws IOException {
        Files.writeString(tempDir.resolve("scenario-home.yaml"), """
                id: home
                start: main
                header:
                  - row:
                      - message: Bot title
                steps:
                  main:
                    body: []
                """);
        Files.writeString(tempDir.resolve("scenario-details-child.yaml"), """
                id: details-child
                start: details
                header:
                  - row:
                      - message: Child header
                steps:
                  details:
                    body: []
                """);
        Files.writeString(tempDir.resolve("scenario-entity-list.yaml"), """
                id: entity-list
                start: list
                header:
                  - row:
                      - message: Parent header
                steps:
                  list:
                    body: []
                    input:
                      type: choice
                      target: entity.id
                      source: entities
                      details:
                        scenario: details-child
                        header:
                          inherit: true
                """);
    }

    @Test
    void singleOptionWithDetailsStaysOnListWhenRendered(@TempDir Path tempDir) throws IOException {
        writeScenarios(tempDir, null);
        TestHarness harness = createHarness(tempDir);

        EngineResult result = harness.engine.dispatch(new InputEvent.SystemEvent.Render());

        ScenarioStack stack = harness.store.find("user-1").orElseThrow();
        assertEquals(1, stack.size());
        assertEquals("entity-list", stack.top().scenarioId());
        assertTrue(result instanceof EngineResult.Render);
    }

    @Test
    void exitDetailsWithSingleOptionStaysOnList(@TempDir Path tempDir) throws IOException {
        writeScenarios(tempDir, null);
        TestHarness harness = createHarness(tempDir);

        harness.engine.dispatch(new InputEvent.ChoiceInput("entity.id", "e1"));
        harness.engine.dispatch(new InputEvent.CallbackInput(new ExitAction()));
        harness.engine.dispatch(new InputEvent.SystemEvent.Render());

        ScenarioStack stack = harness.store.find("user-1").orElseThrow();
        assertEquals(1, stack.size());
        assertEquals("entity-list", stack.top().scenarioId());
        assertEquals("list", stack.top().stepId());
    }

    @Test
    void singleOptionWithPromptStaysOnListWhenRendered(@TempDir Path tempDir) throws IOException {
        Files.writeString(tempDir.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body: []
                """);
        TestHarness harness = createHarnessForScenario(
                tempDir,
                "prompt-choice",
                "pick",
                """
                id: prompt-choice
                start: pick
                steps:
                  pick:
                    body: []
                    input:
                      prompt:
                        message: pick.one
                      type: choice
                      target: entity.id
                      source: entities
                """);

        EngineResult result = harness.engine.dispatch(new InputEvent.SystemEvent.Render());

        ScenarioStack stack = harness.store.find("user-1").orElseThrow();
        assertEquals(1, stack.size());
        assertEquals("prompt-choice", stack.top().scenarioId());
        assertEquals("pick", stack.top().stepId());
        assertTrue(result instanceof EngineResult.Render);
    }

    @Test
    void exitDetailsReturnsToListWithGlobalKeyStillSet(@TempDir Path tempDir) throws IOException {
        writeScenarios(tempDir, null);
        TestHarness harness = createHarness(tempDir);

        harness.engine.dispatch(new InputEvent.ChoiceInput("entity.id", "e1"));
        harness.engine.dispatch(new InputEvent.CallbackInput(new ExitAction()));

        ScenarioStack stack = harness.store.find("user-1").orElseThrow();
        assertEquals(1, stack.size());
        assertEquals("entity-list", stack.top().scenarioId());
        assertEquals("list", stack.top().stepId());
        assertNull(stack.globalContext().get("entity.id"));
        assertFalse(ContextHelper.isFilled(Map.of(), stack.top().context(), "entity.id"));
    }

    private static TestHarness createHarness(Path tempDir) throws IOException {
        return createHarnessForScenario(tempDir, "entity-list", "list", null);
    }

    private static TestHarness createHarnessForScenario(
            Path tempDir,
            String scenarioId,
            String stepId,
            String scenarioYaml
    ) throws IOException {
        if (scenarioYaml != null) {
            Files.writeString(tempDir.resolve("scenario-" + scenarioId + ".yaml"), scenarioYaml);
        }
        ChoiceProviderRegistry providerRegistry = new ChoiceProviderRegistry();
        providerRegistry.register("entities", entitiesProvider());
        providerRegistry.freeze();

        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, tempDir);

        InMemoryScenarioStore store = new InMemoryScenarioStore();
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance(scenarioId, stepId, new HashMap<>(), null));
        store.save("user-1", stack);

        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        handlers.freeze();
        ScenarioEngine engine = new ScenarioEngine(
                registry,
                store,
                new ScenarioTransitionAlgorithm(
                        registry,
                        new NavigationExecutor(),
                        ScenarioControllerDispatcher.forTesting(handlers)),
                stubAdapter("user-1"),
                new DefaultChoiceOptionsResolver(providerRegistry),
                InputParserRegistry.createDefault(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)),
                InputValidatorRegistry.createDefault(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)));
        return new TestHarness(engine, store);
    }

    private static ChoiceProvider entitiesProvider() {
        return context -> List.of(new ChoiceOption("e1", null, "Entity 1"));
    }

    private static void writeScenarios(Path tempDir, String detailsSeedKey) throws IOException {
        Files.writeString(tempDir.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body: []
                """);
        Files.writeString(tempDir.resolve("scenario-details-child.yaml"), """
                id: details-child
                start: details
                steps:
                  details:
                    body: []
                """);
        if (detailsSeedKey != null) {
            Files.writeString(tempDir.resolve("scenario-entity-list.yaml"), """
                    id: entity-list
                    start: list
                    steps:
                      list:
                        body: []
                        input:
                          type: choice
                          target: attention.entityId
                          source: entities
                          details:
                            scenario: details-child
                            %s: task.id
                    """.formatted(detailsSeedKey));
        } else {
            Files.writeString(tempDir.resolve("scenario-entity-list.yaml"), """
                    id: entity-list
                    start: list
                    steps:
                      list:
                        body: []
                        input:
                          type: choice
                          target: entity.id
                          source: entities
                          details: details-child
                    """);
        }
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

    private record TestHarness(ScenarioEngine engine, InMemoryScenarioStore store) {
    }
}
