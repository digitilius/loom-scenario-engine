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

import online.digitilius.loom.max.api.MaxApiException;

import java.io.IOException;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

/**
 * Exponential backoff retry helper for transient Max API failures.
 */
public final class RetryPolicy {

    private final int maxAttempts;
    private final Duration initialBackoff;
    private final Duration maxBackoff;

    /**
     * Default retry policy (5 attempts, 500 ms initial backoff, 30 s cap).
     */
    public RetryPolicy() {
        this(5, Duration.ofMillis(500), Duration.ofSeconds(30));
    }

    /**
     * @param maxAttempts     maximum attempts including the first try
     * @param initialBackoff  first backoff delay
     * @param maxBackoff      maximum backoff delay
     */
    public RetryPolicy(int maxAttempts, Duration initialBackoff, Duration maxBackoff) {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts must be >= 1");
        }
        this.maxAttempts = maxAttempts;
        this.initialBackoff = Objects.requireNonNull(initialBackoff);
        this.maxBackoff = Objects.requireNonNull(maxBackoff);
    }

    /**
     * Executes the callable, retrying retryable {@link MaxApiException}s and {@link IOException}s only.
     *
     * @param action operation to run
     * @param <T>    result type
     * @return action result
     * @throws MaxApiException on non-retryable API errors
     * @throws Exception       when attempts are exhausted
     */
    public <T> T execute(Callable<T> action) throws Exception {
        Duration backoff = initialBackoff;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                return action.call();
            } catch (MaxApiException ex) {
                if (!ex.retryable() || attempt == maxAttempts) {
                    throw ex;
                }
                sleep(backoff, ex);
                backoff = nextBackoff(backoff);
            } catch (IOException ex) {
                if (attempt == maxAttempts) {
                    throw ex;
                }
                sleep(backoff, null);
                backoff = nextBackoff(backoff);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw ex;
            }
        }
        throw new IllegalStateException("unreachable");
    }

    /**
     * Variant of {@link #execute(Callable)} for void operations.
     *
     * @param action runnable operation
     */
    public void run(Runnable action) throws Exception {
        execute(() -> {
            action.run();
            return null;
        });
    }

    private void sleep(Duration backoff, MaxApiException ex) throws InterruptedException {
        Duration delay = backoff;
        if (ex != null && ex.retryAfterSeconds().isPresent()) {
            delay = Duration.ofSeconds(ex.retryAfterSeconds().getAsLong());
        }
        long jitter = ThreadLocalRandom.current().nextLong(0, Math.max(1, delay.toMillis() / 4));
        long nanos = TimeUnit.MILLISECONDS.toNanos(delay.toMillis() + jitter);
        LockSupport.parkNanos(nanos);
        if (Thread.interrupted()) {
            throw new InterruptedException("retry backoff interrupted");
        }
    }

    private Duration nextBackoff(Duration current) {
        Duration doubled = current.multipliedBy(2);
        return doubled.compareTo(maxBackoff) > 0 ? maxBackoff : doubled;
    }
}
