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
import online.digitilius.loom.engine.choice.ChoiceProviderRegistry;
import online.digitilius.loom.engine.engine.ScenarioDiagnostics;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.registry.ScenarioControllerRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class EngineAutoConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    EngineAutoConfiguration.class,
                    ScenarioDiagnosticsAutoConfiguration.class,
                    ScenarioMicrometerDiagnosticsAutoConfiguration.class))
            .withPropertyValues("scenario.engine.require-root=false");

    @Test
    void registersEngineInfrastructure() {
        contextRunner.run(context -> {
            assertThat(context).hasSingleBean(EngineConfiguration.class);
            assertThat(context).hasSingleBean(ScenarioRegistry.class);
            assertThat(context).hasSingleBean(ScenarioControllerRegistry.class);
            assertThat(context).hasSingleBean(ChoiceProviderRegistry.class);
            assertThat(context).hasSingleBean(Slf4jScenarioDiagnostics.class);
            assertThat(context).doesNotHaveBean(MicrometerScenarioDiagnostics.class);
            assertThat(context.getBean(ScenarioDiagnostics.class))
                    .isInstanceOf(DeferredScenarioDiagnostics.class);
        });
    }

    @Test
    void registersMicrometerDiagnosticsWhenMeterRegistryIsPresent() {
        contextRunner
                .withBean(SimpleMeterRegistry.class, SimpleMeterRegistry::new)
                .run(context -> {
                    assertThat(context).hasSingleBean(MicrometerScenarioDiagnostics.class);
                    assertThat(context).hasSingleBean(Slf4jScenarioDiagnostics.class);
                    assertThat(context.getBean(ScenarioDiagnostics.class))
                            .isInstanceOf(DeferredScenarioDiagnostics.class);
                });
    }

    @Test
    void backsOffWhenEngineConfigurationIsProvidedByTheApplication() {
        contextRunner
                .withUserConfiguration(EngineConfiguration.class)
                .run(context -> {
                    assertThat(context).hasSingleBean(EngineConfiguration.class);
                    assertThat(context).doesNotHaveBean(EngineAutoConfiguration.class);
                    assertThat(context.getBean(ScenarioDiagnostics.class))
                            .isInstanceOf(DeferredScenarioDiagnostics.class);
                });
    }
}
