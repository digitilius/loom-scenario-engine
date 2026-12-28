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

import java.util.Optional;

/**
 * Persistence SPI for scenario runtime stacks.
 *
 * <p>The key is the {@code instanceId} of one independent conversation, the same value the engine
 * reads from
 * {@link online.digitilius.loom.engine.engine.ScenarioRuntimeContext#instanceId()}. It is
 * host-defined and need not be a user: a tenant, channel, and conversation tuple is a common
 * choice.</p>
 *
 * <p>An implementation should persist complete stack snapshots and isolate stored objects from
 * caller mutation. The SPI carries no version token, so same-id serialization belongs to the host
 * dispatch boundary.</p>
 */
public interface ScenarioStore {

    /**
     * Finds the stored stack of one instance.
     *
     * @param instanceId host-defined conversation identifier
     * @return stored stack, or an empty optional
     */
    Optional<ScenarioStack> find(String instanceId);

    /**
     * Stores the current stack snapshot.
     *
     * @param instanceId host-defined conversation identifier
     * @param stack stack to persist
     */
    void save(String instanceId, ScenarioStack stack);

    /**
     * Deletes the stored stack.
     *
     * @param instanceId host-defined conversation identifier
     */
    void delete(String instanceId);
}
