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

package online.digitilius.loom.engine.adapter;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

class LruEngineProviderTest {

    @Test
    void reusesInstanceForSameId() {
        LruEngineProvider<String> provider = new LruEngineProvider<>(4, id -> "engine-" + id);
        assertSame(provider.forInstance("a"), provider.forInstance("a"));
    }

    @Test
    void evictsLeastRecentlyUsed() {
        List<String> evicted = new ArrayList<>();
        AtomicInteger serial = new AtomicInteger();
        LruEngineProvider<Object> provider = new LruEngineProvider<>(
                2,
                id -> serial.incrementAndGet(),
                null,
                evicted::add);

        Object firstOne = provider.forInstance("one");
        provider.forInstance("two");
        provider.forInstance("three");

        assertEquals(List.of("one"), evicted);
        assertNotSame(firstOne, provider.forInstance("one"));
    }

    @Test
    void releaseUnbindsAndNotifies() {
        RecordingBinding binding = new RecordingBinding();
        List<String> evicted = new ArrayList<>();
        LruEngineProvider<String> provider = new LruEngineProvider<>(
                4,
                id -> id,
                binding,
                evicted::add);

        provider.forInstance("user");
        provider.release("user");

        assertEquals(List.of("user"), binding.unbound);
        assertEquals(List.of("user"), evicted);
    }

    @Test
    void concurrentForInstanceIsSafe() throws InterruptedException {
        LruEngineProvider<String> provider = new LruEngineProvider<>(8, id -> "v");
        ExecutorService pool = Executors.newFixedThreadPool(8);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger errors = new AtomicInteger();

        for (int i = 0; i < 32; i++) {
            pool.submit(() -> {
                try {
                    start.await();
                    provider.forInstance("shared");
                } catch (InterruptedException e) {
                    errors.incrementAndGet();
                    Thread.currentThread().interrupt();
                }
            });
        }
        start.countDown();
        pool.shutdown();
        assertEquals(true, pool.awaitTermination(5, TimeUnit.SECONDS));
        assertEquals(0, errors.get());
        assertEquals("v", provider.forInstance("shared"));
    }

    private static final class RecordingBinding implements ControlBinding {
        private final List<String> unbound = new ArrayList<>();

        @Override
        public List<List<BoundButton>> bind(String instanceId, ScreenKeyboard keyboard) {
            return List.of();
        }

        @Override
        public Optional<ScreenControl> resolve(String instanceId, String token) {
            return Optional.empty();
        }

        @Override
        public void unbind(String instanceId) {
            unbound.add(instanceId);
        }
    }
}