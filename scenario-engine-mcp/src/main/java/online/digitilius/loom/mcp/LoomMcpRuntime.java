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
import online.digitilius.loom.engine.i18n.ScenarioMessageResolver;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.store.ScenarioStore;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Host-supplied runtime for the Loom MCP server. The host owns the scenario
 * registry, session store, engine factory, and controllers. This module does
 * not start Spring and does not create an in-memory store.
 */
public final class LoomMcpRuntime {

    private final ScenarioRegistry registry;
    private final ScenarioStore store;
    private final LoomMcpEngineFactory engines;
    private final Map<String, Object> controllers;
    private final Set<String> seedAllowlist;
    private final LoomMcpLimits limits;
    private final ScenarioMessageResolver messages;

    private LoomMcpRuntime(Builder builder) {
        this.registry = builder.registry;
        this.store = builder.store;
        this.engines = builder.engines;
        this.controllers = Map.copyOf(builder.controllers);
        this.seedAllowlist = Set.copyOf(builder.seedAllowlist);
        this.limits = LoomMcpLimits.defaults().narrow(builder.limits);
        this.messages = builder.messages;
    }

    /**
     * Starts a builder. Registry, store, engines, and controllers are required.
     *
     * @return empty builder
     */
    public static Builder builder() {
        return new Builder();
    }

    ScenarioRegistry registry() {
        return registry;
    }

    ScenarioStore store() {
        return store;
    }

    LoomMcpEngineFactory engines() {
        return engines;
    }

    /**
     * Controllers keyed by scenario id, as supplied by the host.
     *
     * @return unmodifiable controller map
     */
    public Map<String, Object> controllers() {
        return controllers;
    }

    Set<String> seedAllowlist() {
        return seedAllowlist;
    }

    LoomMcpLimits limits() {
        return limits;
    }

    ScenarioMessageResolver messages() {
        return messages;
    }

    /**
     * Collects host collaborators. {@code seedAllowlist} defaults to empty.
     */
    public static final class Builder {

        private ScenarioRegistry registry;
        private ScenarioStore store;
        private LoomMcpEngineFactory engines;
        private Map<String, Object> controllers = Map.of();
        private Set<String> seedAllowlist = Set.of();
        private LoomMcpLimits limits;
        private ScenarioMessageResolver messages;

        private Builder() {
        }

        /**
         * Scenario definitions the host already loaded.
         *
         * @param registry host registry
         * @return this builder
         */
        public Builder registry(ScenarioRegistry registry) {
            this.registry = Objects.requireNonNull(registry, "registry");
            return this;
        }

        /**
         * Host session store. In-memory stores belong in examples, not in this module.
         *
         * @param store host store
         * @return this builder
         */
        public Builder store(ScenarioStore store) {
            this.store = Objects.requireNonNull(store, "store");
            return this;
        }

        /**
         * Host engine cache.
         *
         * @param engines host factory
         * @return this builder
         */
        public Builder engines(EngineProvider<ScenarioEngine> engines) {
            this.engines = LoomMcpEngineFactory.of(engines);
            return this;
        }

        /**
         * Host engine factory that can apply the session locale.
         *
         * @param engines host factory
         * @return this builder
         */
        public Builder engines(LoomMcpEngineFactory engines) {
            this.engines = Objects.requireNonNull(engines, "engines");
            return this;
        }

        /**
         * Controllers keyed by scenario id. The engine factory must already dispatch to them.
         *
         * @param controllers host controllers
         * @return this builder
         */
        public Builder controllers(Map<String, Object> controllers) {
            this.controllers = controllers == null ? Map.of() : new LinkedHashMap<>(controllers);
            return this;
        }

        /**
         * Session keys {@code loom_start_session} may seed and {@code screen.context} may show.
         * Empty by default. {@code __ui.*} keys are always rejected.
         *
         * @param keys allowed session keys
         * @return this builder
         */
        public Builder seedAllowlist(Set<String> keys) {
            this.seedAllowlist = keys == null ? Set.of() : new LinkedHashSet<>(keys);
            return this;
        }

        /**
         * Narrows the server default ceilings.
         *
         * @param limits host limits
         * @return this builder
         */
        public Builder limits(LoomMcpLimits limits) {
            this.limits = limits;
            return this;
        }

        /**
         * Optional message resolver used when composing screen labels.
         *
         * @param messages host resolver, or {@code null}
         * @return this builder
         */
        public Builder messages(ScenarioMessageResolver messages) {
            this.messages = messages;
            return this;
        }

        /**
         * Builds the runtime.
         *
         * @return runtime
         */
        public LoomMcpRuntime build() {
            Objects.requireNonNull(registry, "registry");
            Objects.requireNonNull(store, "store");
            Objects.requireNonNull(engines, "engines");
            Objects.requireNonNull(controllers, "controllers");
            return new LoomMcpRuntime(this);
        }
    }
}
