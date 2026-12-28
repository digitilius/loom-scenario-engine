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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DismissInboundEngineTest {

    @Test
    void emitsDismissInboundWhenTextInputHasInboundRef(@TempDir Path tempDir) throws IOException {
        ScenarioEngine engine = engineOnTextStep(tempDir);

        EngineResult result = engine.dispatch(new InputEvent.TextInput("hello", "ref-1"));

        EngineResult.Render render = assertInstanceOf(EngineResult.Render.class, result);
        assertEquals(1, render.effects().size());
        HostEffect.DismissInbound dismiss = assertInstanceOf(HostEffect.DismissInbound.class, render.effects().get(0));
        assertEquals("ref-1", dismiss.ref());
    }

    @Test
    void noDismissInboundWhenTextInputHasNoInboundRef(@TempDir Path tempDir) throws IOException {
        ScenarioEngine engine = engineOnTextStep(tempDir);

        EngineResult result = engine.dispatch(new InputEvent.TextInput("hello"));

        EngineResult.Render render = assertInstanceOf(EngineResult.Render.class, result);
        assertTrue(render.effects().isEmpty());
    }

    @Test
    void emitsDismissInboundForWhitespaceTextWhenInboundRefPresent(@TempDir Path tempDir) throws IOException {
        ScenarioEngine engine = engineOnTextStep(tempDir);

        EngineResult result = engine.dispatch(new InputEvent.TextInput("   ", "ref-2"));

        EngineResult.Render render = assertInstanceOf(EngineResult.Render.class, result);
        assertEquals(1, render.effects().size());
        HostEffect.DismissInbound dismiss = assertInstanceOf(HostEffect.DismissInbound.class, render.effects().get(0));
        assertEquals("ref-2", dismiss.ref());
    }

    private static ScenarioEngine engineOnTextStep(Path tempDir) throws IOException {
        writeScenarios(tempDir);

        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, tempDir);

        InMemoryScenarioStore store = new InMemoryScenarioStore();
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("text-input", "main", new HashMap<>(), null));
        store.save("user-1", stack);

        ChoiceProviderRegistry providerRegistry = new ChoiceProviderRegistry();
        providerRegistry.freeze();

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
                InputValidatorRegistry.createDefault(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)));
    }

    private static void writeScenarios(Path tempDir) throws IOException {
        Files.writeString(tempDir.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body: []
                """);
        Files.writeString(tempDir.resolve("scenario-text-input.yaml"), """
                id: text-input
                start: main
                steps:
                  main:
                    next: done
                    body: []
                    input:
                      type: text
                      target: field.value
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
