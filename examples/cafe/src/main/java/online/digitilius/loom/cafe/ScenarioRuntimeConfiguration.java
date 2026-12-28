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
import online.digitilius.loom.engine.adapter.InMemoryControlBinding;
import online.digitilius.loom.max.starter.MaxProperties;
import online.digitilius.loom.engine.choice.ChoiceOptionsResolver;
import online.digitilius.loom.engine.choice.Countable;
import online.digitilius.loom.engine.engine.ScenarioDiagnostics;
import online.digitilius.loom.engine.engine.ScenarioTransitionAlgorithmFactory;
import online.digitilius.loom.engine.load.ScenarioLoadRegistry;
import online.digitilius.loom.engine.input.InputParserRegistry;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.store.InMemoryScenarioStore;
import online.digitilius.loom.engine.store.ScenarioStore;
import online.digitilius.loom.engine.validation.InputValidatorRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.function.Consumer;

@Configuration(proxyBeanMethods = false)
public class ScenarioRuntimeConfiguration {

    @Bean
    ScenarioStore scenarioStore() {
        return new InMemoryScenarioStore();
    }

    @Bean
    ControlBinding controlBinding() {
        return new InMemoryControlBinding();
    }

    @Bean
    ScenarioEngineFactory scenarioEngineFactory(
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
            ObjectProvider<MaxProperties> maxProperties,
            @Qualifier("maxEngineInstanceEvicted") ObjectProvider<Consumer<String>> maxEngineInstanceEvicted
    ) {
        int maxEngines = maxProperties.stream()
                .findFirst()
                .map(MaxProperties::getMaxInstances)
                .orElse(ScenarioEngineFactory.DEFAULT_MAX_ENGINES);
        Consumer<String> onEvicted = maxEngineInstanceEvicted.getIfAvailable();
        return new ScenarioEngineFactory(
                scenarios,
                store,
                transitions,
                choices,
                parsers,
                validators,
                countables,
                binding,
                diagnostics,
                loadRegistry,
                maxEngines,
                onEvicted
        );
    }
}
