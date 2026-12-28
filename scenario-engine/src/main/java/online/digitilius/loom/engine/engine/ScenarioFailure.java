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
 * A scenario failure delivered to {@link ScenarioDiagnostics}.
 *
 * <p>The throwable is not persisted. {@code failMessage} is the internal detail
 * (handler method, unknown action name, validation key), not necessarily the
 * text written to {@code error.message}.</p>
 */
public record ScenarioFailure(
        Kind kind,
        String instanceId,
        String scenarioId,
        String stepId,
        String failMessage,
        Throwable cause
) {

    public enum Kind {
        HANDLER,
        BUSINESS,
        UNKNOWN_ACTION,
        PARSE,
        VALIDATION,
        LOADER
    }
}
