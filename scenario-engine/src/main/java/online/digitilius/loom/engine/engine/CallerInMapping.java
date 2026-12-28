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

package online.digitilius.loom.engine.engine;

import online.digitilius.loom.engine.model.ScenarioInstance;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Copies keys from the caller frame into a child scenario scope per DSL §5.7.1.
 */
final class CallerInMapping {

    private CallerInMapping() {
    }

    static Map<String, Object> seedChildScenarioScope(
            ScenarioInstance caller,
            Map<String, Object> sessionContext,
            List<String> inKeys
    ) {
        if (inKeys == null || inKeys.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> step = caller.stepContext();
        Map<String, Object> scenario = caller.scenarioContext();
        Map<String, Object> seed = new LinkedHashMap<>();
        for (String key : inKeys) {
            if (contains(step, key)) {
                seed.put(key, step.get(key));
            } else if (contains(scenario, key)) {
                seed.put(key, scenario.get(key));
            } else if (contains(sessionContext, key)) {
                seed.put(key, sessionContext.get(key));
            }
        }
        return seed;
    }

    private static boolean contains(Map<String, Object> map, String key) {
        return map != null && map.containsKey(key);
    }
}