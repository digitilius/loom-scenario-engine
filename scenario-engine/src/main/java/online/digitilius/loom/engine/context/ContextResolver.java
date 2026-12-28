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

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Reads a key from overlay, step, scenario, then session. The first map that
 * {@linkplain Map#containsKey(Object) contains} the key wins, including a blank or {@code null}.
 */
public final class ContextResolver {

    private ContextResolver() {
    }

    public static Object get(
            Map<String, Object> overlay,
            Map<String, Object> step,
            Map<String, Object> scenario,
            Map<String, Object> session,
            String key
    ) {
        if (key == null) {
            return null;
        }
        if (contains(overlay, key)) {
            return overlay.get(key);
        }
        if (contains(step, key)) {
            return step.get(key);
        }
        if (contains(scenario, key)) {
            return scenario.get(key);
        }
        if (session != null) {
            return session.get(key);
        }
        return null;
    }

    public static Object get(
            Map<String, Object> step,
            Map<String, Object> scenario,
            Map<String, Object> session,
            String key
    ) {
        return get(Map.of(), step, scenario, session, key);
    }

    public static boolean isFilled(
            Map<String, Object> overlay,
            Map<String, Object> step,
            Map<String, Object> scenario,
            Map<String, Object> session,
            String key
    ) {
        if (key == null || key.isBlank()) {
            return true;
        }
        return isFilledValue(get(overlay, step, scenario, session, key));
    }

    public static boolean isFilled(
            Map<String, Object> step,
            Map<String, Object> scenario,
            Map<String, Object> session,
            String key
    ) {
        return isFilled(Map.of(), step, scenario, session, key);
    }

    public static boolean isFilledValue(Object value) {
        if (value == null) {
            return false;
        }
        if (value instanceof String text) {
            return !text.isBlank();
        }
        return true;
    }

    public static boolean isBlank(Object value) {
        return value == null || value.toString().isBlank();
    }

    /**
     * Copies scenario then step so nearer keys, including blanks, hide farther ones.
     */
    public static Map<String, Object> frameCopy(Map<String, Object> step, Map<String, Object> scenario) {
        Map<String, Object> copy = new LinkedHashMap<>();
        if (scenario != null) {
            copy.putAll(scenario);
        }
        if (step != null) {
            copy.putAll(step);
        }
        return copy;
    }

    private static boolean contains(Map<String, Object> map, String key) {
        return map != null && map.containsKey(key);
    }
}
