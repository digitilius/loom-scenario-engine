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

import online.digitilius.loom.engine.i18n.ScenarioMessageResolver;

import java.util.Locale;

/**
 * Returns the message key unchanged. Useful when no i18n bundle is wired.
 */
public enum PassthroughMessageResolver implements ScenarioMessageResolver {
    INSTANCE;

    @Override
    public String resolve(String key, Locale locale) {
        return key;
    }
}
