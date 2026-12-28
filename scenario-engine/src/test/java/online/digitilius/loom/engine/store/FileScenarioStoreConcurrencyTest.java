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
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SuppressWarnings("deprecation")
class FileScenarioStoreConcurrencyTest {

    @Test
    void twoInstancesOnSamePathShareOneFileLock(@TempDir Path tempDir) throws Exception {
        Path file = tempDir.resolve("state.json");
        FileScenarioStore first = new FileScenarioStore(file);
        FileScenarioStore second = new FileScenarioStore(file);
        Field lockField = FileScenarioStore.class.getDeclaredField("fileLock");
        lockField.setAccessible(true);
        assertSame(lockField.get(first), lockField.get(second));
    }

    @Test
    void storesSharingAPathDoNotLoseConcurrentUpdates(@TempDir Path tempDir) throws Exception {
        Path file = tempDir.resolve("state.json");
        FileScenarioStore first = new FileScenarioStore(file);
        FileScenarioStore second = new FileScenarioStore(file);
        int userCount = 24;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(8);
        List<Future<?>> writes = new ArrayList<>();

        try {
            for (int index = 0; index < userCount; index++) {
                int userIndex = index;
                FileScenarioStore store = index % 2 == 0 ? first : second;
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

        FileScenarioStore reader = new FileScenarioStore(file);
        for (int index = 0; index < userCount; index++) {
            ScenarioStack restored = reader.find("user-" + index).orElseThrow();
            assertEquals("step-" + index, restored.top().stepId());
        }
    }

    @Test
    void readsStayConsistentDuringConcurrentUpdates(@TempDir Path tempDir) throws Exception {
        Path file = tempDir.resolve("state.json");
        FileScenarioStore writer = new FileScenarioStore(file);
        FileScenarioStore reader = new FileScenarioStore(file);
        writer.save("user", stackFor(0));
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newSingleThreadExecutor();

        try {
            Future<?> writes = executor.submit(() -> {
                start.await();
                for (int index = 1; index <= 50; index++) {
                    writer.save("user", stackFor(index));
                }
                return null;
            });
            start.countDown();
            for (int index = 0; index < 50; index++) {
                assertTrue(reader.find("user").isPresent());
            }
            writes.get();
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void successfulUpdateLeavesNoTemporaryFiles(@TempDir Path tempDir) throws Exception {
        Path file = tempDir.resolve("nested").resolve("state.json");
        FileScenarioStore store = new FileScenarioStore(file);

        store.save("user", stackFor(1));

        assertTrue(Files.exists(file));
        try (var files = Files.list(file.getParent())) {
            long temporaryFiles = files
                    .filter(path -> path.getFileName().toString().startsWith(".scenario-state-"))
                    .count();
            assertEquals(0, temporaryFiles);
        }
    }

    private static ScenarioStack stackFor(int index) {
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("scenario", "step-" + index, Map.of(), null));
        return stack;
    }
}
