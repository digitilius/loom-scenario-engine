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

package online.digitilius.loom.mcp;

import online.digitilius.loom.engine.adapter.EngineProvider;
import online.digitilius.loom.engine.engine.ScenarioEngine;

import java.util.Locale;
import java.util.Objects;
import java.util.function.BiFunction;

/**
 * Creates and releases one {@link ScenarioEngine} per MCP {@code sessionId}.
 * The host owns the factory, as with the Spring starter.
 */
public interface LoomMcpEngineFactory {

    /**
     * Returns the engine for {@code instanceId}. {@code locale} is the session locale
     * from {@code loom_start_session}, or {@code null} when the client omitted it.
     *
     * @param instanceId Loom instance id, equal to the MCP {@code sessionId}
     * @param locale session locale, or {@code null}
     * @return engine bound to {@code instanceId}
     */
    ScenarioEngine create(String instanceId, Locale locale);

    /**
     * Drops the cached engine and any control binding for {@code instanceId}.
     *
     * @param instanceId Loom instance id
     */
    void release(String instanceId);

    /**
     * Adapts an {@link EngineProvider}. Locale is ignored; the host factory already
     * built the adapter context.
     *
     * @param engines host engine cache
     * @return factory that delegates to {@code engines}
     */
    public static LoomMcpEngineFactory of(EngineProvider<ScenarioEngine> engines) {
        Objects.requireNonNull(engines, "engines");
        return new LoomMcpEngineFactory() {
            @Override
            public ScenarioEngine create(String instanceId, Locale locale) {
                return engines.forInstance(instanceId);
            }

            @Override
            public void release(String instanceId) {
                engines.release(instanceId);
            }
        };
    }

    /**
     * Factory that creates engines and ignores {@link #release(String)}.
     *
     * @param factory creates one engine per instance and locale
     * @return factory with a no-op release
     */
    public static LoomMcpEngineFactory of(BiFunction<String, Locale, ScenarioEngine> factory) {
        Objects.requireNonNull(factory, "factory");
        return new LoomMcpEngineFactory() {
            @Override
            public ScenarioEngine create(String instanceId, Locale locale) {
                return factory.apply(instanceId, locale);
            }

            @Override
            public void release(String instanceId) {
                // Hosts that need cache eviction should implement this interface directly.
            }
        };
    }
}
