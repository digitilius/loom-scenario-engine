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

package online.digitilius.loom.validate;

import online.digitilius.loom.engine.model.ScenarioDefinition;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * L4 dry-run: builds a static transition graph and walks it with in-process stubs.
 * Host controllers and Spring are not used. Unreachable steps are reported on
 * {@link DryRunReport}, not as core diagnostic codes.
 */
public final class DryRun {

    /** Default hop limit, matching the engine transition-chain bound. */
    public static final int DEFAULT_DEPTH = 64;

    private DryRun() {
    }

    /**
     * Walks {@code definitions} from {@code fromStep} or the root {@code start}.
     *
     * @param definitions loaded scenario definitions of the set
     * @param fromStep optional {@code step} or {@code scenario.step}; {@code null} uses the root start
     * @param depth maximum hops from the start; values below 0 are rejected
     * @return reachable and unreachable steps, handler edges, and the truncated flag
     */
    public static DryRunReport run(List<ScenarioDefinition> definitions, String fromStep, int depth) {
        if (depth < 0) {
            throw new ValidateCli.UsageException("--dry-run-depth must be >= 0", true);
        }
        List<ScenarioDefinition> loaded = definitions == null ? List.of() : List.copyOf(definitions);
        ScenarioTransitionGraph graph = ScenarioTransitionGraph.build(loaded);
        String start = graph.resolveFrom(fromStep);
        ScenarioTransitionGraph.Walk walk = graph.walk(start, depth);
        Set<String> reachable = new LinkedHashSet<>(walk.reachable());
        reachable.addAll(DryRunWalker.walk(loaded, start, depth));
        List<String> reachableList = new ArrayList<>(reachable);
        reachableList.sort(String::compareTo);
        List<String> unreachable = new ArrayList<>();
        for (String step : graph.allSteps()) {
            if (!reachable.contains(step)) {
                unreachable.add(step);
            }
        }
        return new DryRunReport(reachableList, unreachable, graph.handlerEdges(), walk.truncated());
    }
}
