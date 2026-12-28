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

package online.digitilius.loom.engine.model;

import java.util.List;

/**
 * Choice input navigation into a child scenario ({@code input.details} in YAML).
 *
 * @param scenarioId child scenario to call after a valid selection
 * @param globalTarget child seed key from YAML {@code details.as} or legacy {@code globalTarget}
 * @param headerInherit whether the child inherits the ancestor header (§ header.inherit)
 */
public record ChoiceDetailsDefinition(
        String scenarioId,
        String globalTarget,
        boolean headerInherit,
        List<String> in
) {

    /**
     * @deprecated legacy two-argument form; the second argument is {@link #globalTarget()}.
     */
    @Deprecated(forRemoval = false)
    public ChoiceDetailsDefinition(String scenarioId, String globalTarget) {
        this(scenarioId, globalTarget, false);
    }

    public ChoiceDetailsDefinition(String scenarioId, String globalTarget, boolean headerInherit) {
        this(scenarioId, globalTarget, headerInherit, List.of());
    }

    public ChoiceDetailsDefinition {
        if (scenarioId == null || scenarioId.isBlank()) {
            throw new IllegalArgumentException("scenarioId must not be blank");
        }
        in = in == null ? List.of() : List.copyOf(in);
    }

    /**
     * Binding key from YAML {@code details.as} or legacy {@code details.globalTarget}.
     * {@code null} when neither key was set.
     */
    public String as() {
        return globalTarget;
    }

    /**
     * Legacy binding key from YAML {@code details.globalTarget}. Prefer {@link #as()} in Java
     * and {@code details.as} in YAML.
     *
     * @deprecated Prefer {@link #as()} and YAML {@code details.as}. Not scheduled for removal
     *             (issue #27).
     */
    @Deprecated(forRemoval = false)
    @Override
    public String globalTarget() {
        return globalTarget;
    }

    /**
     * Context key used when seeding the child scenario scope with the selected value after
     * {@code details} navigation. When {@link #as()} is blank, uses the choice input's
     * {@code target}.
     *
     * @param inputTarget the choice input {@code target} from YAML
     * @return non-blank key for the child seed map
     */
    public String childSeedKey(String inputTarget) {
        if (globalTarget != null && !globalTarget.isBlank()) {
            return globalTarget;
        }
        return inputTarget;
    }
}