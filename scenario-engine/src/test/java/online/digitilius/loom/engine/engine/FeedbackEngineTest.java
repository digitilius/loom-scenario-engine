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

import online.digitilius.loom.engine.annotation.Action;
import online.digitilius.loom.engine.annotation.OnReturn;
import online.digitilius.loom.engine.bootstrap.ScenarioHandlerIndexBuilder;
import online.digitilius.loom.engine.choice.ChoiceProviderRegistry;
import online.digitilius.loom.engine.choice.DefaultChoiceOptionsResolver;
import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.controller.ReturnContext;
import online.digitilius.loom.engine.controller.ScenarioControllerDispatcher;
import online.digitilius.loom.engine.input.InputParserRegistry;
import online.digitilius.loom.engine.model.InteractionMode;
import online.digitilius.loom.engine.model.RenderTextBlock;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import online.digitilius.loom.engine.model.Toast;
import online.digitilius.loom.engine.model.action.ExitAction;
import online.digitilius.loom.engine.model.dsl.ResolvableText;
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
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Commit and YAML-exit feedback has to survive {@link ScenarioEngine}, which is what paints it.
 */
class FeedbackEngineTest {

    @Test
    void textCommitToastReachesTheRender(@TempDir Path tempDir) throws Exception {
        Files.writeString(tempDir.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body: []
                """);
        Files.writeString(tempDir.resolve("scenario-edit.yaml"), """
                id: edit
                start: title
                steps:
                  title:
                    body:
                      - row:
                          - text: "title"
                    next: menu
                    input:
                      type: text
                      target: task.titleDraft
                      commit: apply-title
                  menu:
                    body:
                      - row:
                          - text: "menu"
                """);
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("edit", "title", new HashMap<>(), null));
        ScenarioEngine engine = engine(tempDir, stack, Map.of("edit", new SaveTitle()));

        EngineResult result = engine.dispatch(new InputEvent.TextInput("Hello"));

        EngineResult.Render render = assertInstanceOf(EngineResult.Render.class, result);
        assertEquals(InteractionMode.COMMAND, render.model().interactionMode());
        assertTrue(render.model().textBlocks().stream().anyMatch(block ->
                block instanceof RenderTextBlock.Plain plain && "menu".equals(plain.text())));
        assertEquals(1, render.effects().size());
        HostEffect.BubbleToast toast = assertInstanceOf(HostEffect.BubbleToast.class, render.effects().get(0));
        assertEquals("Saved", toast.text());
    }

    @Test
    void yamlExitToastReachesTheRender(@TempDir Path tempDir) throws Exception {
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
                steps:
                  list:
                    body:
                      - row:
                          - text: "parent-list"
                """);
        Files.writeString(tempDir.resolve("scenario-child.yaml"), """
                id: task-details
                start: start
                steps:
                  start:
                    body:
                      - row:
                          - text: "child-start"
                """);
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("parent", "list", new HashMap<>(), null));
        stack.push(new ScenarioInstance("task-details", "start", new HashMap<>(), "list"));
        ScenarioEngine engine = engine(tempDir, stack, Map.of("parent", new ParentReturn()));

        EngineResult result = engine.dispatch(new InputEvent.CallbackInput(new ExitAction()));

        EngineResult.Render render = assertInstanceOf(EngineResult.Render.class, result);
        assertTrue(render.model().textBlocks().stream().anyMatch(block ->
                block instanceof RenderTextBlock.Plain plain && "parent-list".equals(plain.text())));
        assertEquals(1, render.effects().size());
        HostEffect.BubbleToast toast = assertInstanceOf(HostEffect.BubbleToast.class, render.effects().get(0));
        assertEquals("Returned", toast.text());
    }

    private static ScenarioEngine engine(Path tempDir, ScenarioStack stack, Map<String, Object> controllers)
            throws Exception {
        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, tempDir);
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        store.save("user-1", stack);
        ChoiceProviderRegistry providers = new ChoiceProviderRegistry();
        providers.freeze();
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        ScenarioHandlerIndexBuilder.build(handlers, controllers);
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

    private static Toast bubble(String text) {
        return new Toast(
                Toast.Type.SUCCESS,
                ResolvableText.literal(text),
                Toast.Channel.BUBBLE,
                Duration.ofSeconds(3),
                false);
    }

    public static final class SaveTitle {
        @Action("apply-title")
        public ControllerResult apply(String value) {
            return ControllerResult.stay().withToast(bubble("Saved"));
        }
    }

    public static final class ParentReturn {
        @OnReturn
        public ControllerResult back(ReturnContext context) {
            return context.stay().withToast(bubble("Returned"));
        }
    }
}
