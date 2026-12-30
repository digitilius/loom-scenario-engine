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
import online.digitilius.loom.engine.choice.ChoiceProviderRegistry;
import online.digitilius.loom.engine.choice.DefaultChoiceOptionsResolver;
import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.controller.ScenarioControllerDispatcher;
import online.digitilius.loom.engine.input.InputParserRegistry;
import online.digitilius.loom.engine.model.ChoiceOption;
import online.digitilius.loom.engine.model.InteractionMode;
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
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Spec §14.2: interaction mode, prefill, skip, and pagination read
 * {@code step} → {@code scenario} → {@code session}. The first scope that
 * contains the key wins, including a blank.
 */
class FirstContainsReadTest {

    @Test
    void blankStepTargetKeepsInputModeEvenWhenScenarioIsFilled(@TempDir Path tempDir) throws Exception {
        writeTextInput(tempDir, false);
        ScenarioStack stack = frame(
                Map.of("task.title", "from-scenario"),
                Map.of("task.title", ""));

        EngineResult.Render render = render(tempDir, stack, Map.of(), frozenProviders());

        assertEquals(InteractionMode.INPUT, render.model().interactionMode());
        assertNull(render.model().input().initialValue());
    }

    @Test
    void filledScenarioTargetSelectsCommandModeWhenStepDoesNotContainIt(@TempDir Path tempDir) throws Exception {
        writeTextInput(tempDir, false);
        ScenarioStack stack = frame(Map.of("task.title", "from-scenario"), Map.of());

        EngineResult.Render render = render(tempDir, stack, Map.of(), frozenProviders());

        assertEquals(InteractionMode.COMMAND, render.model().interactionMode());
        assertEquals("from-scenario", render.model().input().initialValue());
    }

    @Test
    void filledSessionTargetSelectsCommandModeWhenFrameDoesNotContainIt(@TempDir Path tempDir) throws Exception {
        writeTextInput(tempDir, false);
        ScenarioStack stack = frame(Map.of(), Map.of());
        stack.putSession("task.title", "from-session");

        EngineResult.Render render = render(tempDir, stack, Map.of(), frozenProviders());

        assertEquals(InteractionMode.COMMAND, render.model().interactionMode());
        assertEquals("from-session", render.model().input().initialValue());
    }

    @Test
    void prefillReadsTheStepValueOverScenarioAndSession(@TempDir Path tempDir) throws Exception {
        writeTextInput(tempDir, true);
        ScenarioStack stack = frame(
                Map.of("task.title", "from-scenario"),
                Map.of("task.title", "from-step"));
        stack.putSession("task.title", "from-session");

        EngineResult.Render render = render(tempDir, stack, Map.of("edit", new KeepCommit()), frozenProviders());

        assertEquals(InteractionMode.INPUT, render.model().interactionMode());
        assertEquals("from-step", render.model().input().initialValue());
    }

    @Test
    void blankStepTargetDoesNotSkipEvenWhenScenarioIsFilled(@TempDir Path tempDir) throws Exception {
        writeHome(tempDir);
        Files.writeString(tempDir.resolve("scenario-edit.yaml"), """
                id: edit
                start: title
                steps:
                  title:
                    body: []
                    next: done
                    input:
                      type: text
                      target: task.title
                  done:
                    body: []
                """);
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance(
                "edit",
                "title",
                new HashMap<>(Map.of("task.title", "from-scenario")),
                new HashMap<>(Map.of("task.title", "")),
                null,
                false));

        InMemoryScenarioStore store = new InMemoryScenarioStore();
        store.save("user-1", stack);
        ScenarioEngine engine = engine(tempDir, store, Map.of(), frozenProviders());
        EngineResult.Render render = assertInstanceOf(
                EngineResult.Render.class, engine.dispatch(new InputEvent.SystemEvent.Render()));

        assertEquals("title", store.find("user-1").orElseThrow().top().stepId());
        assertEquals(InteractionMode.INPUT, render.model().interactionMode());
    }

    @Test
    void paginationReadsTheStepPageOverScenarioAndSession(@TempDir Path tempDir) throws Exception {
        writeHome(tempDir);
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
        ScenarioStack stack = new ScenarioStack();
        stack.putSession("items.page", 2);
        stack.putSession("list.pageSize", 2);
        stack.push(new ScenarioInstance(
                "paged-list",
                "main",
                new HashMap<>(Map.of("items.page", 0)),
                new HashMap<>(Map.of("items.page", 1)),
                null,
                false));
        stack.top().markEnterExecuted();

        ChoiceProviderRegistry providers = new ChoiceProviderRegistry();
        providers.register("items", context -> IntStream.range(0, 6)
                .mapToObj(i -> new ChoiceOption("v" + i, null, "Item " + i))
                .toList());
        providers.freeze();

        EngineResult.Render render = render(tempDir, stack, Map.of(), providers);

        assertEquals(List.of("v2", "v3"),
                render.model().input().options().stream().map(ChoiceOption::value).toList());
    }

    private static void writeTextInput(Path tempDir, boolean commit) throws Exception {
        writeHome(tempDir);
        String commitLine = commit ? "      commit: keep\n" : "";
        Files.writeString(tempDir.resolve("scenario-edit.yaml"), """
                id: edit
                start: title
                steps:
                  title:
                    body: []
                    input:
                      type: text
                      target: task.title
                """ + commitLine);
    }

    private static ScenarioStack frame(Map<String, Object> scenario, Map<String, Object> step) {
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance(
                "edit",
                "title",
                new HashMap<>(scenario),
                new HashMap<>(step),
                null,
                false));
        stack.top().markEnterExecuted();
        return stack;
    }

    private static EngineResult.Render render(
            Path tempDir,
            ScenarioStack stack,
            Map<String, Object> controllers,
            ChoiceProviderRegistry providers
    ) throws Exception {
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        store.save("user-1", stack);
        ScenarioEngine engine = engine(tempDir, store, controllers, providers);
        return assertInstanceOf(EngineResult.Render.class, engine.dispatch(new InputEvent.SystemEvent.Render()));
    }

    private static ScenarioEngine engine(
            Path tempDir,
            InMemoryScenarioStore store,
            Map<String, Object> controllers,
            ChoiceProviderRegistry providers
    ) throws Exception {
        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, tempDir);
        registry.freeze();
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        if (controllers != null && !controllers.isEmpty()) {
            ScenarioHandlerIndexBuilder.build(handlers, controllers);
        }
        handlers.freeze();
        Clock clock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);
        return new ScenarioEngine(
                registry,
                store,
                new ScenarioTransitionAlgorithm(
                        registry,
                        new NavigationExecutor(),
                        ScenarioControllerDispatcher.forTesting(handlers)),
                stubAdapter("user-1"),
                new DefaultChoiceOptionsResolver(providers),
                InputParserRegistry.createDefault(clock),
                InputValidatorRegistry.createDefault(clock));
    }

    private static ChoiceProviderRegistry frozenProviders() {
        ChoiceProviderRegistry providers = new ChoiceProviderRegistry();
        providers.freeze();
        return providers;
    }

    private static void writeHome(Path tempDir) throws Exception {
        Files.writeString(tempDir.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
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

    public static final class KeepCommit {
        @online.digitilius.loom.engine.annotation.Action("keep")
        public ControllerResult keep(String value) {
            return ControllerResult.stay();
        }
    }
}
