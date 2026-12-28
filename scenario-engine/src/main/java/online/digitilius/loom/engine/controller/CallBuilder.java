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

package online.digitilius.loom.engine.controller;

import online.digitilius.loom.engine.context.ContextCodec;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Seeds a child scenario started by {@link ControllerContext#call(String)}.
 * Scoped writes and toasts belong on {@link #toResult()}.
 */
public final class CallBuilder {

    private final String scenarioId;
    private final Map<String, Object> seed;

    public CallBuilder(String scenarioId) {
        this(scenarioId, Map.of());
    }

    private CallBuilder(String scenarioId, Map<String, Object> seed) {
        this.scenarioId = scenarioId;
        this.seed = seed;
    }

    public CallBuilder with(String key, Object value) {
        ContextWriteMaps.requireWriteEntry(key, value);
        ContextCodec.requireSupported(key, value);
        Map<String, Object> next = new LinkedHashMap<>(seed);
        next.put(key, value);
        return new CallBuilder(scenarioId, Map.copyOf(next));
    }

    public CallBuilder with(Map<String, ?> values) {
        if (values == null || values.isEmpty()) {
            return this;
        }
        ContextWriteMaps.validateWriteMap(values);
        values.forEach(ContextCodec::requireSupported);
        Map<String, Object> next = new LinkedHashMap<>(seed);
        values.forEach(next::put);
        return new CallBuilder(scenarioId, Map.copyOf(next));
    }

    public ControllerResult toResult() {
        return ControllerResult.call(scenarioId).withChildSeed(seed);
    }
}
