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

import online.digitilius.loom.engine.engine.ScenarioRuntimeException;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers the replacement strategy of the state file. The atomic path is exercised by every other
 * store test; here the fallback is triggered directly, because no portable way exists to make a
 * temporary directory report {@link AtomicMoveNotSupportedException}.
 */
@SuppressWarnings("deprecation")
class FileScenarioStoreReplaceTest {

    @Test
    void rejectsNonAtomicReplaceByDefault(@TempDir Path tempDir) throws Exception {
        Path file = tempDir.resolve("state.json");
        FileScenarioStore store = new FileScenarioStore(file);
        store.save("user", stackFor(1));
        Path replacement = Files.writeString(tempDir.resolve("replacement.json"), "{}");

        ScenarioRuntimeException ex = assertThrows(
                ScenarioRuntimeException.class,
                () -> store.replaceWithoutAtomicMove(replacement, file, notSupported()));

        assertTrue(ex.getMessage().contains("does not support atomic moves"));
        assertTrue(ex.getMessage().contains("FileScenarioStore(path, true)"));
        assertTrue(Files.exists(replacement));
        assertFalse(Files.exists(FileScenarioStore.backupOf(file)));
        assertEquals("step-1", store.find("user").orElseThrow().top().stepId());
    }

    @Test
    void allowedNonAtomicReplaceKeepsBackupOfPreviousState(@TempDir Path tempDir) throws Exception {
        Path file = tempDir.resolve("state.json");
        FileScenarioStore strict = new FileScenarioStore(file);
        strict.save("user", stackFor(1));
        String previousState = Files.readString(file);
        FileScenarioStore permissive = new FileScenarioStore(file, true);
        Path replacement = Files.writeString(tempDir.resolve("replacement.json"), "{}");

        permissive.replaceWithoutAtomicMove(replacement, file, notSupported());

        assertEquals("{}", Files.readString(file));
        assertEquals(previousState, Files.readString(FileScenarioStore.backupOf(file)));
        assertFalse(Files.exists(replacement));
    }

    @Test
    void allowedNonAtomicReplaceWorksWithoutPreviousState(@TempDir Path tempDir) throws Exception {
        Path file = tempDir.resolve("fresh.json");
        FileScenarioStore permissive = new FileScenarioStore(file, true);
        Path replacement = Files.writeString(tempDir.resolve("replacement.json"), "{}");

        permissive.replaceWithoutAtomicMove(replacement, file, notSupported());

        assertEquals("{}", Files.readString(file));
        assertFalse(Files.exists(FileScenarioStore.backupOf(file)));
    }

    private static AtomicMoveNotSupportedException notSupported() {
        return new AtomicMoveNotSupportedException("source", "target", "simulated file system");
    }

    private static ScenarioStack stackFor(int index) {
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("scenario", "step-" + index, Map.of(), null));
        return stack;
    }
}
