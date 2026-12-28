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

package online.digitilius.loom.cafe;

import online.digitilius.loom.engine.adapter.ControlBinding;
import online.digitilius.loom.engine.adapter.EngineProvider;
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
import java.util.function.Consumer;

/**
 * One stateful engine per {@code instanceId}, bounded, with {@link ControlBinding#unbind} on eviction.
 */
public final class ScenarioEngineFactory implements EngineProvider<ScenarioEngine> {

    public static final int DEFAULT_MAX_ENGINES = 64;

    private final LruEngineProvider<ScenarioEngine> engines;

    public ScenarioEngineFactory(
            ScenarioRegistry scenarios,
            ScenarioStore store,
            ScenarioTransitionAlgorithmFactory transitions,
            ChoiceOptionsResolver choices,
            InputParserRegistry parsers,
            InputValidatorRegistry validators,
            List<Countable> countables,
            ControlBinding binding
    ) {
        this(scenarios, store, transitions, choices, parsers, validators, countables, binding,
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
            ControlBinding binding,
            ScenarioDiagnostics diagnostics
    ) {
        this(scenarios, store, transitions, choices, parsers, validators, countables, binding,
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
            ControlBinding binding,
            ScenarioDiagnostics diagnostics,
            ScenarioLoadRegistry loadRegistry
    ) {
        this(scenarios, store, transitions, choices, parsers, validators, countables, binding,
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
            ControlBinding binding,
            ScenarioDiagnostics diagnostics,
            ScenarioLoadRegistry loadRegistry,
            int maxEngines
    ) {
        this(scenarios, store, transitions, choices, parsers, validators, countables, binding,
                diagnostics, loadRegistry, maxEngines, null);
    }

    public ScenarioEngineFactory(
            ScenarioRegistry scenarios,
            ScenarioStore store,
            ScenarioTransitionAlgorithmFactory transitions,
            ChoiceOptionsResolver choices,
            InputParserRegistry parsers,
            InputValidatorRegistry validators,
            List<Countable> countables,
            ControlBinding binding,
            ScenarioDiagnostics diagnostics,
            ScenarioLoadRegistry loadRegistry,
            int maxEngines,
            Consumer<String> onEvicted
    ) {
        Objects.requireNonNull(scenarios, "scenarios");
        Objects.requireNonNull(store, "store");
        Objects.requireNonNull(transitions, "transitions");
        Objects.requireNonNull(choices, "choices");
        Objects.requireNonNull(parsers, "parsers");
        Objects.requireNonNull(validators, "validators");
        List<Countable> safeCountables = List.copyOf(countables);
        Objects.requireNonNull(binding, "binding");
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
                        safeLoadRegistry),
                binding,
                onEvicted);
    }

    @Override
    public ScenarioEngine forInstance(String instanceId) {
        return engines.forInstance(instanceId);
    }

    @Override
    public void release(String instanceId) {
        engines.release(instanceId);
    }
}
