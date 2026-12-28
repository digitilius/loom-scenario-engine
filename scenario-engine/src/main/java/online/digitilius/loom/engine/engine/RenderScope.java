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

import online.digitilius.loom.engine.context.ContextResolver;
import online.digitilius.loom.engine.model.ScenarioInstance;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Render-time read model: overlay, then step, scenario, session (spec §14.2).
 * The overlay map is mutable for engine-owned pagination keys.
 */
final class RenderScope {

    private final Map<String, Object> overlay;
    private final Map<String, Object> step;
    private final Map<String, Object> scenario;
    private final Map<String, Object> session;

    private RenderScope(
            Map<String, Object> overlay,
            Map<String, Object> step,
            Map<String, Object> scenario,
            Map<String, Object> session
    ) {
        if (overlay == null || overlay.isEmpty()) {
            this.overlay = new LinkedHashMap<>();
        } else {
            this.overlay = new LinkedHashMap<>(overlay);
        }
        this.step = step == null ? Map.of() : step;
        this.scenario = scenario == null ? Map.of() : scenario;
        this.session = session == null ? Map.of() : session;
    }

    static RenderScope forFrame(Map<String, Object> overlay, ScenarioInstance frame, Map<String, Object> session) {
        return new RenderScope(
                overlay,
                frame == null ? Map.of() : frame.stepContext(),
                frame == null ? Map.of() : frame.scenarioContext(),
                session);
    }

    /** Unit tests pass a merged step+scenario map as {@code localContext}. */
    static RenderScope legacyMergedLocal(Map<String, Object> session, Map<String, Object> mergedFrame) {
        return new RenderScope(Map.of(), mergedFrame == null ? Map.of() : mergedFrame, Map.of(), session);
    }

    Map<String, Object> overlay() {
        return overlay;
    }

    Map<String, Object> session() {
        return session;
    }

    Map<String, Object> step() {
        return step;
    }

    Map<String, Object> scenario() {
        return scenario;
    }

    Object get(String key) {
        return ContextResolver.get(overlay, step, scenario, session, key);
    }

    boolean isFilled(String key) {
        return ContextResolver.isFilled(overlay, step, scenario, session, key);
    }

    boolean hasVisibilityOverride(String rowId) {
        if (rowId == null || rowId.isBlank()) {
            return false;
        }
        String uiKey = RowVisibility.key(rowId);
        return step.containsKey(uiKey) || scenario.containsKey(uiKey);
    }

    Object visibilityOverride(String rowId) {
        String uiKey = RowVisibility.key(rowId);
        if (step.containsKey(uiKey)) {
            return step.get(uiKey);
        }
        if (scenario.containsKey(uiKey)) {
            return scenario.get(uiKey);
        }
        return null;
    }

    /** Step and scenario maps merged for pagination keys that live in the frame (handler rule, no overlay). */
    Map<String, Object> frameWithoutOverlay() {
        return ContextResolver.frameCopy(step, scenario);
    }

    Map<String, Object> immutableOverlayView() {
        return Collections.unmodifiableMap(overlay);
    }
}