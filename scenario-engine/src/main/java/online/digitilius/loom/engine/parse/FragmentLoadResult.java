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

package online.digitilius.loom.engine.parse;

import online.digitilius.loom.engine.fragment.FragmentRegistry;

/**
 * Public stable API. Outcome of loading fragment YAML from a file or directory.
 *
 * <p>{@link #registry()} contains every fragment that loaded successfully before the first
 * failure in each file. When {@link #report()} is not ok, some files may still have contributed
 * fragments. Each call uses a new {@link FragmentRegistry}; concurrent {@link ScenarioDocuments}
 * calls do not share state.
 *
 * @param registry fragments registered from successful files
 * @param report collect-all diagnostics for fragment paths, sorted like other validation reports
 */
public record FragmentLoadResult(FragmentRegistry registry, ValidationReport report) {
}