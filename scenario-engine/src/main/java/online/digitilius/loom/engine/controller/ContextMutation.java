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

import online.digitilius.loom.engine.context.ContextScope;

/**
 * One context write from a {@link ControllerResult}. {@code scope == null} means {@code set}:
 * update the nearest existing key, otherwise {@code declaredFallback} or scenario.
 */
public record ContextMutation(
        ContextScope scope,
        String key,
        Object value,
        boolean unset,
        ContextScope declaredFallback
) {

    public ContextMutation(ContextScope scope, String key, Object value, boolean unset) {
        this(scope, key, value, unset, null);
    }

    public static ContextMutation set(String key, Object value) {
        return new ContextMutation(null, key, value, false, null);
    }

    public static ContextMutation set(String key, Object value, ContextScope declaredFallback) {
        return new ContextMutation(null, key, value, false, declaredFallback);
    }

    public static ContextMutation put(ContextScope scope, String key, Object value) {
        return new ContextMutation(scope, key, value, false, null);
    }

    public static ContextMutation unset(String key) {
        return new ContextMutation(null, key, null, true, null);
    }

    public ContextMutation withScope(ContextScope resolved) {
        return new ContextMutation(resolved, key, value, unset, declaredFallback);
    }
}
