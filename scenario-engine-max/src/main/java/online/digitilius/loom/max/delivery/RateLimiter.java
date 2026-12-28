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

import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.function.LongSupplier;

/**
 * Token-bucket rate limiter enforcing per-dialog and global Max API throughput limits.
 */
public final class RateLimiter {

    private static final int MAX_DIALOG_BUCKETS = 10_000;

    private final LongSupplier nanoTimeSource;
    private final double perDialogRate;
    private final double perDialogBurst;
    private final double globalRate;
    private final double globalBurst;
    private final ConcurrentHashMap<Long, Bucket> perDialog = new ConcurrentHashMap<>();
    private final Bucket globalBucket;
    private final Object acquireLock = new Object();

    /**
     * Creates a limiter with Max defaults (2 requests/s per dialog, 30/s global).
     *
     * @param nanoTimeSource monotonic nanosecond clock for deterministic tests
     */
    public RateLimiter(LongSupplier nanoTimeSource) {
        this(nanoTimeSource, 2.0, 2.0, 30.0, 30.0);
    }

    /**
     * Creates a limiter with custom rates.
     *
     * @param nanoTimeSource  monotonic nanosecond clock
     * @param perDialogRate   sustained requests per second per dialog
     * @param perDialogBurst  per-dialog burst capacity
     * @param globalRate      global sustained requests per second
     * @param globalBurst     global burst capacity
     */
    public RateLimiter(LongSupplier nanoTimeSource, double perDialogRate, double perDialogBurst,
                       double globalRate, double globalBurst) {
        this.nanoTimeSource = Objects.requireNonNull(nanoTimeSource, "nanoTimeSource");
        this.perDialogRate = perDialogRate;
        this.perDialogBurst = perDialogBurst;
        this.globalRate = globalRate;
        this.globalBurst = globalBurst;
        this.globalBucket = new Bucket(nanoTimeSource, globalBurst, globalRate);
    }

    /**
     * Blocks until both the dialog and global buckets grant one permit simultaneously.
     *
     * @param chatId dialog chat id used for per-dialog limiting
     */
    public void acquire(long chatId) {
        while (true) {
            long waitNanos;
            synchronized (acquireLock) {
                Bucket dialogBucket = perDialog.computeIfAbsent(chatId,
                        ignored -> new Bucket(nanoTimeSource, perDialogBurst, perDialogRate));
                waitNanos = Math.max(dialogBucket.waitNanos(), globalBucket.waitNanos());
                if (waitNanos <= 0) {
                    dialogBucket.consumeOne();
                    globalBucket.consumeOne();
                    pruneIdleDialogBuckets();
                    return;
                }
            }
            LockSupport.parkNanos(waitNanos);
        }
    }

    private void pruneIdleDialogBuckets() {
        if (perDialog.size() <= MAX_DIALOG_BUCKETS) {
            return;
        }
        perDialog.entrySet().removeIf(entry -> entry.getValue().isFullyRefilled());
    }

    private static final class Bucket {
        private final LongSupplier nanoTimeSource;
        private final double capacity;
        private final double ratePerNanos;
        private double tokens;
        private long lastNanos;

        private Bucket(LongSupplier nanoTimeSource, double capacity, double ratePerSecond) {
            this.nanoTimeSource = nanoTimeSource;
            this.capacity = capacity;
            this.ratePerNanos = ratePerSecond / TimeUnit.SECONDS.toNanos(1);
            this.tokens = capacity;
            this.lastNanos = nanoTimeSource.getAsLong();
        }

        private synchronized long waitNanos() {
            refreshTokens();
            if (tokens >= 1.0) {
                return 0L;
            }
            double deficit = 1.0 - tokens;
            long wait = (long) (deficit / ratePerNanos);
            return Math.max(wait, 1L);
        }

        private synchronized void consumeOne() {
            refreshTokens();
            if (tokens < 1.0) {
                throw new IllegalStateException("consumeOne called without available token");
            }
            tokens -= 1.0;
        }

        private synchronized boolean isFullyRefilled() {
            refreshTokens();
            return tokens >= capacity - 1e-9;
        }

        private void refreshTokens() {
            long now = nanoTimeSource.getAsLong();
            if (now > lastNanos) {
                double elapsed = now - lastNanos;
                tokens = Math.min(capacity, tokens + elapsed * ratePerNanos);
            }
            lastNanos = now;
        }
    }
}
