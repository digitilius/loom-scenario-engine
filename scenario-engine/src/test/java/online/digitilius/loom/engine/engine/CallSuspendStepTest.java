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

import online.digitilius.loom.engine.annotation.OnStepExit;
import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CallSuspendStepTest {

    @Test
    void onStepExitIsNotInvokedOnCall(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = Stage2Support.load(tempDir, Map.of(
                "scenario-parent.yaml", """
                        id: parent
                        start: list
                        steps:
                          list:
                            body: []
                        """,
                "scenario-child.yaml", """
                        id: child
                        start: start
                        steps:
                          start:
                            body: []
                        """));
        ExitCounter counter = new ExitCounter();
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("parent", "list", Map.of(), null));

        Stage2Support.algorithm(registry, counter, "parent")
                .apply(stack, ControllerResult.call("child"), null);

        assertEquals("child", stack.top().scenarioId());
        assertEquals(0, counter.exits.get());
    }

    public static final class ExitCounter {
        final AtomicInteger exits = new AtomicInteger();

        @OnStepExit("list")
        public ControllerResult onExit() {
            exits.incrementAndGet();
            return ControllerResult.stay();
        }
    }
}
