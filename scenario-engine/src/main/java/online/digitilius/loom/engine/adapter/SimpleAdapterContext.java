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

package online.digitilius.loom.engine.adapter;

import online.digitilius.loom.engine.engine.ScenarioAdapterContext;
import online.digitilius.loom.engine.engine.ScenarioRuntimeContext;
import online.digitilius.loom.engine.i18n.ScenarioRenderContext;

import java.util.Objects;

public record SimpleAdapterContext(
        ScenarioRenderContext renderContext,
        ScenarioRuntimeContext runtimeContext
) implements ScenarioAdapterContext {

    public SimpleAdapterContext {
        Objects.requireNonNull(runtimeContext, "runtimeContext");
    }

    public static SimpleAdapterContext of(String instanceId) {
        return new SimpleAdapterContext(
                new SimpleRenderContext(null, PassthroughMessageResolver.INSTANCE),
                new SimpleRuntimeContext(instanceId));
    }
}
