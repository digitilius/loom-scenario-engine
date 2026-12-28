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

package online.digitilius.loom.engine.context;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ContextCodecTest {

    public enum Color { RED }

    static final class BrokenJson {
        public String getX() {
            throw new IllegalStateException("x");
        }
    }

    public static final class SamplePojo {
        public String name;

        public SamplePojo() {
        }

        public SamplePojo(String name) {
            this.name = name;
        }
    }

    @Test
    void roundTripsSupportedTypes() {
        ContextCodec codec = new ContextCodec();
        Map<String, Object> values = Map.ofEntries(
                Map.entry("s", "text"),
                Map.entry("b", true),
                Map.entry("i", 3),
                Map.entry("l", 4L),
                Map.entry("d", 1.5d),
                Map.entry("dec", new BigDecimal("1.00")),
                Map.entry("date", LocalDate.of(2026, 10, 20)),
                Map.entry("time", LocalTime.of(15, 0)),
                Map.entry("dt", LocalDateTime.of(2026, 10, 20, 15, 0)),
                Map.entry("inst", Instant.parse("2026-10-20T12:00:00Z")),
                Map.entry("color", Color.RED),
                Map.entry("dow", DayOfWeek.MONDAY),
                Map.entry("id", UUID.fromString("123e4567-e89b-12d3-a456-426614174000")),
                Map.entry("f", 1.5f),
                Map.entry("list", List.of("a", 1)),
                Map.entry("map", Map.of("k", "v")),
                Map.entry("set", new LinkedHashSet<>(List.of("a", "b")))
        );

        Map<String, Object> restored = codec.decodeMap(codec.encodeMap(values));
        assertEquals("text", restored.get("s"));
        assertEquals(true, restored.get("b"));
        assertEquals(3, restored.get("i"));
        assertEquals(4L, restored.get("l"));
        assertEquals(1.5d, restored.get("d"));
        assertEquals(new BigDecimal("1.00"), restored.get("dec"));
        assertEquals(LocalDate.of(2026, 10, 20), restored.get("date"));
        assertEquals(LocalTime.of(15, 0), restored.get("time"));
        assertEquals(LocalDateTime.of(2026, 10, 20, 15, 0), restored.get("dt"));
        assertEquals(Instant.parse("2026-10-20T12:00:00Z"), restored.get("inst"));
        assertEquals(Color.RED, restored.get("color"));
        assertEquals(DayOfWeek.MONDAY, restored.get("dow"));
        assertEquals(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"), restored.get("id"));
        assertEquals(1.5f, restored.get("f"));
        assertEquals(List.of("a", 1), restored.get("list"));
        assertEquals(Map.of("k", "v"), restored.get("map"));
        assertEquals(Set.of("a", "b"), restored.get("set"));
        assertTrue(restored.get("set") instanceof LinkedHashSet);
    }

    @Test
    void decodesBooleanNodeWithNullPayloadAsNull() {
        ContextCodec codec = new ContextCodec();
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("t", "boolean");
        node.put("v", null);
        assertNull(codec.decode("flag", node));
    }

    @Test
    void roundTripsNestedNull() {
        ContextCodec codec = new ContextCodec();
        List<Object> list = new ArrayList<>();
        list.add("a");
        list.add(null);
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("k", "v");
        map.put("empty", null);
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("list", list);
        values.put("map", map);

        Map<String, Object> restored = codec.decodeMap(codec.encodeMap(values));
        assertEquals("a", ((List<?>) restored.get("list")).get(0));
        assertNull(((List<?>) restored.get("list")).get(1));
        assertEquals("v", ((Map<?, ?>) restored.get("map")).get("k"));
        assertTrue(((Map<?, ?>) restored.get("map")).containsKey("empty"));
        assertNull(((Map<?, ?>) restored.get("map")).get("empty"));
    }

    @Test
    void roundTripsJsonPojoWhenPackageAllowed() {
        ContextCodec codec = ContextCodec.allowing(List.of(ContextCodecTest.class.getPackageName()));
        Map<String, Object> restored = codec.decodeMap(
                codec.encodeMap(Map.of("task", new SamplePojo("Milk"))));
        assertTrue(restored.get("task") instanceof SamplePojo);
        assertEquals("Milk", ((SamplePojo) restored.get("task")).name);
    }

    @Test
    void jsonOutsideAllowlistStaysAsTree() {
        ContextCodec codec = ContextCodec.allowing(List.of("online.digitilius.loom.engine.context"));
        Map<String, Object> encoded = new HashMap<>();
        encoded.put("t", "json");
        encoded.put("c", "java.lang.ProcessBuilder");
        encoded.put("v", Map.of("command", List.of("x")));
        Object decoded = codec.decode("task.raw", encoded);
        assertTrue(decoded instanceof Map);
    }

    @Test
    void jsonRestoreMismatchedPayloadWarnsAndReturnsRaw() {
        ContextCodec codec = ContextCodec.allowing(List.of(ContextCodecTest.class.getPackageName()));
        Object rawPayload = 42;
        Map<String, Object> encoded = new LinkedHashMap<>();
        encoded.put("t", "json");
        encoded.put("c", SamplePojo.class.getName());
        encoded.put("v", rawPayload);

        Logger logger = Logger.getLogger(ContextCodec.class.getName());
        List<String> messages = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record.getLevel().intValue() >= Level.WARNING.intValue()) {
                    messages.add(record.getMessage());
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        logger.addHandler(handler);
        try {
            Object decoded = codec.decode("task", encoded);
            assertEquals(rawPayload, decoded);
            assertFalse(decoded instanceof SamplePojo);
        } finally {
            logger.removeHandler(handler);
        }
        assertEquals(1, messages.size());
        assertTrue(messages.get(0).contains("Cannot restore json context value"));
        assertTrue(messages.get(0).contains("task"));
    }

    @Test
    void jsonRestoreOutsideAllowlistWarns() {
        ContextCodec codec = ContextCodec.allowing(List.of("online.digitilius.loom.engine.context"));
        Logger logger = Logger.getLogger(ContextCodec.class.getName());
        List<String> messages = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record.getLevel().intValue() >= Level.WARNING.intValue()) {
                    messages.add(record.getMessage());
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        logger.addHandler(handler);
        try {
            Map<String, Object> encoded = new HashMap<>();
            encoded.put("t", "json");
            encoded.put("c", "java.lang.ProcessBuilder");
            encoded.put("v", Map.of("command", List.of("x")));
            codec.decode("task.raw", encoded);
            codec.decode("task.raw", encoded);
        } finally {
            logger.removeHandler(handler);
        }
        assertEquals(1, messages.size());
        assertTrue(messages.get(0).contains("ProcessBuilder"));
        assertTrue(messages.get(0).contains("allowlist"));
    }

    @Test
    void jsonWriteBeforeAllowlistWarns() {
        ContextCodec codec = new ContextCodec();
        Logger logger = Logger.getLogger(ContextCodec.class.getName());
        List<String> messages = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record.getLevel().intValue() >= Level.WARNING.intValue()) {
                    messages.add(record.getMessage());
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        logger.addHandler(handler);
        try {
            codec.encode("task", new SamplePojo("Milk"));
            codec.encode("task", new SamplePojo("Eggs"));
        } finally {
            logger.removeHandler(handler);
        }
        assertTrue(messages.stream().anyMatch(message -> message.contains("has not been applied")));
        assertEquals(2, messages.size());
    }

    @Test
    void jsonOutsideAllowlistWarnsOnceOnEncode() {
        ContextCodec codec = ContextCodec.allowing(List.of());
        Logger logger = Logger.getLogger(ContextCodec.class.getName());
        List<String> messages = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record.getLevel().intValue() >= Level.WARNING.intValue()) {
                    messages.add(record.getMessage());
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        logger.addHandler(handler);
        try {
            codec.encode("task.pojo", new SamplePojo("Milk"));
            codec.encode("task.pojo", new SamplePojo("Eggs"));
        } finally {
            logger.removeHandler(handler);
        }
        assertEquals(1, messages.size());
        assertTrue(messages.get(0).contains("task.pojo"));
        assertTrue(messages.get(0).contains("allowlist"));
    }

    @Test
    void addAllowedPackagesUnionsAndKeepsExistingEntries() {
        ContextCodec codec = ContextCodec.allowing(List.of("io.example.one"));
        codec.addAllowedPackages(java.util.Arrays.asList(" io.example.two ", " ", null, "io.example.one"));
        codec.addAllowedPackages(null);
        codec.addAllowedPackages(List.of());

        assertTrue(codec.isAllowedClass("io.example.one.A"));
        assertTrue(codec.isAllowedClass("io.example.two.B"));
        assertFalse(codec.isAllowedClass("io.example.three.C"));
    }

    @Test
    void rejectsUnsupportedTypeWithKeyName() {
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> ContextCodec.requireSupported("task.raw", new BrokenJson()));
        assertTrue(ex.getMessage().contains("task.raw"));
    }

    @Test
    void rejectsNullMapKeyOnEncode() {
        ContextCodec codec = new ContextCodec();
        Map<String, Object> top = new LinkedHashMap<>();
        top.put(null, "bad");
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> codec.encodeMap(top));
        assertTrue(ex.getMessage().contains("map key must not be null"));

        HashMap<Object, Object> inner = new HashMap<>();
        inner.put(null, "bad");
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("outer", inner);
        assertThrows(IllegalArgumentException.class, () -> codec.encodeMap(values));
    }

    @Test
    void preservesStringNullMapKey() {
        ContextCodec codec = new ContextCodec();
        Map<String, Object> values = Map.of("null", "literal-key");
        Map<String, Object> restored = codec.decodeMap(codec.encodeMap(values));
        assertEquals("literal-key", restored.get("null"));
    }

    @Test
    void rejectsNonStringMapKeyOnDecode() {
        ContextCodec codec = new ContextCodec();
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("t", "map");
        Map<Object, Object> inner = new LinkedHashMap<>();
        inner.put(1, codec.encode("v"));
        node.put("v", inner);
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class, () -> codec.decode("bag", node));
        assertTrue(ex.getMessage().contains("must be a String"));
    }
}
