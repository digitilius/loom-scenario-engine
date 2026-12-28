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

import online.digitilius.loom.engine.model.dsl.ScenarioRow;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public record ScenarioDefinition(
        String id,
        String startStepId,
        boolean resumable,
        List<ScenarioRow> header,
        ScenarioStepImage headerImage,
        Map<String, ScenarioStep> steps) {

    public ScenarioDefinition {
        header = List.copyOf(header);
        // steps().keySet() is iterated for diagnostics, so keep the order the caller passed
        // instead of letting Map.copyOf shuffle it.
        steps = Collections.unmodifiableMap(new LinkedHashMap<>(steps));
    }

    public ScenarioDefinition(String id, String startStepId, boolean resumable, Map<String, ScenarioStep> steps) {
        this(id, startStepId, resumable, List.of(), null, steps);
    }

    public ScenarioDefinition(String id, String startStepId, boolean resumable, List<ScenarioRow> header, Map<String, ScenarioStep> steps) {
        this(id, startStepId, resumable, header, null, steps);
    }
}
