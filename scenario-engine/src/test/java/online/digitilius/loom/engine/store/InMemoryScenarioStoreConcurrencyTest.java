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

package online.digitilius.loom.engine.store;

import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InMemoryScenarioStoreConcurrencyTest {

    @Test
    void parallelSavesKeepEverySession() throws Exception {
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        int userCount = 256;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(8);
        List<Future<?>> writes = new ArrayList<>();

        try {
            for (int index = 0; index < userCount; index++) {
                int userIndex = index;
                writes.add(executor.submit(() -> {
                    start.await();
                    store.save("user-" + userIndex, stackFor(userIndex));
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> write : writes) {
                write.get();
            }
        } finally {
            executor.shutdownNow();
        }

        for (int index = 0; index < userCount; index++) {
            ScenarioStack restored = store.find("user-" + index).orElseThrow();
            assertEquals("step-" + index, restored.top().stepId());
        }
    }

    @Test
    void readsAndDeletesRunInParallelWithSaves() throws Exception {
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        int userCount = 128;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(4);
        List<Future<?>> tasks = new ArrayList<>();

        try {
            for (int index = 0; index < userCount; index++) {
                int userIndex = index;
                tasks.add(executor.submit(() -> {
                    start.await();
                    store.save("keep-" + userIndex, stackFor(userIndex));
                    store.save("drop-" + userIndex, stackFor(userIndex));
                    store.find("keep-" + userIndex);
                    store.delete("drop-" + userIndex);
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> task : tasks) {
                task.get();
            }
        } finally {
            executor.shutdownNow();
        }

        for (int index = 0; index < userCount; index++) {
            assertTrue(store.find("keep-" + index).isPresent());
            assertTrue(store.find("drop-" + index).isEmpty());
        }
    }

    @Test
    void savedStackIsCopiedDefensively() {
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        ScenarioStack stack = stackFor(1);
        store.save("user", stack);

        stack.push(new ScenarioInstance("scenario", "step-2", Map.of(), null));

        assertEquals("step-1", store.find("user").orElseThrow().top().stepId());
    }

    private static ScenarioStack stackFor(int index) {
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("scenario", "step-" + index, Map.of(), null));
        return stack;
    }
}
