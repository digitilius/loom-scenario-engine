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
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SuppressWarnings("deprecation")
class CallWithLocalWarnsTest {

    @Test
    void callWithLocalSeedsChildAndWarns(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = Stage2Support.load(tempDir, Map.of(
                "scenario-parent.yaml", """
                        id: parent-warn-once
                        start: list
                        steps:
                          list:
                            body: []
                        """,
                "scenario-child.yaml", """
                        id: child-warn-once
                        start: start
                        steps:
                          start:
                            body: []
                        """));
        Logger logger = Logger.getLogger(ScenarioTransitionAlgorithm.class.getName());
        List<String> messages = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                messages.add(record.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        logger.addHandler(handler);
        logger.setLevel(Level.WARNING);
        try {
            for (int i = 0; i < 2; i++) {
                ScenarioStack stack = new ScenarioStack();
                stack.push(new ScenarioInstance("parent-warn-once", "list", Map.of(), null));
                Stage2Support.algorithm(registry, Map.of()).apply(
                        stack,
                        ControllerResult.call("child-warn-once").withLocal("task.title", "Milk"),
                        null);
                assertEquals("child-warn-once", stack.top().scenarioId());
                assertEquals("Milk", stack.top().scenarioContext().get("task.title"));
            }
        } finally {
            logger.removeHandler(handler);
        }
        assertEquals(1, messages.stream().filter(message -> message.contains("call().with")).count());
    }
}
