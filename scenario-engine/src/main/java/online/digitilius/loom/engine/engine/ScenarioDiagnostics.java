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

/**
 * Host-facing observation of one engine. The engine does not log.
 *
 * <p>New methods arrive as {@code default} so an existing implementation keeps
 * compiling. Implementations must not throw: a composite isolates
 * {@link RuntimeException} so diagnostics cannot change scenario outcomes.</p>
 */
public interface ScenarioDiagnostics {

    ScenarioDiagnostics NOOP = new ScenarioDiagnostics() {
    };

    static ScenarioDiagnostics noop() {
        return NOOP;
    }

    default void onDispatchStart(ScenarioDispatchContext context) {
    }

    default void onDispatchEnd(ScenarioDispatchContext context) {
    }

    default void onFailure(ScenarioFailure failure) {
    }

    /**
     * A loader returned a key reserved for the engine overlay (spec §4.3.4). The entry was dropped.
     */
    default void onOverlayReservedKey(
            ScenarioDispatchContext context,
            String scenarioId,
            String stepId,
            String key
    ) {
    }
}
