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
import online.digitilius.loom.engine.annotation.ScenarioController;
import online.digitilius.loom.engine.annotation.ScenarioDescriptor;
import online.digitilius.loom.engine.choice.ChoiceProvider;
import online.digitilius.loom.engine.choice.ChoiceProviderContext;
import online.digitilius.loom.engine.choice.ChoiceProviderRegistry;
import online.digitilius.loom.engine.fragment.FragmentRegistry;
import online.digitilius.loom.engine.load.ScenarioLoadRegistry;
import online.digitilius.loom.engine.model.ChoiceOption;
import online.digitilius.loom.engine.model.ChoiceSourceSpec;
import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.model.ScenarioInputDefinition;
import online.digitilius.loom.engine.model.ScenarioInputType;
import online.digitilius.loom.engine.model.ScenarioStep;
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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers {@link ChoiceSourceValidator}: which steps it inspects, what a failure says, and that the
 * same check guards a hot deploy and not only the initial bootstrap.
 */
class ChoiceSourceValidatorTest {

    private static final String CHOICE_YAML = """
            id: picker
            start: pick
            steps:
              pick:
                body:
                  - row:
                      - text: "Pick"
                input:
                  type: choice
                  target: form.color
                  source: colors
            """;

    @Test
    void acceptsAScenarioWhoseSourceIsRegistered() {
        ScenarioRegistry scenarios = new ScenarioRegistry();
        scenarios.register(choiceScenario("picker", "pick", "colors"));
        ChoiceProviderRegistry providers = new ChoiceProviderRegistry();
        providers.register("colors", new EmptyChoiceProvider());

        assertDoesNotThrow(() -> ChoiceSourceValidator.validateRegistered(scenarios, providers));
    }

    @Test
    void rejectsASourceWithoutAProviderAndNamesTheScenarioAndStep() {
        ScenarioRegistry scenarios = new ScenarioRegistry();
        scenarios.register(choiceScenario("picker", "pick", "colors"));

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> ChoiceSourceValidator.validateRegistered(scenarios, new ChoiceProviderRegistry()));
        assertTrue(ex.getMessage().contains("Choice provider not found: source=colors"), ex.getMessage());
        assertTrue(ex.getMessage().contains("scenario=picker"), ex.getMessage());
        assertTrue(ex.getMessage().contains("step=pick"), ex.getMessage());
    }

    @Test
    void checksEveryRegisteredScenarioAndNotOnlyTheFirst() {
        ScenarioRegistry scenarios = new ScenarioRegistry();
        scenarios.register(choiceScenario("good", "pick", "colors"));
        scenarios.register(choiceScenario("bad", "choose", "sizes"));
        ChoiceProviderRegistry providers = new ChoiceProviderRegistry();
        providers.register("colors", new EmptyChoiceProvider());

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> ChoiceSourceValidator.validateRegistered(scenarios, providers));
        assertTrue(ex.getMessage().contains("source=sizes"), ex.getMessage());
        assertTrue(ex.getMessage().contains("scenario=bad"), ex.getMessage());
    }

    @Test
    void ignoresStepsWithoutAChoiceInput() {
        ScenarioRegistry scenarios = new ScenarioRegistry();
        scenarios.register(new ScenarioDefinition("plain", "only", false, Map.of(
                "only", new ScenarioStep(List.of(), List.of(), null),
                "typed", new ScenarioStep(
                        List.of(),
                        List.of(),
                        new ScenarioInputDefinition(ScenarioInputType.TEXT, "form.name")))));

        assertDoesNotThrow(() ->
                ChoiceSourceValidator.validateRegistered(scenarios, new ChoiceProviderRegistry()));
    }

    /**
     * A choice input without a source cannot come out of the YAML loader, which already requires it.
     * The validator repeats the check because a definition can also be built in code, by a
     * {@link ScenarioDefinitionContributor} or a hot deploy.
     */
    @Test
    void rejectsAChoiceInputWithoutAnySource() {
        ScenarioRegistry scenarios = new ScenarioRegistry();
        scenarios.register(choiceScenario("picker", "pick", null));

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> ChoiceSourceValidator.validateScenario(
                        scenarios, new ChoiceProviderRegistry(), "picker"));
        assertTrue(
                ex.getMessage().contains("Choice input requires source in scenario=picker step=pick"),
                ex.getMessage());
    }

    @Test
    void rejectsABlankSource() {
        ScenarioRegistry scenarios = new ScenarioRegistry();
        scenarios.register(choiceScenario("picker", "pick", "   "));

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> ChoiceSourceValidator.validateScenario(
                        scenarios, new ChoiceProviderRegistry(), "picker"));
        assertTrue(ex.getMessage().contains("Choice input requires source"), ex.getMessage());
    }

    @Test
    void validatesChoiceSourcesDuringBootstrap() {
        try (AnnotationConfigApplicationContext context = createContext(
                ColorsScenarioController.class, ColorsChoiceProvider.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();

            assertTrue(context.getBean(ChoiceProviderRegistry.class).contains("colors"));
            assertTrue(context.getBean(ScenarioRegistry.class).find("home").isPresent());
        }
    }

    @Test
    void failsBootstrapWhenNoProviderBacksTheDeclaredSource() {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.register(BootstrapTestConfiguration.class, ColorsScenarioController.class);
        try {
            ScenarioParseException ex = assertThrows(ScenarioParseException.class, context::refresh);
            assertTrue(ex.getMessage().contains("Choice provider not found: source=colors"), ex.getMessage());
            assertTrue(ex.getMessage().contains("step=pick"), ex.getMessage());
        } finally {
            context.close();
        }
    }

    @Test
    void validatesChoiceSourcesOnHotDeploy() {
        try (AnnotationConfigApplicationContext context = createContext(
                ColorsScenarioController.class, ColorsChoiceProvider.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();
            ScenarioHotDeployer deployer = context.getBean(ScenarioHotDeployer.class);

            ScenarioDefinition deployed = deployer.deployYaml(CHOICE_YAML);

            assertTrue(context.getBean(ScenarioRegistry.class).find(deployed.id()).isPresent());
        }
    }

    @Test
    void refusesAHotDeployWhoseSourceHasNoProvider() {
        try (AnnotationConfigApplicationContext context = createContext(
                ColorsScenarioController.class, ColorsChoiceProvider.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();
            ScenarioHotDeployer deployer = context.getBean(ScenarioHotDeployer.class);

            ScenarioParseException ex = assertThrows(
                    ScenarioParseException.class,
                    () -> deployer.deployYaml(CHOICE_YAML.replace("source: colors", "source: sizes")));
            assertTrue(ex.getMessage().contains("Choice provider not found: source=sizes"), ex.getMessage());
            assertTrue(ex.getMessage().contains("scenario=picker"), ex.getMessage());
        }
    }

    @Test
    void validatesADefinitionThatIsNotRegisteredYet() {
        ScenarioDefinition definition = choiceScenario("picker", "pick", "sizes");

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> ChoiceSourceValidator.validateDefinition(new ChoiceProviderRegistry(), definition));
        assertTrue(ex.getMessage().contains("Choice provider not found: source=sizes"), ex.getMessage());
    }

    @Test
    void acceptsEnumChoiceSourceWithoutAProvider() {
        ScenarioDefinition definition = choiceScenarioWithSource(
                "picker",
                "pick",
                new online.digitilius.loom.engine.model.ChoiceSourceSpec.EnumSource("java.time.DayOfWeek"));

        assertDoesNotThrow(() ->
                ChoiceSourceValidator.validateDefinition(new ChoiceProviderRegistry(), definition));
    }

    @Test
    void rejectsUnknownEnumConstant() {
        ScenarioDefinition definition = choiceScenarioWithSource(
                "picker",
                "pick",
                new online.digitilius.loom.engine.model.ChoiceSourceSpec.EnumSource(
                        "java.time.DayOfWeek",
                        List.of("NOT_A_DAY"),
                        null));

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> ChoiceSourceValidator.validateDefinition(new ChoiceProviderRegistry(), definition));
        assertTrue(ex.getMessage().contains("Unknown enum constant"), ex.getMessage());
    }

    @Test
    void rejectsNonEnumClass() {
        ScenarioDefinition definition = choiceScenarioWithSource(
                "picker",
                "pick",
                new online.digitilius.loom.engine.model.ChoiceSourceSpec.EnumSource("java.lang.String"));

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> ChoiceSourceValidator.validateDefinition(new ChoiceProviderRegistry(), definition));
        assertTrue(ex.getMessage().contains("not an enum"), ex.getMessage());
    }

    @Test
    void acceptsStaticOptionsWithDistinctValues() {
        ScenarioDefinition definition = choiceScenarioWithSource(
                "picker",
                "pick",
                new online.digitilius.loom.engine.model.ChoiceSourceSpec.StaticOptions(List.of(
                        new ChoiceOption("red", "colors.red"),
                        new ChoiceOption("blue", "colors.blue"))));

        assertDoesNotThrow(() ->
                ChoiceSourceValidator.validateDefinition(new ChoiceProviderRegistry(), definition));
    }

    @Test
    void rejectsEmptyStaticOptions() {
        ScenarioDefinition definition = choiceScenarioWithSource(
                "picker",
                "pick",
                new online.digitilius.loom.engine.model.ChoiceSourceSpec.StaticOptions(List.of()));

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> ChoiceSourceValidator.validateDefinition(new ChoiceProviderRegistry(), definition));
        assertTrue(ex.getMessage().contains("Choice options must not be empty"), ex.getMessage());
    }

    @Test
    void rejectsBlankStaticOptionValue() {
        ScenarioDefinition definition = choiceScenarioWithSource(
                "picker",
                "pick",
                new online.digitilius.loom.engine.model.ChoiceSourceSpec.StaticOptions(List.of(
                        new ChoiceOption("   ", "key"))));

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> ChoiceSourceValidator.validateDefinition(new ChoiceProviderRegistry(), definition));
        assertTrue(ex.getMessage().contains("value must not be blank"), ex.getMessage());
    }

    @Test
    void rejectsDuplicateStaticOptionValues() {
        ScenarioDefinition definition = choiceScenarioWithSource(
                "picker",
                "pick",
                new online.digitilius.loom.engine.model.ChoiceSourceSpec.StaticOptions(List.of(
                        new ChoiceOption("red", "a"),
                        new ChoiceOption("red", "b"))));

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> ChoiceSourceValidator.validateDefinition(new ChoiceProviderRegistry(), definition));
        assertTrue(ex.getMessage().contains("Duplicate choice option value red"), ex.getMessage());
    }

    @Test
    void aRejectedHotDeployLeavesThePreviousDefinitionServing() {
        try (AnnotationConfigApplicationContext context = createContext(
                ColorsScenarioController.class, ColorsChoiceProvider.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();
            ScenarioHotDeployer deployer = context.getBean(ScenarioHotDeployer.class);
            ScenarioRegistry registry = context.getBean(ScenarioRegistry.class);
            ScenarioDefinition working = deployer.deployYaml(CHOICE_YAML);

            assertThrows(
                    ScenarioParseException.class,
                    () -> deployer.deployYaml(CHOICE_YAML.replace("source: colors", "source: sizes")));

            assertSame(working, registry.require("picker"));
        }
    }

    @Test
    void aRejectedHotDeployWithAControllerPublishesNothing() {
        try (AnnotationConfigApplicationContext context = createContext(
                ColorsScenarioController.class, ColorsChoiceProvider.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();
            ScenarioHotDeployer deployer = context.getBean(ScenarioHotDeployer.class);
            ScenarioRegistry registry = context.getBean(ScenarioRegistry.class);
            ScenarioControllerRegistry controllers = context.getBean(ScenarioControllerRegistry.class);
            ScenarioDefinition working = deployer.deployYaml(CHOICE_YAML);
            Object previousController = controllers.find("picker").orElse(null);

            ScenarioDefinition broken = deployer.parse(CHOICE_YAML.replace("source: colors", "source: sizes"));
            Object replacement = new Object();
            assertThrows(ScenarioParseException.class, () -> deployer.deploy(broken, replacement));

            assertSame(working, registry.require("picker"));
            assertEquals(previousController, controllers.find("picker").orElse(null));
        }
    }

    private static ScenarioDefinition choiceScenario(String scenarioId, String stepId, String source) {
        ScenarioStep step = new ScenarioStep(
                List.of(),
                List.of(),
                new ScenarioInputDefinition(ScenarioInputType.CHOICE, "form.value", source));
        return new ScenarioDefinition(scenarioId, stepId, false, Map.of(stepId, step));
    }

    private static ScenarioDefinition choiceScenarioWithSource(
            String scenarioId,
            String stepId,
            ChoiceSourceSpec source) {
        ScenarioStep step = new ScenarioStep(
                List.of(),
                List.of(),
                new ScenarioInputDefinition(
                        ScenarioInputType.CHOICE,
                        "form.value",
                        source,
                        null,
                        null,
                        null,
                        List.of(),
                        null,
                        List.of(),
                        null,
                        null,
                        null));
        return new ScenarioDefinition(scenarioId, stepId, false, Map.of(stepId, step));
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
    @ScenarioDescriptor("classpath:/choice-validator/scenario-colors.yaml")
    static class ColorsScenarioController {
    }

    @Component
    @ChoiceSource("colors")
    static class ColorsChoiceProvider extends EmptyChoiceProvider {
    }

    static class EmptyChoiceProvider implements ChoiceProvider {
        @Override
        public List<ChoiceOption> getOptions(ChoiceProviderContext context) {
            return List.of();
        }
    }

    @Configuration
    @Import({ScenarioRegistry.class, ScenarioControllerRegistry.class, ScenarioHandlerRegistry.class,
            ChoiceProviderRegistry.class, FragmentRegistry.class, ScenarioLoadRegistry.class, online.digitilius.loom.engine.context.ContextCodec.class, online.digitilius.loom.engine.context.ContextKeyRegistry.class, ScenarioBootstrap.class,
            ScenarioHotDeployer.class})
    static class BootstrapTestConfiguration {
    }
}
