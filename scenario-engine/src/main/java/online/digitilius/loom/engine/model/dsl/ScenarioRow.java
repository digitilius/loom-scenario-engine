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

package online.digitilius.loom.engine.model.dsl;

import java.util.List;

public record ScenarioRow(String id, boolean visible, VisibleWhen visibleWhen, List<ScenarioItem> items) {

    public ScenarioRow {
        items = List.copyOf(items);
    }

    public ScenarioRow(String id, boolean visible, List<ScenarioItem> items) {
        this(id, visible, null, items);
    }

    /** Overloaded constructor for compatibility (legacy call sites). */
    public ScenarioRow(List<ScenarioItem> items) {
        this(null, true, null, items);
    }
}
