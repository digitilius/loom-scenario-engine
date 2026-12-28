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

import online.digitilius.loom.engine.adapter.BodySegment;
import online.digitilius.loom.engine.adapter.InMemoryControlBinding;
import online.digitilius.loom.engine.adapter.ScreenKeyboard;
import online.digitilius.loom.engine.adapter.ScreenView;
import online.digitilius.loom.engine.model.InteractionMode;
import online.digitilius.loom.engine.model.Sticker;
import online.digitilius.loom.engine.model.StickerSource;
import online.digitilius.loom.engine.model.text.TextEntity;
import online.digitilius.loom.engine.model.text.TextStyle;
import online.digitilius.loom.max.adapter.InstanceExecutor;
import online.digitilius.loom.max.api.MaxApiClient;
import online.digitilius.loom.max.api.MaxJson;
import online.digitilius.loom.max.api.model.Update;
import online.digitilius.loom.max.delivery.DialogOutbox;
import online.digitilius.loom.max.delivery.RateLimiter;
import online.digitilius.loom.max.delivery.RetryPolicy;
import online.digitilius.loom.max.effect.MaxHostEffectSink;
import online.digitilius.loom.max.poll.PollMessages;
import online.digitilius.loom.max.render.MaxHtmlFormatter;
import online.digitilius.loom.max.render.MaxImageCache;
import online.digitilius.loom.max.render.MaxScreens;
import online.digitilius.loom.max.session.LiveMessageRegistry;
import online.digitilius.loom.max.test.StubMaxApiServer;
import online.digitilius.loom.max.transport.UpdateDeduplicator;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class Phase1bCoverageTest {

    @Test
    void instanceExecutorRunsPerInstanceSerially() throws Exception {
        InstanceExecutor executor = new InstanceExecutor();
        AtomicInteger concurrent = new AtomicInteger();
        AtomicInteger maxConcurrent = new AtomicInteger();
        CountDownLatch gate = new CountDownLatch(1);
        for (int i = 0; i < 4; i++) {
            executor.submit("max:1", () -> {
                int now = concurrent.incrementAndGet();
                maxConcurrent.updateAndGet(prev -> Math.max(prev, now));
                try {
                    gate.await(2, TimeUnit.SECONDS);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } finally {
                    concurrent.decrementAndGet();
                }
            });
        }
        gate.countDown();
        Thread.sleep(400);
        executor.close();
        assertThat(maxConcurrent.get()).isEqualTo(1);
    }

    @Test
    void liveRegistryTracksAge() {
        Clock clock = Clock.fixed(Instant.parse("2026-02-01T00:00:00Z"), ZoneOffset.UTC);
        LiveMessageRegistry registry = new LiveMessageRegistry(clock);
        registry.put(1L, "m", Instant.parse("2026-01-01T00:00:00Z"));
        assertThat(registry.isOlderThan(1L, Duration.ofDays(7))).isTrue();
    }

    @Test
    void maxHtmlFormatterHandlesPlainAndMarkdown() {
        MaxHtmlFormatter formatter = new MaxHtmlFormatter();
        assertThat(formatter.formatBody(List.of(
                new online.digitilius.loom.engine.adapter.BodySegment.Plain("p"),
                new online.digitilius.loom.engine.adapter.BodySegment.Markdown("<tag>"))))
                .isEqualTo("p\n&lt;tag&gt;");
        assertThat(formatter.formatPlainLine("x", List.of(
                online.digitilius.loom.engine.model.text.TextStyle.BOLD)))
                .contains("<b>");
        assertThat(formatter.formatBody(List.of(new BodySegment.Markdown("[bad](ftp://x) *i*"))))
                .contains("ftp")
                .contains("<i>i</i>");
        assertThat(formatter.formatInlineQuote(" ")).isEmpty();
        BodySegment.Rich underline = new BodySegment.Rich(
                "u",
                List.of(new TextEntity(0, 1, TextStyle.UNDERLINE)));
        assertThat(formatter.formatBody(List.of(underline))).contains("<u>");
    }

    @Test
    void maxScreensCoversTruncationAndPromptBranches() {
        MaxScreens screens = new MaxScreens(MaxJson.createMapper());
        ScreenView longView = new ScreenView(
                List.of(new BodySegment.Plain("line\n" + "z".repeat(5000))),
                null,
                List.of(),
                null,
                List.of(),
                Optional.empty(),
                null,
                new ScreenKeyboard(List.of()),
                InteractionMode.COMMAND,
                null);
        assertThat(screens.toBody(longView, List.of(), List.of(), null).text()).endsWith("…");
        ScreenView view = new ScreenView(
                List.of(new BodySegment.Plain("body")),
                "prompt",
                List.of(TextStyle.BOLD),
                "empty",
                List.of(TextStyle.ITALIC),
                Optional.empty(),
                null,
                new ScreenKeyboard(List.of()),
                InteractionMode.COMMAND,
                null);
        var body = screens.toBody(view, List.of(), List.of(), null);
        assertThat(body.text()).contains("<b>").contains("body");
    }

    @Test
    void maxAdapterReleasesOnDialogRemovedEvents() throws Exception {
        AtomicInteger releases = new AtomicInteger();
        StubMaxApiServer server = StubMaxApiServer.start();
        server.setHandler((exchange, raw) ->
                StubMaxApiServer.respondUnchecked(exchange, 200, "{}"));
        try {
            MaxAdapter adapter = new MaxAdapter.Builder()
                    .engines(new online.digitilius.loom.engine.adapter.EngineProvider<>() {
                        @Override
                        public online.digitilius.loom.engine.engine.ScenarioEngine forInstance(String id) {
                            throw new UnsupportedOperationException();
                        }

                        @Override
                        public void release(String instanceId) {
                            releases.incrementAndGet();
                        }
                    })
                    .binding(new InMemoryControlBinding())
                    .client(MaxApiClient.builder().baseUrl(server.baseUrl()).token("t").build())
                    .outbox(new DialogOutbox(new RateLimiter(System::nanoTime), new RetryPolicy()))
                    .deduplicator(new UpdateDeduplicator(Clock.systemUTC()))
                    .liveRegistry(new LiveMessageRegistry())
                    .imageCache(new MaxImageCache(
                            MaxApiClient.builder().baseUrl(server.baseUrl()).token("t").build(),
                            new RetryPolicy(),
                            2))
                    .screens(new MaxScreens(MaxJson.createMapper()))
                    .delivery(new online.digitilius.loom.max.session.ScreenDelivery(
                            MaxApiClient.builder().baseUrl(server.baseUrl()).token("t").build(),
                            new DialogOutbox(new RateLimiter(System::nanoTime), new RetryPolicy()),
                            new LiveMessageRegistry()))
                    .pollMessages(new PollMessages(
                            MaxApiClient.builder().baseUrl(server.baseUrl()).token("t").build(),
                            new DialogOutbox(new RateLimiter(System::nanoTime), new RetryPolicy()),
                            MaxJson.createMapper()))
                    .build();
            for (String type : List.of("dialog_removed", "bot_removed")) {
                releases.set(0);
                adapter.onUpdate(new Update(type, 1L, 8L, null, null, null, null, null));
                Thread.sleep(200);
                assertThat(releases.get()).isEqualTo(1);
            }
            adapter.close();
        } finally {
            server.close();
        }
    }

    @Test
    void maxAdapterHandlesLifecycleWithTopLevelChatId() throws Exception {
        AtomicInteger releases = new AtomicInteger();
        StubMaxApiServer server = StubMaxApiServer.start();
        server.setHandler((exchange, raw) ->
                StubMaxApiServer.respondUnchecked(exchange, 200, "{}"));
        try {
            MaxAdapter adapter = new MaxAdapter.Builder()
                    .engines(new online.digitilius.loom.engine.adapter.EngineProvider<>() {
                        @Override
                        public online.digitilius.loom.engine.engine.ScenarioEngine forInstance(String id) {
                            throw new UnsupportedOperationException();
                        }

                        @Override
                        public void release(String instanceId) {
                            releases.incrementAndGet();
                        }
                    })
                    .binding(new InMemoryControlBinding())
                    .client(MaxApiClient.builder().baseUrl(server.baseUrl()).token("t").build())
                    .outbox(new DialogOutbox(new RateLimiter(System::nanoTime), new RetryPolicy()))
                    .deduplicator(new UpdateDeduplicator(Clock.systemUTC()))
                    .liveRegistry(new LiveMessageRegistry())
                    .imageCache(new MaxImageCache(
                            MaxApiClient.builder().baseUrl(server.baseUrl()).token("t").build(),
                            new RetryPolicy(),
                            2))
                    .screens(new MaxScreens(MaxJson.createMapper()))
                    .delivery(new online.digitilius.loom.max.session.ScreenDelivery(
                            MaxApiClient.builder().baseUrl(server.baseUrl()).token("t").build(),
                            new DialogOutbox(new RateLimiter(System::nanoTime), new RetryPolicy()),
                            new LiveMessageRegistry()))
                    .pollMessages(new PollMessages(
                            MaxApiClient.builder().baseUrl(server.baseUrl()).token("t").build(),
                            new DialogOutbox(new RateLimiter(System::nanoTime), new RetryPolicy()),
                            MaxJson.createMapper()))
                    .build();
            adapter.onUpdate(new Update("bot_stopped", 1L, 8L, null, null, null, null, null));
            Thread.sleep(300);
            assertThat(releases.get()).isEqualTo(1);
            adapter.close();
        } finally {
            server.close();
        }
    }

    @Test
    void maxHostEffectSinkCoversStickersAndOrphanQuotes() throws Exception {
        StubMaxApiServer server = StubMaxApiServer.start();
        server.setHandler((exchange, raw) -> {
            if ("POST".equals(exchange.getRequestMethod())) {
                StubMaxApiServer.respondUnchecked(exchange, 200,
                        "{\"message\":{\"body\":{\"mid\":\"m1\"}}}");
            } else {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{}");
            }
        });
        DialogOutbox outbox = new DialogOutbox(new RateLimiter(System::nanoTime), new RetryPolicy());
        MaxApiClient client = MaxApiClient.builder().baseUrl(server.baseUrl()).token("t").build();
        var scheduler = Executors.newSingleThreadScheduledExecutor();
        try {
            MaxHostEffectSink sink = new MaxHostEffectSink(
                    1L, outbox, client, new MaxImageCache(client, new RetryPolicy(), 2), null, scheduler);
            sink.callbackToast("q");
            sink.flushOrphanInlineQuotes();
            sink.showSticker(new Sticker(null, new StickerSource.Emoji("👍"), Duration.ofMillis(50)));
            outbox.enqueue(1L, () -> null).get();
            sink.cancelScheduled();
            sink.showSticker(null);
        } finally {
            scheduler.shutdownNow();
            outbox.close();
            server.close();
        }
    }

    @Test
    void instanceExecutorIgnoresSubmitAfterClose() {
        InstanceExecutor executor = new InstanceExecutor();
        executor.close();
        executor.submit("max:9", () -> {
        });
    }

}
