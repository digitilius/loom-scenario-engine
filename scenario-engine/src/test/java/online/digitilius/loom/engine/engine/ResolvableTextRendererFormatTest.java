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

import online.digitilius.loom.engine.engine.format.ValueFormatter;
import online.digitilius.loom.engine.i18n.ScenarioMessageResolver;
import online.digitilius.loom.engine.i18n.ScenarioRenderContext;
import online.digitilius.loom.engine.model.dsl.ResolvableText;
import online.digitilius.loom.engine.model.dsl.TextArg;
import org.junit.jupiter.api.Test;

import java.text.NumberFormat;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ResolvableTextRendererFormatTest {

    private static final Locale US = Locale.US;

    @Test
    void formattedNumberArgIsStringBeforeMessageFormat() {
        String expectedNumber = NumberFormat.getIntegerInstance(US).format(1500L);

        String rendered = ResolvableTextRenderer.render(
                ResolvableText.literal("Points: {0}", List.of(new TextArg.RefArg("task.points", "number"))),
                Map.of(),
                Map.of("task.points", 1500),
                new FixedRenderContext(US));

        assertEquals("Points: " + expectedNumber, rendered);
    }

    @Test
    void unformattedArgKeepsRawObjectBehavior() {
        String rendered = ResolvableTextRenderer.render(
                ResolvableText.literal("Points: {0}", List.of(new TextArg.RefArg("task.points"))),
                Map.of(),
                Map.of("task.points", 1500),
                new FixedRenderContext(US));

        assertEquals("Points: 1,500", rendered);
    }

    @Test
    void nullRefWithFormatBecomesEmptyStringWithoutCallingFormatter() {
        String rendered = ResolvableTextRenderer.render(
                ResolvableText.literal("Due: {0}", List.of(new TextArg.RefArg("task.dueDate", "date"))),
                Map.of(),
                Map.of(),
                new FixedRenderContext(US));

        assertEquals("Due: ", rendered);
    }

    @Test
    void typeMismatchFailsAtRender() {
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> ResolvableTextRenderer.render(
                        ResolvableText.literal("{0}", List.of(new TextArg.RefArg("task.title", "date"))),
                        Map.of(),
                        Map.of("task.title", "abc"),
                        new FixedRenderContext(US)));
        assertTrue(ex.getMessage().contains("task.title"));
        assertTrue(ex.getMessage().contains("date"));
    }

    @Test
    void messageTextKeyWithFormattedArg() {
        LocalDate date = LocalDate.of(2026, 7, 9);
        String expected = ValueFormatter.format(date, "date", US, "task.dueDate");

        String rendered = ResolvableTextRenderer.render(
                ResolvableText.key("task.due.label", List.of(new TextArg.RefArg("task.dueDate", "date"))),
                Map.of(),
                Map.of("task.dueDate", date),
                new FixedRenderContext(US, (key, locale) -> "Due {0}"));

        assertEquals("Due " + expected, rendered);
    }

    private record FixedRenderContext(Locale locale, ScenarioMessageResolver messages)
            implements ScenarioRenderContext {

        FixedRenderContext(Locale locale) {
            this(locale, null);
        }
    }
}
