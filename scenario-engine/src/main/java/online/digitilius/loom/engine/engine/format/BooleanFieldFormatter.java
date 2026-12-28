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

package online.digitilius.loom.engine.engine.format;

import online.digitilius.loom.engine.i18n.ScenarioMessageResolver;
import online.digitilius.loom.engine.i18n.ScenarioRenderContext;
import online.digitilius.loom.engine.model.dsl.FieldBooleanFormat;

import java.util.Locale;
import java.util.Objects;

public final class BooleanFieldFormatter {

    private BooleanFieldFormatter() {
    }

    public static String format(Object raw, FieldBooleanFormat format, String sourcePath,
                                ScenarioRenderContext renderContext) {
        Objects.requireNonNull(format, "format");
        Objects.requireNonNull(sourcePath, "sourcePath");
        if (!(raw instanceof Boolean bool)) {
            if (raw == null) {
                return resolveLabel(format.noKey(), renderContext);
            }
            throw new IllegalArgumentException(
                    "Cannot apply boolean format to field '" + sourcePath
                            + "': expected Boolean, actual " + raw.getClass().getSimpleName());
        }
        String key = bool ? format.yesKey() : format.noKey();
        return resolveLabel(key, renderContext);
    }

    private static String resolveLabel(String key, ScenarioRenderContext renderContext) {
        if (renderContext == null) {
            return key;
        }
        ScenarioMessageResolver messages = renderContext.messages();
        Locale locale = renderContext.locale();
        if (messages == null || locale == null) {
            return key;
        }
        return messages.resolve(key, locale);
    }
}
