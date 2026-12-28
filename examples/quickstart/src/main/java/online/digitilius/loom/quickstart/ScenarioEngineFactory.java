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

package online.digitilius.loom.quickstart;

import online.digitilius.loom.engine.adapter.LruEngineProvider;
import online.digitilius.loom.engine.adapter.SimpleAdapterContext;
import online.digitilius.loom.engine.choice.ChoiceOptionsResolver;
import online.digitilius.loom.engine.choice.Countable;
import online.digitilius.loom.engine.engine.ScenarioDiagnostics;
import online.digitilius.loom.engine.engine.ScenarioEngine;
import online.digitilius.loom.engine.engine.ScenarioTransitionAlgorithmFactory;
import online.digitilius.loom.engine.load.ScenarioLoadRegistry;
import online.digitilius.loom.engine.input.InputParserRegistry;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.store.ScenarioStore;
import online.digitilius.loom.engine.validation.InputValidatorRegistry;

import java.util.List;
import java.util.Objects;

/**
 * Creates one stateful {@link ScenarioEngine} per {@code instanceId} and keeps a bounded number of
 * them alive.
 *
 * <p>Eviction is safe because the engine holds no state the store does not: the next engine for the
 * same id restores its stack from the {@link ScenarioStore}. Dropping the least recently used engine
 * is therefore only a cache decision, and without it a host that serves many conversations keeps one
 * engine per conversation forever.</p>
 *
 * <p>The cache is guarded by the instance monitor rather than being a concurrent map: access order
 * has to be updated together with the lookup, and an adapter must anyway avoid two engine objects
 * dispatching the same id at once.</p>
 */
public final class ScenarioEngineFactory {

    /**
     * Small on purpose: a CLI has one conversation, and a real host picks a bound from its own
     * memory budget. The CLI reaches {@link #release(String)} rather than this limit.
     */
    public static final int DEFAULT_MAX_ENGINES = 64;

    private final LruEngineProvider<ScenarioEngine> engines;

    public ScenarioEngineFactory(
            ScenarioRegistry scenarios,
            ScenarioStore store,
            ScenarioTransitionAlgorithmFactory transitions,
            ChoiceOptionsResolver choices,
            InputParserRegistry parsers,
            InputValidatorRegistry validators,
            List<Countable> countables
    ) {
        this(scenarios, store, transitions, choices, parsers, validators, countables,
                ScenarioDiagnostics.noop(), new ScenarioLoadRegistry(), DEFAULT_MAX_ENGINES);
    }

    public ScenarioEngineFactory(
            ScenarioRegistry scenarios,
            ScenarioStore store,
            ScenarioTransitionAlgorithmFactory transitions,
            ChoiceOptionsResolver choices,
            InputParserRegistry parsers,
            InputValidatorRegistry validators,
            List<Countable> countables,
            ScenarioDiagnostics diagnostics
    ) {
        this(scenarios, store, transitions, choices, parsers, validators, countables,
                diagnostics, new ScenarioLoadRegistry(), DEFAULT_MAX_ENGINES);
    }

    public ScenarioEngineFactory(
            ScenarioRegistry scenarios,
            ScenarioStore store,
            ScenarioTransitionAlgorithmFactory transitions,
            ChoiceOptionsResolver choices,
            InputParserRegistry parsers,
            InputValidatorRegistry validators,
            List<Countable> countables,
            ScenarioDiagnostics diagnostics,
            ScenarioLoadRegistry loadRegistry
    ) {
        this(scenarios, store, transitions, choices, parsers, validators, countables,
                diagnostics, loadRegistry, DEFAULT_MAX_ENGINES);
    }

    public ScenarioEngineFactory(
            ScenarioRegistry scenarios,
            ScenarioStore store,
            ScenarioTransitionAlgorithmFactory transitions,
            ChoiceOptionsResolver choices,
            InputParserRegistry parsers,
            InputValidatorRegistry validators,
            List<Countable> countables,
            ScenarioDiagnostics diagnostics,
            ScenarioLoadRegistry loadRegistry,
            int maxEngines
    ) {
        Objects.requireNonNull(scenarios, "scenarios");
        Objects.requireNonNull(store, "store");
        Objects.requireNonNull(transitions, "transitions");
        Objects.requireNonNull(choices, "choices");
        Objects.requireNonNull(parsers, "parsers");
        Objects.requireNonNull(validators, "validators");
        List<Countable> safeCountables = List.copyOf(countables);
        ScenarioDiagnostics safeDiagnostics = diagnostics == null ? ScenarioDiagnostics.noop() : diagnostics;
        ScenarioLoadRegistry safeLoadRegistry = loadRegistry == null ? new ScenarioLoadRegistry() : loadRegistry;
        this.engines = new LruEngineProvider<>(
                maxEngines,
                id -> new ScenarioEngine(
                        scenarios,
                        store,
                        transitions.create(),
                        SimpleAdapterContext.of(id),
                        choices,
                        parsers,
                        validators,
                        safeCountables,
                        safeDiagnostics,
                        safeLoadRegistry));
    }

    public ScenarioEngine forInstance(String instanceId) {
        return engines.forInstance(instanceId);
    }

    /**
     * Drops the engine of a finished session. The stack stays in the store, so the same id can be
     * served again later; only the in-memory engine goes away.
     */
    public void release(String instanceId) {
        engines.release(instanceId);
    }
}
