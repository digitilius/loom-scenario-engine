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

package online.digitilius.loom.engine.choice;

import online.digitilius.loom.engine.model.ChoiceOption;
import online.digitilius.loom.engine.model.ScenarioInputDefinition;

import java.util.List;

/**
 * Resolves the options of a choice input for the runtime.
 */
public interface ChoiceOptionsResolver {

    /**
     * Resolves the options of {@code input} in display order.
     *
     * @param input choice input definition
     * @param context read-only provider context
     * @return options in display order, never {@code null}
     */
    List<ChoiceOption> resolve(ScenarioInputDefinition input, ChoiceProviderContext context);

    /**
     * Counts the options of {@code input} for pagination.
     *
     * <p>The default implementation resolves the options and takes their size. An implementation
     * that can answer more cheaply - typically by delegating to
     * {@link ChoiceProvider#count(ChoiceProviderContext)} - should override it.</p>
     *
     * @param input choice input definition
     * @param context read-only provider context
     * @return number of available options
     */
    default long count(ScenarioInputDefinition input, ChoiceProviderContext context) {
        List<ChoiceOption> options = resolve(input, context);
        return options == null ? 0L : options.size();
    }

    /**
     * Tells whether {@code value} identifies one of {@code options}.
     *
     * @param value submitted option value
     * @param options options currently offered
     * @return {@code true} when the value is selectable
     */
    boolean isValidSelection(String value, List<ChoiceOption> options);
}
