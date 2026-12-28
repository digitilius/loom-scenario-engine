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

public record DefaultChoiceProviderContext(
        String scenarioId,
        String stepId,
        Locale locale,
        ScenarioContext scenarioContext,
        int page,
        int pageSize
) implements ChoiceProviderContext {

    public DefaultChoiceProviderContext {
        if (page < 0) {
            throw new IllegalArgumentException("page must not be negative");
        }
        if (pageSize < 0) {
            throw new IllegalArgumentException("pageSize must not be negative");
        }
    }

    public DefaultChoiceProviderContext(
            String scenarioId,
            String stepId,
            Locale locale,
            ScenarioContext scenarioContext
    ) {
        this(scenarioId, stepId, locale, scenarioContext, 0, 0);
    }
}
