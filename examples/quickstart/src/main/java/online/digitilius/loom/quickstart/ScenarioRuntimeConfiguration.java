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
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration(proxyBeanMethods = false)
public class ScenarioRuntimeConfiguration {

    @Bean
    ScenarioStore scenarioStore() {
        return new InMemoryScenarioStore();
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
            ScenarioDiagnostics diagnostics,
            ScenarioLoadRegistry loadRegistry
    ) {
        return new ScenarioEngineFactory(
                scenarios,
                store,
                transitions,
                choices,
                parsers,
                validators,
                countables,
                diagnostics,
                loadRegistry
        );
    }
}
