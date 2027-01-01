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

package online.digitilius.loom.examples.authoring;

import java.util.List;

/**
 * Expected validation outcome for one recorded agent attempt.
 *
 * @param label human-readable attempt id from {@code task.yaml}
 * @param scenario single-file attempt (document level)
 * @param scenariosDir directory of {@code scenario-*.yaml} files (set level)
 * @param fragments optional relative path overriding the task default; blank means no fragments
 * @param expectOk whether {@link online.digitilius.loom.engine.parse.ValidationReport#ok()} must be true
 * @param codes diagnostic codes that must appear at least once (order not checked)
 */
public record AttemptExpectation(
        String label,
        String scenario,
        String scenariosDir,
        String fragments,
        boolean fragmentsExplicit,
        boolean expectOk,
        List<String> codes
) {
}