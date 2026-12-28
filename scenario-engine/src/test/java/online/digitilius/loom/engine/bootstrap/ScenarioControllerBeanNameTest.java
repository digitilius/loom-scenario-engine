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
import online.digitilius.loom.engine.choice.ChoiceProviderRegistry;
import online.digitilius.loom.engine.fragment.FragmentRegistry;
import online.digitilius.loom.engine.load.ScenarioLoadRegistry;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.registry.ScenarioControllerRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.stereotype.Component;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * The scenario id of {@code @ScenarioController} and the name of the controller bean are
 * independent: the id binds the controller to its scenario, and the bean name stays whatever
 * Spring would give the class, unless the host names the bean itself.
 */
class ScenarioControllerBeanNameTest {

    @Test
    void bindsTheControllerByIdAndLeavesTheBeanNameToSpring() {
        try (AnnotationConfigApplicationContext context = createContext(TestHomeScenarioController.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();

            assertEquals(List.of("testHomeScenarioController"),
                    List.of(context.getBeanNamesForType(TestHomeScenarioController.class)));
            assertFalse(context.containsBean("home"));
            assertSame(context.getBean(TestHomeScenarioController.class),
                    context.getBean(ScenarioControllerRegistry.class).find("home").orElseThrow());
        }
    }

    @Test
    void bindsTheControllerByIdUnderAHostChosenBeanName() {
        try (AnnotationConfigApplicationContext context = createContext(NamedHomeScenarioController.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();

            assertEquals(List.of("customHomeBean"),
                    List.of(context.getBeanNamesForType(NamedHomeScenarioController.class)));
            assertSame(context.getBean(NamedHomeScenarioController.class),
                    context.getBean(ScenarioControllerRegistry.class).find("home").orElseThrow());
            assertEquals("home", context.getBean(ScenarioRegistry.class).require("home").id());
        }
    }

    private static AnnotationConfigApplicationContext createContext(Class<?> controller) {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.register(BeanNameTestConfiguration.class);
        context.register(controller);
        context.refresh();
        return context;
    }

    @ScenarioController(id = "home")
    @ScenarioDescriptor("classpath:/scenarios/scenario-test-home.yaml")
    @Component("customHomeBean")
    static class NamedHomeScenarioController {
    }

    @Configuration
    @Import({ScenarioRegistry.class, ScenarioControllerRegistry.class, ScenarioHandlerRegistry.class,
            ChoiceProviderRegistry.class, FragmentRegistry.class, ScenarioLoadRegistry.class, online.digitilius.loom.engine.context.ContextCodec.class, online.digitilius.loom.engine.context.ContextKeyRegistry.class, ScenarioBootstrap.class})
    static class BeanNameTestConfiguration {
    }
}
