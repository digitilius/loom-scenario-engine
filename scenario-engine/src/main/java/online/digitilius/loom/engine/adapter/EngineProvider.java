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

/**
 * Supplies one stateful host object (typically {@link online.digitilius.loom.engine.engine.ScenarioEngine})
 * per scenario {@code instanceId} with explicit release and LRU eviction.
 */
public interface EngineProvider<T> {

    T forInstance(String instanceId);

    void release(String instanceId);
}