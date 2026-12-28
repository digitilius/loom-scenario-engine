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

package online.digitilius.loom.max.session;

import online.digitilius.loom.max.api.MaxApiClient;
import online.digitilius.loom.max.api.model.NewMessageBody;
import online.digitilius.loom.max.delivery.DialogOutbox;
import online.digitilius.loom.max.delivery.RateLimiter;
import online.digitilius.loom.max.delivery.RetryPolicy;
import online.digitilius.loom.max.test.StubMaxApiServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class LiveMessageRegistryTest {

    private StubMaxApiServer server;
    private MaxApiClient client;
    private LiveMessageRegistry registry;
    private ScreenDelivery delivery;

    @BeforeEach
    void setUp() throws Exception {
        server = StubMaxApiServer.start();
        client = MaxApiClient.builder().baseUrl(server.baseUrl()).token("tok").build();
        Clock clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneId.of("UTC"));
        registry = new LiveMessageRegistry(clock);
        delivery = new ScreenDelivery(
                client,
                new DialogOutbox(new RateLimiter(System::nanoTime), new RetryPolicy()),
                registry,
                Duration.ofDays(7));
    }

    @AfterEach
    void tearDown() {
        server.close();
    }

    @Test
    void sendsNewWhenNoLiveOnCallback() throws Exception {
        AtomicInteger posts = new AtomicInteger();
        server.setHandler((exchange, body) -> {
            if ("POST".equals(exchange.getRequestMethod())) {
                posts.incrementAndGet();
                StubMaxApiServer.respondUnchecked(exchange, 200,
                        "{\"message\":{\"body\":{\"mid\":\"new\"}}}");
            } else {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{\"success\":true}");
            }
        });
        delivery.deliverAfterCallback(4L, new NewMessageBody("x", List.of(), "html", null, null));
        assertThat(posts.get()).isEqualTo(1);
        assertThat(registry.get(4L)).isPresent();
    }

    @Test
    void deleteToleratesNon404ApiErrors() throws Exception {
        registry.putNow(6L, "mid");
        server.setHandler((exchange, body) -> {
            if ("DELETE".equals(exchange.getRequestMethod())) {
                StubMaxApiServer.respondUnchecked(exchange, 500,
                        "{\"code\":\"err\",\"message\":\"no\"}");
            } else if ("POST".equals(exchange.getRequestMethod())) {
                StubMaxApiServer.respondUnchecked(exchange, 200,
                        "{\"message\":{\"body\":{\"mid\":\"n2\"}}}");
            } else {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{\"success\":true}");
            }
        });
        delivery.deliverAfterText(6L, new NewMessageBody("z", List.of(), "html", null, null));
        Thread.sleep(400);
    }

    @Test
    void deleteIgnores404() throws Exception {
        registry.putNow(7L, "gone");
        server.setHandler((exchange, body) -> {
            if ("DELETE".equals(exchange.getRequestMethod())) {
                StubMaxApiServer.respondUnchecked(exchange, 404,
                        "{\"code\":\"not.found\",\"message\":\"gone\"}");
            } else if ("POST".equals(exchange.getRequestMethod())) {
                StubMaxApiServer.respondUnchecked(exchange, 200,
                        "{\"message\":{\"body\":{\"mid\":\"n\"}}}");
            } else {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{\"success\":true}");
            }
        });
        delivery.deliverAfterText(7L, new NewMessageBody("y", List.of(), "html", null, null));
        Thread.sleep(400);
    }

    @Test
    void editsOnCallbackWhenYoung() throws Exception {
        registry.put(1L, "mid-old", Instant.parse("2026-01-01T00:00:00Z"));
        AtomicReference<String> method = new AtomicReference<>();
        server.setHandler((exchange, body) -> {
            method.set(exchange.getRequestMethod());
            StubMaxApiServer.respondUnchecked(exchange, 200, "{\"success\":true}");
        });
        delivery.deliverAfterCallback(1L, new NewMessageBody("x", null, "html", null, null));
        assertThat(method.get()).isEqualTo("PUT");
    }

    @Test
    void resendsWhenOlderThanSevenDays() throws Exception {
        registry.put(1L, "mid-old", Instant.parse("2025-01-01T00:00:00Z"));
        AtomicInteger posts = new AtomicInteger();
        server.setHandler((exchange, body) -> {
            if ("POST".equals(exchange.getRequestMethod())) {
                posts.incrementAndGet();
                StubMaxApiServer.respondUnchecked(exchange, 200, "{\"message\":{\"body\":{\"mid\":\"mid-new\"}}}");
            } else {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{\"success\":true}");
            }
        });
        delivery.deliverAfterCallback(1L, new NewMessageBody("x", null, "html", null, null));
        assertThat(posts.get()).isEqualTo(1);
        assertThat(registry.get(1L)).get().extracting(LiveMessageRegistry.LiveMessage::messageId).isEqualTo("mid-new");
    }

    @Test
    void textInputSendsNewAndDeletesOld() throws Exception {
        registry.putNow(2L, "mid-live");
        AtomicInteger deletes = new AtomicInteger();
        server.setHandler((exchange, body) -> {
            if ("DELETE".equals(exchange.getRequestMethod())) {
                deletes.incrementAndGet();
            }
            if ("POST".equals(exchange.getRequestMethod())) {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{\"message\":{\"body\":{\"mid\":\"mid-new\"}}}");
            } else {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{\"success\":true}");
            }
        });
        delivery.deliverAfterText(2L, new NewMessageBody("y", null, "html", null, null));
        Thread.sleep(300);
        assertThat(deletes.get()).isEqualTo(1);
        assertThat(registry.get(2L)).get().extracting(LiveMessageRegistry.LiveMessage::messageId).isEqualTo("mid-new");
    }

    @Test
    void editFailureFallsBackToSend() throws Exception {
        registry.putNow(3L, "mid-live");
        AtomicInteger puts = new AtomicInteger();
        server.setHandler((exchange, body) -> {
            if ("PUT".equals(exchange.getRequestMethod())) {
                StubMaxApiServer.respondUnchecked(exchange, 200,
                        "{\"success\":false,\"code\":\"message.gone\"}");
            } else if ("POST".equals(exchange.getRequestMethod())) {
                puts.incrementAndGet();
                StubMaxApiServer.respondUnchecked(exchange, 200,
                        "{\"message\":{\"body\":{\"mid\":\"mid-new\"}}}");
            } else {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{\"success\":true}");
            }
        });
        delivery.deliverAfterCallback(3L, new NewMessageBody("z", null, "html", null, null));
        assertThat(puts.get()).isEqualTo(1);
    }

    @Test
    void finishClearsRegistry() {
        registry.putNow(8L, "mid");
        server.setHandler((exchange, body) -> StubMaxApiServer.respondUnchecked(exchange, 200,
                "{\"success\":true}"));
        delivery.finish(8L);
        assertThat(registry.get(8L)).isEmpty();
    }

    @Test
    void onEvictedIgnoresNonMaxInstanceIds() {
        registry.putNow(10L, "m");
        registry.onEvicted("telegram:10");
        assertThat(registry.get(10L)).isPresent();
    }

    @Test
    void onEvictedClearsChatFromInstanceId() {
        registry.putNow(9L, "m");
        registry.onEvicted("max:9");
        assertThat(registry.get(9L)).isEmpty();
    }
}
