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

package online.digitilius.loom.engine.engine;

import online.digitilius.loom.engine.model.RenderModel;

import java.util.List;

/**
 * Result of processing one {@link InputEvent}.
 */
public sealed interface EngineResult {

    /**
     * Requests that an adapter display the current model and apply host effects.
     *
     * @param model channel-neutral render model
     * @param instanceId runtime instance identifier
     * @param effects side effects delegated to the host adapter, copied and exposed read-only
     */
    record Render(
            RenderModel model,
            String instanceId,
            List<HostEffect> effects
    ) implements EngineResult {

        public Render {
            effects = effects == null ? List.of() : List.copyOf(effects);
        }

        public Render(RenderModel model, String instanceId) {
            this(model, instanceId, List.of());
        }
    }

    /** Signals that the current scenario flow has completed. */
    record Done() implements EngineResult {
    }
}
