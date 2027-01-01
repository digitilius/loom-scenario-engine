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

import online.digitilius.loom.engine.engine.CompositeScenarioDiagnostics;
import online.digitilius.loom.engine.engine.NoOpScenarioDiagnostics;
import online.digitilius.loom.engine.engine.ScenarioDiagnostics;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.util.ArrayList;
import java.util.List;

@AutoConfiguration(after = EngineAutoConfiguration.class)
@ConditionalOnClass(ScenarioDiagnostics.class)
@ConditionalOnMissingBean(value = ScenarioDiagnostics.class, ignored = NoOpScenarioDiagnostics.class)
public class ScenarioDiagnosticsAutoConfiguration {

    private static final String MICROMETER_DIAGNOSTICS =
            "online.digitilius.loom.autoconfigure.engine.MicrometerScenarioDiagnostics";

    @Bean(autowireCandidate = false)
    @ConditionalOnMissingBean(Slf4jScenarioDiagnostics.class)
    Slf4jScenarioDiagnostics slf4jScenarioDiagnostics() {
        return new Slf4jScenarioDiagnostics();
    }

    @Bean
    @Primary
    ScenarioDiagnostics scenarioDiagnostics(
            ObjectProvider<Slf4jScenarioDiagnostics> slf4j,
            ApplicationContext context
    ) {
        return new DeferredScenarioDiagnostics(() -> {
            List<ScenarioDiagnostics> listeners = new ArrayList<>();
            slf4j.ifAvailable(listeners::add);
            addIfPresent(context, listeners, MICROMETER_DIAGNOSTICS);
            return CompositeScenarioDiagnostics.of(listeners);
        });
    }

    private static void addIfPresent(
            ApplicationContext context,
            List<ScenarioDiagnostics> listeners,
            String className
    ) {
        try {
            Class<?> type = Class.forName(className);
            Object bean = context.getBeanProvider(type).getIfAvailable();
            if (bean instanceof ScenarioDiagnostics diagnostics) {
                listeners.add(diagnostics);
            }
        } catch (ClassNotFoundException ignored) {
            // Optional Micrometer listener is absent from the classpath.
        }
    }
}