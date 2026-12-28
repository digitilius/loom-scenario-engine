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

import online.digitilius.loom.engine.annotation.ScenarioController;
import online.digitilius.loom.engine.annotation.ScenarioDescriptor;
import online.digitilius.loom.engine.fragment.FragmentRegistry;
import online.digitilius.loom.engine.load.ScenarioLoadRegistry;
import online.digitilius.loom.engine.model.action.CancelAction;
import online.digitilius.loom.engine.model.dsl.ScenarioButtonItem;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.choice.ChoiceProviderRegistry;
import online.digitilius.loom.engine.registry.ScenarioControllerRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.stereotype.Component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScenarioBootstrapFragmentTest {

    @Test
    void expandsClasspathFragmentsDuringBootstrap() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.register(BootstrapTestConfiguration.class, FragmentHomeScenarioController.class);
            context.refresh();

            ScenarioRegistry registry = context.getBean(ScenarioRegistry.class);
            FragmentRegistry fragmentRegistry = context.getBean(FragmentRegistry.class);

            assertTrue(fragmentRegistry.isFrozen());
            assertTrue(fragmentRegistry.find("nav.cancel").isPresent());

            ScenarioButtonItem button = (ScenarioButtonItem) registry.require("home")
                    .steps().get("main").actions().get(0).items().get(0);
            assertEquals(new CancelAction(), button.action());
        }
    }

    @Component
    @ScenarioController(id = "home")
    @ScenarioDescriptor("classpath:/fragment-bootstrap/scenario-fragment-home.yaml")
    static class FragmentHomeScenarioController {
    }

    @Configuration
    @Import({ScenarioRegistry.class, ScenarioControllerRegistry.class, ScenarioHandlerRegistry.class,
            ChoiceProviderRegistry.class, FragmentRegistry.class, ScenarioLoadRegistry.class, online.digitilius.loom.engine.context.ContextCodec.class, online.digitilius.loom.engine.context.ContextKeyRegistry.class, ScenarioBootstrap.class})
    static class BootstrapTestConfiguration {
    }
}
