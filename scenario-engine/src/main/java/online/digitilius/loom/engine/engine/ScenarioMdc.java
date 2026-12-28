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

/**
 * MDC key names a host logger may put around {@link ScenarioEngine#dispatch}.
 *
 * <p>The engine never binds MDC itself. The starter SLF4J diagnostics listener
 * writes these keys on {@code onDispatchStart} and removes them on
 * {@code onDispatchEnd}.</p>
 */
public final class ScenarioMdc {

    public static final String INSTANCE_ID = "scenario.instanceId";
    public static final String SCENARIO_ID = "scenario.scenarioId";
    public static final String STEP_ID = "scenario.stepId";
    public static final String CHANNEL = "scenario.channel";
    public static final String USER_ID = "scenario.userId";

    private ScenarioMdc() {
    }
}
