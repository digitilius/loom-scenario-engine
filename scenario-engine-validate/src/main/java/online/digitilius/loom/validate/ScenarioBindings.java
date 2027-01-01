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

package online.digitilius.loom.validate;

import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Binding names declared for one scenario in a {@link BindingCatalog}.
 *
 * <p>{@code stepHandlers} and {@code contextKeys} are {@code null} when the catalog omits
 * those keys: L3 then skips the corresponding checks. An empty list means the host declares
 * none of those names.
 *
 * @param controller whether a controller is bound for this scenario id
 * @param actions invoke handler names
 * @param commit commit handler names
 * @param loads {@code @ScenarioLoad} names
 * @param sources choice provider ids
 * @param enums enum class names recorded for the host; L3 does not resolve them
 * @param stepHandlers step ids with {@code @OnStepEnter} or {@code @OnStepExit}, or {@code null}
 * @param contextKeys declared context keys, or {@code null} when the catalog omits the list
 */
public record ScenarioBindings(
        boolean controller,
        Set<String> actions,
        Set<String> commit,
        Set<String> loads,
        Set<String> sources,
        Set<String> enums,
        List<String> stepHandlers,
        Set<String> contextKeys
) {

    /**
     * Copies collections. {@code stepHandlers} and {@code contextKeys} stay {@code null} when
     * the catalog omitted those keys.
     */
    public ScenarioBindings {
        actions = Set.copyOf(Objects.requireNonNull(actions, "actions"));
        commit = Set.copyOf(Objects.requireNonNull(commit, "commit"));
        loads = Set.copyOf(Objects.requireNonNull(loads, "loads"));
        sources = Set.copyOf(Objects.requireNonNull(sources, "sources"));
        enums = Set.copyOf(Objects.requireNonNull(enums, "enums"));
        if (stepHandlers != null) {
            stepHandlers = List.copyOf(stepHandlers);
        }
        if (contextKeys != null) {
            contextKeys = Set.copyOf(contextKeys);
        }
    }

    /**
     * Step ids with enter or exit handlers, or {@code null} when the catalog omitted the list.
     */
    @Override
    public List<String> stepHandlers() {
        return stepHandlers == null ? null : List.copyOf(stepHandlers);
    }

    /**
     * Declared context keys, or {@code null} when the catalog omitted the list.
     */
    @Override
    public Set<String> contextKeys() {
        return contextKeys == null ? null : Set.copyOf(contextKeys);
    }

    boolean declaresHandler(String name) {
        return actions.contains(name) || commit.contains(name);
    }
}
