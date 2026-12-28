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

package online.digitilius.loom.engine.controller;

import java.util.Map;

/**
 * Builds local-context patch entries for row or button visibility overrides.
 * Use with {@link ControllerResult#setStep(String, Object)} (preferred). Legacy
 * {@link ControllerResult#withLocal(Map)} also stores visibility keys in the step scope.
 */
public final class VisibilityPatch {

    private static final String KEY_PREFIX = ControllerResult.VISIBILITY_PREFIX;

    private VisibilityPatch() {
    }

    public static Map<String, Object> visible(String elementId, boolean visible) {
        if (elementId == null || elementId.isBlank()) {
            throw new IllegalArgumentException("elementId must not be blank");
        }
        return Map.of(KEY_PREFIX + elementId, visible);
    }
}
