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

import online.digitilius.loom.engine.engine.EngineResult;
import online.digitilius.loom.engine.engine.InputEvent;
import online.digitilius.loom.engine.engine.ScenarioAdapterContext;
import online.digitilius.loom.engine.engine.ScenarioEngine;
import online.digitilius.loom.engine.engine.ScenarioRuntimeContext;
import online.digitilius.loom.engine.engine.ScenarioTransitionAlgorithmFactory;
import online.digitilius.loom.engine.input.InputParserRegistry;
import online.digitilius.loom.engine.model.ActionRender;
import online.digitilius.loom.engine.model.BooleanInputOptions;
import online.digitilius.loom.engine.model.InteractionMode;
import online.digitilius.loom.engine.model.RenderModel;
import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.model.ScenarioInputType;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import online.digitilius.loom.engine.model.StackSnapshot;
import online.digitilius.loom.engine.model.action.ScenarioAction;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.store.InMemoryScenarioStore;
import online.digitilius.loom.engine.validation.InputValidatorRegistry;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Walks the scenario set through {@link ScenarioEngine#dispatch} with {@link DryRunStubs}.
 */
final class DryRunWalker {

    private DryRunWalker() {
    }

    static Set<String> walk(List<ScenarioDefinition> definitions, String startNode, int depth) {
        Set<String> visited = new LinkedHashSet<>();
        if (definitions.isEmpty() || startNode == null) {
            return visited;
        }
        ScenarioRegistry registry = new ScenarioRegistry();
        String rootId = ScenarioTransitionGraph.scenarioOf(startNode);
        for (ScenarioDefinition definition : definitions) {
            if (registry.find(definition.id()).isEmpty()) {
                registry.register(definition);
            }
        }
        if (registry.find(rootId).isEmpty()) {
            return visited;
        }
        registry.setRootScenarioId(rootId);

        InMemoryScenarioStore store = new InMemoryScenarioStore();
        AtomicInteger sequence = new AtomicInteger();
        Clock clock = Clock.systemUTC();
        seed(store, "dry-run-seed", startNode);

        List<WalkState> queue = new ArrayList<>();
        Set<String> seenStacks = new LinkedHashSet<>();
        ScenarioStack seeded = store.find("dry-run-seed").orElse(null);
        if (seeded == null) {
            return visited;
        }
        queue.add(new WalkState(seeded.snapshot(), 0));
        seenStacks.add(signature(seeded.snapshot()));

        for (int i = 0; i < queue.size(); i++) {
            WalkState state = queue.get(i);
            String instanceId = "dry-run-" + sequence.incrementAndGet();
            store.save(instanceId, restore(state.snapshot()));
            ScenarioEngine pathEngine = newEngine(registry, store, definitions, clock, instanceId);
            EngineResult rendered;
            try {
                rendered = pathEngine.dispatch(new InputEvent.SystemEvent.Render());
            } catch (RuntimeException ex) {
                continue;
            }
            ScenarioStack afterRender = store.find(instanceId).orElse(null);
            if (afterRender == null || afterRender.isEmpty()) {
                continue;
            }
            visited.add(ScenarioTransitionGraph.nodeId(
                    afterRender.top().scenarioId(), afterRender.top().stepId()));
            if (state.depth() >= depth) {
                continue;
            }
            if (!(rendered instanceof EngineResult.Render render)) {
                continue;
            }
            StackSnapshot current = afterRender.snapshot();
            exploreActions(store, registry, definitions, clock, sequence, queue, seenStacks,
                    current, state.depth(), render.model());
            exploreInput(store, registry, definitions, clock, sequence, queue, seenStacks,
                    current, state.depth(), render.model());
        }
        return visited;
    }

    private static void exploreActions(
            InMemoryScenarioStore store,
            ScenarioRegistry registry,
            List<ScenarioDefinition> definitions,
            Clock clock,
            AtomicInteger sequence,
            List<WalkState> queue,
            Set<String> seenStacks,
            StackSnapshot current,
            int depth,
            RenderModel model
    ) {
        for (ActionRender actionRender : model.actions()) {
            ScenarioAction action = actionRender.action();
            enqueueAfter(store, registry, definitions, clock, sequence, queue, seenStacks,
                    current, depth, new InputEvent.CallbackInput(action));
        }
    }

    private static void exploreInput(
            InMemoryScenarioStore store,
            ScenarioRegistry registry,
            List<ScenarioDefinition> definitions,
            Clock clock,
            AtomicInteger sequence,
            List<WalkState> queue,
            Set<String> seenStacks,
            StackSnapshot current,
            int depth,
            RenderModel model
    ) {
        if (model.input() == null) {
            return;
        }
        ScenarioInputType type = model.input().type();
        if (model.interactionMode() == InteractionMode.CHOICE) {
            if (type == ScenarioInputType.BOOLEAN) {
                enqueueAfter(store, registry, definitions, clock, sequence, queue, seenStacks,
                        current, depth,
                        new InputEvent.ChoiceInput(model.input().target(), BooleanInputOptions.TRUE_VALUE));
            }
            return;
        }
        if (model.interactionMode() != InteractionMode.INPUT) {
            return;
        }
        String stub = stubText(type);
        if (stub == null) {
            return;
        }
        enqueueAfter(store, registry, definitions, clock, sequence, queue, seenStacks,
                current, depth, new InputEvent.TextInput(stub));
    }

    private static void enqueueAfter(
            InMemoryScenarioStore store,
            ScenarioRegistry registry,
            List<ScenarioDefinition> definitions,
            Clock clock,
            AtomicInteger sequence,
            List<WalkState> queue,
            Set<String> seenStacks,
            StackSnapshot current,
            int depth,
            InputEvent event
    ) {
        String instanceId = "dry-run-" + sequence.incrementAndGet();
        store.save(instanceId, restore(current));
        ScenarioEngine engine = newEngine(registry, store, definitions, clock, instanceId);
        try {
            engine.dispatch(event);
        } catch (RuntimeException ex) {
            return;
        }
        ScenarioStack next = store.find(instanceId).orElse(null);
        if (next == null || next.isEmpty()) {
            return;
        }
        StackSnapshot snapshot = next.snapshot();
        String key = signature(snapshot);
        if (!seenStacks.add(key)) {
            return;
        }
        queue.add(new WalkState(snapshot, depth + 1));
    }

    private static ScenarioEngine newEngine(
            ScenarioRegistry registry,
            InMemoryScenarioStore store,
            List<ScenarioDefinition> definitions,
            Clock clock,
            String instanceId
    ) {
        return new ScenarioEngine(
                registry,
                store,
                ScenarioTransitionAlgorithmFactory.forTesting(registry, DryRunStubs.dispatcher(definitions)),
                adapter(instanceId),
                DryRunStubs.emptyChoices(),
                InputParserRegistry.createDefault(clock),
                InputValidatorRegistry.createDefault(clock),
                null,
                DryRunStubs.loads(definitions));
    }

    private static void seed(InMemoryScenarioStore store, String instanceId, String startNode) {
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance(
                ScenarioTransitionGraph.scenarioOf(startNode),
                ScenarioTransitionGraph.stepOf(startNode),
                new HashMap<>(),
                null));
        store.save(instanceId, stack);
    }

    private static ScenarioStack restore(StackSnapshot snapshot) {
        ScenarioStack stack = new ScenarioStack();
        stack.restore(snapshot);
        return stack;
    }

    private static String signature(StackSnapshot snapshot) {
        StringBuilder out = new StringBuilder();
        for (ScenarioInstance frame : snapshot.frames()) {
            if (!out.isEmpty()) {
                out.append('/');
            }
            out.append(frame.scenarioId()).append('.').append(frame.stepId());
        }
        return out.toString();
    }

    private static String stubText(ScenarioInputType type) {
        return switch (type) {
            case TEXT -> "dry-run";
            case NUMBER -> "1";
            case DATE -> "1.1.2026";
            case TIME -> "12:00";
            case DATE_TIME -> "1.1.2026 12:00";
            default -> null;
        };
    }

    private static ScenarioAdapterContext adapter(String instanceId) {
        return new ScenarioAdapterContext() {
            @Override
            public online.digitilius.loom.engine.i18n.ScenarioRenderContext renderContext() {
                return null;
            }

            @Override
            public ScenarioRuntimeContext runtimeContext() {
                return () -> instanceId;
            }
        };
    }

    private record WalkState(StackSnapshot snapshot, int depth) {
    }
}
