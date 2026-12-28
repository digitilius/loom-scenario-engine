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

package online.digitilius.loom.engine.context;

/**
 * Read-only view of effective scenario values available to controller handlers.
 *
 * <p>{@link #get(String)} and {@link #isFilled(String)} resolve step, then scenario, then
 * session. Overlay used by the engine for render (pagination and similar) is empty in this
 * view: handlers do not see it.</p>
 *
 * <p>{@link #get(String)} and {@link #get(ContextKey)} return read-only nested {@link java.util.List},
 * {@link java.util.Map}, and {@link java.util.Set} views when the stored value is a collection.
 * Scope {@link ScopeView#asMap()} values are not re-wrapped; nested collections from
 * {@code asMap()} must not be mutated in place.</p>
 */
public interface ScenarioContext {

    /**
     * Resolves a value from step, then scenario, then session.
     *
     * @param key context key
     * @return resolved value, or {@code null}
     */
    Object get(String key);

    /**
     * Resolves a declared key and checks its type.
     */
    default <T> T get(ContextKey<T> key) {
        Object value = get(key.name());
        if (value == null) {
            return null;
        }
        if (!key.type().isInstance(value)) {
            throw new ClassCastException(
                    "Context key '" + key.name() + "' expected " + key.type().getName()
                            + " but was " + value.getClass().getName());
        }
        return key.type().cast(value);
    }

    /**
     * Whether the resolved value is present and not blank. Uses the same chain as {@link #get(String)}.
     */
    default boolean isFilled(String key) {
        return ContextResolver.isFilledValue(get(key));
    }

    default ScopeView step() {
        return new ScopeView(java.util.Map.of());
    }

    default ScopeView scenario() {
        return new ScopeView(java.util.Map.of());
    }

    default ScopeView session() {
        return new ScopeView(java.util.Map.of());
    }

    /**
     * Resolves a value as text.
     *
     * @param key context key
     * @return string value, or {@code null}
     */
    default String getString(String key) {
        Object value = get(key);
        return value == null ? null : value.toString();
    }
}
