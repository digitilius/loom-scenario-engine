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

import online.digitilius.loom.engine.engine.ScenarioDiagnostics;
import online.digitilius.loom.engine.engine.ScenarioDispatchContext;
import online.digitilius.loom.engine.engine.ScenarioFailure;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

/**
 * Records {@code scenario.dispatch} timing and {@code scenario.fail} counts by kind.
 * Tags do not include {@code stepId}.
 */
public final class MicrometerScenarioDiagnostics implements ScenarioDiagnostics {

    public static final String DISPATCH_TIMER = "scenario.dispatch";
    public static final String FAIL_COUNTER = "scenario.fail";

    private final MeterRegistry registry;
    private final ThreadLocal<Timer.Sample> sample = new ThreadLocal<>();

    public MicrometerScenarioDiagnostics(MeterRegistry registry) {
        this.registry = registry;
    }

    @Override
    public void onDispatchStart(ScenarioDispatchContext context) {
        sample.set(Timer.start(registry));
    }

    @Override
    public void onDispatchEnd(ScenarioDispatchContext context) {
        Timer.Sample started = sample.get();
        sample.remove();
        if (started != null) {
            started.stop(registry.timer(DISPATCH_TIMER));
        }
    }

    @Override
    public void onFailure(ScenarioFailure failure) {
        Counter.builder(FAIL_COUNTER)
                .tag("kind", failure.kind().name().toLowerCase())
                .register(registry)
                .increment();
    }
}
