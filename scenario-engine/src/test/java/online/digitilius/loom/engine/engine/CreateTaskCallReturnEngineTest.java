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

import online.digitilius.loom.engine.annotation.OnReturn;
import online.digitilius.loom.engine.annotation.OnStepEnter;
import online.digitilius.loom.engine.bootstrap.ScenarioHandlerIndexBuilder;
import online.digitilius.loom.engine.controller.ControllerContext;
import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.controller.ReturnContext;
import online.digitilius.loom.engine.controller.ReturnOutcome;
import online.digitilius.loom.engine.controller.ScenarioControllerDispatcher;
import online.digitilius.loom.engine.input.InputParserRegistry;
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

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CreateTaskCallReturnEngineTest {

    @Test
    void backFromPointsSelectReturnsToTitleAndKeepsDraft(@TempDir Path tempDir) throws Exception {
        Files.writeString(tempDir.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body: []
                """);
        Files.writeString(tempDir.resolve("scenario-create-task.yaml"), """
                id: create-task
                start: prepare
                steps:
                  prepare:
                    body: []
                  title:
                    body: []
                  points:
                    next: due-date
                    call:
                      type: scenario
                      id: points-select
                    body: []
                  due-date:
                    body: []
                """);
        Files.writeString(tempDir.resolve("scenario-points-select.yaml"), """
                id: points-select
                start: select
                steps:
                  select:
                    body: []
                """);
        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, tempDir);
        WizardController wizard = new WizardController();
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        ScenarioHandlerIndexBuilder.build(handlers, Map.of("create-task", wizard));
        handlers.freeze();
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance(
                "create-task",
                "points",
                new HashMap<>(Map.of("task.title", "Milk")),
                null));
        stack.top().markEnterExecuted();
        stack.push(new ScenarioInstance("points-select", "select", Map.of(), "points"));
        store.save("user-1", stack);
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

        engine.dispatch(new InputEvent.CallbackInput(new ExitAction()));
        ScenarioStack after = store.find("user-1").orElseThrow();
        assertEquals("create-task", after.top().scenarioId());
        assertEquals("title", after.top().stepId());
        assertEquals("Milk", after.top().scenarioContext().get("task.title"));
        assertEquals(0, wizard.prepareClears.get());
    }

    public static final class WizardController {
        final AtomicInteger prepareClears = new AtomicInteger();

        @OnStepEnter("prepare")
        public ControllerResult onPrepare(ControllerContext context) {
            prepareClears.incrementAndGet();
            return context.stay().set("task.title", "");
        }

        @OnReturn(step = "points", from = "points-select")
        public ControllerResult onPointsReturn(ReturnContext context) {
            if (context.outcome() == ReturnOutcome.EXITED) {
                return context.gotoStep("title");
            }
            return null;
        }
    }
}
