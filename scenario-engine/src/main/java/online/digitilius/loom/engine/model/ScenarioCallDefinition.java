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

public record ScenarioCallDefinition(String childScenarioId, boolean headerInherit, List<String> in) {

    public ScenarioCallDefinition(String childScenarioId, boolean headerInherit) {
        this(childScenarioId, headerInherit, List.of());
    }

    public ScenarioCallDefinition {
        if (childScenarioId == null || childScenarioId.isBlank()) {
            throw new IllegalArgumentException("child scenario id must not be blank");
        }
        in = in == null ? List.of() : List.copyOf(in);
    }
}
