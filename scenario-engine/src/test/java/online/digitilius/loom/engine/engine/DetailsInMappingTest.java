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

class DetailsInMappingTest {

    @Test
    void detailsWithoutGlobalTargetSeedsChildScenarioOnly(@TempDir Path tempDir) throws Exception {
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
                      details: details-child
                """);
        ChoiceProviderRegistry providers = new ChoiceProviderRegistry();
        providers.register("entities", (ChoiceProvider) context -> List.of(new ChoiceOption("e1", null, "E1")));
        providers.freeze();
        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, tempDir);
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("entity-list", "list", new HashMap<>(Map.of("keep", "parent")), null));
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
        assertEquals("details-child", after.top().scenarioId());
        assertEquals("e1", after.top().scenarioContext().get("entity.id"));
        assertNull(after.globalContext().get("entity.id"));
        assertEquals("parent", after.parentOrNull().scenarioContext().get("keep"));
        assertFalse(after.parentOrNull().scenarioContext().containsKey("entity.id"));
    }
}
