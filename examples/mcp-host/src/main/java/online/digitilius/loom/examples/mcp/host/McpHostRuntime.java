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

package online.digitilius.loom.examples.mcp.host;

import online.digitilius.loom.engine.adapter.PassthroughMessageResolver;
import online.digitilius.loom.engine.adapter.SimpleAdapterContext;
import online.digitilius.loom.engine.adapter.SimpleRenderContext;
import online.digitilius.loom.engine.adapter.SimpleRuntimeContext;
import online.digitilius.loom.engine.bootstrap.ScenarioHandlerIndexBuilder;
import online.digitilius.loom.engine.choice.ChoiceProviderRegistry;
import online.digitilius.loom.engine.choice.DefaultChoiceOptionsResolver;
import online.digitilius.loom.engine.controller.ScenarioControllerDispatcher;
import online.digitilius.loom.engine.engine.ScenarioEngine;
import online.digitilius.loom.engine.engine.ScenarioTransitionAlgorithmFactory;
import online.digitilius.loom.engine.input.InputParserRegistry;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.parse.ScenarioYamlLoader;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import online.digitilius.loom.engine.store.InMemoryScenarioStore;
import online.digitilius.loom.engine.validation.InputValidatorRegistry;
import online.digitilius.loom.mcp.LoomMcpEngineFactory;
import online.digitilius.loom.mcp.LoomMcpLimits;
import online.digitilius.loom.mcp.LoomMcpRuntime;

import java.io.InputStream;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Hand-wired host: classpath scenarios, in-memory store (allowed only in this example),
 * controllers, and engine factory for {@link online.digitilius.loom.mcp.LoomMcpServer}.
 */
public final class McpHostRuntime {

    private static final List<String> SCENARIO_RESOURCES = List.of(
            "/scenarios/scenario-home.yaml",
            "/scenarios/scenario-snack.yaml");

    private McpHostRuntime() {
    }

    /**
     * Builds the runtime MCP embedding API expects.
     *
     * @return host runtime
     */
    public static LoomMcpRuntime create() {
        ScenarioRegistry registry = loadRegistry();
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        Map<String, Object> controllers = Map.of("home", new HomeScenarioController());

        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        ScenarioHandlerIndexBuilder.build(handlers, controllers);
        handlers.freeze();

        ChoiceProviderRegistry providers = new ChoiceProviderRegistry();
        Clock clock = Clock.systemUTC();

        return LoomMcpRuntime.builder()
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
                .limits(LoomMcpLimits.defaults())
                .messages(PassthroughMessageResolver.INSTANCE)
                .build();
    }

    private static ScenarioRegistry loadRegistry() {
        ScenarioRegistry registry = new ScenarioRegistry();
        ScenarioYamlLoader loader = new ScenarioYamlLoader();
        for (String resource : SCENARIO_RESOURCES) {
            registry.register(loader.load(openResource(resource), resource));
        }
        registry.setRootScenarioId("home");
        return registry;
    }

    private static InputStream openResource(String resource) {
        InputStream in = McpHostRuntime.class.getResourceAsStream(resource);
        if (in == null) {
            throw new IllegalStateException("Missing classpath resource: " + resource);
        }
        return in;
    }

    private static SimpleAdapterContext adapter(String instanceId, Locale locale) {
        Locale effective = locale == null ? Locale.ROOT : locale;
        return new SimpleAdapterContext(
                new SimpleRenderContext(effective, PassthroughMessageResolver.INSTANCE),
                new SimpleRuntimeContext(instanceId, true));
    }
}