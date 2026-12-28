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

package online.digitilius.loom.max.transport;

import online.digitilius.loom.max.api.MaxApiClient;
import online.digitilius.loom.max.api.MaxApiException;
import online.digitilius.loom.max.api.model.Update;
import online.digitilius.loom.max.api.model.UpdatesResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Background long-polling loop over {@code GET /updates}.
 */
public final class LongPollingReceiver implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(LongPollingReceiver.class);

    private final MaxApiClient client;
    private final int timeoutSeconds;
    private final int limit;
    private final List<String> types;
    private final Consumer<Update> handler;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "max-long-polling");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean running = new AtomicBoolean();

    /**
     * @param client          API client
     * @param timeoutSeconds  long-poll timeout (0–90)
     * @param limit           maximum updates per batch
     * @param types           optional update type filter
     * @param handler         update consumer
     */
    public LongPollingReceiver(MaxApiClient client, int timeoutSeconds, int limit,
                               List<String> types, Consumer<Update> handler) {
        this.client = Objects.requireNonNull(client);
        this.timeoutSeconds = timeoutSeconds;
        this.limit = limit;
        this.types = types == null ? List.of() : List.copyOf(types);
        this.handler = Objects.requireNonNull(handler);
    }

    /**
     * Starts the polling loop asynchronously.
     */
    public void start() {
        if (!running.compareAndSet(false, true)) {
            return;
        }
        executor.submit(this::pollLoop);
    }

    /**
     * Requests a graceful stop; the current batch may still finish.
     */
    public void stop() {
        running.set(false);
    }

    @Override
    public void close() {
        stop();
        executor.shutdown();
        try {
            if (!executor.awaitTermination(10, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            executor.shutdownNow();
        }
    }

    private void pollLoop() {
        Long marker = null;
        Duration backoff = Duration.ofSeconds(1);
        while (running.get()) {
            try {
                UpdatesResponse response = client.getUpdates(marker, timeoutSeconds, limit, types);
                if (response.updates() != null) {
                    for (Update update : response.updates()) {
                        if (!running.get()) {
                            return;
                        }
                        handler.accept(update);
                    }
                }
                if (response.marker() != null) {
                    marker = response.marker();
                }
                backoff = Duration.ofSeconds(1);
            } catch (MaxApiException ex) {
                if (ex.isAuthFailure()) {
                    LOG.error("Stopping long polling after auth failure: {}", ex.getMessage());
                    running.set(false);
                    return;
                }
                if (!running.get()) {
                    return;
                }
                LOG.warn("Long polling error: {}", ex.getMessage());
                sleep(backoff);
                backoff = min(backoff.multipliedBy(2), Duration.ofSeconds(30));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                running.set(false);
                return;
            } catch (Exception ex) {
                if (!running.get()) {
                    return;
                }
                LOG.warn("Long polling transport error: {}", ex.toString());
                sleep(backoff);
                backoff = min(backoff.multipliedBy(2), Duration.ofSeconds(30));
            }
        }
    }

    private static void sleep(Duration duration) {
        try {
            Thread.sleep(duration.toMillis());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private static Duration min(Duration left, Duration right) {
        return left.compareTo(right) < 0 ? left : right;
    }
}
