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
import online.digitilius.loom.engine.annotation.OnStepEnter;
import online.digitilius.loom.engine.annotation.ScenarioController;
import online.digitilius.loom.engine.choice.ChoiceProviderRegistry;
import online.digitilius.loom.engine.context.ContextCodec;
import online.digitilius.loom.engine.context.ContextKey;
import online.digitilius.loom.engine.context.ContextKeyRegistry;
import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.hotdeploy.BrokenShelfController;
import online.digitilius.loom.engine.hotdeploy.ShelfController;
import online.digitilius.loom.engine.hotdeploy.ShelfPojo;
import online.digitilius.loom.engine.load.LoaderContext;
import online.digitilius.loom.engine.parse.DiagnosticCode;
import online.digitilius.loom.engine.parse.ScenarioParseException;
import online.digitilius.loom.engine.fragment.FragmentRegistry;
import online.digitilius.loom.engine.load.ScenarioLoadRegistry;
import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.registry.ScenarioControllerRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScenarioHotDeployerTest {

    private static final String CHALLENGE_YAML = """
            id: challenge-x
            start: main
            steps:
              main:
                body:
                  - row:
                      - text: "Q"
            """;

    @Test
    void deployYamlAfterFreezeUsesGenericHandlers() {
        try (AnnotationConfigApplicationContext context = createContext(
                TestHomeScenarioController.class, GenericQuizScenarioController.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();

            ScenarioHotDeployer deployer = context.getBean(ScenarioHotDeployer.class);
            ScenarioDefinition deployed = deployer.deployYaml(CHALLENGE_YAML);

            ScenarioRegistry registry = context.getBean(ScenarioRegistry.class);
            ScenarioHandlerRegistry handlerRegistry = context.getBean(ScenarioHandlerRegistry.class);
            ScenarioControllerRegistry controllerRegistry = context.getBean(ScenarioControllerRegistry.class);
            Object generic = context.getBean(GenericQuizScenarioController.class);

            assertEquals("challenge-x", deployed.id());
            assertEquals("challenge-x", registry.require("challenge-x").id());
            assertTrue(registry.isFrozen());
            assertSame(generic, controllerRegistry.find("challenge-x").orElseThrow());
            assertTrue(handlerRegistry.findAction("challenge-x", "answer").isPresent());
        }
    }

    @Test
    void deployYamlRejectsLegacyNextBy() {
        try (AnnotationConfigApplicationContext context = createContext(
                TestHomeScenarioController.class, GenericQuizScenarioController.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();
            ScenarioHotDeployer deployer = context.getBean(ScenarioHotDeployer.class);
            ScenarioParseException ex = assertThrows(ScenarioParseException.class, () -> deployer.deployYaml("""
                    id: schedule
                    start: preset
                    steps:
                      preset:
                        body: []
                        nextBy:
                          WEEKLY: weekly
                      weekly:
                        body: []
                    """));
            assertTrue(ex.getMessage().contains("has unknown field: nextBy"), ex.getMessage());
        }
    }

    @Test
    void deployWithDedicatedControllerReindexesHandlers() {
        try (AnnotationConfigApplicationContext context = createContext(
                TestHomeScenarioController.class, GenericQuizScenarioController.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();

            DedicatedChallengeController dedicated = new DedicatedChallengeController();
            ScenarioDefinition definition = context.getBean(ScenarioHotDeployer.class).parse(CHALLENGE_YAML);
            context.getBean(ScenarioHotDeployer.class).deploy(definition, dedicated);

            ScenarioHandlerRegistry handlerRegistry = context.getBean(ScenarioHandlerRegistry.class);
            ScenarioControllerRegistry controllerRegistry = context.getBean(ScenarioControllerRegistry.class);

            assertSame(dedicated, controllerRegistry.find("challenge-x").orElseThrow());
            assertTrue(handlerRegistry.findActionExact("challenge-x", "answer").isPresent());
        }
    }

    @Test
    void nullControllerDoesNotReplaceThePublishedDefinition() {
        try (AnnotationConfigApplicationContext context = createContext(
                TestHomeScenarioController.class, GenericQuizScenarioController.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();
            ScenarioHotDeployer deployer = context.getBean(ScenarioHotDeployer.class);
            ScenarioDefinition published = deployer.deployYaml(CHALLENGE_YAML);
            ScenarioDefinition revised = deployer.parse("""
                    id: challenge-x
                    start: main
                    steps:
                      main:
                        body:
                          - row:
                              - text: "Revised"
                    """);

            NullPointerException ex = assertThrows(NullPointerException.class,
                    () -> deployer.deploy(revised, null));

            assertEquals("controller", ex.getMessage());
            assertSame(published, context.getBean(ScenarioRegistry.class).require("challenge-x"));
            assertSame(context.getBean(GenericQuizScenarioController.class),
                    context.getBean(ScenarioControllerRegistry.class).find("challenge-x").orElseThrow());
        }
    }

    @Test
    void conflictingKeysAbortBeforePublish() {
        try (AnnotationConfigApplicationContext context = createContext(
                TestHomeScenarioController.class, GenericQuizScenarioController.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();
            ContextKeyRegistry keys = context.getBean(ContextKeyRegistry.class);
            keys.register(ContextKey.step("hotdeploy.conflict", Integer.class));

            ScenarioHotDeployer deployer = context.getBean(ScenarioHotDeployer.class);
            ScenarioDefinition definition = deployer.deployYaml(CHALLENGE_YAML);
            ScenarioControllerRegistry controllerRegistry = context.getBean(ScenarioControllerRegistry.class);
            Object generic = controllerRegistry.find("challenge-x").orElseThrow();

            assertThrows(ScenarioParseException.class, () -> deployer.deploy(
                    definition, new online.digitilius.loom.engine.engine.HotDeployConflictController()));
            assertSame(generic, controllerRegistry.find("challenge-x").orElseThrow());
        }
    }

    @Test
    void indexingFailureLeavesThePreviousScenario() {
        try (AnnotationConfigApplicationContext context = createContext(
                TestHomeScenarioController.class, GenericQuizScenarioController.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();
            ScenarioHotDeployer deployer = context.getBean(ScenarioHotDeployer.class);
            DedicatedChallengeController dedicated = new DedicatedChallengeController();
            ScenarioDefinition published = deployer.parse(CHALLENGE_YAML);
            deployer.deploy(published, dedicated);

            ScenarioDefinition revised = deployer.parse(CHALLENGE_YAML.replace("\"Q\"", "\"Revised\""));
            ScenarioParseException ex = assertThrows(ScenarioParseException.class,
                    () -> deployer.deploy(revised, new BrokenShelfController()));

            assertTrue(ex.getMessage().contains("use wrapper types such as Long or Boolean"), ex.getMessage());
            ScenarioRegistry registry = context.getBean(ScenarioRegistry.class);
            assertSame(published, registry.require("challenge-x"));
            assertSame(dedicated, context.getBean(ScenarioControllerRegistry.class).find("challenge-x").orElseThrow());
            assertSame(dedicated, context.getBean(ScenarioHandlerRegistry.class)
                    .findActionExact("challenge-x", "answer").orElseThrow().controller());
            assertTrue(context.getBean(ContextKeyRegistry.class).find(BrokenShelfController.KEY.name()).isEmpty());
            assertTrue(decodeShelf(context.getBean(ContextCodec.class)) instanceof Map);
        }
    }

    @Test
    void unknownLoadLeavesThePreviousScenario() {
        try (AnnotationConfigApplicationContext context = createContext(
                TestHomeScenarioController.class, GenericQuizScenarioController.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();
            ScenarioHotDeployer deployer = context.getBean(ScenarioHotDeployer.class);
            ScenarioDefinition published = deployer.deployYaml(CHALLENGE_YAML);

            ScenarioParseException ex = assertThrows(ScenarioParseException.class,
                    () -> deployer.deploy(deployer.parse(loadYaml("missing")), new DedicatedChallengeController()));

            assertTrue(ex.getMessage().contains("Load not found: name=missing"), ex.getMessage());
            assertTrue(ex.getMessage().contains("scenario=challenge-x"), ex.getMessage());
            assertEquals(DiagnosticCode.BIND_LOAD, ex.getCode());
            assertEquals("/steps/main/load", ex.getPointer());
            assertSame(published, context.getBean(ScenarioRegistry.class).require("challenge-x"));
        }
    }

    @Test
    void oneArgDeployOfAnUnknownLoadDoesNotRegisterTheScenario() {
        try (AnnotationConfigApplicationContext context = createContext(
                TestHomeScenarioController.class, GenericQuizScenarioController.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();
            ScenarioHotDeployer deployer = context.getBean(ScenarioHotDeployer.class);

            assertThrows(ScenarioParseException.class, () -> deployer.deploy(deployer.parse(loadYaml("missing"))));

            assertTrue(context.getBean(ScenarioRegistry.class).find("challenge-x").isEmpty());
        }
    }

    @Test
    void oneArgDeployKeepsTheControllerAndHandlers() {
        try (AnnotationConfigApplicationContext context = createContext(
                TestHomeScenarioController.class, GenericQuizScenarioController.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();
            ScenarioHotDeployer deployer = context.getBean(ScenarioHotDeployer.class);
            DedicatedChallengeController dedicated = new DedicatedChallengeController();
            deployer.deploy(deployer.parse(CHALLENGE_YAML), dedicated);
            ScenarioDefinition revised = deployer.parse(CHALLENGE_YAML.replace("\"Q\"", "\"Revised\""));

            deployer.deploy(revised);

            assertSame(revised, context.getBean(ScenarioRegistry.class).require("challenge-x"));
            assertSame(dedicated, context.getBean(ScenarioControllerRegistry.class).find("challenge-x").orElseThrow());
            assertSame(dedicated, context.getBean(ScenarioHandlerRegistry.class)
                    .findActionExact("challenge-x", "answer").orElseThrow().controller());
        }
    }

    @Test
    void droppedCommitActionLeavesThePreviousScenario() {
        try (AnnotationConfigApplicationContext context = createContext(
                TestHomeScenarioController.class, GenericQuizScenarioController.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();
            ScenarioHotDeployer deployer = context.getBean(ScenarioHotDeployer.class);
            SaveController saved = new SaveController();
            ScenarioDefinition published = deployer.parse(commitYaml("save"));
            deployer.deploy(published, saved);

            ScenarioParseException ex = assertThrows(ScenarioParseException.class,
                    () -> deployer.deploy(deployer.parse(commitYaml("save")), new DedicatedChallengeController()));

            assertTrue(ex.getMessage().contains("Commit action not found: name=save"), ex.getMessage());
            assertSame(published, context.getBean(ScenarioRegistry.class).require("challenge-x"));
            assertSame(saved, context.getBean(ScenarioControllerRegistry.class).find("challenge-x").orElseThrow());
        }
    }

    @Test
    void commitActionResolvesThroughTheGenericController() {
        try (AnnotationConfigApplicationContext context = createContext(
                TestHomeScenarioController.class, GenericQuizScenarioController.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();
            ScenarioHotDeployer deployer = context.getBean(ScenarioHotDeployer.class);
            NoAnswerController dedicated = new NoAnswerController();

            deployer.deploy(deployer.parse(commitYaml("answer")), dedicated);

            assertSame(dedicated, context.getBean(ScenarioControllerRegistry.class).find("challenge-x").orElseThrow());
            assertTrue(context.getBean(ScenarioHandlerRegistry.class).findAction("challenge-x", "answer").isPresent());
            assertFalse(context.getBean(ScenarioHandlerRegistry.class)
                    .findActionExact("challenge-x", "answer").isPresent());
        }
    }

    @Test
    void deployIndexesScenarioLoadAndAllowlist() {
        try (AnnotationConfigApplicationContext context = createContext(
                TestHomeScenarioController.class, GenericQuizScenarioController.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();
            ContextCodec codec = context.getBean(ContextCodec.class);
            assertTrue(decodeShelf(codec) instanceof Map);

            ScenarioHotDeployer deployer = context.getBean(ScenarioHotDeployer.class);
            ShelfController first = new ShelfController("book");
            deployer.deploy(deployer.parse(loadYaml("shelf")), first);

            Map<String, Object> patch = context.getBean(ScenarioLoadRegistry.class).invoke(
                    "shelf", new LoaderContext(
                            "challenge-x",
                            "main",
                            online.digitilius.loom.engine.engine.ContextHelper.createContext(
                                    Map.of(), Map.of(), Map.of(), Map.of()),
                            null));
            assertEquals("book", patch.get("item"));
            assertInstanceOf(ShelfPojo.class, decodeShelf(codec));
            assertEquals("Milk", ((ShelfPojo) decodeShelf(codec)).name);
            assertTrue(context.getBean(ContextKeyRegistry.class).find(ShelfController.SHELF.name()).isPresent());

            deployer.deploy(deployer.parse(loadYaml("shelf")), new ShelfController("pen"));
            Map<String, Object> refreshed = context.getBean(ScenarioLoadRegistry.class).invoke(
                    "shelf", new LoaderContext(
                            "challenge-x",
                            "main",
                            online.digitilius.loom.engine.engine.ContextHelper.createContext(
                                    Map.of(), Map.of(), Map.of(), Map.of()),
                            null));
            assertEquals("pen", refreshed.get("item"));
        }
    }

    @Test
    void loaderNameOwnedByAnotherClassIsNotTaken() {
        try (AnnotationConfigApplicationContext context = createContext(
                TestHomeScenarioController.class, GenericQuizScenarioController.class, ShelfLoader.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();
            ScenarioHotDeployer deployer = context.getBean(ScenarioHotDeployer.class);
            ScenarioDefinition published = deployer.deployYaml(CHALLENGE_YAML);

            ScenarioParseException ex = assertThrows(ScenarioParseException.class,
                    () -> deployer.deploy(deployer.parse(loadYaml("shelf")), new ShelfController("book")));

            assertTrue(ex.getMessage().contains("Duplicate @ScenarioLoad name: shelf"), ex.getMessage());
            assertSame(published, context.getBean(ScenarioRegistry.class).require("challenge-x"));
            Map<String, Object> patch = context.getBean(ScenarioLoadRegistry.class).invoke(
                    "shelf", new LoaderContext(
                            "challenge-x",
                            "main",
                            online.digitilius.loom.engine.engine.ContextHelper.createContext(
                                    Map.of(), Map.of(), Map.of(), Map.of()),
                            null));
            assertEquals("from-bean", patch.get("item"));
        }
    }

    @Test
    void yamlOnlyDeployRollsBackWhenHandledStepIsDropped() {
        try (AnnotationConfigApplicationContext context = createContext(
                TestHomeScenarioController.class, GenericQuizScenarioController.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();
            ScenarioHotDeployer deployer = context.getBean(ScenarioHotDeployer.class);
            ExtraStepController controller = new ExtraStepController();
            deployer.deploy(deployer.parse(extraStepYaml(true)), controller);
            ScenarioDefinition withExtra = context.getBean(ScenarioRegistry.class).require("challenge-x");

            ScenarioDefinition revised = deployer.parse(extraStepYaml(false));
            ScenarioParseException ex = assertThrows(ScenarioParseException.class, () -> deployer.deploy(revised));

            assertEquals(
                    "@OnStepEnter \"extra\" on " + ExtraStepController.class.getName()
                            + "#prepare does not match a step of scenario challenge-x",
                    ex.getMessage());
            assertSame(withExtra, context.getBean(ScenarioRegistry.class).require("challenge-x"));
            assertTrue(context.getBean(ScenarioHandlerRegistry.class)
                    .findStepEnterExact("challenge-x", "extra").isPresent());
        }
    }

    @Test
    void controllerDeployRollsBackOnUnknownStepEnter() {
        try (AnnotationConfigApplicationContext context = createContext(
                TestHomeScenarioController.class, GenericQuizScenarioController.class)) {
            context.getBean(ScenarioBootstrap.class).bootstrap();
            ScenarioHotDeployer deployer = context.getBean(ScenarioHotDeployer.class);
            ScenarioDefinition published = deployer.deployYaml(CHALLENGE_YAML);
            ScenarioDefinition revised = deployer.parse(extraStepYaml(false));

            ScenarioParseException ex = assertThrows(
                    ScenarioParseException.class,
                    () -> deployer.deploy(revised, new ExtraStepController()));

            assertEquals(
                    "@OnStepEnter \"extra\" on " + ExtraStepController.class.getName()
                            + "#prepare does not match a step of scenario challenge-x",
                    ex.getMessage());
            assertSame(published, context.getBean(ScenarioRegistry.class).require("challenge-x"));
            assertTrue(context.getBean(ScenarioHandlerRegistry.class)
                    .findStepEnterExact("challenge-x", "extra").isEmpty());
        }
    }

    private static String extraStepYaml(boolean includeExtra) {
        if (!includeExtra) {
            return """
                    id: challenge-x
                    start: main
                    steps:
                      main:
                        body:
                          - row:
                              - text: "Q"
                    """;
        }
        return """
                id: challenge-x
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - text: "Q"
                  extra:
                    body:
                      - row:
                          - text: "E"
                """;
    }

    private static Object decodeShelf(ContextCodec codec) {
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("t", "json");
        node.put("c", ShelfPojo.class.getName());
        node.put("v", Map.of("name", "Milk"));
        return codec.decode("shelf", node);
    }

    private static String loadYaml(String name) {
        return """
                id: challenge-x
                start: main
                steps:
                  main:
                    load: %s
                    body:
                      - row:
                          - text: "Q"
                """.formatted(name);
    }

    private static String commitYaml(String action) {
        return """
                id: challenge-x
                start: main
                steps:
                  main:
                    input:
                      type: text
                      target: answer
                      commit: %s
                    body:
                      - row:
                          - text: "Q"
                """.formatted(action);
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
        ControllerResult answer(String value) {
            return ControllerResult.stay();
        }
    }

    static class DedicatedChallengeController {
        @Action("answer")
        ControllerResult answer(String value) {
            return ControllerResult.complete();
        }
    }

    static class SaveController {
        @Action("save")
        ControllerResult save(String value) {
            return ControllerResult.stay();
        }
    }

    static class ExtraStepController {
        @OnStepEnter("extra")
        void prepare() {
        }
    }

    static class NoAnswerController {
        @Action("skip")
        ControllerResult skip() {
            return ControllerResult.stay();
        }
    }

    @Configuration
    @Import({ScenarioRegistry.class, ScenarioControllerRegistry.class, ScenarioHandlerRegistry.class,
            ChoiceProviderRegistry.class, FragmentRegistry.class, ScenarioLoadRegistry.class, online.digitilius.loom.engine.context.ContextCodec.class, online.digitilius.loom.engine.context.ContextKeyRegistry.class, ScenarioBootstrap.class, ScenarioHotDeployer.class})
    static class BootstrapTestConfiguration {
    }
}
