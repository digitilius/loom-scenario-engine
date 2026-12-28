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

import java.util.OptionalLong;
import java.util.concurrent.atomic.AtomicInteger;

class RetryPolicyTest {

    @Test
    void rejectsInvalidMaxAttempts() {
        assertThatThrownBy(() -> new RetryPolicy(0, java.time.Duration.ofMillis(1), java.time.Duration.ofMillis(1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void retriesAttachmentNotReadyThenSucceeds() throws Exception {
        RetryPolicy policy = new RetryPolicy(4, java.time.Duration.ofMillis(1), java.time.Duration.ofMillis(5));
        AtomicInteger attempts = new AtomicInteger();
        String result = policy.execute(() -> {
            if (attempts.getAndIncrement() < 2) {
                throw MaxApiException.from(400, "attachment.not.ready", "wait", OptionalLong.empty());
            }
            return "ok";
        });
        assertThat(result).isEqualTo("ok");
        assertThat(attempts.get()).isEqualTo(3);
    }

    @Test
    void honorsRetryAfterOn429() throws Exception {
        RetryPolicy policy = new RetryPolicy(3, java.time.Duration.ofMillis(1), java.time.Duration.ofMillis(5));
        AtomicInteger attempts = new AtomicInteger();
        policy.execute(() -> {
            if (attempts.getAndIncrement() == 0) {
                throw MaxApiException.from(429, "rate.limit", "slow", OptionalLong.of(1));
            }
            return null;
        });
        assertThat(attempts.get()).isEqualTo(2);
    }

    @Test
    void doesNotRetry401() {
        RetryPolicy policy = new RetryPolicy(5, java.time.Duration.ofMillis(1), java.time.Duration.ofMillis(5));
        assertThatThrownBy(() -> policy.execute(() -> {
            throw MaxApiException.from(401, "verify.token", "bad", OptionalLong.empty());
        })).isInstanceOf(MaxApiException.class);
    }

    @Test
    void doesNotRetryProgrammingErrors() {
        RetryPolicy policy = new RetryPolicy(5, java.time.Duration.ofMillis(1), java.time.Duration.ofMillis(5));
        AtomicInteger attempts = new AtomicInteger();
        assertThatThrownBy(() -> policy.execute(() -> {
            attempts.incrementAndGet();
            throw new IllegalArgumentException("bad arg");
        })).isInstanceOf(IllegalArgumentException.class);
        assertThat(attempts.get()).isEqualTo(1);
    }

    @Test
    void abortsWhenInterruptedDuringBackoff() {
        RetryPolicy policy = new RetryPolicy(5, java.time.Duration.ofMillis(500), java.time.Duration.ofSeconds(1));
        Thread testThread = Thread.currentThread();
        AtomicInteger attempts = new AtomicInteger();
        assertThatThrownBy(() -> policy.execute(() -> {
            if (attempts.getAndIncrement() == 0) {
                testThread.interrupt();
                throw MaxApiException.from(503, "down", "x", OptionalLong.empty());
            }
            return null;
        })).isInstanceOf(InterruptedException.class);
        assertThat(attempts.get()).isEqualTo(1);
        Thread.interrupted();
    }
}
