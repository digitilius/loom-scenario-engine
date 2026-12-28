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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Per-dialog FIFO outbox that applies {@link RateLimiter} and {@link RetryPolicy} before API calls.
 */
public final class DialogOutbox implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(DialogOutbox.class);

    private final RateLimiter rateLimiter;
    private final RetryPolicy retryPolicy;
    private final ConcurrentHashMap<Long, DialogQueue> queues = new ConcurrentHashMap<>();
    private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();
    private final AtomicBoolean closed = new AtomicBoolean();

    /**
     * @param rateLimiter outbound throughput guard
     * @param retryPolicy retry helper for transient failures
     */
    public DialogOutbox(RateLimiter rateLimiter, RetryPolicy retryPolicy) {
        this.rateLimiter = Objects.requireNonNull(rateLimiter);
        this.retryPolicy = Objects.requireNonNull(retryPolicy);
    }

    /**
     * Enqueues an operation for the given dialog. Operations for one chat id run in FIFO order.
     *
     * @param chatId dialog chat id
     * @param action API work to perform
     * @return future completing when the action finishes successfully
     */
    public CompletableFuture<Void> enqueue(long chatId, Callable<Void> action) {
        if (closed.get()) {
            return CompletableFuture.failedFuture(new IllegalStateException("outbox closed"));
        }
        CompletableFuture<Void> future = new CompletableFuture<>();
        DialogQueue queue = queues.compute(chatId, (id, existing) -> {
            DialogQueue target = existing == null ? new DialogQueue(id) : existing;
            target.offer(new OutboxItem(action, future));
            return target;
        });
        if (closed.get()) {
            queue.failIfPending(future, new IllegalStateException("outbox closed"));
            return future;
        }
        try {
            queue.ensureDraining(this);
        } catch (RejectedExecutionException ex) {
            queue.failIfPending(future, ex);
        }
        return future;
    }

    /**
     * Stops accepting work and waits for in-flight dialog queues to drain.
     *
     * @param timeout maximum wait
     * @return {@code true} when all queues finished
     * @throws InterruptedException when interrupted
     */
    public boolean shutdown(Duration timeout) throws InterruptedException {
        closed.set(true);
        queues.values().forEach(DialogQueue::failPending);
        workers.shutdown();
        if (!workers.awaitTermination(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
            workers.shutdownNow();
            return false;
        }
        return true;
    }

    @Override
    public void close() {
        try {
            shutdown(Duration.ofSeconds(10));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            workers.shutdownNow();
        }
    }

    private void removeQueueIfIdle(long chatId, DialogQueue queue) {
        queues.compute(chatId, (id, current) -> {
            if (current != queue) {
                return current;
            }
            return current.isEmptyAndIdle() ? null : current;
        });
    }

    private final class DialogQueue {
        private final long chatId;
        private final LinkedBlockingQueue<OutboxItem> items = new LinkedBlockingQueue<>();
        private final Object drainMonitor = new Object();
        private boolean workerRunning;

        private DialogQueue(long chatId) {
            this.chatId = chatId;
        }

        private void offer(OutboxItem item) {
            items.add(item);
        }

        private void ensureDraining(DialogOutbox outbox) {
            synchronized (drainMonitor) {
                if (workerRunning || closed.get()) {
                    return;
                }
                workerRunning = true;
                outbox.workers.submit(this::drainLoop);
            }
        }

        private void failIfPending(CompletableFuture<Void> future, Throwable error) {
            items.removeIf(item -> item.future() == future);
            if (!future.isDone()) {
                future.completeExceptionally(error);
            }
        }

        private void failPending() {
            OutboxItem item;
            while ((item = items.poll()) != null) {
                item.future().completeExceptionally(new IllegalStateException("outbox closed"));
            }
        }

        private boolean isEmptyAndIdle() {
            synchronized (drainMonitor) {
                return items.isEmpty() && !workerRunning;
            }
        }

        private void drainLoop() {
            try {
                while (true) {
                    OutboxItem item = items.poll();
                    if (item == null) {
                        synchronized (drainMonitor) {
                            item = items.poll();
                            if (item == null) {
                                workerRunning = false;
                                if (!items.isEmpty()) {
                                    workerRunning = true;
                                    continue;
                                }
                                removeQueueIfIdle(chatId, this);
                                return;
                            }
                        }
                    }
                    if (closed.get()) {
                        item.future().completeExceptionally(new IllegalStateException("outbox closed"));
                        continue;
                    }
                    try {
                        rateLimiter.acquire(chatId);
                        retryPolicy.execute(item.action());
                        item.future().complete(null);
                    } catch (Exception ex) {
                        LOG.warn("Outbox delivery failed for chat {}: {}", chatId, ex.toString());
                        item.future().completeExceptionally(ex);
                    }
                }
            } catch (RuntimeException ex) {
                LOG.error("Outbox worker failed for chat {}", chatId, ex);
                synchronized (drainMonitor) {
                    workerRunning = false;
                }
            }
        }
    }

    private record OutboxItem(Callable<Void> action, CompletableFuture<Void> future) {
    }
}
