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
import online.digitilius.loom.engine.engine.ScenarioRuntimeException;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.StackSnapshot;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StackSnapshotCodecTest {

    @Test
    void roundTripsV2ScopesAndNestedValues() {
        ContextCodec contextCodec = ContextCodec.allowing(List.of(ContextCodecTest.class.getPackageName()));
        StackSnapshotCodec codec = new StackSnapshotCodec(contextCodec);

        ArrayList<Object> items = new ArrayList<>();
        items.add("a");
        items.add(null);
        LinkedHashMap<String, Object> nested = new LinkedHashMap<>();
        nested.put("k", "v");
        nested.put("empty", null);

        ScenarioInstance frame = new ScenarioInstance("demo", "main", Map.of(), null);
        frame.putStep("items", items);
        frame.putStep("meta", nested);
        frame.putStep("empty", null);
        frame.putScenario("dow", DayOfWeek.FRIDAY);
        frame.putScenario("color", ContextCodecTest.Color.RED);
        frame.putScenario("id", UUID.fromString("550e8400-e29b-41d4-a716-446655440000"));
        frame.putScenario("tags", new LinkedHashSet<>(List.of("a", "b")));
        frame.putScenario("task", new ContextCodecTest.SamplePojo("Milk"));

        StackSnapshot snapshot = new StackSnapshot(
                Map.of("session.user", "u-1"),
                List.of(frame));
        StackSnapshot restored = codec.read(codec.write(snapshot));

        ScenarioInstance top = restored.frames().get(0);
        assertEquals("u-1", restored.globalContext().get("session.user"));
        assertEquals("a", ((List<?>) top.stepContext().get("items")).get(0));
        assertNull(((List<?>) top.stepContext().get("items")).get(1));
        assertEquals("v", ((Map<?, ?>) top.stepContext().get("meta")).get("k"));
        assertTrue(((Map<?, ?>) top.stepContext().get("meta")).containsKey("empty"));
        assertNull(((Map<?, ?>) top.stepContext().get("meta")).get("empty"));
        assertTrue(top.stepContext().containsKey("empty"));
        assertNull(top.stepContext().get("empty"));
        assertEquals(DayOfWeek.FRIDAY, top.scenarioContext().get("dow"));
        assertEquals(ContextCodecTest.Color.RED, top.scenarioContext().get("color"));
        assertEquals(UUID.fromString("550e8400-e29b-41d4-a716-446655440000"), top.scenarioContext().get("id"));
        assertEquals(new LinkedHashSet<>(List.of("a", "b")), top.scenarioContext().get("tags"));
        Object pojo = top.scenarioContext().get("task");
        assertInstanceOf(ContextCodecTest.SamplePojo.class, pojo);
        assertEquals("Milk", ((ContextCodecTest.SamplePojo) pojo).name);
    }

    @Test
    void readsV1AndMigratesPageKeys() {
        StackSnapshotCodec codec = new StackSnapshotCodec(new ContextCodec());
        StackSnapshot restored = codec.read("""
                {
                  "globalContext" : {
                    "items.page" : 2,
                    "items.page.current" : 2,
                    "items.page.total" : 9,
                    "session.user" : "u-1"
                  },
                  "frames" : [ {
                    "scenarioId" : "home",
                    "stepId" : "main",
                    "context" : {
                      "task.title" : "Milk"
                    }
                  } ]
                }
                """);

        ScenarioInstance top = restored.frames().get(0);
        assertEquals("u-1", restored.globalContext().get("session.user"));
        assertEquals("Milk", top.scenarioContext().get("task.title"));
        assertEquals(2, top.stepContext().get("items.page"));
        assertFalse(restored.globalContext().containsKey("items.page"));
        assertFalse(restored.globalContext().containsKey("items.page.current"));
        assertFalse(restored.globalContext().containsKey("items.page.total"));
        assertTrue(top.scenarioContext().containsKey("task.title"));
        assertFalse(top.stepContext().containsKey("task.title"));
    }

    @Test
    void rejectsNullBlankAndJsonNullInput() {
        StackSnapshotCodec codec = new StackSnapshotCodec(new ContextCodec());
        assertThrows(IllegalStateException.class, () -> codec.read(null));
        assertThrows(IllegalStateException.class, () -> codec.read(""));
        assertThrows(IllegalStateException.class, () -> codec.read("   "));
        assertThrows(IllegalStateException.class, () -> codec.read("null"));
    }

    @Test
    void rejectsNonPositiveFormatVersion() {
        StackSnapshotCodec codec = new StackSnapshotCodec(new ContextCodec());
        assertThrows(ScenarioRuntimeException.class, () -> codec.read("""
                {
                  "formatVersion" : 0,
                  "session" : { },
                  "frames" : [ ]
                }
                """));
    }

    @Test
    void readsFormatVersionOneAsUntypedV1() {
        StackSnapshotCodec codec = new StackSnapshotCodec(new ContextCodec());
        StackSnapshot restored = codec.read("""
                {
                  "formatVersion" : 1,
                  "globalContext" : { "session.user" : "u-1" },
                  "frames" : [ {
                    "scenarioId" : "home",
                    "stepId" : "main",
                    "context" : { "task.title" : "Milk" }
                  } ]
                }
                """);
        ScenarioInstance top = restored.frames().get(0);
        assertEquals("u-1", restored.globalContext().get("session.user"));
        assertEquals("Milk", top.scenarioContext().get("task.title"));
    }

    @Test
    void ignoresUnknownJsonPropertiesOnSnapshot() {
        StackSnapshotCodec codec = new StackSnapshotCodec(new ContextCodec());
        StackSnapshot restored = codec.read("""
                {
                  "formatVersion" : 2,
                  "session" : { },
                  "unknownFutureField" : true,
                  "frames" : [ {
                    "scenarioId" : "home",
                    "stepId" : "main",
                    "step" : { },
                    "scenario" : { },
                    "legacyExtra" : "ignored"
                  } ]
                }
                """);
        assertEquals("home", restored.frames().get(0).scenarioId());
    }

    @Test
    void rejectsNullFrameElementV2() {
        StackSnapshotCodec codec = new StackSnapshotCodec(new ContextCodec());
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> codec.read("""
                {
                  "formatVersion" : 2,
                  "session" : { },
                  "frames" : [ null ]
                }
                """));
        assertTrue(ex.getMessage().contains("frame must not be null"));
    }

    @Test
    void rejectsNullFrameElementV1() {
        StackSnapshotCodec codec = new StackSnapshotCodec(new ContextCodec());
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> codec.read("""
                {
                  "formatVersion" : 1,
                  "globalContext" : { },
                  "frames" : [ null ]
                }
                """));
        assertTrue(ex.getMessage().contains("frame must not be null"));
    }

    @Test
    void rejectsNullFrameElementUntypedLegacyJson() {
        StackSnapshotCodec codec = new StackSnapshotCodec(new ContextCodec());
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> codec.read("""
                {
                  "globalContext" : { },
                  "frames" : [ null ]
                }
                """));
        assertTrue(ex.getMessage().contains("frame must not be null"));
    }

    @Test
    void stackSnapshotConstructorRejectsNullFrame() {
        List<ScenarioInstance> frames = new ArrayList<>();
        frames.add(null);
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> new StackSnapshot(Map.of(), frames));
        assertTrue(ex.getMessage().contains("frame must not be null"));
    }

    @Test
    void rejectsFormatVersionAboveTwo() {
        StackSnapshotCodec codec = new StackSnapshotCodec(new ContextCodec());
        assertThrows(ScenarioRuntimeException.class, () -> codec.read("""
                {
                  "formatVersion" : 3,
                  "session" : { },
                  "frames" : [ {
                    "scenarioId" : "home",
                    "stepId" : "main",
                    "step" : { },
                    "scenario" : { }
                  } ]
                }
                """));
    }
}
