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

import online.digitilius.loom.engine.model.ScenarioStack;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps every session in memory for the lifetime of the JVM.
 *
 * <p>Sessions live in a concurrent map and every stack crossing the boundary is copied, so
 * concurrent {@code find}/{@code save}/{@code delete} for different instances are safe. Nothing is
 * evicted: use a persistent {@link ScenarioStore} for long-running deployments.</p>
 */
public class InMemoryScenarioStore implements ScenarioStore {

    private final Map<String, ScenarioStack> sessions = new ConcurrentHashMap<>();

    @Override
    public Optional<ScenarioStack> find(String instanceId) {
        ScenarioStack stack = sessions.get(instanceId);
        if (stack == null || stack.isEmpty()) {
            return Optional.empty();
        }
        ScenarioStack copy = new ScenarioStack();
        copy.restore(stack.snapshot());
        return Optional.of(copy);
    }

    @Override
    public void save(String instanceId, ScenarioStack stack) {
        ScenarioStack copy = new ScenarioStack();
        copy.restore(stack.snapshot());
        sessions.put(instanceId, copy);
    }

    @Override
    public void delete(String instanceId) {
        sessions.remove(instanceId);
    }
}
