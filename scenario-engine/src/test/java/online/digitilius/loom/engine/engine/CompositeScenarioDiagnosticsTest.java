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

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class CompositeScenarioDiagnosticsTest {

    @Test
    void emptyAndNoopCollapseToNoop() {
        assertSame(ScenarioDiagnostics.NOOP, CompositeScenarioDiagnostics.of(List.of()));
        assertSame(ScenarioDiagnostics.NOOP, CompositeScenarioDiagnostics.of(List.of(ScenarioDiagnostics.noop())));
    }

    @Test
    void isolatesListenerFailures() {
        AtomicInteger seen = new AtomicInteger();
        ScenarioDiagnostics exploding = new ScenarioDiagnostics() {
            @Override
            public void onFailure(ScenarioFailure failure) {
                throw new IllegalStateException("listener down");
            }
        };
        ScenarioDiagnostics counting = new ScenarioDiagnostics() {
            @Override
            public void onFailure(ScenarioFailure failure) {
                seen.incrementAndGet();
            }
        };
        ScenarioDiagnostics composite = CompositeScenarioDiagnostics.of(List.of(exploding, counting));
        ScenarioFailure failure = new ScenarioFailure(
                ScenarioFailure.Kind.BUSINESS, "i", "s", "t", "nope", null);

        assertDoesNotThrow(() -> composite.onFailure(failure));
        assertEquals(1, seen.get());
    }

    @Test
    void singleListenerIsUsedDirectly() {
        List<ScenarioFailure> failures = new ArrayList<>();
        ScenarioDiagnostics recording = new ScenarioDiagnostics() {
            @Override
            public void onFailure(ScenarioFailure failure) {
                failures.add(failure);
            }
        };
        assertSame(recording, CompositeScenarioDiagnostics.of(List.of(recording)));
    }
}
