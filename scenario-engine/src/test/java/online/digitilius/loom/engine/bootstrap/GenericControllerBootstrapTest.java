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

import online.digitilius.loom.engine.annotation.Action;
import online.digitilius.loom.engine.annotation.ScenarioController;
import online.digitilius.loom.engine.choice.ChoiceProviderRegistry;
import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.fragment.FragmentRegistry;
import online.digitilius.loom.engine.load.ScenarioLoadRegistry;
import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.model.ScenarioStep;
import online.digitilius.loom.engine.model.dsl.ResolvableText;
import online.digitilius.loom.engine.model.dsl.ScenarioRow;
import online.digitilius.loom.engine.model.dsl.ScenarioTextItem;
import online.digitilius.loom.engine.parse.ScenarioParseException;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.registry.ScenarioControllerRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GenericControllerBootstrapTest {

    @Test
    void genericControllerHandlesContributedScenario() {
        try (AnnotationConfigApplicationContext context = createContext(
                TestHomeScenarioController.class,
                GenericQuizScenarioController.class,
                ChallengeContributor.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();

            ScenarioRegistry registry = context.getBean(ScenarioRegistry.class);
            ScenarioControllerRegistry controllerRegistry = context.getBean(ScenarioControllerRegistry.class);
            ScenarioHandlerRegistry handlerRegistry = context.getBean(ScenarioHandlerRegistry.class);
            Object generic = context.getBean(GenericQuizScenarioController.class);

            assertEquals("challenge-x", registry.require("challenge-x").id());
            assertSame(generic, controllerRegistry.find("challenge-x").orElseThrow());
            assertTrue(handlerRegistry.findAction("challenge-x", "answer").isPresent());
            assertTrue(handlerRegistry.findActionExact("challenge-x", "answer").isEmpty());
            assertTrue(handlerRegistry.findActionExact(ScenarioHandlerRegistry.GENERIC_SCENARIO_ID, "answer").isPresent());
        }
    }

    @Test
    void rejectsSecondGenericController() {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.register(BootstrapTestConfiguration.class);
        context.register(GenericQuizScenarioController.class);
        context.register(SecondGenericScenarioController.class);
        try {
            ScenarioParseException ex = assertThrows(ScenarioParseException.class, context::refresh);
            assertTrue(ex.getMessage().contains("Only one @ScenarioController(generic = true) is allowed"));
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

    @ScenarioController(generic = true)
    static class GenericQuizScenarioController {
        @Action("answer")
        ControllerResult answer() {
            return ControllerResult.stay();
        }
    }

    @ScenarioController(generic = true)
    static class SecondGenericScenarioController {
    }

    @Component
    static class ChallengeContributor implements ScenarioDefinitionContributor {
        @Override
        public void contribute(ScenarioRegistrationContext context) {
            context.register(new ScenarioDefinition(
                    "challenge-x",
                    "main",
                    false,
                    Map.of("main", new ScenarioStep(
                            List.of(new ScenarioRow(List.of(new ScenarioTextItem(ResolvableText.literal("Q"))))),
                            List.of(),
                            null))));
        }
    }

    @Configuration
    @Import({ScenarioRegistry.class, ScenarioControllerRegistry.class, ScenarioHandlerRegistry.class,
            ChoiceProviderRegistry.class, FragmentRegistry.class, ScenarioLoadRegistry.class, online.digitilius.loom.engine.context.ContextCodec.class, online.digitilius.loom.engine.context.ContextKeyRegistry.class, ScenarioBootstrap.class})
    static class BootstrapTestConfiguration {
    }
}
