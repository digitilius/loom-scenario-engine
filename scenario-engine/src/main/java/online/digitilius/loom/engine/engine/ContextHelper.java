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

import online.digitilius.loom.engine.annotation.InternalApi;
import online.digitilius.loom.engine.context.ContextImmutability;
import online.digitilius.loom.engine.context.ContextResolver;
import online.digitilius.loom.engine.context.DefaultScenarioContext;
import online.digitilius.loom.engine.context.ScenarioContext;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Reads values out of the session, scenario, and step maps for the runtime and the dispatcher.
 */
@InternalApi
public final class ContextHelper {

    private ContextHelper() {
    }

    public static ScenarioContext createContext(Map<String, Object> globalContext, Map<String, Object> localContext) {
        return new DefaultScenarioContext(globalContext, localContext);
    }

    public static ScenarioContext createContext(
            Map<String, Object> session,
            Map<String, Object> step,
            Map<String, Object> scenario
    ) {
        return new DefaultScenarioContext(Map.of(), step, scenario, session);
    }

    public static ScenarioContext createContext(
            Map<String, Object> overlay,
            Map<String, Object> step,
            Map<String, Object> scenario,
            Map<String, Object> session
    ) {
        return new DefaultScenarioContext(overlay, step, scenario, session);
    }

    /** Defensive copies for {@link online.digitilius.loom.engine.load.LoaderContext}. */
    public static ScenarioContext loaderReadContext(
            Map<String, Object> step,
            Map<String, Object> scenario,
            Map<String, Object> session
    ) {
        return createContext(Map.of(), copyScope(step), copyScope(scenario), copyScope(session));
    }

    private static Map<String, Object> copyScope(Map<String, Object> source) {
        if (source == null || source.isEmpty()) {
            return Map.of();
        }
        LinkedHashMap<String, Object> copy = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : source.entrySet()) {
            copy.put(entry.getKey(), ContextImmutability.readOnlyView(entry.getValue()));
        }
        return Collections.unmodifiableMap(copy);
    }

    static Map<String, Object> globalView(ScenarioContext context) {
        return asDefault(context).globalContext();
    }

    static Map<String, Object> localView(ScenarioContext context) {
        return asDefault(context).localContext();
    }

    public static Map<String, Object> effectiveValues(Map<String, Object> globalContext, Map<String, Object> localContext) {
        Map<String, Object> merged = new LinkedHashMap<>();
        if (globalContext != null) {
            merged.putAll(globalContext);
        }
        if (localContext != null) {
            merged.putAll(localContext);
        }
        return merged;
    }

    static boolean isFilled(Map<String, Object> globalContext, Map<String, Object> localContext, String target) {
        return ContextResolver.isFilled(Map.of(), localContext, globalContext, target);
    }

    static boolean isFilled(
            Map<String, Object> step,
            Map<String, Object> scenario,
            Map<String, Object> session,
            String target
    ) {
        return ContextResolver.isFilled(step, scenario, session, target);
    }

    public static Object resolveObject(Map<String, Object> globalContext, Map<String, Object> localContext, String key) {
        return ContextResolver.get(Map.of(), localContext, globalContext, key);
    }

    public static Object resolveObject(
            Map<String, Object> overlay,
            Map<String, Object> step,
            Map<String, Object> scenario,
            Map<String, Object> session,
            String key
    ) {
        return ContextResolver.get(overlay, step, scenario, session, key);
    }

    static String resolveValue(Map<String, Object> globalContext, Map<String, Object> localContext, String key) {
        Object value = resolveObject(globalContext, localContext, key);
        return value == null ? "" : value.toString();
    }

    static boolean isBlank(Object value) {
        return ContextResolver.isBlank(value);
    }

    private static DefaultScenarioContext asDefault(ScenarioContext context) {
        if (!(context instanceof DefaultScenarioContext impl)) {
            throw new IllegalArgumentException("Unsupported ScenarioContext implementation: " + context.getClass().getName());
        }
        return impl;
    }
}
