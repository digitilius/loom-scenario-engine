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

import online.digitilius.loom.engine.context.ContextImmutability;
import online.digitilius.loom.engine.engine.ScenarioFailure.Kind;
import online.digitilius.loom.engine.load.LoaderContext;
import online.digitilius.loom.engine.load.ScenarioLoadRegistry;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioInputDefinition;
import online.digitilius.loom.engine.model.ScenarioStack;
import online.digitilius.loom.engine.model.ScenarioStep;
import online.digitilius.loom.engine.parse.ScenarioRegistry;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Dispatch-scoped memoized loader results (spec §4.3). Never persisted.
 */
final class RenderOverlay {

    private record FrameKey(int frameIndex, String scenarioId, String stepId) {
    }

    private final ScenarioRegistry registry;
    private final ScenarioLoadRegistry loadRegistry;
    private final ScenarioStack stack;
    private final ScenarioAdapterContext adapterContext;
    private final ScenarioDiagnostics diagnostics;
    private final ScenarioDispatchContext dispatchContext;

    private final Map<FrameKey, Entry> cache = new LinkedHashMap<>();

    RenderOverlay(
            ScenarioRegistry registry,
            ScenarioLoadRegistry loadRegistry,
            ScenarioStack stack,
            ScenarioAdapterContext adapterContext,
            ScenarioDiagnostics diagnostics,
            ScenarioDispatchContext dispatchContext
    ) {
        this.registry = Objects.requireNonNull(registry, "registry");
        this.loadRegistry = Objects.requireNonNull(loadRegistry, "loadRegistry");
        this.stack = Objects.requireNonNull(stack, "stack");
        this.adapterContext = adapterContext;
        this.diagnostics = diagnostics == null ? ScenarioDiagnostics.noop() : diagnostics;
        this.dispatchContext = dispatchContext;
    }

    RenderScope scopeForFrame(int frameIndexFromTop) {
        ScenarioInstance frame = stack.frameFromTop(frameIndexFromTop);
        Map<String, Object> session = stack.globalContext();
        Entry entry = overlayEntry(frameIndexFromTop, frame);
        return RenderScope.forFrame(entry.overlay(), frame, session);
    }

    RenderScope scopeForTopFrame() {
        return scopeForFrame(0);
    }

    boolean anyLoaderFailed() {
        for (Entry entry : cache.values()) {
            if (entry.loadFailed()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Drops memoized loader results so the next render re-evaluates against the current stack state.
     */
    void invalidateCachedOverlays() {
        cache.clear();
    }

    private Entry overlayEntry(int frameIndexFromTop, ScenarioInstance frame) {
        FrameKey key = new FrameKey(frameIndexFromTop, frame.scenarioId(), frame.stepId());
        Entry existing = cache.get(key);
        if (existing != null) {
            return existing;
        }
        Entry computed = evaluate(frame);
        cache.put(key, computed);
        return computed;
    }

    private Entry evaluate(ScenarioInstance frame) {
        ScenarioStep step = registry.require(frame.scenarioId()).steps().get(frame.stepId());
        if (step == null || step.load() == null) {
            return Entry.ok(new LinkedHashMap<>());
        }
        String loaderName = step.load().name();
        LoaderContext loaderContext = new LoaderContext(
                frame.scenarioId(),
                frame.stepId(),
                ContextHelper.loaderReadContext(
                        frame.stepContext(),
                        frame.scenarioContext(),
                        stack.globalContext()),
                adapterContext);
        try {
            Map<String, Object> raw = loadRegistry.invoke(loaderName, loaderContext);
            Map<String, Object> overlay = new LinkedHashMap<>();
            String inputTarget = inputTarget(step);
            for (Map.Entry<String, Object> e : raw.entrySet()) {
                if (e.getKey() == null) {
                    continue;
                }
                String k = e.getKey();
                if (isReservedOverlayKey(k, inputTarget)) {
                    reportReservedKey(frame, k);
                    continue;
                }
                overlay.put(k, ContextImmutability.readOnlyView(e.getValue()));
            }
            return Entry.ok(overlay);
        } catch (RuntimeException ex) {
            String message = ex.getMessage() == null ? "Load failed" : ex.getMessage();
            reportLoaderFailure(frame, message, ex);
            return Entry.withLoadFailure();
        }
    }

    private static String inputTarget(ScenarioStep step) {
        ScenarioInputDefinition input = step.input();
        return input == null ? null : input.target();
    }

    static boolean isReservedOverlayKey(String key, String inputTarget) {
        if (key == null || key.isBlank()) {
            return true;
        }
        if (key.startsWith("__ui.")) {
            return true;
        }
        if (inputTarget != null && !inputTarget.isBlank()) {
            if (key.equals(inputTarget)) {
                return true;
            }
            if (key.equals(inputTarget + ".entities")) {
                return true;
            }
        }
        return false;
    }

    private void reportReservedKey(ScenarioInstance frame, String key) {
        try {
            diagnostics.onOverlayReservedKey(
                    dispatchContext,
                    frame.scenarioId(),
                    frame.stepId(),
                    key);
        } catch (RuntimeException ignored) {
            // diagnostics must not affect render
        }
    }

    private void reportLoaderFailure(ScenarioInstance frame, String message, RuntimeException ex) {
        try {
            diagnostics.onFailure(new ScenarioFailure(
                    Kind.LOADER,
                    dispatchContext.instanceId(),
                    frame.scenarioId(),
                    frame.stepId(),
                    message,
                    ex));
        } catch (RuntimeException ignored) {
            // diagnostics must not affect render
        }
    }

    private record Entry(Map<String, Object> overlay, boolean loadFailed) {
        static Entry ok(Map<String, Object> overlay) {
            return new Entry(overlay, false);
        }

        static Entry withLoadFailure() {
            return new Entry(Map.of(), true);
        }
    }
}