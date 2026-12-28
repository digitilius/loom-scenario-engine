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
import online.digitilius.loom.engine.engine.ScenarioMdc;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

/**
 * Puts {@link ScenarioMdc} keys around a dispatch and logs failures.
 * Does not log scenario context maps or raw input.
 */
public final class Slf4jScenarioDiagnostics implements ScenarioDiagnostics {

    static final String LOGGER_NAME = "online.digitilius.loom.engine";

    private final Logger log;

    public Slf4jScenarioDiagnostics() {
        this(LoggerFactory.getLogger(LOGGER_NAME));
    }

    Slf4jScenarioDiagnostics(Logger log) {
        this.log = log;
    }

    @Override
    public void onDispatchStart(ScenarioDispatchContext context) {
        put(ScenarioMdc.INSTANCE_ID, context.instanceId());
        put(ScenarioMdc.SCENARIO_ID, context.scenarioId());
        put(ScenarioMdc.STEP_ID, context.stepId());
        put(ScenarioMdc.CHANNEL, context.channel());
        put(ScenarioMdc.USER_ID, context.userId());
    }

    @Override
    public void onDispatchEnd(ScenarioDispatchContext context) {
        MDC.remove(ScenarioMdc.INSTANCE_ID);
        MDC.remove(ScenarioMdc.SCENARIO_ID);
        MDC.remove(ScenarioMdc.STEP_ID);
        MDC.remove(ScenarioMdc.CHANNEL);
        MDC.remove(ScenarioMdc.USER_ID);
    }

    @Override
    public void onFailure(ScenarioFailure failure) {
        String message = "scenario {} step {} {}";
        switch (failure.kind()) {
            case HANDLER, UNKNOWN_ACTION -> log.atWarn()
                    .addArgument(failure.scenarioId())
                    .addArgument(failure.stepId())
                    .addArgument(failure.failMessage())
                    .setCause(failure.cause())
                    .log(message);
            default -> log.atDebug()
                    .addArgument(failure.scenarioId())
                    .addArgument(failure.stepId())
                    .addArgument(failure.failMessage())
                    .setCause(failure.cause())
                    .log(message);
        }
    }

    private static void put(String key, String value) {
        if (value == null || value.isBlank()) {
            MDC.remove(key);
            return;
        }
        MDC.put(key, value);
    }
}
