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
import online.digitilius.loom.engine.engine.ScenarioFailure;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MicrometerScenarioDiagnosticsTest {

    @Test
    void recordsDispatchTimerAndFailCounterByKind() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        MicrometerScenarioDiagnostics diagnostics = new MicrometerScenarioDiagnostics(registry);
        ScenarioDispatchContext context = new ScenarioDispatchContext("i", "home", "main", null, null);

        diagnostics.onDispatchStart(context);
        diagnostics.onFailure(new ScenarioFailure(
                ScenarioFailure.Kind.HANDLER, "i", "home", "main", "boom", new IllegalStateException("x")));
        diagnostics.onDispatchEnd(context);

        assertThat(registry.get(MicrometerScenarioDiagnostics.DISPATCH_TIMER).timer().count()).isEqualTo(1);
        assertThat(registry.get(MicrometerScenarioDiagnostics.FAIL_COUNTER)
                .tag("kind", "handler")
                .counter()
                .count()).isEqualTo(1);
    }
}
