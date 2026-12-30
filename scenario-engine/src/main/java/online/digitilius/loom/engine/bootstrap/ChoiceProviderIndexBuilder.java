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

package online.digitilius.loom.engine.bootstrap;

import online.digitilius.loom.engine.annotation.ChoiceSource;
import online.digitilius.loom.engine.choice.ChoiceProvider;
import online.digitilius.loom.engine.choice.ChoiceProviderRegistry;
import online.digitilius.loom.engine.parse.DiagnosticCode;
import online.digitilius.loom.engine.parse.ScenarioParseException;
import org.springframework.context.ApplicationContext;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

final class ChoiceProviderIndexBuilder {

    private ChoiceProviderIndexBuilder() {
    }

    public static void build(ChoiceProviderRegistry registry, ApplicationContext applicationContext) {
        Set<String> globalSourceNames = new HashSet<>();
        Map<String, Object> beans = applicationContext.getBeansWithAnnotation(ChoiceSource.class);
        for (Object bean : beans.values()) {
            if (!(bean instanceof ChoiceProvider provider)) {
                throw BootstrapDiagnostics.exception(
                        DiagnosticCode.BIND_SOURCE,
                        bean.getClass().getName(),
                        "Bean annotated with @ChoiceSource must implement ChoiceProvider: " + bean.getClass().getName());
            }
            ChoiceSource annotation = bean.getClass().getAnnotation(ChoiceSource.class);
            String source = annotation.value();
            if (source == null || source.isBlank()) {
                throw BootstrapDiagnostics.exception(
                        DiagnosticCode.BIND_SOURCE,
                        bean.getClass().getName(),
                        "@ChoiceSource value must not be blank on " + bean.getClass().getName());
            }
            if (!globalSourceNames.add(source)) {
                throw BootstrapDiagnostics.exception(
                        DiagnosticCode.BIND_SOURCE, source, "Duplicate @ChoiceSource name: " + source);
            }
            if (registry.contains(source)) {
                throw BootstrapDiagnostics.exception(
                        DiagnosticCode.BIND_SOURCE, source, "Duplicate @ChoiceSource registration: " + source);
            }
            registry.register(source, provider);
        }
    }
}
