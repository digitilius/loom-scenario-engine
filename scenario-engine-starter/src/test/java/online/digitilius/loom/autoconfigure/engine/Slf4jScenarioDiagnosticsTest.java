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

package online.digitilius.loom.autoconfigure.engine;

import online.digitilius.loom.engine.engine.ScenarioDispatchContext;
import online.digitilius.loom.engine.engine.ScenarioMdc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import static org.assertj.core.api.Assertions.assertThat;

class Slf4jScenarioDiagnosticsTest {

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void bindsAndClearsMdcKeys() {
        Slf4jScenarioDiagnostics diagnostics = new Slf4jScenarioDiagnostics();
        ScenarioDispatchContext context = new ScenarioDispatchContext(
                "inst", "home", "main", "cli", "user-1");

        diagnostics.onDispatchStart(context);

        assertThat(MDC.get(ScenarioMdc.INSTANCE_ID)).isEqualTo("inst");
        assertThat(MDC.get(ScenarioMdc.SCENARIO_ID)).isEqualTo("home");
        assertThat(MDC.get(ScenarioMdc.STEP_ID)).isEqualTo("main");
        assertThat(MDC.get(ScenarioMdc.CHANNEL)).isEqualTo("cli");
        assertThat(MDC.get(ScenarioMdc.USER_ID)).isEqualTo("user-1");

        diagnostics.onDispatchEnd(context);

        assertThat(MDC.get(ScenarioMdc.INSTANCE_ID)).isNull();
        assertThat(MDC.get(ScenarioMdc.SCENARIO_ID)).isNull();
        assertThat(MDC.get(ScenarioMdc.STEP_ID)).isNull();
        assertThat(MDC.get(ScenarioMdc.CHANNEL)).isNull();
        assertThat(MDC.get(ScenarioMdc.USER_ID)).isNull();
    }
}
