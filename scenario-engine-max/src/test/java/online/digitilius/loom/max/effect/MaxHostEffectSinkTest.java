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

package online.digitilius.loom.max.effect;

import online.digitilius.loom.max.api.MaxApiClient;
import online.digitilius.loom.max.delivery.DialogOutbox;
import online.digitilius.loom.max.delivery.RateLimiter;
import online.digitilius.loom.max.delivery.RetryPolicy;
import online.digitilius.loom.engine.adapter.ClasspathAssets;
import online.digitilius.loom.engine.model.Sticker;
import online.digitilius.loom.engine.model.StickerSource;
import online.digitilius.loom.max.render.MaxImageCache;
import online.digitilius.loom.max.test.StubMaxApiServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class MaxHostEffectSinkTest {

    private StubMaxApiServer server;
    private MaxApiClient client;
    private DialogOutbox outbox;

    @BeforeEach
    void setUp() throws Exception {
        server = StubMaxApiServer.start();
        client = MaxApiClient.builder().baseUrl(server.baseUrl()).token("tok").build();
        outbox = new DialogOutbox(new RateLimiter(System::nanoTime), new RetryPolicy());
    }

    @AfterEach
    void tearDown() {
        server.close();
    }

    @Test
    void callbackToastCollectedAsInlineQuote() {
        MaxHostEffectSink sink = new MaxHostEffectSink(
                1L,
                outbox,
                client,
                new MaxImageCache(client, new RetryPolicy(), 4),
                null,
                Executors.newSingleThreadScheduledExecutor());
        sink.callbackToast("saved");
        assertThat(sink.drainInlineQuotes()).containsExactly("saved");
        sink.dismissInbound("x");
    }

    @Test
    void bubbleToastSendsMessage() throws Exception {
        server.setHandler((exchange, body) -> {
            if ("POST".equals(exchange.getRequestMethod())
                    && exchange.getRequestURI().getPath().equals("/messages")) {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{\"message\":{\"body\":{\"mid\":\"b1\"}}}");
            } else {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{}");
            }
        });
        MaxHostEffectSink sink = new MaxHostEffectSink(
                2L,
                outbox,
                client,
                new MaxImageCache(client, new RetryPolicy(), 4),
                null,
                Executors.newSingleThreadScheduledExecutor());
        sink.bubbleToast("hi", Duration.ofSeconds(30));
        outbox.enqueue(2L, () -> null).get();
        assertThat(server.queryStrings().stream().anyMatch(q -> q.contains("chat_id=2"))).isTrue();
    }

    @Test
    void bubbleToastEscapesHtmlInMessageText() throws Exception {
        AtomicReference<String> postedBody = new AtomicReference<>();
        server.setHandler((exchange, body) -> {
            if ("POST".equals(exchange.getRequestMethod())
                    && exchange.getRequestURI().getPath().equals("/messages")) {
                postedBody.set(new String(body));
                StubMaxApiServer.respondUnchecked(exchange, 200, "{\"message\":{\"body\":{\"mid\":\"b1\"}}}");
            } else {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{}");
            }
        });
        MaxHostEffectSink sink = new MaxHostEffectSink(
                4L,
                outbox,
                client,
                new MaxImageCache(client, new RetryPolicy(), 4),
                null,
                Executors.newSingleThreadScheduledExecutor());
        sink.bubbleToast("a <tag> & x", Duration.ofSeconds(30));
        outbox.enqueue(4L, () -> null).get();
        assertThat(postedBody.get()).contains("a &lt;tag&gt; &amp; x");
    }

    @Test
    void showStickerFileUploadsClasspathAsset() throws Exception {
        AtomicInteger posts = new AtomicInteger();
        server.setHandler((exchange, body) -> {
            String path = exchange.getRequestURI().getPath();
            if (path.startsWith("/uploads") || "POST".equals(exchange.getRequestMethod())) {
                posts.incrementAndGet();
                StubMaxApiServer.respondUnchecked(exchange, 200,
                        path.startsWith("/uploads")
                                ? "{\"url\":\"" + server.baseUrl() + "/upload\",\"token\":\"img\"}"
                                : "{\"message\":{\"body\":{\"mid\":\"s1\"}},\"token\":\"img\"}");
            } else {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{}");
            }
        });
        var scheduler = Executors.newSingleThreadScheduledExecutor();
        MaxHostEffectSink sink = new MaxHostEffectSink(
                5L,
                outbox,
                client,
                new MaxImageCache(client, new RetryPolicy(), 4),
                ClasspathAssets.contextClassLoader(),
                scheduler);
        sink.showSticker(new Sticker(null, new StickerSource.File("tiny.png"), Duration.ofSeconds(1)));
        outbox.enqueue(5L, () -> null).get();
        assertThat(posts.get()).isGreaterThanOrEqualTo(1);
        scheduler.shutdownNow();
    }

    @Test
    void flushOrphanInlineQuotesSendsMultipleBlockquotes() throws Exception {
        AtomicReference<String> posted = new AtomicReference<>();
        server.setHandler((exchange, body) -> {
            if ("POST".equals(exchange.getRequestMethod())) {
                posted.set(new String(body));
            }
            StubMaxApiServer.respondUnchecked(exchange, 200, "{\"message\":{\"body\":{\"mid\":\"m\"}}}");
        });
        MaxHostEffectSink sink = new MaxHostEffectSink(
                6L,
                outbox,
                client,
                new MaxImageCache(client, new RetryPolicy(), 2),
                null,
                Executors.newSingleThreadScheduledExecutor());
        sink.callbackToast("one");
        sink.callbackToast("two <x>");
        sink.flushOrphanInlineQuotes();
        outbox.enqueue(6L, () -> null).get();
        assertThat(posted.get()).contains("one").contains("&lt;x&gt;");
    }

    @Test
    void acknowledgesCallbackViaOutbox() throws Exception {
        AtomicInteger answers = new AtomicInteger();
        server.setHandler((exchange, body) -> {
            if (exchange.getRequestURI().getPath().equals("/answers")) {
                answers.incrementAndGet();
            }
            StubMaxApiServer.respondUnchecked(exchange, 200, "{}");
        });
        MaxHostEffectSink sink = new MaxHostEffectSink(
                3L,
                outbox,
                client,
                new MaxImageCache(client, new RetryPolicy(), 4),
                null,
                Executors.newSingleThreadScheduledExecutor());
        sink.setCallbackId("cb-1");
        sink.acknowledgeCallback();
        outbox.enqueue(3L, () -> null).get();
        assertThat(answers.get()).isEqualTo(1);
    }
}
