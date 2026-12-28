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
import online.digitilius.loom.engine.input.InputParserRegistry;
import online.digitilius.loom.engine.model.ChoiceOption;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import online.digitilius.loom.engine.model.action.CallScenarioAction;
import online.digitilius.loom.engine.parse.ScenarioDirectoryLoader;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import online.digitilius.loom.engine.store.InMemoryScenarioStore;
import online.digitilius.loom.engine.validation.InputValidatorRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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

class CallerInMappingEngineTest {

    @Test
    void stepCallCopiesKeysFromCallerScopes(@TempDir Path tempDir) throws Exception {
        writeMinimalChild(tempDir, "child");
        Files.writeString(tempDir.resolve("scenario-parent.yaml"), """
                id: parent
                start: entry
                steps:
                  entry:
                    call:
                      type: scenario
                      id: child
                      in: [task.id, task.title, missing.key]
                    body: []
                """);
        ScenarioEngineHarness harness = ScenarioEngineHarness.load(tempDir);
        ScenarioInstance parent = new ScenarioInstance("parent", "entry", new HashMap<>(), null);
        parent.putScenario("task.id", "from-scenario");
        parent.putStep("task.title", "from-step");
        harness.stack.push(parent);
        harness.store.save("user-1", harness.stack);

        harness.algorithm.enterCurrentStepIfNeeded(harness.stack, null);

        ScenarioInstance child = harness.stack.top();
        assertEquals("child", child.scenarioId());
        assertEquals("from-step", child.scenarioContext().get("task.title"));
        assertEquals("from-scenario", child.scenarioContext().get("task.id"));
        assertFalse(child.scenarioContext().containsKey("missing.key"));
    }

    @Test
    void scenarioActionCopiesSessionKey(@TempDir Path tempDir) throws Exception {
        writeMinimalChild(tempDir, "child");
        Files.writeString(tempDir.resolve("scenario-parent.yaml"), """
                id: parent
                start: entry
                steps:
                  entry:
                    body: []
                """);
        ScenarioEngineHarness harness = ScenarioEngineHarness.load(tempDir);
        harness.stack.push(new ScenarioInstance("parent", "entry", new HashMap<>(), null));
        harness.stack.putSession("user.id", "u-42");
        harness.store.save("user-1", harness.stack);

        harness.algorithm.transitionReturningFeedback(
                harness.stack,
                new CallScenarioAction("child", false, false, List.of("user.id")),
                null);

        assertEquals("u-42", harness.stack.top().scenarioContext().get("user.id"));
    }

    @Test
    void copiesNullAndBlankWhenKeyIsPresent(@TempDir Path tempDir) throws Exception {
        writeMinimalChild(tempDir, "child");
        Files.writeString(tempDir.resolve("scenario-parent.yaml"), """
                id: parent
                start: entry
                steps:
                  entry:
                    body: []
                """);
        ScenarioEngineHarness harness = ScenarioEngineHarness.load(tempDir);
        ScenarioInstance parent = new ScenarioInstance("parent", "entry", new HashMap<>(), null);
        parent.putScenario("blank", "");
        parent.putScenario("nil", null);
        harness.stack.push(parent);
        harness.store.save("user-1", harness.stack);

        harness.algorithm.transitionReturningFeedback(
                harness.stack,
                new CallScenarioAction("child", false, false, List.of("blank", "nil")),
                null);

        Map<String, Object> childScenario = harness.stack.top().scenarioContext();
        assertEquals("", childScenario.get("blank"));
        assertNull(childScenario.get("nil"));
        assertTrueContains(childScenario, "nil");
    }

    @Test
    void deferredScenarioSeedWinsOverInKeysOnSameKey(@TempDir Path tempDir) throws Exception {
        writeMinimalChild(tempDir, "child");
        Files.writeString(tempDir.resolve("scenario-parent.yaml"), """
                id: parent
                start: entry
                steps:
                  entry:
                    body: []
                """);
        ScenarioEngineHarness harness = ScenarioEngineHarness.load(tempDir);
        ScenarioInstance parent = new ScenarioInstance("parent", "entry", new HashMap<>(), null);
        parent.putScenario("entity.id", "stale");
        parent.putScenario("keep", "parent");
        harness.stack.push(parent);

        harness.algorithm.transitionCallWithScenarioSeed(
                harness.stack,
                "child",
                false,
                List.of("entity.id", "keep"),
                Map.of("entity.id", "e1"),
                null);

        Map<String, Object> childScenario = harness.stack.top().scenarioContext();
        assertEquals("e1", childScenario.get("entity.id"));
        assertEquals("parent", childScenario.get("keep"));
    }

    @Test
    void detailsCopiesInKeysAndSelectedValue(@TempDir Path tempDir) throws Exception {
        Files.writeString(tempDir.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body: []
                """);
        Files.writeString(tempDir.resolve("scenario-child.yaml"), """
                id: details-child
                start: details
                steps:
                  details:
                    body: []
                """);
        Files.writeString(tempDir.resolve("scenario-list.yaml"), """
                id: entity-list
                start: list
                steps:
                  list:
                    body: []
                    input:
                      type: choice
                      target: entity.id
                      source: entities
                      details:
                        scenario: details-child
                        in: [keep]
                """);
        ChoiceProviderRegistry providers = new ChoiceProviderRegistry();
        providers.register("entities", (ChoiceProvider) context -> List.of(new ChoiceOption("e1", null, "E1")));
        providers.freeze();
        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, tempDir);
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        ScenarioStack stack = new ScenarioStack();
        ScenarioInstance parent = new ScenarioInstance("entity-list", "list", new HashMap<>(), null);
        parent.putScenario("keep", "parent");
        stack.push(parent);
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
                new ScenarioAdapterContext() {
                    @Override
                    public online.digitilius.loom.engine.i18n.ScenarioRenderContext renderContext() {
                        return null;
                    }

                    @Override
                    public ScenarioRuntimeContext runtimeContext() {
                        return () -> "user-1";
                    }
                },
                new DefaultChoiceOptionsResolver(providers),
                InputParserRegistry.createDefault(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)),
                InputValidatorRegistry.createDefault(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)));

        engine.dispatch(new InputEvent.ChoiceInput("entity.id", "e1"));
        ScenarioStack after = store.find("user-1").orElseThrow();
        assertEquals("e1", after.top().scenarioContext().get("entity.id"));
        assertEquals("parent", after.top().scenarioContext().get("keep"));
    }

    private static void assertTrueContains(Map<String, Object> map, String key) {
        org.junit.jupiter.api.Assertions.assertTrue(map.containsKey(key));
    }

    private static void writeMinimalChild(Path tempDir, String id) throws Exception {
        Files.writeString(tempDir.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body: []
                """);
        Files.writeString(tempDir.resolve("scenario-" + id + ".yaml"), """
                id: %s
                start: main
                steps:
                  main:
                    body: []
                """.formatted(id));
    }

    private record ScenarioEngineHarness(
            ScenarioRegistry registry,
            InMemoryScenarioStore store,
            ScenarioStack stack,
            ScenarioTransitionAlgorithm algorithm
    ) {
        static ScenarioEngineHarness load(Path tempDir) throws Exception {
            ScenarioRegistry registry = new ScenarioRegistry();
            new ScenarioDirectoryLoader().loadInto(registry, tempDir);
            InMemoryScenarioStore store = new InMemoryScenarioStore();
            ScenarioStack stack = new ScenarioStack();
            ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
            handlers.freeze();
            ScenarioTransitionAlgorithm algorithm = new ScenarioTransitionAlgorithm(
                    registry,
                    new NavigationExecutor(),
                    ScenarioControllerDispatcher.forTesting(handlers));
            return new ScenarioEngineHarness(registry, store, stack, algorithm);
        }
    }
}