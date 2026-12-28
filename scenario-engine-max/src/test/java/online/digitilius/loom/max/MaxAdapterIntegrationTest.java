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

package online.digitilius.loom.max;

import online.digitilius.loom.engine.adapter.ControlBinding;
import online.digitilius.loom.engine.adapter.EngineProvider;
import online.digitilius.loom.engine.adapter.InMemoryControlBinding;
import online.digitilius.loom.engine.adapter.LruEngineProvider;
import online.digitilius.loom.engine.engine.ScenarioAdapterContext;
import online.digitilius.loom.engine.adapter.SimpleRuntimeContext;
import online.digitilius.loom.engine.engine.ScenarioRuntimeContext;
import online.digitilius.loom.engine.choice.ChoiceProviderRegistry;
import online.digitilius.loom.engine.choice.DefaultChoiceOptionsResolver;
import online.digitilius.loom.engine.controller.ScenarioControllerDispatcher;
import online.digitilius.loom.engine.engine.EngineResult;
import online.digitilius.loom.engine.engine.InputEvent;
import online.digitilius.loom.engine.engine.ScenarioEngine;
import online.digitilius.loom.engine.engine.ScenarioTransitionAlgorithmFactory;
import online.digitilius.loom.engine.input.InputParserRegistry;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import online.digitilius.loom.engine.parse.ScenarioDirectoryLoader;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import online.digitilius.loom.engine.store.InMemoryScenarioStore;
import online.digitilius.loom.engine.validation.InputValidatorRegistry;
import online.digitilius.loom.max.api.MaxApiClient;
import online.digitilius.loom.max.api.MaxJson;
import online.digitilius.loom.max.api.model.Message;
import online.digitilius.loom.max.api.model.MessageBody;
import online.digitilius.loom.max.api.model.Recipient;
import online.digitilius.loom.max.api.model.Update;
import online.digitilius.loom.max.api.model.User;
import online.digitilius.loom.max.delivery.DialogOutbox;
import online.digitilius.loom.max.delivery.RateLimiter;
import online.digitilius.loom.max.delivery.RetryPolicy;
import online.digitilius.loom.max.poll.PollMessages;
import online.digitilius.loom.max.render.MaxImageCache;
import online.digitilius.loom.max.render.MaxScreens;
import online.digitilius.loom.max.session.LiveMessageRegistry;
import online.digitilius.loom.max.session.ScreenDelivery;
import online.digitilius.loom.max.test.StubMaxApiServer;
import online.digitilius.loom.max.transport.LongPollingReceiver;
import online.digitilius.loom.max.transport.UpdateDeduplicator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class MaxAdapterIntegrationTest {

    @TempDir
    Path scenarios;

    private StubMaxApiServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void handlesDialogCleared() throws Exception {
        Files.writeString(scenarios.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - text: "Hello"
                """);
        server = StubMaxApiServer.start();
        server.setHandler((exchange, body) -> StubMaxApiServer.respondUnchecked(exchange, 200, "{}"));
        LiveMessageRegistry live = new LiveMessageRegistry();
        MaxAdapter adapter = buildAdapter(20L, live);
        live.putNow(20L, "old-mid");
        adapter.onUpdate(new Update("dialog_cleared", 1L, 20L, null, null, null, null, null));
        Thread.sleep(300);
        assertThat(live.get(20L)).isEmpty();
        adapter.close();
    }

    @Test
    void botStartedWithTopLevelChatIdRendersInitialScreen() throws Exception {
        Files.writeString(scenarios.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - text: "Hello"
                """);
        AtomicInteger posts = new AtomicInteger();
        server = StubMaxApiServer.start();
        server.setHandler((exchange, body) -> {
            if ("POST".equals(exchange.getRequestMethod())) {
                posts.incrementAndGet();
                StubMaxApiServer.respondUnchecked(exchange, 200,
                        "{\"message\":{\"body\":{\"mid\":\"m-bot\"}}}");
            } else {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{}");
            }
        });
        MaxAdapter adapter = buildAdapter(33L, new LiveMessageRegistry());
        adapter.onUpdate(new Update("bot_started", 1L, 33L, null, null, null, null, "start"));
        Thread.sleep(800);
        assertThat(posts.get()).isGreaterThanOrEqualTo(1);
        adapter.close();
    }

    @Test
    void nullBodyMessageDispatchesRender() throws Exception {
        Files.writeString(scenarios.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - text: "Hello"
                """);
        AtomicInteger posts = new AtomicInteger();
        server = StubMaxApiServer.start();
        server.setHandler((exchange, body) -> {
            if ("POST".equals(exchange.getRequestMethod())) {
                posts.incrementAndGet();
                StubMaxApiServer.respondUnchecked(exchange, 200,
                        "{\"message\":{\"body\":{\"mid\":\"m1\"}}}");
            } else {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{}");
            }
        });
        MaxAdapter adapter = buildAdapter(56L, new LiveMessageRegistry());
        adapter.onUpdate(new Update(
                "message_created",
                1L,
                null,
                null,
                new Message(
                        new User(1L, "u", null, false),
                        new Recipient(56L, "dialog", null),
                        1L,
                        null),
                null,
                null,
                null));
        Thread.sleep(800);
        assertThat(posts.get()).isGreaterThanOrEqualTo(1);
        adapter.close();
    }

    @Test
    void emptyTextMessageStillDispatchesRender() throws Exception {
        Files.writeString(scenarios.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - text: "Hello"
                """);
        AtomicInteger posts = new AtomicInteger();
        server = StubMaxApiServer.start();
        server.setHandler((exchange, body) -> {
            if ("POST".equals(exchange.getRequestMethod())) {
                posts.incrementAndGet();
                StubMaxApiServer.respondUnchecked(exchange, 200,
                        "{\"message\":{\"body\":{\"mid\":\"m1\"}}}");
            } else {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{}");
            }
        });
        MaxAdapter adapter = buildAdapter(55L, new LiveMessageRegistry());
        Update blank = new Update(
                "message_created",
                1L,
                null,
                null,
                new Message(
                        new User(1L, "u", null, false),
                        new Recipient(55L, "dialog", null),
                        1L,
                        new MessageBody("m", 1L, "   ", null, null)),
                null,
                null,
                null);
        adapter.onUpdate(blank);
        Thread.sleep(800);
        assertThat(posts.get()).isGreaterThanOrEqualTo(1);
        adapter.close();
    }

    @Test
    void rendersHomeOnStart() throws Exception {
        Files.writeString(scenarios.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - text: "Hello"
                """);
        AtomicInteger posts = new AtomicInteger();
        server = StubMaxApiServer.start();
        server.setHandler((exchange, body) -> {
            if ("POST".equals(exchange.getRequestMethod())) {
                posts.incrementAndGet();
                StubMaxApiServer.respondUnchecked(exchange, 200,
                        "{\"message\":{\"body\":{\"mid\":\"m1\"}}}");
            } else {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{}");
            }
        });
        MaxAdapter adapter = buildAdapter(11L, new LiveMessageRegistry());
        adapter.onUpdate(textUpdate(11L, "/start"));
        Thread.sleep(800);
        assertThat(posts.get()).isGreaterThanOrEqualTo(1);
        adapter.close();
    }

    @Test
    void doneEngineResultSkipsRenderPost() throws Exception {
        Files.writeString(scenarios.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - text: "Hello"
                """);
        AtomicInteger posts = new AtomicInteger();
        server = StubMaxApiServer.start();
        server.setHandler((exchange, body) -> {
            if ("POST".equals(exchange.getRequestMethod())) {
                posts.incrementAndGet();
            }
            StubMaxApiServer.respondUnchecked(exchange, 200, "{}");
        });
        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, scenarios);
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("home", "main", new HashMap<>(), null));
        store.save("max:44", stack);
        ChoiceProviderRegistry providers = new ChoiceProviderRegistry();
        providers.freeze();
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        handlers.freeze();
        Clock clock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);
        ScenarioEngine template = new ScenarioEngine(
                registry,
                store,
                ScenarioTransitionAlgorithmFactory.forTesting(registry,
                        ScenarioControllerDispatcher.forTesting(handlers)),
                adapterContext(),
                new DefaultChoiceOptionsResolver(providers),
                InputParserRegistry.createDefault(clock),
                InputValidatorRegistry.createDefault(clock)) {
            @Override
            public EngineResult dispatch(InputEvent event) {
                return new EngineResult.Done();
            }
        };
        EngineProvider<ScenarioEngine> engines = new LruEngineProvider<>(4, id -> template, new InMemoryControlBinding());
        MaxAdapter adapter = buildAdapter(44L, new LiveMessageRegistry(), engines);
        adapter.onUpdate(new Update("bot_started", 1L, 44L, null, null, null, null, null));
        Thread.sleep(500);
        assertThat(posts.get()).isZero();
        adapter.close();
    }

    @Test
    void startAndStopPolling() throws Exception {
        Files.writeString(scenarios.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - text: "Hello"
                """);
        server = StubMaxApiServer.start();
        server.setHandler((exchange, body) -> StubMaxApiServer.respondUnchecked(exchange, 200,
                "{\"updates\":[],\"marker\":1}"));
        MaxAdapter adapter = buildAdapter(12L, new LiveMessageRegistry());
        adapter.start();
        adapter.stop();
        adapter.close();
    }

    private MaxAdapter buildAdapter(long chatId, LiveMessageRegistry live) throws Exception {
        return buildAdapter(chatId, live, null);
    }

    private MaxAdapter buildAdapter(
            long chatId,
            LiveMessageRegistry live,
            EngineProvider<ScenarioEngine> enginesOverride
    ) throws Exception {
        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, scenarios);
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("home", "main", new HashMap<>(), null));
        store.save("max:" + chatId, stack);
        ChoiceProviderRegistry providers = new ChoiceProviderRegistry();
        providers.freeze();
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        handlers.freeze();
        Clock clock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);
        ScenarioEngine template = buildTemplateEngine(registry, store, providers, handlers, clock);
        ControlBinding binding = new InMemoryControlBinding();
        EngineProvider<ScenarioEngine> engines = enginesOverride == null
                ? new LruEngineProvider<>(4, id -> template, binding)
                : enginesOverride;
        MaxApiClient client = MaxApiClient.builder().baseUrl(server.baseUrl()).token("tok").build();
        DialogOutbox outbox = new DialogOutbox(new RateLimiter(System::nanoTime), new RetryPolicy());
        MaxAdapter[] holder = new MaxAdapter[1];
        LongPollingReceiver polling = new LongPollingReceiver(client, 0, 1, List.of(), u -> {
            if (holder[0] != null) {
                holder[0].onUpdate(u);
            }
        });
        MaxAdapter adapter = new MaxAdapter.Builder()
                .engines(engines)
                .binding(binding)
                .client(client)
                .outbox(outbox)
                .deduplicator(new UpdateDeduplicator(Clock.systemUTC()))
                .liveRegistry(live)
                .imageCache(new MaxImageCache(client, new RetryPolicy(), 4))
                .screens(new MaxScreens(MaxJson.createMapper()))
                .delivery(new ScreenDelivery(client, outbox, live))
                .pollMessages(new PollMessages(client, outbox, MaxJson.createMapper()))
                .pollingReceiver(polling)
                .build();
        holder[0] = adapter;
        return adapter;
    }

    private static ScenarioEngine buildTemplateEngine(
            ScenarioRegistry registry,
            InMemoryScenarioStore store,
            ChoiceProviderRegistry providers,
            ScenarioHandlerRegistry handlers,
            Clock clock
    ) {
        return new ScenarioEngine(
                registry,
                store,
                ScenarioTransitionAlgorithmFactory.forTesting(registry,
                        ScenarioControllerDispatcher.forTesting(handlers)),
                adapterContext(),
                new DefaultChoiceOptionsResolver(providers),
                InputParserRegistry.createDefault(clock),
                InputValidatorRegistry.createDefault(clock));
    }

    private static ScenarioAdapterContext adapterContext() {
        return new ScenarioAdapterContext() {
            @Override
            public online.digitilius.loom.engine.i18n.ScenarioRenderContext renderContext() {
                return null;
            }

            @Override
            public ScenarioRuntimeContext runtimeContext() {
                return new SimpleRuntimeContext("max:11");
            }
        };
    }

    private static Update textUpdate(long chatId, String text) {
        return new Update(
                "message_created",
                1L,
                null,
                null,
                new Message(
                        new User(1L, "u", null, false),
                        new Recipient(chatId, "dialog", null),
                        1L,
                        new MessageBody(null, 1L, text, null, null)),
                null,
                "en",
                null);
    }
}
