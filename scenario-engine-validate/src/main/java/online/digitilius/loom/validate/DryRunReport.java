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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * L4 dry-run result. Step ids are {@code scenarioId.stepId}. This object is not mixed into
 * {@code issues}: unreachable steps are listed here, without a core {@code DiagnosticCode}.
 *
 * @param reachable steps visited from the start within the depth limit
 * @param unreachable declared steps that the walk did not visit
 * @param handlerEdges {@code invoke} and {@code commit} edges whose destination the handler decides
 * @param truncated {@code true} when the depth limit stopped the walk before the graph ended
 */
public record DryRunReport(
        List<String> reachable,
        List<String> unreachable,
        List<HandlerEdge> handlerEdges,
        boolean truncated
) {

    public DryRunReport {
        reachable = List.copyOf(reachable);
        unreachable = List.copyOf(unreachable);
        handlerEdges = List.copyOf(handlerEdges);
    }

    /**
     * JSON object for the CLI envelope {@code dryRun} field.
     *
     * @return ordered map with {@code reachable}, {@code unreachable}, {@code handlerEdges},
     *         and {@code truncated}
     */
    public Map<String, Object> toJsonMap() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("reachable", reachable);
        body.put("unreachable", unreachable);
        body.put("handlerEdges", handlerEdges.stream().map(HandlerEdge::toJsonMap).toList());
        body.put("truncated", truncated);
        return body;
    }

    /**
     * One YAML {@code invoke} or {@code commit} whose next step is chosen by a handler.
     *
     * @param from step that declares the handler edge
     * @param kind {@code invoke} or {@code commit}
     * @param name handler name from YAML
     */
    public record HandlerEdge(String from, String kind, String name) {

        public HandlerEdge {
            Objects.requireNonNull(from, "from");
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(name, "name");
        }

        Map<String, Object> toJsonMap() {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("from", from);
            body.put("kind", kind);
            body.put("name", name);
            return body;
        }
    }
}
