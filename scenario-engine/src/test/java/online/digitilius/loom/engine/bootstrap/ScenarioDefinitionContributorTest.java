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

import online.digitilius.loom.engine.fragment.FragmentRegistry;
import online.digitilius.loom.engine.load.ScenarioLoadRegistry;
import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.model.ScenarioStep;
import online.digitilius.loom.engine.model.dsl.ResolvableText;
import online.digitilius.loom.engine.model.dsl.ScenarioItem;
import online.digitilius.loom.engine.model.dsl.ScenarioRow;
import online.digitilius.loom.engine.model.dsl.ScenarioTextItem;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.choice.ChoiceProviderRegistry;
import online.digitilius.loom.engine.registry.ScenarioControllerRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.MapPropertySource;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScenarioDefinitionContributorTest {

    @Test
    void registersProgrammaticDefinitions() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().getPropertySources().addFirst(
                    new MapPropertySource("test", Map.of("scenario.engine.root", "programmatic-home")));
            context.register(BootstrapTestConfiguration.class, TestContributor.class, ProgrammaticController.class);
            context.refresh();
            context.getBean(ScenarioBootstrap.class).bootstrap();

            ScenarioRegistry registry = context.getBean(ScenarioRegistry.class);
            ScenarioControllerRegistry controllerRegistry = context.getBean(ScenarioControllerRegistry.class);

            assertEquals("programmatic-home", registry.require("programmatic-home").id());
            assertTrue(controllerRegistry.find("programmatic-home").isPresent());
            assertTrue(registry.isFrozen());
        }
    }

    @Component
    @Order(0)
    static class TestContributor implements ScenarioDefinitionContributor {

        @Override
        public void contribute(ScenarioRegistrationContext context) {
            ScenarioDefinition definition = new ScenarioDefinition(
                    "programmatic-home",
                    "main",
                    false,
                    Map.of("main", new ScenarioStep(
                            List.of(new ScenarioRow(List.of(new ScenarioTextItem(ResolvableText.literal("Programmatic"))))),
                            List.of(),
                            null)));
            context.register(definition, new ProgrammaticController());
        }
    }

    static class ProgrammaticController {
    }

    @Configuration
    @Import({ScenarioRegistry.class, ScenarioControllerRegistry.class, ScenarioHandlerRegistry.class,
            ChoiceProviderRegistry.class, FragmentRegistry.class, ScenarioLoadRegistry.class, online.digitilius.loom.engine.context.ContextCodec.class, online.digitilius.loom.engine.context.ContextKeyRegistry.class, ScenarioBootstrap.class})
    static class BootstrapTestConfiguration {
    }
}
