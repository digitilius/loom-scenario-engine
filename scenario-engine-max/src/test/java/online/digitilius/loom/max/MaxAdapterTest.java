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
import online.digitilius.loom.engine.engine.ScenarioEngine;
import online.digitilius.loom.max.api.MaxApiClient;
import online.digitilius.loom.max.api.MaxJson;
import online.digitilius.loom.max.api.model.Callback;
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
import online.digitilius.loom.max.transport.UpdateDeduplicator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class MaxAdapterTest {

    private StubMaxApiServer server;

    @BeforeEach
    void setUp() throws Exception {
        server = StubMaxApiServer.start();
    }

    @AfterEach
    void tearDown() {
        server.close();
    }

    @Test
    void startAndStopPollingReceiver() throws Exception {
        server.setHandler((exchange, body) -> StubMaxApiServer.respondUnchecked(exchange, 200,
                "{\"updates\":[],\"marker\":1}"));
        MaxApiClient client = MaxApiClient.builder().baseUrl(server.baseUrl()).token("tok").build();
        MaxAdapter adapter = new MaxAdapter.Builder()
                .engines(noopEngines())
                .binding(new InMemoryControlBinding())
                .client(client)
                .outbox(new DialogOutbox(new RateLimiter(System::nanoTime), new RetryPolicy()))
                .deduplicator(new UpdateDeduplicator(Clock.systemUTC()))
                .liveRegistry(new LiveMessageRegistry())
                .imageCache(new MaxImageCache(client, new RetryPolicy(), 2))
                .screens(new MaxScreens(MaxJson.createMapper()))
                .delivery(new ScreenDelivery(client,
                        new DialogOutbox(new RateLimiter(System::nanoTime), new RetryPolicy()),
                        new LiveMessageRegistry()))
                .pollMessages(new PollMessages(client,
                        new DialogOutbox(new RateLimiter(System::nanoTime), new RetryPolicy()),
                        MaxJson.createMapper()))
                .pollingReceiver(new online.digitilius.loom.max.transport.LongPollingReceiver(
                        client, 0, 1, List.of(), u -> {
                        }))
                .build();
        adapter.start();
        adapter.stop();
        assertThat(adapter.updateConsumer()).isNotNull();
        adapter.close();
    }

    @Test
    void builderRejectsPollingPlusWebhook() {
        assertThat(org.assertj.core.api.Assertions.catchThrowable(() -> new MaxAdapter.Builder()
                .engines(noopEngines())
                .binding(new InMemoryControlBinding())
                .client(MaxApiClient.builder().baseUrl("http://127.0.0.1:1").token("t").build())
                .outbox(new DialogOutbox(new RateLimiter(System::nanoTime), new RetryPolicy()))
                .deduplicator(new UpdateDeduplicator(Clock.systemUTC()))
                .liveRegistry(new LiveMessageRegistry())
                .imageCache(new MaxImageCache(
                        MaxApiClient.builder().baseUrl("http://127.0.0.1:1").token("t").build(),
                        new RetryPolicy(),
                        1))
                .screens(new MaxScreens(MaxJson.createMapper()))
                .delivery(new ScreenDelivery(
                        MaxApiClient.builder().baseUrl("http://127.0.0.1:1").token("t").build(),
                        new DialogOutbox(new RateLimiter(System::nanoTime), new RetryPolicy()),
                        new LiveMessageRegistry()))
                .pollMessages(new PollMessages(
                        MaxApiClient.builder().baseUrl("http://127.0.0.1:1").token("t").build(),
                        new DialogOutbox(new RateLimiter(System::nanoTime), new RetryPolicy()),
                        MaxJson.createMapper()))
                .pollingReceiver(new online.digitilius.loom.max.transport.LongPollingReceiver(
                        MaxApiClient.builder().baseUrl("http://127.0.0.1:1").token("t").build(),
                        0,
                        1,
                        List.of(),
                        u -> {
                        }))
                .webhookMode(true)
                .build())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void ignoresNullUpdate() throws Exception {
        MaxAdapter adapter = adapter(noopEngines());
        adapter.onUpdate(null);
        adapter.close();
    }

    @Test
    void instanceIdUsesChatPrefix() {
        assertThat(MaxAdapter.instanceId(42L)).isEqualTo("max:42");
    }

    @Test
    void deduplicatesUpdates() throws Exception {
        AtomicInteger posts = new AtomicInteger();
        server.setHandler((exchange, body) -> {
            if ("POST".equals(exchange.getRequestMethod())) {
                posts.incrementAndGet();
                StubMaxApiServer.respondUnchecked(exchange, 200, "{\"message\":{\"body\":{\"mid\":\"m\"}}}");
            } else {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{}");
            }
        });
        MaxAdapter adapter = adapter(noopEngines());
        Update update = new Update(
                "dialog_removed",
                1L,
                5L,
                null,
                new Message(new User(1L, "u", null, false),
                        new Recipient(5L, "dialog", null),
                        1L,
                        new MessageBody("m", 1L, "x", null, null)),
                null,
                null,
                null);
        adapter.onUpdate(update);
        adapter.onUpdate(update);
        Thread.sleep(200);
        assertThat(posts.get()).isZero();
    }

    @Test
    void ignoresBotSenderMessages() throws Exception {
        AtomicInteger releases = new AtomicInteger();
        MaxAdapter adapter = adapter(new EngineProvider<>() {
            @Override
            public ScenarioEngine forInstance(String instanceId) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void release(String instanceId) {
                releases.incrementAndGet();
            }
        });
        Update botMsg = new Update(
                "message_created",
                1L,
                null,
                null,
                new Message(
                        new User(2L, "bot", null, true),
                        new Recipient(9L, "dialog", null),
                        1L,
                        new MessageBody("m", 1L, "hi", null, null)),
                null,
                null,
                null);
        adapter.onUpdate(botMsg);
        Thread.sleep(300);
        assertThat(releases.get()).isZero();
        adapter.close();
    }

    @Test
    void ignoresNonDialogChats() throws Exception {
        AtomicInteger releases = new AtomicInteger();
        MaxAdapter adapter = adapter(new EngineProvider<>() {
            @Override
            public ScenarioEngine forInstance(String instanceId) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void release(String instanceId) {
                releases.incrementAndGet();
            }
        });
        Update group = new Update(
                "message_created",
                1L,
                null,
                null,
                new Message(
                        new User(1L, "u", null, false),
                        new Recipient(9L, "chat", null),
                        1L,
                        new MessageBody("m", 1L, "hi", null, null)),
                null,
                null,
                null);
        adapter.onUpdate(group);
        Thread.sleep(300);
        assertThat(releases.get()).isZero();
    }

    @Test
    void acknowledgesCallbackWhenDispatchFails() throws Exception {
        AtomicInteger answers = new AtomicInteger();
        server.setHandler((exchange, body) -> {
            String path = exchange.getRequestURI().getPath();
            if (path.contains("/answers")) {
                answers.incrementAndGet();
            }
            StubMaxApiServer.respondUnchecked(exchange, 200, "{}");
        });
        AtomicInteger dispatches = new AtomicInteger();
        MaxAdapter adapter = adapter(trackingEngines(dispatches));
        Update callback = new Update(
                "message_callback",
                3L,
                7L,
                null,
                null,
                new Callback(3L, "cb-fail", "tok", new User(1L, "u", null, false)),
                null,
                null);
        adapter.onUpdate(callback);
        Thread.sleep(500);
        assertThat(answers.get()).isGreaterThanOrEqualTo(1);
        adapter.close();
    }

    @Test
    void interceptsPollCallbacksWithoutEngineDispatch() throws Exception {
        AtomicInteger dispatches = new AtomicInteger();
        MaxAdapter adapter = adapter(trackingEngines(dispatches));
        Update pollTap = new Update(
                "message_callback",
                2L,
                null,
                null,
                new Message(
                        new User(1L, "u", null, false),
                        new Recipient(9L, "dialog", null),
                        2L,
                        new MessageBody("mid", 1L, null, null, null)),
                new Callback(2L, "cb", "poll:abc:0", new User(1L, "u", null, false)),
                null,
                null);
        adapter.onUpdate(pollTap);
        CountDownLatch latch = new CountDownLatch(1);
        latch.await(500, TimeUnit.MILLISECONDS);
        assertThat(dispatches.get()).isZero();
    }

    @Test
    void allowsNonDialogChatsWhenDialogsOnlyDisabled() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        MaxAdapter adapter = adapter(new EngineProvider<>() {
            @Override
            public ScenarioEngine forInstance(String instanceId) {
                calls.incrementAndGet();
                throw new UnsupportedOperationException();
            }

            @Override
            public void release(String instanceId) {
            }
        }, false);
        adapter.onUpdate(new Update(
                "message_created",
                1L,
                null,
                null,
                new Message(
                        new User(1L, "u", null, false),
                        new Recipient(9L, "chat", null),
                        1L,
                        new MessageBody("m", 1L, "hi", null, null)),
                null,
                null,
                null));
        Thread.sleep(400);
        assertThat(calls.get()).isEqualTo(1);
        adapter.close();
    }

    @Test
    void messageCallbackWithoutCallbackPayloadIsIgnored() throws Exception {
        MaxAdapter adapter = adapter(noopEngines());
        adapter.onUpdate(new Update("message_callback", 1L, 3L, null, null, null, null, null));
        Thread.sleep(200);
        adapter.close();
    }

    private MaxAdapter adapter(EngineProvider<ScenarioEngine> engines) {
        return adapter(engines, true);
    }

    private MaxAdapter adapter(EngineProvider<ScenarioEngine> engines, boolean dialogsOnly) {
        MaxApiClient client = MaxApiClient.builder().baseUrl(server.baseUrl()).token("tok").build();
        DialogOutbox outbox = new DialogOutbox(new RateLimiter(System::nanoTime), new RetryPolicy());
        LiveMessageRegistry registry = new LiveMessageRegistry();
        return new MaxAdapter.Builder()
                .engines(engines)
                .binding(new InMemoryControlBinding())
                .client(client)
                .outbox(outbox)
                .deduplicator(new UpdateDeduplicator(Clock.systemUTC()))
                .liveRegistry(registry)
                .imageCache(new MaxImageCache(client, new RetryPolicy(), 8))
                .screens(new MaxScreens(MaxJson.createMapper()))
                .delivery(new ScreenDelivery(client, outbox, registry))
                .pollMessages(new PollMessages(client, outbox, MaxJson.createMapper()))
                .dialogsOnly(dialogsOnly)
                .build();
    }

    private static EngineProvider<ScenarioEngine> noopEngines() {
        return new EngineProvider<>() {
            @Override
            public ScenarioEngine forInstance(String instanceId) {
                throw new UnsupportedOperationException("not expected");
            }

            @Override
            public void release(String instanceId) {
            }
        };
    }

    private static EngineProvider<ScenarioEngine> trackingEngines(AtomicInteger counter) {
        return new EngineProvider<>() {
            @Override
            public ScenarioEngine forInstance(String instanceId) {
                counter.incrementAndGet();
                throw new UnsupportedOperationException("stop");
            }

            @Override
            public void release(String instanceId) {
            }
        };
    }
}
