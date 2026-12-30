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
import online.digitilius.loom.engine.model.ChoiceDetailsDefinition;
import online.digitilius.loom.engine.model.ChoiceSourceSpec;
import online.digitilius.loom.engine.model.ScenarioCallDefinition;
import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.model.ScenarioInputDefinition;
import online.digitilius.loom.engine.model.ScenarioInputType;
import online.digitilius.loom.engine.model.ScenarioStep;
import online.digitilius.loom.engine.model.action.CallScenarioAction;
import online.digitilius.loom.engine.model.dsl.ResolvableText;
import online.digitilius.loom.engine.model.dsl.ScenarioButtonItem;
import online.digitilius.loom.engine.model.dsl.ScenarioRow;
import online.digitilius.loom.engine.parse.DiagnosticCode;
import online.digitilius.loom.engine.parse.ScenarioParseException;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.registry.ScenarioControllerRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers {@link ScenarioCallTargetValidator}: a {@code call.id} is a cross-scenario reference,
 * so it is checked after every definition is registered, and again on a hot deploy against the
 * registry plus the definition being published.
 */
class ScenarioCallTargetValidatorTest {

    private static final String CALLS_HOME_YAML = """
            id: caller
            start: main
            steps:
              main:
                body:
                  - row:
                      - text: "Caller"
                call:
                  type: scenario
                  id: home
            """;

    private static final String CALLS_MISSING_YAML = """
            id: caller
            start: main
            steps:
              main:
                body:
                  - row:
                      - text: "Caller"
                call:
                  type: scenario
                  id: missing-target
            """;

    private static final String SELF_CALL_YAML = """
            id: loop
            start: main
            steps:
              main:
                body:
                  - row:
                      - text: "Loop"
                call:
                  type: scenario
                  id: loop
            """;

    @Test
    void acceptsACallToARegisteredScenario() {
        ScenarioRegistry registry = new ScenarioRegistry();
        registry.register(plain("child"));
        registry.register(calling("parent", "child"));

        assertDoesNotThrow(() -> ScenarioCallTargetValidator.validateRegistered(registry));
    }

    @Test
    void rejectsDetailsThatNameAMissingScenario() {
        ScenarioRegistry registry = new ScenarioRegistry();
        registry.register(details("parent", "missing-target", "task.id"));

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> ScenarioCallTargetValidator.validateRegistered(registry));

        assertTrue(ex.getMessage().contains(
                "Choice details references unknown scenario: missing-target"), ex.getMessage());
        assertTrue(ex.getMessage().contains("scenario=parent"), ex.getMessage());
        assertTrue(ex.getMessage().contains("step=main"), ex.getMessage());
        assertTrue(ex.getMessage().contains("path=steps.main.input.details"), ex.getMessage());
        assertEquals(DiagnosticCode.REF_SCENARIO, ex.getCode());
        assertEquals("/steps/main/input/details", ex.getPointer());
    }

    @Test
    @SuppressWarnings("deprecation")
    void acceptsDetailsThatNameARegisteredScenarioAndKeepsGlobalTarget() {
        ScenarioRegistry registry = new ScenarioRegistry();
        registry.register(plain("child"));
        ScenarioDefinition parent = details("parent", "child", "task.id");
        registry.register(parent);

        assertDoesNotThrow(() -> ScenarioCallTargetValidator.validateRegistered(registry));
        assertEquals("task.id", parent.steps().get("main").input().details().globalTarget());
    }

    @Test
    void acceptsDetailsThatNameTheScenarioItself() {
        ScenarioDefinition loop = details("loop", "loop", null);

        assertDoesNotThrow(
                () -> ScenarioCallTargetValidator.validateDefinition(new ScenarioRegistry(), loop));
    }

    @Test
    void rejectsACallToAMissingScenarioAndNamesWhereItSits() {
        ScenarioRegistry registry = new ScenarioRegistry();
        registry.register(calling("parent", "missing-target"));

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> ScenarioCallTargetValidator.validateRegistered(registry));
        assertTrue(ex.getMessage().contains("Call references unknown scenario: missing-target"), ex.getMessage());
        assertTrue(ex.getMessage().contains("scenario=parent"), ex.getMessage());
        assertTrue(ex.getMessage().contains("step=main"), ex.getMessage());
        assertTrue(ex.getMessage().contains("path=steps.main.call.id"), ex.getMessage());
        assertEquals(DiagnosticCode.REF_SCENARIO, ex.getCode());
        assertEquals("/steps/main/call/id", ex.getPointer());
    }

    @Test
    void rejectsAScenarioActionThatNamesAMissingScenario() {
        ScenarioRegistry registry = new ScenarioRegistry();
        registry.register(scenarioAction("parent", "missing-target"));

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> ScenarioCallTargetValidator.validateRegistered(registry));
        assertTrue(ex.getMessage().contains("Scenario action references unknown scenario: missing-target"),
                ex.getMessage());
        assertTrue(ex.getMessage().contains("scenario=parent"), ex.getMessage());
        assertTrue(ex.getMessage().contains("step=main"), ex.getMessage());
        assertEquals(DiagnosticCode.REF_SCENARIO, ex.getCode());
        assertEquals("/steps/main/actions/0/row/0/button/action/id", ex.getPointer());
    }

    @Test
    void acceptsAScenarioActionThatNamesARegisteredScenario() {
        ScenarioRegistry registry = new ScenarioRegistry();
        registry.register(plain("child"));
        registry.register(scenarioAction("parent", "child"));

        assertDoesNotThrow(() -> ScenarioCallTargetValidator.validateRegistered(registry));
    }

    @Test
    void acceptsAScenarioActionThatNamesTheScenarioItself() {
        ScenarioDefinition loop = scenarioAction("loop", "loop");

        assertDoesNotThrow(
                () -> ScenarioCallTargetValidator.validateDefinition(new ScenarioRegistry(), loop));
    }

    @Test
    void registerDoesNotRejectACallWhoseTargetIsNotRegisteredYet() {
        ScenarioRegistry registry = new ScenarioRegistry();
        ScenarioRegistrationContext context = new ScenarioRegistrationContext(registry);

        assertDoesNotThrow(() -> context.register(calling("parent", "child")));
        assertTrue(registry.find("parent").isPresent());

        registry.register(plain("child"));
        assertDoesNotThrow(() -> ScenarioCallTargetValidator.validateRegistered(registry));
    }

    @Test
    void validateASingleDefinitionDoesNotLookAtCallTargets() {
        assertDoesNotThrow(() -> ScenarioModelValidator.validate(calling("parent", "missing-target")));
    }

    @Test
    void acceptsASelfCallOnADefinitionThatIsNotRegisteredYet() {
        ScenarioDefinition loop = calling("loop", "loop");

        assertDoesNotThrow(
                () -> ScenarioCallTargetValidator.validateDefinition(new ScenarioRegistry(), loop));
    }

    @Test
    void checksEveryRegisteredScenarioAndNotOnlyTheFirst() {
        ScenarioRegistry registry = new ScenarioRegistry();
        registry.register(calling("good", "child"));
        registry.register(plain("child"));
        registry.register(calling("bad", "gone"));

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> ScenarioCallTargetValidator.validateRegistered(registry));
        assertTrue(ex.getMessage().contains("scenario=bad"), ex.getMessage());
        assertTrue(ex.getMessage().contains("gone"), ex.getMessage());
    }

    @Test
    void validatesCallTargetsDuringBootstrap() {
        try (AnnotationConfigApplicationContext context = createContext(
                HomeCallsChildController.class, ChildScenarioController.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();

            assertTrue(context.getBean(ScenarioRegistry.class).find("home").isPresent());
            assertTrue(context.getBean(ScenarioRegistry.class).find("child").isPresent());
        }
    }

    @Test
    void aContributorMayRegisterTheCalleeAfterTheCaller() {
        try (AnnotationConfigApplicationContext context = createContext(
                HomeCallsChildController.class, LateChildContributor.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();

            assertTrue(context.getBean(ScenarioRegistry.class).find("child").isPresent());
        }
    }

    @Test
    void failsBootstrapWhenACallTargetWasNeverRegistered() {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.register(BootstrapTestConfiguration.class, HomeCallsMissingController.class);
        try {
            ScenarioParseException ex = assertThrows(ScenarioParseException.class, context::refresh);
            assertTrue(ex.getMessage().contains("Call references unknown scenario: missing-target"), ex.getMessage());
            assertTrue(ex.getMessage().contains("scenario=home"), ex.getMessage());
            assertTrue(ex.getMessage().contains("step=main"), ex.getMessage());
            assertTrue(ex.getMessage().contains("path=steps.main.call.id"), ex.getMessage());
        } finally {
            context.close();
        }
    }

    @Test
    void acceptsAHotDeployWhoseCallTargetIsAlreadyRegistered() {
        try (AnnotationConfigApplicationContext context = createContext(TestHomeScenarioController.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();
            ScenarioHotDeployer deployer = context.getBean(ScenarioHotDeployer.class);

            ScenarioDefinition deployed = deployer.deployYaml(CALLS_HOME_YAML);

            assertTrue(context.getBean(ScenarioRegistry.class).find(deployed.id()).isPresent());
        }
    }

    @Test
    void acceptsAHotDeployOfAScenarioThatCallsItself() {
        try (AnnotationConfigApplicationContext context = createContext(TestHomeScenarioController.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();
            ScenarioHotDeployer deployer = context.getBean(ScenarioHotDeployer.class);

            ScenarioDefinition deployed = deployer.deployYaml(SELF_CALL_YAML);

            assertTrue(context.getBean(ScenarioRegistry.class).find(deployed.id()).isPresent());
        }
    }

    @Test
    void refusesAHotDeployWhoseCallTargetIsNotRegistered() {
        try (AnnotationConfigApplicationContext context = createContext(TestHomeScenarioController.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();
            ScenarioHotDeployer deployer = context.getBean(ScenarioHotDeployer.class);
            ScenarioRegistry registry = context.getBean(ScenarioRegistry.class);

            ScenarioParseException ex = assertThrows(
                    ScenarioParseException.class, () -> deployer.deployYaml(CALLS_MISSING_YAML));
            assertTrue(ex.getMessage().contains("Call references unknown scenario: missing-target"), ex.getMessage());
            assertTrue(ex.getMessage().contains("scenario=caller"), ex.getMessage());
            assertTrue(ex.getMessage().contains("step=main"), ex.getMessage());
            assertTrue(ex.getMessage().contains("path=steps.main.call.id"), ex.getMessage());
            assertTrue(registry.find("caller").isEmpty());
            assertEquals(DiagnosticCode.REF_SCENARIO, ex.getCode());
            assertEquals("/steps/main/call/id", ex.getPointer());
        }
    }

    @Test
    void refusesAHotDeployWhoseScenarioActionIdIsNotRegistered() {
        try (AnnotationConfigApplicationContext context = createContext(TestHomeScenarioController.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();
            ScenarioHotDeployer deployer = context.getBean(ScenarioHotDeployer.class);
            ScenarioRegistry registry = context.getBean(ScenarioRegistry.class);

            ScenarioParseException ex = assertThrows(
                    ScenarioParseException.class, () -> deployer.deployYaml("""
                            id: caller
                            start: main
                            steps:
                              main:
                                body:
                                  - row:
                                      - text: "Caller"
                                actions:
                                  - row:
                                      - button:
                                          text: "Open"
                                          action:
                                            type: scenario
                                            id: missing-target
                            """));
            assertEquals(DiagnosticCode.REF_SCENARIO, ex.getCode());
            assertEquals("/steps/main/actions/0/row/0/button/action/id", ex.getPointer());
            assertTrue(ex.getMessage().contains("Scenario action references unknown scenario: missing-target"),
                    ex.getMessage());
            assertTrue(registry.find("caller").isEmpty());
        }
    }

    @Test
    void aRejectedHotDeployLeavesThePreviousDefinitionServing() {
        try (AnnotationConfigApplicationContext context = createContext(TestHomeScenarioController.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();
            ScenarioHotDeployer deployer = context.getBean(ScenarioHotDeployer.class);
            ScenarioRegistry registry = context.getBean(ScenarioRegistry.class);
            ScenarioDefinition working = deployer.deployYaml(CALLS_HOME_YAML);

            assertThrows(
                    ScenarioParseException.class,
                    () -> deployer.deployYaml(CALLS_MISSING_YAML));

            assertSame(working, registry.require("caller"));
        }
    }

    @Test
    void yamlWithAMissingCallTargetParsesAndFailsAtDeployWithTheModelWording() {
        try (AnnotationConfigApplicationContext context = createContext(TestHomeScenarioController.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();
            ScenarioHotDeployer deployer = context.getBean(ScenarioHotDeployer.class);

            ScenarioDefinition parsed = deployer.parse(CALLS_MISSING_YAML);
            assertNotNull(parsed.steps().get("main"));
            assertNotNull(parsed.steps().get("main").call());

            ScenarioParseException ex = assertThrows(
                    ScenarioParseException.class, () -> deployer.deploy(parsed));
            assertTrue(ex.getMessage().contains("Call references unknown scenario: missing-target"), ex.getMessage());
            assertTrue(ex.getMessage().contains("scenario=caller"), ex.getMessage());
        }
    }

    private static ScenarioDefinition calling(String scenarioId, String targetId) {
        return new ScenarioDefinition(scenarioId, "main", false, Map.of(
                "main", new ScenarioStep(
                        List.of(),
                        List.of(),
                        null,
                        null,
                        new ScenarioCallDefinition(targetId, false))));
    }

    @SuppressWarnings("deprecation")
    private static ScenarioDefinition details(String scenarioId, String targetId, String globalTarget) {
        ScenarioInputDefinition input = new ScenarioInputDefinition(
                ScenarioInputType.CHOICE,
                "task.id",
                ChoiceSourceSpec.providerId("tasks"),
                null,
                null,
                null,
                List.of(),
                null,
                List.of(),
                null,
                new ChoiceDetailsDefinition(targetId, globalTarget),
                null);
        return new ScenarioDefinition(scenarioId, "main", false, Map.of(
                "main", new ScenarioStep(List.of(), List.of(), input)));
    }

    private static ScenarioDefinition plain(String scenarioId) {
        return new ScenarioDefinition(scenarioId, "main", false, Map.of(
                "main", new ScenarioStep(List.of(), List.of(), null)));
    }

    private static ScenarioDefinition scenarioAction(String scenarioId, String targetId) {
        ScenarioButtonItem button = new ScenarioButtonItem(
                ResolvableText.literal("Open"), new CallScenarioAction(targetId));
        return new ScenarioDefinition(scenarioId, "main", false, Map.of(
                "main", new ScenarioStep(List.of(), List.of(new ScenarioRow(List.of(button))), null)));
    }

    private static AnnotationConfigApplicationContext createContext(Class<?>... beans) {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.register(BootstrapTestConfiguration.class);
        for (Class<?> bean : beans) {
            context.register(bean);
        }
        context.refresh();
        return context;
    }

    @Component
    @ScenarioController(id = "home")
    @ScenarioDescriptor("classpath:/call-validator/scenario-home-calls-child.yaml")
    static class HomeCallsChildController {
    }

    @Component
    @ScenarioController(id = "child")
    @ScenarioDescriptor("classpath:/call-validator/scenario-child.yaml")
    static class ChildScenarioController {
    }

    @Component
    @ScenarioController(id = "home")
    @ScenarioDescriptor("classpath:/call-validator/scenario-home-calls-missing.yaml")
    static class HomeCallsMissingController {
    }

    @Component
    @Order(0)
    static class LateChildContributor implements ScenarioDefinitionContributor {
        @Override
        public void contribute(ScenarioRegistrationContext context) {
            context.register(plain("child"));
        }
    }

    @Configuration
    @Import({ScenarioRegistry.class, ScenarioControllerRegistry.class, ScenarioHandlerRegistry.class,
            ChoiceProviderRegistry.class, FragmentRegistry.class, ScenarioLoadRegistry.class, online.digitilius.loom.engine.context.ContextCodec.class, online.digitilius.loom.engine.context.ContextKeyRegistry.class, ScenarioBootstrap.class,
            ScenarioHotDeployer.class})
    static class BootstrapTestConfiguration {
    }
}
