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

import online.digitilius.loom.engine.annotation.InternalApi;
import online.digitilius.loom.engine.i18n.ScenarioRenderContext;

/**
 * Extracts the {@link ScenarioRenderContext} an adapter passed into the engine as an opaque
 * adapter context.
 *
 * <p>This class is public only because the engine is split across several packages and the
 * dispatch path in a sibling package needs it. It is not part of the stable surface and may be
 * renamed, moved, or removed in any minor release.</p>
 */
@InternalApi
public final class ScenarioRenderContexts {

    private ScenarioRenderContexts() {
    }

    public static ScenarioRenderContext fromAdapterContext(Object adapterContext) {
        if (adapterContext instanceof ScenarioAdapterContext scenarioAdapterContext) {
            return scenarioAdapterContext.renderContext();
        }

        if (adapterContext instanceof ScenarioRenderContext renderContext) {
            return renderContext;
        }

        return null;
    }
}