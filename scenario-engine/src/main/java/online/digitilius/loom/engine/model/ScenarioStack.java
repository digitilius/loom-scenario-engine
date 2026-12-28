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

package online.digitilius.loom.engine.model;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ScenarioStack {

    private final Deque<ScenarioInstance> frames = new ArrayDeque<>();
    private final Map<String, Object> globalContext = new LinkedHashMap<>();
    private final Map<String, Object> globalContextView = Collections.unmodifiableMap(globalContext);

    public void push(ScenarioInstance instance) {
        frames.push(instance);
    }

    public ScenarioInstance pop() {
        return frames.pop();
    }

    public ScenarioInstance top() {
        return frames.peek();
    }

    /**
     * Frame at {@code index} from the top of the stack ({@code 0} is the current top frame).
     */
    public ScenarioInstance frameFromTop(int index) {
        if (index < 0 || index >= frames.size()) {
            throw new IndexOutOfBoundsException("frame index " + index + " for stack size " + frames.size());
        }
        var iterator = frames.iterator();
        ScenarioInstance frame = iterator.next();
        for (int i = 1; i <= index; i++) {
            frame = iterator.next();
        }
        return frame;
    }

    public boolean isEmpty() {
        return frames.isEmpty();
    }

    public int size() {
        return frames.size();
    }

    public ScenarioInstance parentOrNull() {
        if (frames.size() < 2) {
            return null;
        }
        var iterator = frames.iterator();
        iterator.next();
        return iterator.next();
    }

    /**
     * Returns a read-only live view of the session context. Reads see later writes; every mutating
     * method of the returned map throws {@link UnsupportedOperationException}. Write through
     * {@link #putGlobal(String, Object)}, {@link #putAllGlobal(Map)}, and {@link #removeGlobal(String)}.
     *
     * @return unmodifiable view of the global context
     */
    public Map<String, Object> globalContext() {
        return globalContextView;
    }

    public Map<String, Object> sessionContext() {
        return globalContextView;
    }

    /**
     * Stores one value in the session context.
     *
     * @param key context key
     * @param value value to store, may be {@code null}
     */
    public void putGlobal(String key, Object value) {
        globalContext.put(key, value);
    }

    public void putSession(String key, Object value) {
        putGlobal(key, value);
    }

    /**
     * Copies every entry into the session context, keeping entries the argument does not mention.
     *
     * @param values entries to store, ignored when {@code null} or empty
     */
    public void putAllGlobal(Map<String, Object> values) {
        if (values == null || values.isEmpty()) {
            return;
        }
        globalContext.putAll(values);
    }

    public void putAllSession(Map<String, Object> values) {
        putAllGlobal(values);
    }

    /**
     * Drops one key from the session context. The map from {@link #globalContext()} is read-only,
     * so this is how a host forgets a key. A stored {@code null} is a present entry and is removed
     * here; writing {@code null} through {@link #putGlobal(String, Object)} is a different operation.
     * An absent key is a no-op, as {@link Map#remove(Object)} is.
     *
     * @param key context key
     */
    public void removeGlobal(String key) {
        globalContext.remove(key);
    }

    public void removeSession(String key) {
        removeGlobal(key);
    }

    public StackSnapshot snapshot() {
        List<ScenarioInstance> copy = new ArrayList<>(frames.size());
        for (ScenarioInstance frame : frames) {
            copy.add(frame.snapshot());
        }
        return new StackSnapshot(globalContext, copy);
    }

    public void restore(StackSnapshot saved) {
        frames.clear();
        globalContext.clear();
        globalContext.putAll(saved.globalContext());
        for (int i = saved.frames().size() - 1; i >= 0; i--) {
            ScenarioInstance frame = saved.frames().get(i);
            ScenarioInstance restored = new ScenarioInstance(
                    frame.scenarioId(),
                    frame.stepId(),
                    frame.scenarioContext(),
                    frame.stepContext(),
                    frame.callStepId(),
                    frame.headerInherit()
            );
            restored.restoreEnterGuard(frame.enterExecutedForStepId());
            frames.push(restored);
        }
    }

    /**
     * Drops every frame and the global context. Use it when the whole session ends.
     */
    public void clear() {
        frames.clear();
        globalContext.clear();
    }

    /**
     * Drops every frame but keeps the global context, which belongs to the session and not to a frame.
     */
    public void clearFrames() {
        frames.clear();
    }

}
