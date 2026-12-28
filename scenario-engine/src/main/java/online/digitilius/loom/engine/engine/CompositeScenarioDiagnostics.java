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

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Fan-out {@link ScenarioDiagnostics}. Listener failures are swallowed so they
 * cannot change a scenario outcome.
 */
public final class CompositeScenarioDiagnostics implements ScenarioDiagnostics {

    private final List<ScenarioDiagnostics> listeners;

    private CompositeScenarioDiagnostics(List<ScenarioDiagnostics> listeners) {
        this.listeners = List.copyOf(listeners);
    }

    public static ScenarioDiagnostics of(List<ScenarioDiagnostics> listeners) {
        if (listeners == null || listeners.isEmpty()) {
            return ScenarioDiagnostics.noop();
        }
        List<ScenarioDiagnostics> copy = new ArrayList<>();
        for (ScenarioDiagnostics listener : listeners) {
            if (listener != null && listener != ScenarioDiagnostics.NOOP) {
                copy.add(listener);
            }
        }
        if (copy.isEmpty()) {
            return ScenarioDiagnostics.noop();
        }
        if (copy.size() == 1) {
            return copy.get(0);
        }
        return new CompositeScenarioDiagnostics(copy);
    }

    @Override
    public void onDispatchStart(ScenarioDispatchContext context) {
        forEach(listener -> listener.onDispatchStart(context));
    }

    @Override
    public void onDispatchEnd(ScenarioDispatchContext context) {
        forEach(listener -> listener.onDispatchEnd(context));
    }

    @Override
    public void onFailure(ScenarioFailure failure) {
        forEach(listener -> listener.onFailure(failure));
    }

    private void forEach(Consumer<ScenarioDiagnostics> action) {
        for (ScenarioDiagnostics listener : listeners) {
            try {
                action.accept(listener);
            } catch (RuntimeException ignored) {
                // Observability must not change scenario UX.
            }
        }
    }
}
