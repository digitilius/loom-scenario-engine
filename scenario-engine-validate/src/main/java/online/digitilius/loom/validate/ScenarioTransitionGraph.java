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

import online.digitilius.loom.engine.model.ChoiceDetailsDefinition;
import online.digitilius.loom.engine.model.ScenarioCallDefinition;
import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.model.ScenarioInputDefinition;
import online.digitilius.loom.engine.model.ScenarioStep;
import online.digitilius.loom.engine.model.action.CallScenarioAction;
import online.digitilius.loom.engine.model.action.GotoAction;
import online.digitilius.loom.engine.model.action.InvokeAction;
import online.digitilius.loom.engine.model.action.ScenarioAction;
import online.digitilius.loom.engine.model.dsl.ScenarioButtonItem;
import online.digitilius.loom.engine.model.dsl.ScenarioItem;
import online.digitilius.loom.engine.model.dsl.ScenarioRow;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Static transition graph of a scenario set. Edges follow YAML {@code next}, {@code call},
 * {@code details}, and button actions. {@code invoke} and {@code commit} are handler edges.
 */
final class ScenarioTransitionGraph {

    private final Map<String, ScenarioDefinition> scenarios;
    private final Map<String, List<String>> edges;
    private final List<DryRunReport.HandlerEdge> handlerEdges;
    private final List<String> allSteps;

    private ScenarioTransitionGraph(
            Map<String, ScenarioDefinition> scenarios,
            Map<String, List<String>> edges,
            List<DryRunReport.HandlerEdge> handlerEdges,
            List<String> allSteps
    ) {
        this.scenarios = scenarios;
        this.edges = edges;
        this.handlerEdges = handlerEdges;
        this.allSteps = allSteps;
    }

    static ScenarioTransitionGraph build(List<ScenarioDefinition> definitions) {
        Map<String, ScenarioDefinition> scenarios = new LinkedHashMap<>();
        for (ScenarioDefinition definition : definitions) {
            scenarios.putIfAbsent(definition.id(), definition);
        }
        Map<String, List<String>> edges = new LinkedHashMap<>();
        List<DryRunReport.HandlerEdge> handlerEdges = new ArrayList<>();
        List<String> allSteps = new ArrayList<>();
        for (ScenarioDefinition definition : scenarios.values()) {
            for (Map.Entry<String, ScenarioStep> entry : definition.steps().entrySet()) {
                String node = nodeId(definition.id(), entry.getKey());
                allSteps.add(node);
                List<String> outgoing = new ArrayList<>();
                collectStep(definition, entry.getKey(), entry.getValue(), scenarios, outgoing, handlerEdges);
                edges.put(node, List.copyOf(outgoing));
            }
        }
        allSteps.sort(String::compareTo);
        handlerEdges.sort((left, right) -> {
            int from = left.from().compareTo(right.from());
            if (from != 0) {
                return from;
            }
            int kind = left.kind().compareTo(right.kind());
            if (kind != 0) {
                return kind;
            }
            return left.name().compareTo(right.name());
        });
        return new ScenarioTransitionGraph(scenarios, edges, List.copyOf(handlerEdges), List.copyOf(allSteps));
    }

    Map<String, ScenarioDefinition> scenarios() {
        return scenarios;
    }

    List<String> allSteps() {
        return allSteps;
    }

    List<DryRunReport.HandlerEdge> handlerEdges() {
        return handlerEdges;
    }

    List<String> outgoing(String node) {
        return edges.getOrDefault(node, List.of());
    }

    boolean hasStep(String node) {
        return edges.containsKey(node);
    }

    String defaultStart() {
        if (scenarios.containsKey("home")) {
            ScenarioDefinition home = scenarios.get("home");
            return nodeId(home.id(), home.startStepId());
        }
        if (scenarios.isEmpty()) {
            return null;
        }
        ScenarioDefinition first = scenarios.values().iterator().next();
        return nodeId(first.id(), first.startStepId());
    }

    String resolveFrom(String fromStep) {
        if (fromStep == null || fromStep.isBlank()) {
            return defaultStart();
        }
        String trimmed = fromStep.trim();
        int split = separatorIndex(trimmed);
        if (split > 0 && split < trimmed.length() - 1) {
            String scenarioId = trimmed.substring(0, split);
            String stepId = trimmed.substring(split + 1);
            String node = nodeId(scenarioId, stepId);
            if (!hasStep(node)) {
                throw new ValidateCli.UsageException(
                        "Unknown --dry-run-from step: " + fromStep, true);
            }
            return node;
        }
        List<String> matches = new ArrayList<>();
        for (ScenarioDefinition definition : scenarios.values()) {
            if (definition.steps().containsKey(trimmed)) {
                matches.add(nodeId(definition.id(), trimmed));
            }
        }
        if (matches.size() == 1) {
            return matches.get(0);
        }
        if (matches.isEmpty()) {
            throw new ValidateCli.UsageException("Unknown --dry-run-from step: " + fromStep, true);
        }
        throw new ValidateCli.UsageException(
                "Ambiguous --dry-run-from step: " + fromStep + " (use scenario.step)", true);
    }

    static String nodeId(String scenarioId, String stepId) {
        return scenarioId + "." + stepId;
    }

    static String scenarioOf(String node) {
        int split = node.indexOf('.');
        return split < 0 ? node : node.substring(0, split);
    }

    static String stepOf(String node) {
        int split = node.indexOf('.');
        return split < 0 ? node : node.substring(split + 1);
    }

    private static int separatorIndex(String value) {
        int dot = value.indexOf('.');
        int slash = value.indexOf('/');
        if (dot < 0) {
            return slash;
        }
        if (slash < 0) {
            return dot;
        }
        return Math.min(dot, slash);
    }

    private static void collectStep(
            ScenarioDefinition definition,
            String stepId,
            ScenarioStep step,
            Map<String, ScenarioDefinition> scenarios,
            List<String> outgoing,
            List<DryRunReport.HandlerEdge> handlerEdges
    ) {
        String from = nodeId(definition.id(), stepId);
        if (step.next() != null && !step.next().isBlank()) {
            addLocal(definition, step.next(), outgoing);
        }
        ScenarioCallDefinition call = step.call();
        if (call != null) {
            addScenarioStart(scenarios, call.childScenarioId(), outgoing);
        }
        ScenarioInputDefinition input = step.input();
        if (input != null) {
            if (input.commit() != null && !input.commit().isBlank()) {
                handlerEdges.add(new DryRunReport.HandlerEdge(from, "commit", input.commit()));
            }
            ChoiceDetailsDefinition details = input.details();
            if (details != null) {
                addScenarioStart(scenarios, details.scenarioId(), outgoing);
            }
        }
        collectActions(definition, from, definition.header(), scenarios, outgoing, handlerEdges);
        collectActions(definition, from, step.body(), scenarios, outgoing, handlerEdges);
        collectActions(definition, from, step.actions(), scenarios, outgoing, handlerEdges);
    }

    private static void collectActions(
            ScenarioDefinition definition,
            String from,
            List<ScenarioRow> rows,
            Map<String, ScenarioDefinition> scenarios,
            List<String> outgoing,
            List<DryRunReport.HandlerEdge> handlerEdges
    ) {
        if (rows == null) {
            return;
        }
        for (ScenarioRow row : rows) {
            for (ScenarioItem item : row.items()) {
                if (item instanceof ScenarioButtonItem button) {
                    collectAction(definition, from, button.action(), scenarios, outgoing, handlerEdges);
                }
            }
        }
    }

    private static void collectAction(
            ScenarioDefinition definition,
            String from,
            ScenarioAction action,
            Map<String, ScenarioDefinition> scenarios,
            List<String> outgoing,
            List<DryRunReport.HandlerEdge> handlerEdges
    ) {
        switch (action) {
            case GotoAction gotoAction -> addLocal(definition, gotoAction.step(), outgoing);
            case CallScenarioAction call -> addScenarioStart(scenarios, call.id(), outgoing);
            case InvokeAction invoke -> handlerEdges.add(
                    new DryRunReport.HandlerEdge(from, "invoke", invoke.name()));
            default -> {
                // exit and cancel leave the current frame; they do not name a new step
            }
        }
    }

    private static void addLocal(ScenarioDefinition definition, String stepId, List<String> outgoing) {
        if (definition.steps().containsKey(stepId)) {
            addUnique(outgoing, nodeId(definition.id(), stepId));
        }
    }

    private static void addScenarioStart(
            Map<String, ScenarioDefinition> scenarios,
            String scenarioId,
            List<String> outgoing
    ) {
        ScenarioDefinition target = scenarios.get(scenarioId);
        if (target != null) {
            addUnique(outgoing, nodeId(target.id(), target.startStepId()));
        }
    }

    private static void addUnique(List<String> outgoing, String node) {
        if (!outgoing.contains(node)) {
            outgoing.add(node);
        }
    }

    record Walk(Set<String> reachable, boolean truncated) {
        Walk {
            reachable = Set.copyOf(reachable);
        }
    }

    Walk walk(String start, int depth) {
        Set<String> reachable = new LinkedHashSet<>();
        if (start == null || !hasStep(start)) {
            return new Walk(reachable, false);
        }
        boolean truncated = false;
        List<String> queue = new ArrayList<>();
        Map<String, Integer> depths = new LinkedHashMap<>();
        queue.add(start);
        depths.put(start, 0);
        reachable.add(start);
        for (int i = 0; i < queue.size(); i++) {
            String node = queue.get(i);
            int nodeDepth = depths.get(node);
            List<String> next = outgoing(node);
            if (nodeDepth >= depth) {
                if (!next.isEmpty()) {
                    truncated = true;
                }
                continue;
            }
            for (String target : next) {
                if (depths.containsKey(target)) {
                    continue;
                }
                depths.put(target, nodeDepth + 1);
                reachable.add(target);
                queue.add(target);
            }
        }
        return new Walk(reachable, truncated);
    }
}
