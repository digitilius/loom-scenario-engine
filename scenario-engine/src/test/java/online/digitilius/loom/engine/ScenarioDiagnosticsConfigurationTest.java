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

package online.digitilius.loom.engine;

import online.digitilius.loom.ScenarioDiagnosticsConfiguration;
import online.digitilius.loom.engine.engine.NoOpScenarioDiagnostics;
import online.digitilius.loom.engine.engine.ScenarioDiagnostics;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;

class ScenarioDiagnosticsConfigurationTest {

    @Test
    void fallbackConfigurationProvidesNoOpDiagnostics() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.register(ScenarioDiagnosticsConfiguration.class);
            context.refresh();

            assertInstanceOf(
                    NoOpScenarioDiagnostics.class,
                    context.getBean(ScenarioDiagnostics.class));
        }
    }

    @Test
    void hostDiagnosticsBeanWinsOverCoreFallback() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.register(WithHostDiagnostics.class);
            context.refresh();

            ScenarioDiagnostics diagnostics = context.getBean(ScenarioDiagnostics.class);
            assertInstanceOf(HostDiagnostics.class, diagnostics);
            assertSame(context.getBean("hostScenarioDiagnostics"), diagnostics);
        }
    }

    @Configuration
    @Import(ScenarioDiagnosticsConfiguration.class)
    static class WithHostDiagnostics {

        @Bean
        ScenarioDiagnostics hostScenarioDiagnostics() {
            return new HostDiagnostics();
        }
    }

    static final class HostDiagnostics implements ScenarioDiagnostics {
    }
}