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

package online.digitilius.loom.engine.store;

import online.digitilius.loom.engine.context.ContextCodec;
import online.digitilius.loom.engine.context.ContextCodecTest;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SuppressWarnings("deprecation")
class FileScenarioStoreTest {

    @Test
    void persistsFullStackSnapshot(@TempDir Path tempDir) {
        Path file = tempDir.resolve("state.json");
        FileScenarioStore store = new FileScenarioStore(file);

        ScenarioStack stack = new ScenarioStack();
        stack.putGlobal("space.id", "space-1");
        stack.push(new ScenarioInstance("home", "main", Map.of("home.key", "x"), null));
        stack.push(new ScenarioInstance("create-task", "title", new HashMap<>(Map.of("task.title", "Buy milk")), "main"));
        store.save("user-1", stack);

        ScenarioStack restored = store.find("user-1").orElseThrow();
        assertEquals(2, restored.size());
        assertEquals("space-1", restored.globalContext().get("space.id"));
        assertEquals("create-task", restored.top().scenarioId());
        assertEquals("title", restored.top().stepId());
        assertEquals("main", restored.top().callStepId());
        assertEquals("Buy milk", restored.top().context().get("task.title"));

        store.delete("user-1");
        assertTrue(store.find("user-1").isEmpty());
    }

    @Test
    void persistsHeaderInheritOfNestedFrame(@TempDir Path tempDir) {
        Path file = tempDir.resolve("state.json");
        FileScenarioStore store = new FileScenarioStore(file);

        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("home", "main", Map.of(), null));
        stack.push(new ScenarioInstance("create-task", "title", Map.of(), "main", true));
        store.save("user-header", stack);

        ScenarioStack restored = store.find("user-header").orElseThrow();
        assertTrue(restored.top().headerInherit());
        assertFalse(restored.parentOrNull().headerInherit());
    }

    @Test
    void persistsAnEnterGuardThatPointsAtAnEarlierStep(@TempDir Path tempDir) {
        Path file = tempDir.resolve("state.json");
        FileScenarioStore store = new FileScenarioStore(file);

        ScenarioStack stack = new ScenarioStack();
        ScenarioInstance frame = new ScenarioInstance("create-task", "title", Map.of(), null);
        stack.push(frame);
        frame.markEnterExecuted();
        frame.setStepId("confirm");
        store.save("user-guard", stack);

        ScenarioStack restored = store.find("user-guard").orElseThrow();
        assertEquals("confirm", restored.top().stepId());
        assertEquals("title", restored.top().enterExecutedForStepId());
    }

    @Test
    void readsStateWrittenWithoutHeaderInherit(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("state.json");
        Files.writeString(file, """
                {
                  "user-legacy" : {
                    "globalContext" : { },
                    "frames" : [ {
                      "scenarioId" : "create-task",
                      "stepId" : "title",
                      "context" : { },
                      "callStepId" : "main",
                      "enterExecutedForStepId" : null
                    } ]
                  }
                }
                """);

        ScenarioStack restored = new FileScenarioStore(file).find("user-legacy").orElseThrow();

        assertEquals("create-task", restored.top().scenarioId());
        assertFalse(restored.top().headerInherit());
    }

    @Test
    void persistsBooleanContextValues(@TempDir Path tempDir) {
        Path file = tempDir.resolve("state.json");
        FileScenarioStore store = new FileScenarioStore(file);

        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance(
                "test-boolean",
                "done",
                new HashMap<>(Map.of("task.requiresApproval", Boolean.FALSE)),
                null));
        store.save("user-bool", stack);

        ScenarioStack restored = store.find("user-bool").orElseThrow();
        Object value = restored.top().context().get("task.requiresApproval");
        assertTrue(value instanceof Boolean);
        assertEquals(Boolean.FALSE, value);
    }

    @Test
    void persistsVisibilityOverrideBooleans(@TempDir Path tempDir) {
        Path file = tempDir.resolve("state.json");
        FileScenarioStore store = new FileScenarioStore(file);

        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance(
                "view",
                "main",
                new HashMap<>(Map.of("__ui.visible.details", Boolean.TRUE)),
                null));
        store.save("user-vis", stack);

        ScenarioStack restored = store.find("user-vis").orElseThrow();
        Object value = restored.top().context().get("__ui.visible.details");
        assertTrue(value instanceof Boolean);
        assertEquals(Boolean.TRUE, value);
    }

    @Test
    void persistsLocalDateWithTypeTag(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("state.json");
        FileScenarioStore store = new FileScenarioStore(file);

        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance(
                "edit",
                "due",
                new HashMap<>(Map.of("task.due", LocalDate.of(2026, 10, 20))),
                null));
        store.save("user-date", stack);

        String json = Files.readString(file);
        assertTrue(json.contains("\"formatVersion\" : 2"));
        assertTrue(json.contains("\"t\" : \"date\""));

        ScenarioStack restored = new FileScenarioStore(file).find("user-date").orElseThrow();
        Object value = restored.top().context().get("task.due");
        assertEquals(LocalDate.of(2026, 10, 20), value);
    }

    @Test
    void readsFormatVersion1ContextAsScenario(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("state.json");
        Files.writeString(file, """
                {
                  "user-v1" : {
                    "globalContext" : {
                      "session.user" : "u-1"
                    },
                    "frames" : [ {
                      "scenarioId" : "home",
                      "stepId" : "main",
                      "context" : {
                        "task.title" : "Milk"
                      },
                      "callStepId" : null,
                      "enterExecutedForStepId" : null
                    } ]
                  }
                }
                """);

        ScenarioStack restored = new FileScenarioStore(file).find("user-v1").orElseThrow();
        assertEquals("u-1", restored.sessionContext().get("session.user"));
        assertEquals("Milk", restored.top().scenarioContext().get("task.title"));
        assertTrue(restored.top().stepContext().isEmpty());
    }

    @Test
    void persistsStepMapListAndNull(@TempDir Path tempDir) {
        Path file = tempDir.resolve("state.json");
        FileScenarioStore store = new FileScenarioStore(file);
        ScenarioStack stack = new ScenarioStack();
        ScenarioInstance frame = new ScenarioInstance("demo", "main", Map.of(), null);
        frame.putStep("items", List.of("a", "b"));
        frame.putStep("meta", Map.of("k", "v"));
        frame.putStep("empty", null);
        stack.push(frame);
        store.save("user-step", stack);

        ScenarioStack restored = store.find("user-step").orElseThrow();
        assertEquals(List.of("a", "b"), restored.top().stepContext().get("items"));
        assertEquals(Map.of("k", "v"), restored.top().stepContext().get("meta"));
        assertTrue(restored.top().stepContext().containsKey("empty"));
        assertEquals(null, restored.top().stepContext().get("empty"));
    }

    @Test
    void migratesV1PageKeysToTopStep(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("state.json");
        Files.writeString(file, """
                {
                  "user-v1" : {
                    "globalContext" : {
                      "items.page" : 2,
                      "items.page.current" : 2,
                      "items.page.total" : 9,
                      "session.user" : "u-1"
                    },
                    "frames" : [ {
                      "scenarioId" : "home",
                      "stepId" : "main",
                      "context" : { },
                      "callStepId" : null,
                      "enterExecutedForStepId" : null
                    } ]
                  }
                }
                """);

        ScenarioStack restored = new FileScenarioStore(file).find("user-v1").orElseThrow();
        assertEquals(2, restored.top().stepContext().get("items.page"));
        assertFalse(restored.sessionContext().containsKey("items.page"));
        assertFalse(restored.sessionContext().containsKey("items.page.current"));
        assertFalse(restored.sessionContext().containsKey("items.page.total"));
        assertEquals("u-1", restored.sessionContext().get("session.user"));
    }

    @Test
    void migratesV1PageKeysToTopNotRoot(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("state.json");
        Files.writeString(file, """
                {
                  "user-v1" : {
                    "globalContext" : {
                      "items.page" : 4
                    },
                    "frames" : [ {
                      "scenarioId" : "child",
                      "stepId" : "start",
                      "context" : { },
                      "callStepId" : "list",
                      "enterExecutedForStepId" : null
                    }, {
                      "scenarioId" : "home",
                      "stepId" : "main",
                      "context" : { },
                      "callStepId" : null,
                      "enterExecutedForStepId" : null
                    } ]
                  }
                }
                """);

        ScenarioStack restored = new FileScenarioStore(file).find("user-v1").orElseThrow();
        assertEquals("child", restored.top().scenarioId());
        assertEquals(4, restored.top().stepContext().get("items.page"));
        ScenarioInstance root = restored.snapshot().frames().get(restored.snapshot().frames().size() - 1);
        assertEquals("home", root.scenarioId());
        assertFalse(root.stepContext().containsKey("items.page"));
        assertFalse(restored.sessionContext().containsKey("items.page"));
    }

    @Test
    void rejectsFormatVersionAboveTwo(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("state.json");
        Files.writeString(file, """
                {
                  "user-v3" : {
                    "formatVersion" : 3,
                    "session" : { },
                    "frames" : [ {
                      "scenarioId" : "home",
                      "stepId" : "main",
                      "step" : { },
                      "scenario" : { }
                    } ]
                  }
                }
                """);
        assertThrows(
                online.digitilius.loom.engine.engine.ScenarioRuntimeException.class,
                () -> new FileScenarioStore(file).find("user-v3"));
    }

    @Test
    void persistsSetAndFloat(@TempDir Path tempDir) {
        Path file = tempDir.resolve("state.json");
        FileScenarioStore store = new FileScenarioStore(file);
        ScenarioStack stack = new ScenarioStack();
        ScenarioInstance frame = new ScenarioInstance("demo", "main", Map.of(), null);
        frame.putStep("tags", new LinkedHashSet<>(List.of("a", "b")));
        frame.putScenario("score", 1.5f);
        stack.push(frame);
        store.save("user-set", stack);

        ScenarioStack restored = store.find("user-set").orElseThrow();
        assertEquals(new LinkedHashSet<>(List.of("a", "b")), restored.top().stepContext().get("tags"));
        assertEquals(1.5f, restored.top().scenarioContext().get("score"));
    }

    @Test
    void persistsJsonPojoFromAllowlist(@TempDir Path tempDir) {
        Path file = tempDir.resolve("state.json");
        FileScenarioStore store = new FileScenarioStore(
                file,
                new StackSnapshotCodec(ContextCodec.allowing(List.of(ContextCodecTest.class.getPackageName()))));
        ScenarioStack stack = new ScenarioStack();
        ScenarioInstance frame = new ScenarioInstance("demo", "main", Map.of(), null);
        frame.putScenario("task", new ContextCodecTest.SamplePojo("Milk"));
        stack.push(frame);
        store.save("user-json", stack);

        ScenarioStack restored = store.find("user-json").orElseThrow();
        Object value = restored.top().scenarioContext().get("task");
        assertTrue(value instanceof ContextCodecTest.SamplePojo);
        assertEquals("Milk", ((ContextCodecTest.SamplePojo) value).name);
    }

    @Test
    void jsonOutsideAllowlistIsNotInstantiated(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("state.json");
        Files.writeString(file, """
                {
                  "user-json" : {
                    "formatVersion" : 2,
                    "session" : { },
                    "frames" : [ {
                      "scenarioId" : "demo",
                      "stepId" : "main",
                      "step" : { },
                      "scenario" : {
                        "task.raw" : {
                          "t" : "json",
                          "c" : "java.lang.ProcessBuilder",
                          "v" : { "command" : [ "x" ] }
                        }
                      }
                    } ]
                  }
                }
                """);
        ScenarioStack restored = new FileScenarioStore(file).find("user-json").orElseThrow();
        assertTrue(restored.top().scenarioContext().get("task.raw") instanceof Map);
    }

    @Test
    void persistsEnumsWithoutJsonAllowlist(@TempDir Path tempDir) {
        Path file = tempDir.resolve("state.json");
        FileScenarioStore store = new FileScenarioStore(file);
        ScenarioStack stack = new ScenarioStack();
        ScenarioInstance frame = new ScenarioInstance("demo", "main", Map.of(), null);
        frame.putScenario("dow", java.time.DayOfWeek.FRIDAY);
        frame.putScenario("color", ContextCodecTest.Color.RED);
        stack.push(frame);
        store.save("user-enum", stack);

        ScenarioStack restored = store.find("user-enum").orElseThrow();
        assertEquals(java.time.DayOfWeek.FRIDAY, restored.top().scenarioContext().get("dow"));
        assertEquals(ContextCodecTest.Color.RED, restored.top().scenarioContext().get("color"));
    }

    @Test
    void rejectsRootFileContainingJsonNull(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("state.json");
        Files.writeString(file, "null");
        FileScenarioStore store = new FileScenarioStore(file);
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> store.find("user"));
        assertTrue(ex.getMessage().contains(file.toString()));
        assertTrue(ex.getMessage().contains("JSON null"));
    }

    @Test
    void persistsNestedNull(@TempDir Path tempDir) {
        Path file = tempDir.resolve("state.json");
        FileScenarioStore store = new FileScenarioStore(file);
        ScenarioStack stack = new ScenarioStack();
        ScenarioInstance frame = new ScenarioInstance("demo", "main", Map.of(), null);
        java.util.ArrayList<Object> items = new java.util.ArrayList<>();
        items.add("a");
        items.add(null);
        java.util.LinkedHashMap<String, Object> meta = new java.util.LinkedHashMap<>();
        meta.put("k", "v");
        meta.put("empty", null);
        frame.putStep("items", items);
        frame.putStep("meta", meta);
        stack.push(frame);
        store.save("user-null", stack);

        ScenarioStack restored = store.find("user-null").orElseThrow();
        assertEquals("a", ((java.util.List<?>) restored.top().stepContext().get("items")).get(0));
        assertEquals(null, ((java.util.List<?>) restored.top().stepContext().get("items")).get(1));
        assertEquals("v", ((Map<?, ?>) restored.top().stepContext().get("meta")).get("k"));
        assertTrue(((Map<?, ?>) restored.top().stepContext().get("meta")).containsKey("empty"));
        assertEquals(null, ((Map<?, ?>) restored.top().stepContext().get("meta")).get("empty"));
    }
}
