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

package online.digitilius.loom.autoconfigure.engine;

import online.digitilius.loom.engine.EngineConfiguration;
import online.digitilius.loom.engine.choice.ChoiceOptionsResolver;
import online.digitilius.loom.engine.engine.NoOpScenarioDiagnostics;
import online.digitilius.loom.engine.engine.ScenarioDiagnostics;
import online.digitilius.loom.engine.engine.ScenarioTransitionAlgorithmFactory;
import online.digitilius.loom.engine.input.InputParserRegistry;
import online.digitilius.loom.engine.load.ScenarioLoadRegistry;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.store.InMemoryScenarioStore;
import online.digitilius.loom.engine.store.ScenarioStore;
import online.digitilius.loom.engine.validation.InputValidatorRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

class ScenarioDiagnosticsAutoConfigurationTest {

    private static final AutoConfigurations STARTER_AUTO_CONFIG = AutoConfigurations.of(
            EngineAutoConfiguration.class,
            ScenarioDiagnosticsAutoConfiguration.class,
            ScenarioMicrometerDiagnosticsAutoConfiguration.class);

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(STARTER_AUTO_CONFIG)
            .withPropertyValues("scenario.engine.require-root=false");

    @Test
    void starterOnlyProvidesCompositeDiagnostics() {
        contextRunner.run(context -> {
            assertThat(context).hasSingleBean(Slf4jScenarioDiagnostics.class);
            assertThat(context.getBean(ScenarioDiagnostics.class))
                    .isInstanceOf(DeferredScenarioDiagnostics.class);
        });
    }

    @Test
    void manualImportWithoutStarterAutoconfigUsesCoreNoOp() {
        new ApplicationContextRunner()
                .withUserConfiguration(EngineConfiguration.class)
                .withPropertyValues("scenario.engine.require-root=false")
                .run(context -> {
                    assertThat(context).doesNotHaveBean(Slf4jScenarioDiagnostics.class);
                    assertThat(context.getBean(ScenarioDiagnostics.class))
                            .isInstanceOf(NoOpScenarioDiagnostics.class);
                    assertThat(context).hasSingleBean(ScenarioTransitionAlgorithmFactory.class);
                });
    }

    @Test
    void manualImportWithStarterUsesCompositeAndContextStarts() {
        contextRunner
                .withUserConfiguration(ManualEngineImportWithFactory.class)
                .run(context -> {
                    assertThat(context).doesNotHaveBean(EngineAutoConfiguration.class);
                    assertThat(context).hasSingleBean(EngineConfiguration.class);
                    assertThat(context).hasSingleBean(Slf4jScenarioDiagnostics.class);
                    assertThat(context.getBean(ScenarioDiagnostics.class))
                            .isInstanceOf(DeferredScenarioDiagnostics.class);
                    assertThat(context).hasSingleBean(DomusStyleEngineFactory.class);
                });
    }

    @Test
    void hostDiagnosticsWinsWithStarterOnly() {
        contextRunner
                .withUserConfiguration(HostDiagnosticsConfig.class)
                .run(context -> {
                    assertThat(context).doesNotHaveBean(Slf4jScenarioDiagnostics.class);
                    assertThat(context).hasSingleBean(HostDiagnostics.class);
                    assertThat(context.getBean(ScenarioDiagnostics.class)).isInstanceOf(HostDiagnostics.class);
                });
    }

    @Test
    void hostDiagnosticsWinsWithManualImportAndStarter() {
        contextRunner
                .withUserConfiguration(ManualImportAndHostDiagnostics.class)
                .run(context -> {
                    assertThat(context).doesNotHaveBean(Slf4jScenarioDiagnostics.class);
                    assertThat(context.getBean(ScenarioDiagnostics.class)).isInstanceOf(HostDiagnostics.class);
                    assertThat(context).hasSingleBean(DomusStyleEngineFactory.class);
                });
    }

    @Test
    void hostDiagnosticsWinsWithManualImportWithoutStarter() {
        new ApplicationContextRunner()
                .withUserConfiguration(ManualImportAndHostDiagnosticsWithoutStarter.class)
                .withPropertyValues("scenario.engine.require-root=false")
                .run(context -> {
                    assertThat(context.getBean(ScenarioDiagnostics.class)).isInstanceOf(HostDiagnostics.class);
                });
    }

    @Configuration
    @Import(EngineConfiguration.class)
    static class HostDiagnosticsConfig {

        @Bean
        ScenarioDiagnostics hostScenarioDiagnostics() {
            return new HostDiagnostics();
        }
    }

    @Configuration
    @Import({EngineConfiguration.class, RuntimeBeans.class})
    static class ManualImportAndHostDiagnostics {

        @Bean
        ScenarioDiagnostics hostScenarioDiagnostics() {
            return new HostDiagnostics();
        }
    }

    @Configuration
    @Import({EngineConfiguration.class, RuntimeBeans.class})
    static class ManualImportAndHostDiagnosticsWithoutStarter {

        @Bean
        ScenarioDiagnostics hostScenarioDiagnostics() {
            return new HostDiagnostics();
        }
    }

    @Configuration
    @Import({EngineConfiguration.class, RuntimeBeans.class})
    static class ManualEngineImportWithFactory {
    }

    @Configuration
    static class RuntimeBeans {

        @Bean
        ScenarioStore scenarioStore() {
            return new InMemoryScenarioStore();
        }

        @Bean
        DomusStyleEngineFactory domusStyleEngineFactory(
                ScenarioRegistry scenarios,
                ScenarioStore store,
                ScenarioTransitionAlgorithmFactory transitions,
                ChoiceOptionsResolver choices,
                InputParserRegistry parsers,
                InputValidatorRegistry validators,
                ScenarioDiagnostics diagnostics,
                ScenarioLoadRegistry loadRegistry
        ) {
            return new DomusStyleEngineFactory(
                    scenarios,
                    store,
                    transitions,
                    choices,
                    parsers,
                    validators,
                    diagnostics,
                    loadRegistry);
        }
    }

    /**
     * Mirrors a host that constructs engines through the full factory constructor
     * while importing {@link EngineConfiguration} manually.
     */
    static final class DomusStyleEngineFactory {

        private final ScenarioDiagnostics diagnostics;

        DomusStyleEngineFactory(
                ScenarioRegistry scenarios,
                ScenarioStore store,
                ScenarioTransitionAlgorithmFactory transitions,
                ChoiceOptionsResolver choices,
                InputParserRegistry parsers,
                InputValidatorRegistry validators,
                ScenarioDiagnostics diagnostics,
                ScenarioLoadRegistry loadRegistry
        ) {
            this.diagnostics = diagnostics;
        }

        ScenarioDiagnostics diagnostics() {
            return diagnostics;
        }
    }

    static final class HostDiagnostics implements ScenarioDiagnostics {
    }
}
