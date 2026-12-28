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
import online.digitilius.loom.engine.annotation.OnReturn;
import online.digitilius.loom.engine.annotation.OnStepEnter;
import online.digitilius.loom.engine.annotation.OnStepExit;
import online.digitilius.loom.engine.choice.ChoiceProviderRegistry;
import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.fragment.FragmentRegistry;
import online.digitilius.loom.engine.load.ScenarioLoadRegistry;
import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.parse.ScenarioParseException;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.registry.ScenarioControllerRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerMethod;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScenarioHotDeployerConcurrencyTest {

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
    void concurrentDeploysKeepScenariosAndHandlersConsistent() throws Exception {
        try (AnnotationConfigApplicationContext context = createContext()) {
            context.getBean(ScenarioBootstrap.class).bootstrap();

            ScenarioHotDeployer deployer = context.getBean(ScenarioHotDeployer.class);
            ScenarioRegistry scenarioRegistry = context.getBean(ScenarioRegistry.class);
            ScenarioHandlerRegistry handlerRegistry = context.getBean(ScenarioHandlerRegistry.class);
            ScenarioControllerRegistry controllerRegistry = context.getBean(ScenarioControllerRegistry.class);
            ScenarioDefinition definition = deployer.parse(CHALLENGE_YAML);
            deployer.deploy(definition, new ChallengeController());

            int writerCount = 4;
            int readerCount = 4;
            int iterations = 300;
            CountDownLatch start = new CountDownLatch(1);
            ExecutorService executor = Executors.newFixedThreadPool(writerCount + readerCount);
            List<Future<?>> tasks = new ArrayList<>();

            try {
                for (int writer = 0; writer < writerCount; writer++) {
                    tasks.add(executor.submit(() -> {
                        awaitStart(start);
                        for (int index = 0; index < iterations; index++) {
                            deployer.deploy(definition, new ChallengeController());
                        }
                        return null;
                    }));
                }
                for (int reader = 0; reader < readerCount; reader++) {
                    tasks.add(executor.submit(() -> {
                        awaitStart(start);
                        for (int index = 0; index < iterations; index++) {
                            assertEquals("challenge-x", scenarioRegistry.require("challenge-x").id());
                            assertInstanceOf(ChallengeController.class, controllerRegistry.require("challenge-x"));
                            ScenarioHandlerMethod action = handlerRegistry.findActionExact("challenge-x", "answer")
                                    .orElseThrow(() -> new AssertionError(
                                            "scenario challenge-x is visible without its action handler"));
                            assertInstanceOf(ChallengeController.class, action.controller());
                            assertTrue(handlerRegistry.findStepEnterExact("challenge-x", "main").isPresent(),
                                    "scenario challenge-x is visible without its enter handler");
                        }
                        return null;
                    }));
                }
                start.countDown();
                for (Future<?> task : tasks) {
                    task.get(30, TimeUnit.SECONDS);
                }
            } finally {
                executor.shutdownNow();
            }

            assertTrue(handlerRegistry.findActionExact("challenge-x", "answer").isPresent());
        }
    }

    @Test
    void readersPinnedToOneDeploySeeASingleVersion() throws Exception {
        try (AnnotationConfigApplicationContext context = createContext()) {
            context.getBean(ScenarioBootstrap.class).bootstrap();

            ScenarioHotDeployer deployer = context.getBean(ScenarioHotDeployer.class);
            ScenarioRegistry scenarioRegistry = context.getBean(ScenarioRegistry.class);
            ScenarioHandlerRegistry handlerRegistry = context.getBean(ScenarioHandlerRegistry.class);
            ScenarioControllerRegistry controllerRegistry = context.getBean(ScenarioControllerRegistry.class);
            deployer.deploy(deployer.parse(versionYaml("v1")), new VersionOne());

            int writerCount = 4;
            int readerCount = 4;
            int iterations = 100;
            CountDownLatch start = new CountDownLatch(1);
            ExecutorService executor = Executors.newFixedThreadPool(writerCount + readerCount + 1);
            List<Future<?>> tasks = new ArrayList<>();
            AtomicInteger rejected = new AtomicInteger();
            ScenarioDefinition broken = deployer.parse(versionYaml("broken"));

            try {
                for (int writer = 0; writer < writerCount; writer++) {
                    String step = writer % 2 == 0 ? "v1" : "v2";
                    tasks.add(executor.submit(() -> {
                        awaitStart(start);
                        for (int index = 0; index < iterations; index++) {
                            Object controller = "v1".equals(step) ? new VersionOne() : new VersionTwo();
                            deployer.deploy(deployer.parse(versionYaml(step)), controller);
                        }
                        return null;
                    }));
                }
                tasks.add(executor.submit(() -> {
                    awaitStart(start);
                    for (int index = 0; index < iterations; index++) {
                        try {
                            deployer.deploy(broken, new BrokenVersionController());
                            throw new AssertionError("invalid controller was published");
                        } catch (ScenarioParseException expected) {
                            rejected.incrementAndGet();
                        }
                    }
                    return null;
                }));
                for (int reader = 0; reader < readerCount; reader++) {
                    tasks.add(executor.submit(() -> {
                        awaitStart(start);
                        for (int index = 0; index < iterations; index++) {
                            scenarioRegistry.pinDeployed(() -> {
                                ScenarioDefinition definition = scenarioRegistry.require("challenge-x");
                                String step = definition.startStepId();
                                Object controller = controllerRegistry.require("challenge-x");
                                Class<?> version = "v1".equals(step) ? VersionOne.class : VersionTwo.class;
                                assertTrue(step.equals("v1") || step.equals("v2"), step);
                                assertInstanceOf(version, controller);
                                ScenarioHandlerMethod action = handlerRegistry
                                        .findActionExact("challenge-x", "only-" + step)
                                        .orElseThrow(() -> new AssertionError("missing action for " + step));
                                assertInstanceOf(version, action.controller());
                                assertInstanceOf(version, handlerRegistry
                                        .findStepEnterExact("challenge-x", step).orElseThrow().controller());
                                assertInstanceOf(version, handlerRegistry
                                        .findStepExitExact("challenge-x", step).orElseThrow().controller());
                                assertInstanceOf(version, handlerRegistry
                                        .findOnReturnExact("challenge-x",
                                                ScenarioHandlerRegistry.returnKey(step, "child"))
                                        .orElseThrow().controller());
                                String other = step.equals("v1") ? "v2" : "v1";
                                assertTrue(handlerRegistry.findActionExact("challenge-x", "only-" + other).isEmpty());
                                return null;
                            });
                        }
                        return null;
                    }));
                }
                start.countDown();
                for (Future<?> task : tasks) {
                    task.get(30, TimeUnit.SECONDS);
                }
            } finally {
                executor.shutdownNow();
            }

            assertEquals(iterations, rejected.get());
            assertTrue(handlerRegistry.findActionExact("challenge-x", "only-v1").isPresent()
                    ^ handlerRegistry.findActionExact("challenge-x", "only-v2").isPresent());
        }
    }

    private static void awaitStart(CountDownLatch start) throws InterruptedException {
        if (!start.await(30, TimeUnit.SECONDS)) {
            throw new AssertionError("timed out waiting to start");
        }
    }

    private static String versionYaml(String step) {
        return """
                id: challenge-x
                start: %s
                steps:
                  %s:
                    body:
                      - row:
                          - text: "%s"
                """.formatted(step, step, step);
    }

    private static AnnotationConfigApplicationContext createContext() {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.register(ConcurrencyTestConfiguration.class);
        context.register(TestHomeScenarioController.class);
        context.refresh();
        return context;
    }

    static class ChallengeController {

        @OnStepEnter("main")
        ControllerResult enterMain() {
            return ControllerResult.stay();
        }

        @Action("answer")
        ControllerResult answer() {
            return ControllerResult.stay();
        }
    }

    static final class VersionOne {
        @OnStepEnter("v1")
        ControllerResult enter() {
            return ControllerResult.stay();
        }

        @OnStepExit("v1")
        ControllerResult exit() {
            return ControllerResult.stay();
        }

        @OnReturn(step = "v1", from = "child")
        ControllerResult returned() {
            return ControllerResult.stay();
        }

        @Action("only-v1")
        ControllerResult answer() {
            return ControllerResult.stay();
        }
    }

    static final class VersionTwo {
        @OnStepEnter("v2")
        ControllerResult enter() {
            return ControllerResult.stay();
        }

        @OnStepExit("v2")
        ControllerResult exit() {
            return ControllerResult.stay();
        }

        @OnReturn(step = "v2", from = "child")
        ControllerResult returned() {
            return ControllerResult.stay();
        }

        @Action("only-v2")
        ControllerResult answer() {
            return ControllerResult.stay();
        }
    }

    static final class BrokenVersionController {
        @Action("only-v1")
        ControllerResult answer(long raw) {
            return ControllerResult.stay();
        }
    }

    @Configuration
    @Import({ScenarioRegistry.class, ScenarioControllerRegistry.class, ScenarioHandlerRegistry.class,
            ChoiceProviderRegistry.class, FragmentRegistry.class, ScenarioLoadRegistry.class, online.digitilius.loom.engine.context.ContextCodec.class, online.digitilius.loom.engine.context.ContextKeyRegistry.class, ScenarioBootstrap.class, ScenarioHotDeployer.class})
    static class ConcurrencyTestConfiguration {
    }
}
