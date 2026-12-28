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

package online.digitilius.loom.max.adapter;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class InstanceExecutorTest {

    @Test
    void runsSameInstanceTasksInStrictFifoOrder() throws Exception {
        InstanceExecutor executor = new InstanceExecutor();
        String instanceId = "max:1";
        List<Integer> runOrder = Collections.synchronizedList(new ArrayList<>());
        List<Integer> submitOrder = Collections.synchronizedList(new ArrayList<>());
        int taskCount = 60;
        CountDownLatch finished = new CountDownLatch(taskCount);
        ExecutorService submitters = Executors.newVirtualThreadPerTaskExecutor();
        Object submitLock = new Object();
        try {
            for (int i = 0; i < taskCount; i++) {
                int taskId = i;
                submitters.submit(() -> {
                    synchronized (submitLock) {
                        submitOrder.add(taskId);
                        executor.submit(instanceId, () -> {
                            runOrder.add(taskId);
                            finished.countDown();
                        });
                    }
                });
            }
            assertThat(finished.await(30, TimeUnit.SECONDS)).isTrue();
        } finally {
            submitters.shutdownNow();
            executor.close();
        }
        assertThat(runOrder).containsExactlyElementsOf(submitOrder);
    }

    @Test
    void continuesDrainAfterTaskFailure() throws Exception {
        InstanceExecutor executor = new InstanceExecutor();
        List<Integer> runOrder = Collections.synchronizedList(new ArrayList<>());
        executor.submit("max:9", () -> {
            throw new RuntimeException("boom");
        });
        executor.submit("max:9", () -> runOrder.add(2));
        Thread.sleep(300);
        executor.close();
        assertThat(runOrder).containsExactly(2);
    }

    @Test
    void continuesDrainAfterAssertionError() throws Exception {
        InstanceExecutor executor = new InstanceExecutor();
        List<Integer> runOrder = Collections.synchronizedList(new ArrayList<>());
        executor.submit("max:10", () -> {
            throw new AssertionError("boom");
        });
        executor.submit("max:10", () -> runOrder.add(2));
        Thread.sleep(300);
        executor.close();
        assertThat(runOrder).containsExactly(2);
    }

    @Test
    void allowsConcurrentWorkAcrossInstances() throws Exception {
        InstanceExecutor executor = new InstanceExecutor();
        AtomicInteger inFlight = new AtomicInteger();
        AtomicInteger maxInFlight = new AtomicInteger();
        CountDownLatch started = new CountDownLatch(2);
        CountDownLatch release = new CountDownLatch(1);
        executor.submit("max:1", () -> {
            started.countDown();
            awaitQuietly(release);
        });
        executor.submit("max:2", () -> {
            started.countDown();
            int flight = inFlight.incrementAndGet();
            maxInFlight.updateAndGet(current -> Math.max(current, flight));
            awaitQuietly(release);
            inFlight.decrementAndGet();
        });
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
        Thread.sleep(100);
        release.countDown();
        executor.close();
        assertThat(maxInFlight.get()).isGreaterThanOrEqualTo(1);
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
