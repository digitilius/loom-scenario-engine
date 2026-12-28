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

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Typed context values for {@code ScenarioStore}. A value is stored as a map with keys
 * {@code t} (type name) and {@code v} (payload). Unknown POJOs use {@code t:json} until 1.0.
 *
 * <p>Json class loading uses this instance's package allowlist. Enum restore does not.
 * The Spring bean applies {@code scenario.engine.context-json-packages} and
 * {@code scenario.engine.context-key-packages} at construction; {@code ScenarioBootstrap}
 * then adds controller packages. {@code StackSnapshotCodec} shares this bean.</p>
 */
@Component
public class ContextCodec {

    public static final int FORMAT_VERSION = 2;

    private static final Logger LOG = Logger.getLogger(ContextCodec.class.getName());
    private static final ObjectMapper JSON = jsonMapper();

    private volatile Set<String> allowedPackages = Set.of();
    private volatile boolean allowlistReady;
    private final Set<String> jsonWarnedKeys = ConcurrentHashMap.newKeySet();

    public ContextCodec() {
    }

    @Autowired
    public ContextCodec(
            @Value("${scenario.engine.context-json-packages:}") String jsonPackages,
            @Value("${scenario.engine.context-key-packages:}") String keyPackages) {
        List<String> packages = parsePackageCsv(jsonPackages, keyPackages);
        this.allowedPackages = Set.copyOf(packages);
        this.allowlistReady = true;
    }

    public static ContextCodec allowing(Collection<String> packages) {
        ContextCodec codec = new ContextCodec();
        codec.setAllowedPackages(packages);
        return codec;
    }

    public void setAllowedPackages(Collection<String> packages) {
        jsonWarnedKeys.clear();
        if (packages == null || packages.isEmpty()) {
            allowedPackages = Set.of();
        } else {
            LinkedHashSet<String> copy = new LinkedHashSet<>();
            for (String prefix : packages) {
                if (prefix != null && !prefix.isBlank()) {
                    copy.add(prefix.trim());
                }
            }
            allowedPackages = Set.copyOf(copy);
        }
        allowlistReady = true;
    }

    /**
     * Unions {@code packages} into the allowlist. Existing packages stay. Blank entries are skipped.
     * Unlike {@link #setAllowedPackages}, this does not clear json warnings.
     */
    public void addAllowedPackages(Collection<String> packages) {
        allowlistReady = true;
        if (packages == null || packages.isEmpty()) {
            return;
        }
        LinkedHashSet<String> copy = new LinkedHashSet<>(allowedPackages);
        boolean changed = false;
        for (String prefix : packages) {
            if (prefix != null && !prefix.isBlank()) {
                changed |= copy.add(prefix.trim());
            }
        }
        if (changed) {
            allowedPackages = Set.copyOf(copy);
        }
    }

    public static void requireSupported(String key, Object value) {
        if (value == null) {
            return;
        }
        if (!isSupported(value)) {
            throw new IllegalArgumentException(
                    "Unsupported context type for key '" + key + "': " + value.getClass().getName());
        }
    }

    public static boolean isSupported(Object value) {
        if (value == null) {
            return true;
        }
        if (isScalar(value)) {
            return true;
        }
        if (value instanceof List<?> list) {
            for (Object element : list) {
                if (!isSupported(element)) {
                    return false;
                }
            }
            return true;
        }
        if (value instanceof Set<?> set) {
            for (Object element : set) {
                if (!isSupported(element)) {
                    return false;
                }
            }
            return true;
        }
        if (value instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (!(entry.getKey() instanceof String) || !isSupported(entry.getValue())) {
                    return false;
                }
            }
            return true;
        }
        return canEncodeJson(value);
    }

    public Map<String, Object> encodeMap(Map<String, Object> values) {
        if (values == null || values.isEmpty()) {
            return new LinkedHashMap<>();
        }
        Map<String, Object> encoded = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : values.entrySet()) {
            requireStringMapKey(entry.getKey());
            encoded.put(entry.getKey(), encode(entry.getKey(), entry.getValue()));
        }
        return encoded;
    }

    public Map<String, Object> decodeMap(Map<String, Object> encoded) {
        if (encoded == null || encoded.isEmpty()) {
            return new LinkedHashMap<>();
        }
        Map<String, Object> values = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : encoded.entrySet()) {
            values.put(entry.getKey(), decode(entry.getKey(), entry.getValue()));
        }
        return values;
    }

    public Map<String, Object> encode(Object value) {
        return encode(null, value);
    }

    public Map<String, Object> encode(String key, Object value) {
        Map<String, Object> node = new LinkedHashMap<>();
        if (value == null) {
            node.put("t", "null");
            node.put("v", null);
            return node;
        }
        if (value instanceof String text) {
            node.put("t", "string");
            node.put("v", text);
            return node;
        }
        if (value instanceof Boolean bool) {
            node.put("t", "boolean");
            node.put("v", bool);
            return node;
        }
        if (value instanceof Integer number) {
            node.put("t", "integer");
            node.put("v", number);
            return node;
        }
        if (value instanceof Long number) {
            node.put("t", "long");
            node.put("v", number);
            return node;
        }
        if (value instanceof Float number) {
            node.put("t", "float");
            node.put("v", number);
            return node;
        }
        if (value instanceof Double number) {
            node.put("t", "double");
            node.put("v", number);
            return node;
        }
        if (value instanceof BigDecimal number) {
            node.put("t", "decimal");
            node.put("v", number.toPlainString());
            return node;
        }
        if (value instanceof UUID uuid) {
            node.put("t", "uuid");
            node.put("v", uuid.toString());
            return node;
        }
        if (value instanceof LocalDate date) {
            node.put("t", "date");
            node.put("v", date.toString());
            return node;
        }
        if (value instanceof LocalTime time) {
            node.put("t", "time");
            node.put("v", time.toString());
            return node;
        }
        if (value instanceof LocalDateTime dateTime) {
            node.put("t", "datetime");
            node.put("v", dateTime.toString());
            return node;
        }
        if (value instanceof Instant instant) {
            node.put("t", "instant");
            node.put("v", instant.toString());
            return node;
        }
        if (value instanceof Enum<?> enumeration) {
            node.put("t", "enum:" + enumeration.getDeclaringClass().getName());
            node.put("v", enumeration.name());
            return node;
        }
        if (value instanceof List<?> list) {
            List<Object> items = new ArrayList<>(list.size());
            for (Object element : list) {
                items.add(encode(key, element));
            }
            node.put("t", "list");
            node.put("v", items);
            return node;
        }
        if (value instanceof Set<?> set) {
            List<Object> items = new ArrayList<>(set.size());
            for (Object element : set) {
                items.add(encode(key, element));
            }
            node.put("t", "set");
            node.put("v", items);
            return node;
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> items = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                requireStringMapKey(entry.getKey());
                items.put((String) entry.getKey(), encode(key, entry.getValue()));
            }
            node.put("t", "map");
            node.put("v", items);
            return node;
        }
        return encodeJson(key, value);
    }

    public Object decode(Object node) {
        return decode(null, node);
    }

    public Object decode(String key, Object node) {
        if (!(node instanceof Map<?, ?> map)) {
            return node;
        }
        Object type = map.get("t");
        if (!(type instanceof String typeName)) {
            return node;
        }
        Object raw = map.get("v");
        return switch (typeName) {
            case "null" -> null;
            case "string" -> raw == null ? null : raw.toString();
            case "boolean" -> raw == null ? null : raw instanceof Boolean bool ? bool : Boolean.valueOf(String.valueOf(raw));
            case "integer" -> toInteger(raw);
            case "long" -> toLong(raw);
            case "float" -> toFloat(raw);
            case "double" -> toDouble(raw);
            case "decimal" -> raw == null ? null : new BigDecimal(raw.toString());
            case "uuid" -> raw == null ? null : UUID.fromString(raw.toString());
            case "date" -> raw == null ? null : LocalDate.parse(raw.toString());
            case "time" -> raw == null ? null : LocalTime.parse(raw.toString());
            case "datetime" -> raw == null ? null : LocalDateTime.parse(raw.toString());
            case "instant" -> raw == null ? null : Instant.parse(raw.toString());
            case "list" -> decodeList(key, raw);
            case "set" -> decodeSet(key, raw);
            case "map" -> decodeObjectMap(key, raw);
            case "json" -> decodeJson(key, map.get("c"), raw);
            default -> typeName.startsWith("enum:") ? decodeEnum(key, typeName.substring(5), raw) : node;
        };
    }

    private static boolean isScalar(Object value) {
        return value instanceof String
                || value instanceof Boolean
                || value instanceof Integer
                || value instanceof Long
                || value instanceof Float
                || value instanceof Double
                || value instanceof BigDecimal
                || value instanceof UUID
                || value instanceof LocalDate
                || value instanceof LocalTime
                || value instanceof LocalDateTime
                || value instanceof Instant
                || value instanceof Enum<?>;
    }

    private static Integer toInteger(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof Integer number) {
            return number;
        }
        if (raw instanceof Number number) {
            return number.intValue();
        }
        return Integer.valueOf(raw.toString());
    }

    private static Long toLong(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof Long number) {
            return number;
        }
        if (raw instanceof Number number) {
            return number.longValue();
        }
        return Long.valueOf(raw.toString());
    }

    private static Float toFloat(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof Float number) {
            return number;
        }
        if (raw instanceof Number number) {
            return number.floatValue();
        }
        return Float.valueOf(raw.toString());
    }

    private static Double toDouble(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof Double number) {
            return number;
        }
        if (raw instanceof Number number) {
            return number.doubleValue();
        }
        return Double.valueOf(raw.toString());
    }

    private List<Object> decodeList(String key, Object raw) {
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        List<Object> values = new ArrayList<>(list.size());
        for (Object element : list) {
            values.add(decode(key, element));
        }
        return values;
    }

    private Set<Object> decodeSet(String key, Object raw) {
        LinkedHashSet<Object> values = new LinkedHashSet<>();
        if (raw instanceof List<?> list) {
            for (Object element : list) {
                values.add(decode(key, element));
            }
        }
        return values;
    }

    private Map<String, Object> decodeObjectMap(String key, Object raw) {
        if (!(raw instanceof Map<?, ?> map)) {
            return new LinkedHashMap<>();
        }
        Map<String, Object> values = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            requireStringMapKey(entry.getKey());
            values.put((String) entry.getKey(), decode(key, entry.getValue()));
        }
        return values;
    }

    private static void requireStringMapKey(Object key) {
        if (key == null) {
            throw new IllegalArgumentException("Context map key must not be null");
        }
        if (!(key instanceof String)) {
            throw new IllegalArgumentException(
                    "Context map key must be a String, was: " + key.getClass().getName());
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private Object decodeEnum(String key, String className, Object raw) {
        if (raw == null) {
            return null;
        }
        String name = raw.toString();
        try {
            Class<?> type = Class.forName(className, false, classLoader());
            return Enum.valueOf((Class) type, name);
        } catch (ClassNotFoundException | IllegalArgumentException ex) {
            LOG.log(Level.WARNING, "Unknown enum constant in stored context: " + className + "." + name
                    + " for key '" + keyName(key) + "'", ex);
            return name;
        }
    }

    private Map<String, Object> encodeJson(String key, Object value) {
        try {
            warnAllowlistNotReady("write");
            warnJson(key, value.getClass());
            Map<String, Object> node = new LinkedHashMap<>();
            node.put("t", "json");
            node.put("c", value.getClass().getName());
            node.put("v", JSON.convertValue(value, Object.class));
            return node;
        } catch (IllegalArgumentException | JacksonException ex) {
            throw new IllegalArgumentException(
                    "Unsupported context type for key '" + (key == null ? "?" : key) + "': "
                            + value.getClass().getName(),
                    ex);
        }
    }

    private Object decodeJson(String key, Object className, Object raw) {
        if (!(className instanceof String typeName) || typeName.isBlank()) {
            return raw;
        }
        if (!isAllowedClass(typeName)) {
            warnAllowlistNotReady("read");
            if (jsonWarnedKeys.add("restore:" + typeName)) {
                LOG.warning("Cannot restore json context value of type " + typeName
                        + " for key '" + keyName(key) + "': class is outside the allowlist"
                        + " and will restore as a Map.");
            }
            return raw;
        }
        try {
            Class<?> type = Class.forName(typeName, false, classLoader());
            return JSON.convertValue(raw, type);
        } catch (ClassNotFoundException | IllegalArgumentException | JacksonException ex) {
            LOG.log(Level.WARNING, "Cannot restore json context value of type " + typeName
                    + " for key '" + keyName(key) + "'", ex);
            return raw;
        }
    }

    boolean isAllowedClass(String className) {
        if (className == null || className.isBlank()) {
            return false;
        }
        for (String prefix : allowedPackages) {
            if (className.equals(prefix) || className.startsWith(prefix + ".")) {
                return true;
            }
        }
        return false;
    }

    private static String keyName(String key) {
        return key == null ? "?" : key;
    }

    private static boolean canEncodeJson(Object value) {
        try {
            JSON.convertValue(value, Object.class);
            return true;
        } catch (IllegalArgumentException | JacksonException ex) {
            return false;
        }
    }

    public static List<String> parsePackageCsv(String... groups) {
        LinkedHashSet<String> copy = new LinkedHashSet<>();
        if (groups == null) {
            return List.of();
        }
        for (String group : groups) {
            if (group == null || group.isBlank()) {
                continue;
            }
            for (String item : group.split(",")) {
                if (!item.isBlank()) {
                    copy.add(item.trim());
                }
            }
        }
        return List.copyOf(copy);
    }

    private void warnAllowlistNotReady(String action) {
        if (allowlistReady) {
            return;
        }
        if (!jsonWarnedKeys.add("allowlist-pending")) {
            return;
        }
        LOG.warning("ContextCodec json allowlist has not been applied; " + action
                + " may restore POJOs as Map until ScenarioBootstrap or setAllowedPackages.");
    }

    private void warnJson(String key, Class<?> type) {
        String name = key == null ? type.getName() : key;
        if (!jsonWarnedKeys.add(name)) {
            return;
        }
        if (!isAllowedClass(type.getName())) {
            LOG.warning("Context key '" + name + "' stores " + type.getName()
                    + " as json outside the allowlist and will restore as a Map; add the package to "
                    + "scenario.engine.context-json-packages or declare a ContextKey.");
            return;
        }
        LOG.warning("Context key '" + name + "' stores " + type.getName()
                + " as json; declare a ContextKey or use a simple type. Deprecated until 1.0.");
    }

    private static ClassLoader classLoader() {
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        return loader == null ? ContextCodec.class.getClassLoader() : loader;
    }

    private static ObjectMapper jsonMapper() {
        return JsonMapper.builder().build();
    }
}
