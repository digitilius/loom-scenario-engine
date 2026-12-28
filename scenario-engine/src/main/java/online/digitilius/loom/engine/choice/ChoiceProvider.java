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

import java.util.List;

/**
 * Supplies choice options for a YAML {@code input.source}. Must not modify context or perform transitions.
 */
public interface ChoiceProvider {

    /**
     * Resolves options for the current runtime context.
     *
     * <p>When {@link ChoiceProviderContext#pageSize()} is {@code 0}, return every option. When it
     * is positive, return only that page: {@link ChoiceProviderContext#page()} is the 0-based
     * index and {@code pageSize} is the window. A provider that still returns the full list is
     * supported; the engine slices it. A provider that returns one page must override
     * {@link #count(ChoiceProviderContext)}, otherwise the default count is the page size and
     * pagination collapses to a single page.</p>
     *
     * @param context read-only provider context
     * @return options in display order, either the full list or the requested page
     */
    List<ChoiceOption> getOptions(ChoiceProviderContext context);

    /**
     * Counts the options {@link #getOptions(ChoiceProviderContext)} would return when
     * {@link ChoiceProviderContext#pageSize()} is {@code 0}.
     *
     * <p>A paginated choice input needs the total to decide how many pages there are and whether
     * the next and last controls are active. The default implementation materializes the option
     * list of {@code context} to answer that, which is what a provider backed by a database wants
     * to avoid: override this method with a {@code select count(*)} and the engine will never
     * build the list just to measure it.</p>
     *
     * <p>An override must agree with {@code getOptions}: the engine offers the resolved options
     * against this total, so a count that is too high renders empty trailing pages and a count
     * that is too low hides options. A {@code getOptions} that returns a single page must override
     * this method; the default would otherwise report the page size.</p>
     *
     * @param context read-only provider context
     * @return number of available options
     */
    default long count(ChoiceProviderContext context) {
        List<ChoiceOption> options = getOptions(context);
        return options == null ? 0L : options.size();
    }
}
