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

import online.digitilius.loom.engine.i18n.ScenarioMessageResolver;
import online.digitilius.loom.engine.i18n.ScenarioRenderContext;

import java.util.Locale;

final class ScenarioUiMessages {

    private ScenarioUiMessages() {
    }

    static String resolve(ScenarioAdapterContext adapterContext, String key, String fallback) {
        if (adapterContext == null) {
            return fallback;
        }
        ScenarioRenderContext renderContext = ScenarioRenderContexts.fromAdapterContext(adapterContext);
        if (renderContext == null) {
            return fallback;
        }
        ScenarioMessageResolver resolver = renderContext.messages();
        Locale locale = renderContext.locale();
        if (resolver == null || locale == null) {
            return fallback;
        }
        String resolved = resolver.resolve(key, locale);
        if (resolved == null || resolved.isBlank() || resolved.equals(key)) {
            return fallback;
        }
        return resolved;
    }
}
