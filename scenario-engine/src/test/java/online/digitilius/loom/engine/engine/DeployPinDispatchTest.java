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

package online.digitilius.loom.engine.engine;

import online.digitilius.loom.engine.bootstrap.ScenarioHotDeployer;
import online.digitilius.loom.engine.bootstrap.ScenarioPublications;
import online.digitilius.loom.engine.choice.ChoiceProviderRegistry;
import online.digitilius.loom.engine.choice.DefaultChoiceOptionsResolver;
import online.digitilius.loom.engine.controller.ScenarioControllerDispatcher;
import online.digitilius.loom.engine.fragment.FragmentRegistry;
import online.digitilius.loom.engine.i18n.ScenarioRenderContext;
import online.digitilius.loom.engine.input.InputParserRegistry;
import online.digitilius.loom.engine.model.action.GotoAction;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.registry.ScenarioControllerRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import online.digitilius.loom.engine.store.InMemoryScenarioStore;
import online.digitilius.loom.engine.validation.InputValidatorRegistry;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DeployPinDispatchTest {

    @Test
    void pinIsClearedAfterDispatchIncludingWhenDispatchThrows() {
        ScenarioRegistry registry = new ScenarioRegistry();
        ScenarioHotDeployer deployer = new ScenarioHotDeployer(
                registry,
                new ScenarioControllerRegistry(),
                new ScenarioHandlerRegistry(),
                new FragmentRegistry(),
                new ChoiceProviderRegistry());
        deployer.deploy(deployer.parse("""
                id: home
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - text: "Hi"
                """), new Object());
        ScenarioEngine engine = engine(registry);

        assertFalse(ScenarioPublications.pinHeld());
        assertInstanceOf(EngineResult.Render.class, engine.dispatch(new InputEvent.SystemEvent.Render()));
        assertFalse(ScenarioPublications.pinHeld());

        assertThrows(ScenarioRuntimeException.class,
                () -> engine.dispatch(new InputEvent.CallbackInput(new GotoAction("gone"))));
        assertFalse(ScenarioPublications.pinHeld());
    }

    private static ScenarioEngine engine(ScenarioRegistry registry) {
        ChoiceProviderRegistry providers = new ChoiceProviderRegistry();
        providers.freeze();
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        handlers.freeze();
        Clock clock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);
        return new ScenarioEngine(
                registry,
                new InMemoryScenarioStore(),
                new ScenarioTransitionAlgorithm(
                        registry,
                        new NavigationExecutor(),
                        ScenarioControllerDispatcher.forTesting(handlers)),
                new ScenarioAdapterContext() {
                    @Override
                    public ScenarioRenderContext renderContext() {
                        return null;
                    }

                    @Override
                    public ScenarioRuntimeContext runtimeContext() {
                        return () -> "user-1";
                    }
                },
                new DefaultChoiceOptionsResolver(providers),
                InputParserRegistry.createDefault(clock),
                InputValidatorRegistry.createDefault(clock),
                List.of());
    }
}
