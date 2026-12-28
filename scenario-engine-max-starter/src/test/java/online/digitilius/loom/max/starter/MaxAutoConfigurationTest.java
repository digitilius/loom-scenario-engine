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

package online.digitilius.loom.max.starter;

import online.digitilius.loom.autoconfigure.engine.EngineAutoConfiguration;
import online.digitilius.loom.engine.adapter.EngineProvider;
import online.digitilius.loom.engine.engine.ScenarioEngine;
import online.digitilius.loom.max.MaxAdapter;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

class MaxAutoConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(MaxAutoConfiguration.class))
            .withUserConfiguration(TestEngines.class);

    @Test
    void disabledByDefault() {
        contextRunner.run(context -> assertThat(context).doesNotHaveBean(MaxAdapter.class));
    }

    @Test
    void failsWhenTokenMissing() {
        contextRunner
                .withPropertyValues("loom.max.enabled=true")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void enablesPollingMode() {
        contextRunner
                .withPropertyValues("loom.max.enabled=true", "loom.max.token=secret", "loom.max.mode=polling")
                .run(context -> {
                    assertThat(context).hasSingleBean(MaxAdapter.class);
                    assertThat(context).doesNotHaveBean(MaxWebhookController.class);
                    assertThat(context).hasBean("maxEngineInstanceEvicted");
                });
    }

    @Test
    void enablesWebhookControllerInServletApp() {
        new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        MaxAutoConfiguration.class,
                        MaxWebhookAutoConfiguration.class,
                        MaxWebhookExecutorConfiguration.class))
                .withUserConfiguration(TestEngines.class)
                .withPropertyValues(
                        "loom.max.enabled=true",
                        "loom.max.token=secret",
                        "loom.max.mode=webhook",
                        "loom.max.webhook.secret=secret-12345")
                .run(context -> assertThat(context).hasSingleBean(MaxWebhookController.class));
    }

    @Test
    void engineStarterDoesNotPullMax() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(EngineAutoConfiguration.class))
                .withPropertyValues("scenario.engine.require-root=false")
                .run(context -> assertThat(context).doesNotHaveBean(MaxAdapter.class));
    }

    @Configuration
    static class TestEngines {
        @Bean
        EngineProvider<ScenarioEngine> testEngineProvider() {
            return new EngineProvider<>() {
                @Override
                public ScenarioEngine forInstance(String instanceId) {
                    throw new UnsupportedOperationException("test");
                }

                @Override
                public void release(String instanceId) {
                }
            };
        }
    }
}
