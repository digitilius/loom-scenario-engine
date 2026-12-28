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

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Thread-safe LRU cache of per-instance engines (or any host object). Eviction and explicit
 * {@link #release(String)} invoke {@link ControlBinding#unbind(String)} when a binding is configured,
 * then an optional host callback.
 */
public final class LruEngineProvider<T> implements EngineProvider<T> {

    private final Function<String, T> factory;
    private final ControlBinding binding;
    private final Consumer<String> onEvicted;
    private final Map<String, T> instances;

    public LruEngineProvider(int maxInstances, Function<String, T> factory) {
        this(maxInstances, factory, null, null);
    }

    public LruEngineProvider(
            int maxInstances,
            Function<String, T> factory,
            ControlBinding binding
    ) {
        this(maxInstances, factory, binding, null);
    }

    public LruEngineProvider(
            int maxInstances,
            Function<String, T> factory,
            ControlBinding binding,
            Consumer<String> onEvicted
    ) {
        this.factory = Objects.requireNonNull(factory, "factory");
        this.binding = binding;
        this.onEvicted = onEvicted;
        if (maxInstances < 1) {
            throw new IllegalArgumentException("maxInstances must be positive, got " + maxInstances);
        }
        this.instances = new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, T> eldest) {
                if (size() <= maxInstances) {
                    return false;
                }
                evict(eldest.getKey());
                return true;
            }
        };
    }

    @Override
    public synchronized T forInstance(String instanceId) {
        Objects.requireNonNull(instanceId, "instanceId");
        return instances.computeIfAbsent(instanceId, factory);
    }

    @Override
    public synchronized void release(String instanceId) {
        if (instanceId == null || instances.remove(instanceId) == null) {
            return;
        }
        evict(instanceId);
    }

    private void evict(String instanceId) {
        if (binding != null) {
            binding.unbind(instanceId);
        }
        if (onEvicted != null) {
            onEvicted.accept(instanceId);
        }
    }
}