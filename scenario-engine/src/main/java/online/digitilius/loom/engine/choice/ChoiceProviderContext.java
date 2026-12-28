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

import online.digitilius.loom.engine.context.ScenarioContext;

import java.util.Locale;

/**
 * Read-only context for {@link ChoiceProvider}. Providers must not modify scenario state.
 */
public interface ChoiceProviderContext {

    String scenarioId();

    String stepId();

    Locale locale();

    ScenarioContext scenarioContext();

    /**
     * Zero-based page the engine is rendering. {@code 0} when the input has no pagination.
     */
    default int page() {
        return 0;
    }

    /**
     * Page size the engine is rendering. {@code 0} means the input has no pagination: return
     * every option. A positive size is a request for one page; {@link #page()} is then the
     * page index.
     */
    default int pageSize() {
        return 0;
    }
}
