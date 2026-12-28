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

package online.digitilius.loom.max.delivery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import online.digitilius.loom.max.api.MaxApiException;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

class DialogOutboxTest {

    @Test
    void preservesFifoOrderPerDialog() throws Exception {
        DialogOutbox outbox = new DialogOutbox(new RateLimiter(System::nanoTime), new RetryPolicy());
        List<Integer> order = new ArrayList<>();
        CompletableFuture<Void> first = outbox.enqueue(1L, () -> {
            order.add(1);
            return null;
        });
        CompletableFuture<Void> second = outbox.enqueue(1L, () -> {
            order.add(2);
            return null;
        });
        CompletableFuture.allOf(first, second).get(5, TimeUnit.SECONDS);
        assertThat(order).containsExactly(1, 2);
        outbox.close();
    }

    @Test
    void retries429BeforeCompleting() throws Exception {
        DialogOutbox outbox = new DialogOutbox(new RateLimiter(System::nanoTime),
                new RetryPolicy(3, java.time.Duration.ofMillis(1), java.time.Duration.ofMillis(5)));
        List<Integer> attempts = new ArrayList<>();
        CompletableFuture<Void> done = outbox.enqueue(2L, () -> {
            attempts.add(1);
            if (attempts.size() < 2) {
                throw MaxApiException.from(429, "rate", "x", OptionalLong.empty());
            }
            return null;
        });
        done.get(5, TimeUnit.SECONDS);
        assertThat(attempts).hasSize(2);
        outbox.close();
    }

    @Test
    void concurrentProducersDrainSafely() throws Exception {
        DialogOutbox outbox = new DialogOutbox(new RateLimiter(System::nanoTime), new RetryPolicy());
        AtomicInteger completed = new AtomicInteger();
        int tasks = 24;
        try (ExecutorService pool = Executors.newFixedThreadPool(16)) {
            List<CompletableFuture<Void>> done = new ArrayList<>();
            for (int i = 0; i < tasks; i++) {
                done.add(CompletableFuture.runAsync(() -> {
                    try {
                        outbox.enqueue(99L, () -> {
                            completed.incrementAndGet();
                            return null;
                        }).get(15, TimeUnit.SECONDS);
                    } catch (Exception ex) {
                        throw new RuntimeException(ex);
                    }
                }, pool));
            }
            CompletableFuture.allOf(done.toArray(CompletableFuture[]::new)).get(60, TimeUnit.SECONDS);
        }
        assertThat(completed.get()).isEqualTo(tasks);
        outbox.close();
    }

    @Test
    void shutdownDoesNotHangEnqueuedWork() throws Exception {
        DialogOutbox outbox = new DialogOutbox(new RateLimiter(System::nanoTime), new RetryPolicy());
        CountDownLatch started = new CountDownLatch(1);
        CompletableFuture<Void> inFlight = outbox.enqueue(5L, () -> {
            started.countDown();
            Thread.sleep(200);
            return null;
        });
        started.await(5, TimeUnit.SECONDS);
        CompletableFuture<Void> afterClose = outbox.enqueue(5L, () -> null);
        outbox.close();
        inFlight.get(5, TimeUnit.SECONDS);
        assertThat(afterClose.isCompletedExceptionally()).isTrue();
    }

    @Test
    void surfacesDeliveryFailures() {
        DialogOutbox outbox = new DialogOutbox(new RateLimiter(System::nanoTime), new RetryPolicy(1,
                Duration.ofMillis(1), Duration.ofMillis(1)));
        CompletableFuture<Void> failed = outbox.enqueue(3L, () -> {
            throw new IllegalStateException("boom");
        });
        assertThatThrownBy(() -> failed.get(5, TimeUnit.SECONDS))
                .hasRootCauseInstanceOf(IllegalStateException.class);
        outbox.close();
    }

    @Test
    void shutdownTimeoutReturnsFalseWhenWorkRemains() throws Exception {
        DialogOutbox outbox = new DialogOutbox(new RateLimiter(System::nanoTime), new RetryPolicy());
        CountDownLatch hold = new CountDownLatch(1);
        CountDownLatch started = new CountDownLatch(1);
        outbox.enqueue(8L, () -> {
            started.countDown();
            hold.await(5, TimeUnit.SECONDS);
            return null;
        });
        started.await(5, TimeUnit.SECONDS);
        assertThat(outbox.shutdown(Duration.ofMillis(50))).isFalse();
        hold.countDown();
        outbox.close();
    }

    @Test
    void failsQueuedItemWhenOutboxClosesDuringDrain() throws Exception {
        DialogOutbox outbox = new DialogOutbox(new RateLimiter(System::nanoTime), new RetryPolicy());
        CountDownLatch firstRunning = new CountDownLatch(1);
        CompletableFuture<Void> first = outbox.enqueue(4L, () -> {
            firstRunning.countDown();
            Thread.sleep(300);
            return null;
        });
        firstRunning.await(5, TimeUnit.SECONDS);
        CompletableFuture<Void> second = outbox.enqueue(4L, () -> null);
        outbox.close();
        assertThatThrownBy(() -> second.get(5, TimeUnit.SECONDS))
                .hasRootCauseInstanceOf(IllegalStateException.class);
        first.get(5, TimeUnit.SECONDS);
    }
}
