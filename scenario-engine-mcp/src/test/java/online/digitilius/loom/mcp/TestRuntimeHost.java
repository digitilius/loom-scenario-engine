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

package online.digitilius.loom.mcp;

import online.digitilius.loom.engine.adapter.PassthroughMessageResolver;
import online.digitilius.loom.engine.adapter.SimpleAdapterContext;
import online.digitilius.loom.engine.adapter.SimpleRenderContext;
import online.digitilius.loom.engine.adapter.SimpleRuntimeContext;
import online.digitilius.loom.engine.annotation.Action;
import online.digitilius.loom.engine.bootstrap.ScenarioHandlerIndexBuilder;
import online.digitilius.loom.engine.choice.ChoiceProviderRegistry;
import online.digitilius.loom.engine.choice.DefaultChoiceOptionsResolver;
import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.controller.ScenarioControllerDispatcher;
import online.digitilius.loom.engine.engine.ScenarioEngine;
import online.digitilius.loom.engine.engine.ScenarioTransitionAlgorithmFactory;
import online.digitilius.loom.engine.input.InputParserRegistry;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.parse.ScenarioYamlLoader;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import online.digitilius.loom.engine.store.InMemoryScenarioStore;
import online.digitilius.loom.engine.validation.InputValidatorRegistry;

import java.time.Clock;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * In-test host: registry, in-memory store, engine factory, and controllers.
 * Production hosts supply their own store; this fixture stays in tests.
 */
final class TestRuntimeHost {

    static final String HOME_YAML = """
            id: home
            start: menu
            steps:
              menu:
                body:
                  - row:
                      - text: "Menu"
                actions:
                  - row:
                      - button:
                          text: "Ask"
                          action:
                            type: goto
                            step: ask
                      - button:
                          text: "Pick"
                          action:
                            type: goto
                            step: pick
                      - button:
                          text: "Pages"
                          action:
                            type: goto
                            step: pages
                      - button:
                          text: "Slow"
                          action:
                            type: invoke
                            name: slow
                      - button:
                          text: "Boom"
                          action:
                            type: invoke
                            name: boom
                      - button:
                          text: "Leave"
                          action:
                            type: exit
                      - button:
                          text: "Abort"
                          action:
                            type: cancel
                      - button:
                          text: "Other"
                          action:
                            type: scenario
                            id: other
              ask:
                next: done
                body:
                  - row:
                      - text: "Name?"
                input:
                  type: text
                  target: user.name
                  prompt:
                    text: "Type your name:"
                actions:
                  - row:
                      - button:
                          text: "Back"
                          action:
                            type: goto
                            step: menu
              pick:
                next: done
                body:
                  - row:
                      - text: "Choose"
                input:
                  type: choice
                  target: item
                  source:
                    options:
                      - value: a
                        text: Alpha
                      - value: b
                        text: Beta
                actions:
                  - row:
                      - button:
                          text: "Back"
                          action:
                            type: goto
                            step: menu
              pages:
                next: done
                body:
                  - row:
                      - text: "Pages"
                input:
                  type: choice
                  target: page.item
                  source:
                    options:
                      - value: "1"
                        text: One
                      - value: "2"
                        text: Two
                      - value: "3"
                        text: Three
                      - value: "4"
                        text: Four
                      - value: "5"
                        text: Five
                      - value: "6"
                        text: Six
                  pagination:
                    page: choice.page
                    first:
                      text: First
                    prev:
                      text: Prev
                    next:
                      text: Next
                    last:
                      text: Last
              done:
                body:
                  - row:
                      - text: "Finished"
                actions:
                  - row:
                      - button:
                          text: "Leave"
                          action:
                            type: exit
            """;

    static final String OTHER_YAML = """
            id: other
            start: main
            steps:
              main:
                body:
                  - row:
                      - text: "Other"
            """;

    final InMemoryScenarioStore store = new InMemoryScenarioStore();
    final HomeController controller = new HomeController();
    final LoomMcpRuntime runtime;

    TestRuntimeHost() {
        this(LoomMcpLimits.defaults(), java.util.Set.of());
    }

    TestRuntimeHost(LoomMcpLimits limits, java.util.Set<String> allowlist) {
        ScenarioRegistry registry = new ScenarioRegistry();
        ScenarioYamlLoader loader = new ScenarioYamlLoader();
        registry.register(loader.loadFromString(HOME_YAML));
        registry.register(new ScenarioYamlLoader().loadFromString(OTHER_YAML));
        registry.setRootScenarioId("home");

        Map<String, Object> controllers = Map.of("home", controller);
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        ScenarioHandlerIndexBuilder.build(handlers, controllers);
        handlers.freeze();

        ChoiceProviderRegistry providers = new ChoiceProviderRegistry();
        Clock clock = Clock.systemUTC();
        this.runtime = LoomMcpRuntime.builder()
                .registry(registry)
                .store(store)
                .engines(LoomMcpEngineFactory.of((instanceId, locale) -> new ScenarioEngine(
                        registry,
                        store,
                        ScenarioTransitionAlgorithmFactory.forTesting(
                                registry, ScenarioControllerDispatcher.forTesting(handlers)),
                        adapter(instanceId, locale),
                        new DefaultChoiceOptionsResolver(providers),
                        InputParserRegistry.createDefault(clock),
                        InputValidatorRegistry.createDefault(clock))))
                .controllers(controllers)
                .seedAllowlist(allowlist)
                .limits(limits)
                .messages(PassthroughMessageResolver.INSTANCE)
                .build();
    }

    private static SimpleAdapterContext adapter(String instanceId, Locale locale) {
        return new SimpleAdapterContext(
                new SimpleRenderContext(locale, PassthroughMessageResolver.INSTANCE),
                new SimpleRuntimeContext(instanceId, true));
    }

    static final class HomeController {
        final AtomicInteger inSlow = new AtomicInteger();
        final AtomicInteger maxSlow = new AtomicInteger();

        @Action("slow")
        ControllerResult slow() {
            int now = inSlow.incrementAndGet();
            maxSlow.accumulateAndGet(now, Math::max);
            try {
                Thread.sleep(150);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            } finally {
                inSlow.decrementAndGet();
            }
            return ControllerResult.stay();
        }

        @Action("boom")
        ControllerResult boom() {
            throw new IllegalStateException("secret stack");
        }
    }
}
