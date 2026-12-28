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
import online.digitilius.loom.engine.parse.ScenarioParseException;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.choice.ChoiceProviderRegistry;
import online.digitilius.loom.engine.registry.ScenarioControllerRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScenarioBootstrapTest {

    @Test
    void registersDefinitionsAndControllers() {
        try (AnnotationConfigApplicationContext context = createContext(TestHomeScenarioController.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();

            ScenarioRegistry registry = context.getBean(ScenarioRegistry.class);
            ScenarioControllerRegistry controllerRegistry = context.getBean(ScenarioControllerRegistry.class);
            ScenarioHandlerRegistry handlerRegistry = context.getBean(ScenarioHandlerRegistry.class);

            assertEquals("home", registry.requireRoot().id());
            assertTrue(registry.isFrozen());
            assertTrue(controllerRegistry.isFrozen());
            assertTrue(handlerRegistry.findStepEnter("home", "main").isEmpty());
            assertTrue(controllerRegistry.find("home").isPresent());
        }
    }

    @Test
    void failsWhenDescriptorMissing() {
        assertBootstrapFailure(MissingDescriptorScenarioController.class, "Missing @ScenarioDescriptor");
    }

    @Test
    void failsWhenScenarioIdMismatch() {
        assertBootstrapFailure(MismatchIdScenarioController.class, "Scenario id mismatch");
    }

    @Test
    void failsWhenDescriptorMissingOnClasspath() {
        assertBootstrapFailure(UnreadableDescriptorScenarioController.class, "Scenario descriptor not found");
    }

    @Test
    void failsWhenOnStepEnterDoesNotMatchScenarioStep() {
        assertBootstrapFailure(
                UnknownStepEnterScenarioController.class,
                "@OnStepEnter \"extra\" on "
                        + UnknownStepEnterScenarioController.class.getName()
                        + "#onExtra does not match a step of scenario home");
    }

    @Test
    void onReturnStepIdIsNotCheckedAgainstScenarioSteps() {
        try (AnnotationConfigApplicationContext context = createContext(OnReturnUnknownStepScenarioController.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();
            assertTrue(context.getBean(ScenarioHandlerRegistry.class)
                    .findOnReturn("home", "not-a-declared-step", "child").isPresent());
        }
    }

    private static void assertBootstrapFailure(Class<?> controller, String expectedMessagePart) {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.register(BootstrapTestConfiguration.class);
        context.register(controller);
        try {
            ScenarioParseException ex = assertThrows(ScenarioParseException.class, context::refresh);
            assertTrue(ex.getMessage().contains(expectedMessagePart));
        } finally {
            context.close();
        }
    }

    private static AnnotationConfigApplicationContext createContext(Class<?>... controllers) {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.register(BootstrapTestConfiguration.class);
        for (Class<?> controller : controllers) {
            context.register(controller);
        }
        context.refresh();
        return context;
    }

    @Configuration
    @Import({ScenarioRegistry.class, ScenarioControllerRegistry.class, ScenarioHandlerRegistry.class,
            ChoiceProviderRegistry.class, FragmentRegistry.class, ScenarioLoadRegistry.class, online.digitilius.loom.engine.context.ContextCodec.class, online.digitilius.loom.engine.context.ContextKeyRegistry.class, ScenarioBootstrap.class})
    static class BootstrapTestConfiguration {
    }
}
