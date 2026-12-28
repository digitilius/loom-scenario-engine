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

import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.controller.ScenarioControllerDispatcher;
import online.digitilius.loom.engine.input.InputParserRegistry;
import online.digitilius.loom.engine.model.RenderTextBlock;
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
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HeaderInheritParentContextTest {

    @Test
    void inheritedHeaderReadsAncestorWithoutCopyingVisibility(@TempDir Path tempDir) throws Exception {
        Files.writeString(tempDir.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body: []
                """);
        Files.writeString(tempDir.resolve("scenario-parent.yaml"), """
                id: parent
                start: list
                header:
                  - row:
                      - field:
                          source: task.title
                          showLabel: false
                steps:
                  list:
                    body: []
                """);
        Files.writeString(tempDir.resolve("scenario-child.yaml"), """
                id: child
                start: start
                header:
                  - row:
                      - message: Child header
                steps:
                  start:
                    body: []
                """);
        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, tempDir);
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("parent", "list", new HashMap<>(Map.of("task.title", "Milk")), null));
        stack.top().putStep("__ui.visible.secret", true);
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
                null,
                InputParserRegistry.createDefault(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)),
                InputValidatorRegistry.createDefault(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)));

        engine.dispatch(new InputEvent.CallbackInput(
                new online.digitilius.loom.engine.model.action.CallScenarioAction("child", true)));
        EngineResult result = engine.dispatch(new InputEvent.SystemEvent.Render());
        ScenarioStack after = store.find("user-1").orElseThrow();
        assertFalse(after.top().scenarioContext().containsKey("task.title"));
        assertFalse(after.top().stepContext().containsKey("__ui.visible.secret"));
        assertTrue(result instanceof EngineResult.Render);
        EngineResult.Render render = (EngineResult.Render) result;
        boolean titleFromParent = render.model().fields().stream()
                .anyMatch(field -> "Milk".equals(field.value()));
        String text = render.model().textBlocks().stream()
                .map(block -> block instanceof RenderTextBlock.Plain plain ? plain.text() : "")
                .reduce("", (a, b) -> a + "\n" + b);
        assertTrue(titleFromParent, text);
        assertTrue(text.contains("Child header"), text);
    }

    @Test
    void threeFramesInheritedHeaderWalksRootToTop(@TempDir Path tempDir) throws Exception {
        Files.writeString(tempDir.resolve("scenario-home.yaml"), """
                id: home
                start: main
                header:
                  - row:
                      - message: Home root
                steps:
                  main:
                    body: []
                """);
        Files.writeString(tempDir.resolve("scenario-parent.yaml"), """
                id: parent
                start: list
                header:
                  - row:
                      - field:
                          source: task.title
                          showLabel: false
                steps:
                  list:
                    body: []
                """);
        Files.writeString(tempDir.resolve("scenario-child.yaml"), """
                id: child
                start: start
                header:
                  - row:
                      - message: Child header
                steps:
                  start:
                    body: []
                """);
        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, tempDir);
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("home", "main", Map.of(), null));
        stack.push(new ScenarioInstance("parent", "list", new HashMap<>(Map.of("task.title", "Milk")), "main", true));
        stack.push(new ScenarioInstance("child", "start", Map.of(), "list", true));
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
                null,
                InputParserRegistry.createDefault(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)),
                InputValidatorRegistry.createDefault(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)));

        EngineResult result = engine.dispatch(new InputEvent.SystemEvent.Render());
        assertTrue(result instanceof EngineResult.Render);
        EngineResult.Render render = (EngineResult.Render) result;
        boolean titleFromParent = render.model().fields().stream()
                .anyMatch(field -> "Milk".equals(field.value()));
        String text = render.model().textBlocks().stream()
                .map(block -> block instanceof RenderTextBlock.Plain plain ? plain.text() : "")
                .reduce("", (a, b) -> a + "\n" + b);
        assertTrue(titleFromParent, text);
        assertTrue(text.contains("Home root"), text);
        assertTrue(text.contains("Child header"), text);
    }
}
