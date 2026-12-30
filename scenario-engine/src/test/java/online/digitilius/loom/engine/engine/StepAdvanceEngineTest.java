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

import online.digitilius.loom.engine.controller.ControllerContext;
import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.controller.ScenarioControllerDispatcher;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import online.digitilius.loom.engine.parse.ScenarioDirectoryLoader;
import online.digitilius.loom.engine.parse.ScenarioParseException;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerMethod;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StepAdvanceEngineTest {

    @Test
    void commitInvokeThenNext(@TempDir Path tempDir) throws Exception {
        writeHome(tempDir);
        Files.writeString(tempDir.resolve("scenario-edit.yaml"), """
                id: edit
                start: title
                steps:
                  title:
                    body: []
                    next: menu
                    input:
                      type: text
                      target: task.titleDraft
                      commit: apply-title
                  menu:
                    body: []
                """);
        ScenarioRegistry registry = load(tempDir);
        ApplyStub stub = new ApplyStub();
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        handlers.registerAction(
                "edit",
                "apply-title",
                new ScenarioHandlerMethod(stub, ApplyStub.class.getMethod("apply", String.class)));
        handlers.freeze();

        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("edit", "title", new HashMap<>(Map.of("task.titleDraft", "prefill")), null));
        stack.top().markEnterExecuted();

        transition(registry, handlers).advanceAfterInput(stack, null, "Hello");

        assertEquals(1, stub.calls);
        assertEquals("prefill", stack.top().context().get("task.titleDraft"));
        assertEquals("saved:Hello", stack.globalContext().get("task.title"));
        assertEquals("menu", stack.top().stepId());
    }

    @Test
    void commitFailStaysWithoutNext(@TempDir Path tempDir) throws Exception {
        writeHome(tempDir);
        Files.writeString(tempDir.resolve("scenario-edit.yaml"), """
                id: edit
                start: title
                steps:
                  title:
                    body: []
                    next: menu
                    input:
                      type: text
                      target: task.titleDraft
                      commit: apply-title
                  menu:
                    body: []
                """);
        ScenarioRegistry registry = load(tempDir);
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        handlers.registerAction(
                "edit",
                "apply-title",
                new ScenarioHandlerMethod(
                        new FailStub(),
                        FailStub.class.getMethod("apply", String.class)));
        handlers.freeze();

        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("edit", "title", new HashMap<>(Map.of("task.titleDraft", "keep")), null));
        stack.top().markEnterExecuted();

        FrameFeedback feedback = transition(registry, handlers).advanceAfterInput(stack, null, "typed");

        assertEquals("title", stack.top().stepId());
        assertEquals("keep", stack.top().context().get("task.titleDraft"));
        assertEquals("nope", feedback.toast().message().text());
        assertFalse(stack.sessionContext().containsKey("error.message"));
    }

    private static ScenarioTransitionAlgorithm transition(
            ScenarioRegistry registry,
            ScenarioHandlerRegistry handlers
    ) {
        return ScenarioTransitionAlgorithmFactory.forTesting(
                registry,
                ScenarioControllerDispatcher.forTesting(handlers));
    }

    private static ScenarioHandlerRegistry frozenHandlers() {
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        handlers.freeze();
        return handlers;
    }

    private static ScenarioRegistry load(Path tempDir) throws Exception {
        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, tempDir);
        registry.freeze();
        return registry;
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

    public static final class ApplyStub {
        private int calls;

        public ControllerResult apply(String value) {
            calls++;
            return ControllerResult.stay()
                    .setSession(Map.of("task.title", "saved:" + value));
        }
    }

    public static final class FailStub {
        public ControllerResult apply(String value) {
            return ControllerResult.fail("nope");
        }
    }
}
