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

import java.util.function.Supplier;

/**
 * Resolves the listener fan-out on first use so optional Micrometer beans can
 * appear after this bean is created.
 */
final class DeferredScenarioDiagnostics implements ScenarioDiagnostics {

    private final Supplier<ScenarioDiagnostics> factory;
    private volatile ScenarioDiagnostics delegate;

    DeferredScenarioDiagnostics(Supplier<ScenarioDiagnostics> factory) {
        this.factory = factory;
    }

    private ScenarioDiagnostics delegate() {
        ScenarioDiagnostics current = delegate;
        if (current == null) {
            synchronized (this) {
                current = delegate;
                if (current == null) {
                    current = factory.get();
                    delegate = current == null ? ScenarioDiagnostics.noop() : current;
                }
            }
        }
        return current;
    }

    @Override
    public void onDispatchStart(ScenarioDispatchContext context) {
        delegate().onDispatchStart(context);
    }

    @Override
    public void onDispatchEnd(ScenarioDispatchContext context) {
        delegate().onDispatchEnd(context);
    }

    @Override
    public void onFailure(ScenarioFailure failure) {
        delegate().onFailure(failure);
    }
}
