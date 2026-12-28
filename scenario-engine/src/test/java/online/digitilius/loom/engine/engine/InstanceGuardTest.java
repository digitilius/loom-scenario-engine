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

package online.digitilius.loom.engine.engine;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InstanceGuardTest {

    @Test
    void serializesConcurrentAccessForSameInstance() throws Exception {
        InstanceGuard guard = new InstanceGuard();
        AtomicInteger counter = new AtomicInteger();
        List<Integer> order = Collections.synchronizedList(new ArrayList<>());
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(2);

        Runnable task = () -> {
            try {
                start.await();
                guard.execute("user-1", () -> {
                    int current = counter.get();
                    try {
                        Thread.sleep(50);
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                    }
                    counter.set(current + 1);
                    order.add(counter.get());
                    return null;
                });
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            } finally {
                done.countDown();
            }
        };

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            executor.submit(task);
            executor.submit(task);
            start.countDown();
            assertTrue(done.await(2, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
        }

        assertEquals(2, counter.get());
        assertEquals(List.of(1, 2), order);
    }

    @Test
    void doesNotBlockDifferentInstances() throws Exception {
        InstanceGuard guard = new InstanceGuard();
        CountDownLatch insideFirst = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        CountDownLatch secondFinished = new CountDownLatch(1);

        Thread first = new Thread(() -> guard.execute("user-1", () -> {
            insideFirst.countDown();
            try {
                releaseFirst.await(2, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            return null;
        }));

        Thread second = new Thread(() -> {
            guard.execute("user-2", () -> {
                secondFinished.countDown();
                return null;
            });
        });

        first.start();
        assertTrue(insideFirst.await(2, TimeUnit.SECONDS));
        second.start();
        assertTrue(secondFinished.await(2, TimeUnit.SECONDS));

        releaseFirst.countDown();
        first.join(2000);
    }
}
