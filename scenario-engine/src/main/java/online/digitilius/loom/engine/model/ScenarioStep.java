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

import java.util.List;

public record ScenarioStep(
        List<ScenarioRow> body,
        List<ScenarioRow> actions,
        ScenarioInputDefinition input,
        String query,
        String next,
        ScenarioCallDefinition call,
        ScenarioStepImage image,
        ScenarioLoadSpec load) {

    public ScenarioStep {
        body = List.copyOf(body);
        actions = List.copyOf(actions);
    }

    public ScenarioStep(List<ScenarioRow> body, List<ScenarioRow> actions, ScenarioInputDefinition input) {
        this(body, actions, input, null, null, null, null, null);
    }

    public ScenarioStep(List<ScenarioRow> body, List<ScenarioRow> actions, ScenarioInputDefinition input, String query) {
        this(body, actions, input, query, null, null, null, null);
    }

    public ScenarioStep(
            List<ScenarioRow> body,
            List<ScenarioRow> actions,
            ScenarioInputDefinition input,
            String query,
            ScenarioCallDefinition call) {
        this(body, actions, input, query, null, call, null, null);
    }

    public ScenarioStep(
            List<ScenarioRow> body,
            List<ScenarioRow> actions,
            ScenarioInputDefinition input,
            String query,
            String next,
            ScenarioCallDefinition call) {
        this(body, actions, input, query, next, call, null, null);
    }

    public ScenarioStep(
            List<ScenarioRow> body,
            List<ScenarioRow> actions,
            ScenarioInputDefinition input,
            String query,
            String next,
            ScenarioCallDefinition call,
            ScenarioStepImage image) {
        this(body, actions, input, query, next, call, image, null);
    }
}