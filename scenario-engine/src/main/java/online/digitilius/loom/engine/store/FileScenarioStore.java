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

import online.digitilius.loom.engine.context.ContextCodec;
import online.digitilius.loom.engine.engine.ScenarioRuntimeException;
import online.digitilius.loom.engine.model.ScenarioStack;
import online.digitilius.loom.engine.model.StackSnapshot;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import java.util.logging.Logger;

/**
 * Persists all scenario stacks in one JSON file.
 *
 * <p>Updates from store instances in the same JVM are serialized per normalized file path.
 * Each update is written to a temporary file and replaces the target file atomically. A file system
 * without atomic moves is rejected unless the store was created with
 * {@link #FileScenarioStore(Path, boolean) allowNonAtomicReplace}.</p>
 *
 * <p>Each stack is encoded by {@link StackSnapshotCodec}. In Spring, use
 * {@link FileScenarioStoreFactory} so the store shares the bootstrap codec.
 * {@code new FileScenarioStore(path)} is deprecated: it uses an empty json allowlist
 * (enums still restore, json classes do not).</p>
 */
public class FileScenarioStore implements ScenarioStore {

    static final String BACKUP_SUFFIX = ".bak";

    private static final Logger LOG = Logger.getLogger(FileScenarioStore.class.getName());

    private static final TypeReference<Map<String, JsonNode>> ROOT_TYPE = new TypeReference<>() {
    };

    private static final int LOCK_STRIPE_COUNT = 256;
    private static final ReentrantLock[] LOCK_STRIPES = new ReentrantLock[LOCK_STRIPE_COUNT];

    static {
        for (int index = 0; index < LOCK_STRIPE_COUNT; index++) {
            LOCK_STRIPES[index] = new ReentrantLock();
        }
    }

    private final Path file;
    private final ReentrantLock fileLock;
    private final boolean allowNonAtomicReplace;
    private final StackSnapshotCodec codec;
    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    /**
     * Creates a store backed by the supplied JSON file and requiring atomic replacement.
     *
     * @param file state file
     * @deprecated empty json allowlist; use {@link FileScenarioStoreFactory} or
     *             {@link #FileScenarioStore(Path, StackSnapshotCodec)}
     */
    @Deprecated
    public FileScenarioStore(Path file) {
        this(file, false, emptyAllowlistCodec());
    }

    public FileScenarioStore(Path file, StackSnapshotCodec codec) {
        this(file, false, codec);
    }

    /**
     * Creates a store backed by the supplied JSON file.
     *
     * @param file state file
     * @param allowNonAtomicReplace when {@code true}, a file system without atomic moves is
     *                              accepted: the store copies the current state to
     *                              {@code <file>.bak} and then replaces the file non-atomically.
     *                              When {@code false}, such a file system is rejected with a
     *                              {@link ScenarioRuntimeException} instead of silently risking a
     *                              truncated state file for every user.
     * @deprecated empty json allowlist; use {@link FileScenarioStoreFactory} or
     *             {@link #FileScenarioStore(Path, boolean, StackSnapshotCodec)}
     */
    @Deprecated
    public FileScenarioStore(Path file, boolean allowNonAtomicReplace) {
        this(file, allowNonAtomicReplace, emptyAllowlistCodec());
    }

    public FileScenarioStore(Path file, boolean allowNonAtomicReplace, StackSnapshotCodec codec) {
        this.file = file.toAbsolutePath().normalize();
        this.fileLock = lockStripeFor(this.file);
        this.allowNonAtomicReplace = allowNonAtomicReplace;
        this.codec = codec == null ? emptyAllowlistCodec() : codec;
    }

    private static StackSnapshotCodec emptyAllowlistCodec() {
        LOG.warning("FileScenarioStore created with an empty json allowlist; json POJOs restore as Map. "
                + "Use FileScenarioStoreFactory or pass StackSnapshotCodec.");
        return new StackSnapshotCodec(new ContextCodec());
    }

    @Override
    public Optional<ScenarioStack> find(String instanceId) {
        fileLock.lock();
        try {
            Map<String, JsonNode> data = readRoot();
            JsonNode saved = data.get(instanceId);
            if (saved == null || saved.isNull()) {
                return Optional.empty();
            }
            StackSnapshot snapshot = codec.read(saved.toString());
            if (snapshot.frames() == null || snapshot.frames().isEmpty()) {
                return Optional.empty();
            }
            ScenarioStack stack = new ScenarioStack();
            stack.restore(snapshot);
            return Optional.of(stack);
        } finally {
            fileLock.unlock();
        }
    }

    @Override
    public void save(String instanceId, ScenarioStack stack) {
        updateRoot(data -> {
            try {
                data.put(instanceId, objectMapper.readTree(codec.write(stack.snapshot())));
            } catch (JacksonException ex) {
                throw new IllegalStateException("Failed to encode scenario state: " + file, ex);
            }
        });
    }

    @Override
    public void delete(String instanceId) {
        updateRoot(data -> data.remove(instanceId));
    }

    private void updateRoot(Consumer<Map<String, JsonNode>> mutation) {
        fileLock.lock();
        try {
            Map<String, JsonNode> data = readRoot();
            mutation.accept(data);
            writeRoot(data);
        } finally {
            fileLock.unlock();
        }
    }

    private Map<String, JsonNode> readRoot() {
        if (!Files.exists(file)) {
            return new HashMap<>();
        }
        try {
            Map<String, JsonNode> data = objectMapper.readValue(Files.readString(file), ROOT_TYPE);
            if (data == null) {
                throw new IllegalStateException("Scenario state file must not contain JSON null: " + file);
            }
            return data;
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read scenario state: " + file, ex);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to read scenario state: " + file, ex);
        }
    }

    private static ReentrantLock lockStripeFor(Path file) {
        int stripe = (file.hashCode() & 0x7fffffff) % LOCK_STRIPE_COUNT;
        return LOCK_STRIPES[stripe];
    }

    private void writeRoot(Map<String, JsonNode> data) {
        Path temp = null;
        try {
            Path parent = file.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Path tempDirectory = parent != null ? parent : Path.of(".").toAbsolutePath().normalize();
            temp = Files.createTempFile(tempDirectory, ".scenario-state-", ".tmp");
            objectMapper.writerWithDefaultPrettyPrinter().writeValue(temp.toFile(), data);
            try (FileChannel channel = FileChannel.open(temp, StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            replaceFile(temp, file);
            temp = null;
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to write scenario state: " + file, ex);
        } finally {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException ignored) {
                    // Best-effort cleanup; the target file was not replaced.
                }
            }
        }
    }

    private void replaceFile(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException ex) {
            replaceWithoutAtomicMove(source, target, ex);
        }
    }

    /**
     * Handles a file system that cannot replace the state file atomically. A crash inside the
     * non-atomic move truncates the state of every user at once, so the fallback is opt-in and
     * keeps a backup of the previous state.
     */
    void replaceWithoutAtomicMove(Path source, Path target, AtomicMoveNotSupportedException cause)
            throws IOException {
        if (!allowNonAtomicReplace) {
            throw new ScenarioRuntimeException("File system of " + target
                    + " does not support atomic moves, so the state file cannot be replaced safely; "
                    + "use a different directory or construct FileScenarioStore(path, true) to allow"
                    + " a non-atomic replace with a " + BACKUP_SUFFIX + " copy", cause);
        }
        if (Files.exists(target)) {
            Files.copy(target, backupOf(target), StandardCopyOption.REPLACE_EXISTING);
        }
        Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
    }

    static Path backupOf(Path target) {
        return target.resolveSibling(target.getFileName() + BACKUP_SUFFIX);
    }
}
