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

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Declares the name, Java type, and {@link ContextScope} of a context key.
 *
 * <p>Declarations are optional in 0.3. Undeclared string keys still work, with a new value
 * created in {@link ContextScope#SCENARIO}.</p>
 */
public final class ContextKey<T> {

    private final String name;
    private final Class<T> type;
    private final ContextScope scope;

    private ContextKey(String name, Class<T> type, ContextScope scope) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Context key name must not be blank");
        }
        if (scope == ContextScope.OVERLAY) {
            throw new IllegalArgumentException("Context keys cannot be declared in overlay: " + name);
        }
        rejectConcreteCollectionType(type);
        this.name = name;
        this.type = Objects.requireNonNull(type, "type");
        this.scope = Objects.requireNonNull(scope, "scope");
    }

    public static <T> ContextKey<T> step(String name, Class<T> type) {
        return new ContextKey<>(name, type, ContextScope.STEP);
    }

    public static <T> ContextKey<T> scenario(String name, Class<T> type) {
        return new ContextKey<>(name, type, ContextScope.SCENARIO);
    }

    public static <T> ContextKey<T> session(String name, Class<T> type) {
        return new ContextKey<>(name, type, ContextScope.SESSION);
    }

    private static void rejectConcreteCollectionType(Class<?> type) {
        if (type == null || type.isInterface()) {
            return;
        }
        if (List.class.isAssignableFrom(type)) {
            throw new IllegalArgumentException(
                    "Context key collection type must be List, not concrete " + type.getName());
        }
        if (Map.class.isAssignableFrom(type)) {
            throw new IllegalArgumentException(
                    "Context key collection type must be Map, not concrete " + type.getName());
        }
        if (Set.class.isAssignableFrom(type)) {
            throw new IllegalArgumentException(
                    "Context key collection type must be Set, not concrete " + type.getName());
        }
    }

    public String name() {
        return name;
    }

    public Class<T> type() {
        return type;
    }

    public ContextScope scope() {
        return scope;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof ContextKey<?> other)) {
            return false;
        }
        return name.equals(other.name) && type.equals(other.type) && scope == other.scope;
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, type, scope);
    }

    @Override
    public String toString() {
        return "ContextKey{" + name + ", " + type.getSimpleName() + ", " + scope + '}';
    }
}
