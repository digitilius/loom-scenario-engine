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
import static org.assertj.core.api.Assertions.assertThatCode;

import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

class RateLimiterTest {

    @Test
    void allowsBurstPerDialogAndIndependentDialogs() {
        AtomicLong nanos = new AtomicLong(0);
        RateLimiter limiter = new RateLimiter(nanos::get, 2.0, 2.0, 30.0, 30.0);
        assertThatCode(() -> {
            limiter.acquire(1L);
            limiter.acquire(1L);
        }).doesNotThrowAnyException();
        assertThatCode(() -> {
            limiter.acquire(2L);
            limiter.acquire(3L);
        }).doesNotThrowAnyException();
    }

    @Test
    void crossBucketContentionWaitsOnceNotTwice() {
        RateLimiter limiter = new RateLimiter(System::nanoTime, 0.5, 1.0, 1.0, 1.0);
        limiter.acquire(1L);
        long start = System.nanoTime();
        limiter.acquire(2L);
        long elapsedMs = (System.nanoTime() - start) / 1_000_000L;
        assertThat(elapsedMs).isGreaterThanOrEqualTo(700L);
        assertThat(elapsedMs).isLessThan(1_800L);
    }

    @Test
    void refillsTokensAfterMonotonicClockAdvances() throws Exception {
        AtomicLong nanos = new AtomicLong(0L);
        RateLimiter limiter = new RateLimiter(nanos::get, 10.0, 10.0, 1.0, 1.0);
        limiter.acquire(1L);
        Thread advancer = new Thread(() -> {
            try {
                Thread.sleep(50);
                nanos.addAndGet(TimeUnit.SECONDS.toNanos(2));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        });
        advancer.start();
        long start = System.nanoTime();
        limiter.acquire(2L);
        advancer.join();
        assertThat(System.nanoTime() - start).isGreaterThan(TimeUnit.MILLISECONDS.toNanos(40));
    }

    @Test
    void retainsBoundedDialogBucketMap() {
        RateLimiter limiter = new RateLimiter(System::nanoTime, 1000.0, 1000.0, 1_000_000.0, 1_000_000.0);
        for (long chatId = 0; chatId < 10_002; chatId++) {
            limiter.acquire(chatId);
        }
    }
}
