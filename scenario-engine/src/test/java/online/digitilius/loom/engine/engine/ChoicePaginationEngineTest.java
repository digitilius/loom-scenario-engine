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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChoicePaginationEngineTest {

    @Test
    void pageNavigationAndSelection(@TempDir Path tempDir) throws IOException {
        writeScenarios(tempDir);
        ChoiceProviderRegistry providerRegistry = new ChoiceProviderRegistry();
        providerRegistry.register("items", itemsProvider());
        providerRegistry.freeze();

        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, tempDir);

        InMemoryScenarioStore store = new InMemoryScenarioStore();
        ScenarioStack stack = new ScenarioStack();
        stack.putGlobal("list.pageSize", 2);
        stack.push(new ScenarioInstance("paged-list", "main", new HashMap<>(), null));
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

        EngineResult first = engine.dispatch(new InputEvent.SystemEvent.Render());
        EngineResult.Render render = assertInstanceOf(EngineResult.Render.class, first);
        assertEquals(2, render.model().input().options().size());
        assertEquals("v0", render.model().input().options().get(0).value());

        engine.dispatch(new InputEvent.ChoiceInput("item.id", ChoicePagination.PAGE_NEXT));
        ScenarioStack afterNext = store.find("user-1").orElseThrow();
        assertEquals(1, afterNext.top().stepContext().get("items.page"));

        engine.dispatch(new InputEvent.ChoiceInput("item.id", "v2"));
        ScenarioStack afterSelect = store.find("user-1").orElseThrow();
        assertEquals("v2", afterSelect.top().context().get("item.id"));
    }

    @Test
    void doesNotAutoSelectWhenOnlyOneItemOnPageButMultipleTotal(@TempDir Path tempDir) throws IOException {
        writeScenarios(tempDir);
        ChoiceProviderRegistry providerRegistry = new ChoiceProviderRegistry();
        providerRegistry.register("items", itemsProvider());
        providerRegistry.freeze();

        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, tempDir);

        InMemoryScenarioStore store = new InMemoryScenarioStore();
        ScenarioStack stack = new ScenarioStack();
        stack.putGlobal("list.pageSize", 2);
        stack.push(new ScenarioInstance("paged-list", "main", new HashMap<>(), null));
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

        EngineResult result = engine.dispatch(new InputEvent.SystemEvent.Render());
        EngineResult.Render render = assertInstanceOf(EngineResult.Render.class, result);
        assertEquals(2, render.model().input().options().size());
        assertNull(store.find("user-1").orElseThrow().top().context().get("item.id"));
    }

    @Test
    void doesNotAutoSelectSingleOptionWhenPaginationConfigured(@TempDir Path tempDir) throws IOException {
        writeScenarios(tempDir);
        ChoiceProviderRegistry providerRegistry = new ChoiceProviderRegistry();
        providerRegistry.register("items", context -> List.of(new ChoiceOption("only", null, "Only")));
        providerRegistry.freeze();

        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, tempDir);

        InMemoryScenarioStore store = new InMemoryScenarioStore();
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("paged-list", "main", new HashMap<>(), null));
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

        EngineResult result = engine.dispatch(new InputEvent.SystemEvent.Render());
        EngineResult.Render render = assertInstanceOf(EngineResult.Render.class, result);
        assertEquals(1, render.model().input().options().size());
        assertEquals("main", store.find("user-1").orElseThrow().top().stepId());
        assertNull(store.find("user-1").orElseThrow().top().context().get("item.id"));
    }

    @Test
    void paginationTotalComesFromTheProviderCount(@TempDir Path tempDir) throws IOException {
        writeScenarios(tempDir);
        ChoiceProviderRegistry providerRegistry = new ChoiceProviderRegistry();
        providerRegistry.register("items", new ChoiceProvider() {
            @Override
            public List<ChoiceOption> getOptions(
                    online.digitilius.loom.engine.choice.ChoiceProviderContext context) {
                return IntStream.range(0, 2)
                        .mapToObj(i -> new ChoiceOption("v" + i, null, "Item " + i))
                        .toList();
            }

            @Override
            public long count(online.digitilius.loom.engine.choice.ChoiceProviderContext context) {
                return 40L;
            }
        });
        providerRegistry.freeze();

        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, tempDir);

        InMemoryScenarioStore store = new InMemoryScenarioStore();
        ScenarioStack stack = new ScenarioStack();
        stack.putGlobal("list.pageSize", 2);
        stack.push(new ScenarioInstance("paged-list", "main", new HashMap<>(), null));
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

        EngineResult result = engine.dispatch(new InputEvent.SystemEvent.Render());
        EngineResult.Render render = assertInstanceOf(EngineResult.Render.class, result);

        // The provider hands out two options; only count() knows there are forty.
        assertEquals(2, render.model().input().options().size());
        assertTrue(render.model().input().pagination().nextEnabled());

        // The page counters a render writes live only as long as that render, so the total is
        // asserted through the one navigation that persists: the last page of forty items at two
        // per page is index 19, which is only reachable if count() drove the arithmetic.
        engine.dispatch(new InputEvent.ChoiceInput("item.id", ChoicePagination.PAGE_LAST));
        assertEquals(19, store.find("user-1").orElseThrow().top().stepContext().get("items.page"));
    }

    @Test
    void providerReceivesThePageAndMayReturnOnlyThatWindow(@TempDir Path tempDir) throws IOException {
        writeScenarios(tempDir);
        ChoiceProviderRegistry providerRegistry = new ChoiceProviderRegistry();
        providerRegistry.register("items", new ChoiceProvider() {
            @Override
            public List<ChoiceOption> getOptions(
                    online.digitilius.loom.engine.choice.ChoiceProviderContext context) {
                int size = context.pageSize() == 0 ? 40 : context.pageSize();
                int from = context.page() * size;
                return IntStream.range(from, Math.min(from + size, 40))
                        .mapToObj(i -> new ChoiceOption("v" + i, null, "Item " + i))
                        .toList();
            }

            @Override
            public long count(online.digitilius.loom.engine.choice.ChoiceProviderContext context) {
                return 40L;
            }
        });
        providerRegistry.freeze();

        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, tempDir);

        InMemoryScenarioStore store = new InMemoryScenarioStore();
        ScenarioStack stack = new ScenarioStack();
        stack.putGlobal("list.pageSize", 2);
        stack.push(new ScenarioInstance("paged-list", "main", new HashMap<>(), null));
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

        EngineResult.Render first = assertInstanceOf(
                EngineResult.Render.class, engine.dispatch(new InputEvent.SystemEvent.Render()));
        assertEquals(List.of("v0", "v1"),
                first.model().input().options().stream().map(ChoiceOption::value).toList());

        engine.dispatch(new InputEvent.ChoiceInput("item.id", ChoicePagination.PAGE_NEXT));
        EngineResult.Render second = assertInstanceOf(
                EngineResult.Render.class, engine.dispatch(new InputEvent.SystemEvent.Render()));
        assertEquals(List.of("v2", "v3"),
                second.model().input().options().stream().map(ChoiceOption::value).toList());
    }

    private static ChoiceProvider itemsProvider() {
        return context -> IntStream.range(0, 3)
                .mapToObj(i -> new ChoiceOption("v" + i, null, "Item " + i))
                .toList();
    }

    private static void writeScenarios(Path tempDir) throws IOException {
        Files.writeString(tempDir.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body: []
                """);
        Files.writeString(tempDir.resolve("scenario-paged-list.yaml"), """
                id: paged-list
                start: main
                steps:
                  main:
                    next: done
                    body: []
                    input:
                      type: choice
                      target: item.id
                      source: items
                      pagination:
                        page: items.page
                        first: nav.first_page
                        prev: nav.prev_page
                        next: nav.next_page
                        last: nav.last_page
                  done:
                    body: []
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
