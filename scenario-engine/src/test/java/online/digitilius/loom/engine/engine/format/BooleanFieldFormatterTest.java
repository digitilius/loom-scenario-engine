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
import online.digitilius.loom.engine.model.BooleanInputOptions;
import online.digitilius.loom.engine.model.dsl.FieldBooleanFormat;
import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BooleanFieldFormatterTest {

    private static final FieldBooleanFormat DEFAULT = FieldBooleanFormat.defaults();

    private static ScenarioRenderContext context() {
        return new ScenarioRenderContext() {
            @Override
            public Locale locale() {
                return Locale.ENGLISH;
            }

            @Override
            public ScenarioMessageResolver messages() {
                return (key, locale) -> "MSG:" + key;
            }
        };
    }

    @Test
    void formatsTrueAsYesKey() {
        assertEquals(
                "MSG:" + BooleanInputOptions.YES_LABEL_KEY,
                BooleanFieldFormatter.format(Boolean.TRUE, DEFAULT, "family.allowAdultTasks", context()));
    }

    @Test
    void formatsFalseAsNoKey() {
        assertEquals(
                "MSG:" + BooleanInputOptions.NO_LABEL_KEY,
                BooleanFieldFormatter.format(Boolean.FALSE, DEFAULT, "family.allowAdultTasks", context()));
    }

    @Test
    void treatsNullAsNoKey() {
        assertEquals(
                "MSG:" + BooleanInputOptions.NO_LABEL_KEY,
                BooleanFieldFormatter.format(null, DEFAULT, "family.allowAdultTasks", context()));
    }

    @Test
    void usesCustomKeys() {
        var format = new FieldBooleanFormat("task.confirm.approval.required", "task.confirm.approval.not_required");
        assertEquals(
                "MSG:task.confirm.approval.required",
                BooleanFieldFormatter.format(Boolean.TRUE, format, "task.requiresApproval", context()));
    }

    @Test
    void returnsRawKeyWhenResolverMissing() {
        assertEquals(
                BooleanInputOptions.YES_LABEL_KEY,
                BooleanFieldFormatter.format(Boolean.TRUE, DEFAULT, "family.allowAdultTasks", null));
    }

    @Test
    void rejectsNonBooleanValues() {
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> BooleanFieldFormatter.format("true", DEFAULT, "family.allowAdultTasks", context()));
        assertEquals(true, ex.getMessage().contains("expected Boolean"));
    }
}
