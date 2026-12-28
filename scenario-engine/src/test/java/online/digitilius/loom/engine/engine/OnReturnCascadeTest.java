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
import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.controller.ReturnContext;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OnReturnCascadeTest {

    @Test
    void grandparentOnReturnSeesParentAsFrom(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = Stage2Support.load(tempDir, Map.of(
                "scenario-grand.yaml", """
                        id: grand
                        start: list
                        steps:
                          list:
                            body: []
                        """,
                "scenario-parent.yaml", """
                        id: parent
                        start: create
                        steps:
                          create:
                            call:
                              type: scenario
                              id: child
                            body: []
                        """,
                "scenario-child.yaml", """
                        id: child
                        start: start
                        steps:
                          start:
                            body: []
                        """));
        GrandReturn grand = new GrandReturn();
        ScenarioTransitionAlgorithm algorithm = Stage2Support.algorithm(registry, Map.of("grand", grand));
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("grand", "list", Map.of(), null));
        stack.push(new ScenarioInstance("parent", "create", Map.of(), "list"));
        stack.push(new ScenarioInstance("child", "start", Map.of(), "create"));

        algorithm.apply(stack, ControllerResult.complete(Map.of("done", true)), null);

        assertEquals("grand", stack.top().scenarioId());
        assertEquals("parent", grand.from.get());
        assertEquals(true, grand.data.get().get("done"));
    }

    public static final class GrandReturn {
        final AtomicReference<String> from = new AtomicReference<>();
        final AtomicReference<Map<String, Object>> data = new AtomicReference<>();

        @OnReturn(from = "parent")
        public ControllerResult onReturn(ReturnContext ctx) {
            from.set(ctx.from());
            data.set(ctx.data());
            return ctx.stay();
        }
    }
}
