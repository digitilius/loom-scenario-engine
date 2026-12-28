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

package online.digitilius.loom.engine.choice;

import online.digitilius.loom.engine.context.ScenarioContext;
import online.digitilius.loom.engine.engine.ScenarioRuntimeException;
import online.digitilius.loom.engine.model.ChoiceOption;
import online.digitilius.loom.engine.model.ChoiceSourceSpec;
import online.digitilius.loom.engine.model.ScenarioInputDefinition;
import online.digitilius.loom.engine.model.ScenarioInputType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A choice step that cannot produce options is a scenario defect, not an empty list: the resolver
 * must name the source, the scenario and the step instead of rendering a blank keyboard.
 */
class DefaultChoiceOptionsResolverTest {

    @Test
    void missingProviderNamesSourceScenarioAndStep() {
        ChoiceProviderRegistry registry = new ChoiceProviderRegistry();
        registry.register("colors", context -> List.of(new ChoiceOption("red", null, "Red")));
        registry.freeze();
        DefaultChoiceOptionsResolver resolver = new DefaultChoiceOptionsResolver(registry);

        ScenarioRuntimeException ex = assertThrows(
                ScenarioRuntimeException.class,
                () -> resolver.resolve(choiceInput("items"), context()));

        assertTrue(ex.getMessage().contains("source=items"), ex.getMessage());
        assertTrue(ex.getMessage().contains("scenario catalog"), ex.getMessage());
        assertTrue(ex.getMessage().contains("step list"), ex.getMessage());
        assertTrue(ex.getMessage().contains("colors"), ex.getMessage());
    }

    @Test
    void blankSourceIsReported() {
        ChoiceProviderRegistry registry = new ChoiceProviderRegistry();
        registry.freeze();
        DefaultChoiceOptionsResolver resolver = new DefaultChoiceOptionsResolver(registry);

        ScenarioRuntimeException ex = assertThrows(
                ScenarioRuntimeException.class,
                () -> resolver.resolve(choiceInput(null), context()));

        assertTrue(ex.getMessage().contains("no source"), ex.getMessage());
        assertTrue(ex.getMessage().contains("step list"), ex.getMessage());
    }

    @Test
    void duplicateOptionValueIsReported() {
        ChoiceProviderRegistry registry = new ChoiceProviderRegistry();
        registry.register("items", context -> List.of(
                new ChoiceOption("v1", null, "First"),
                new ChoiceOption("v1", null, "Second")));
        registry.freeze();
        DefaultChoiceOptionsResolver resolver = new DefaultChoiceOptionsResolver(registry);

        ScenarioRuntimeException ex = assertThrows(
                ScenarioRuntimeException.class,
                () -> resolver.resolve(choiceInput("items"), context()));

        assertTrue(ex.getMessage().contains("'v1'"), ex.getMessage());
        assertTrue(ex.getMessage().contains("source=items"), ex.getMessage());
    }

    @Test
    void nullOptionValueIsReported() {
        ChoiceProviderRegistry registry = new ChoiceProviderRegistry();
        registry.register("items", context -> List.of(new ChoiceOption(null, null, "First")));
        registry.freeze();
        DefaultChoiceOptionsResolver resolver = new DefaultChoiceOptionsResolver(registry);

        ScenarioRuntimeException ex = assertThrows(
                ScenarioRuntimeException.class,
                () -> resolver.resolve(choiceInput("items"), context()));

        assertTrue(ex.getMessage().contains("null"), ex.getMessage());
    }

    @Test
    void emptyProviderResultStaysAnEmptyList() {
        ChoiceProviderRegistry registry = new ChoiceProviderRegistry();
        registry.register("items", context -> List.of());
        registry.freeze();
        DefaultChoiceOptionsResolver resolver = new DefaultChoiceOptionsResolver(registry);

        assertEquals(List.of(), resolver.resolve(choiceInput("items"), context()));
    }

    @Test
    void resolvesEnumSourceWithDefaultTextKeys() {
        DefaultChoiceOptionsResolver resolver = new DefaultChoiceOptionsResolver(new ChoiceProviderRegistry());
        ScenarioInputDefinition input = new ScenarioInputDefinition(
                ScenarioInputType.CHOICE,
                "day",
                new ChoiceSourceSpec.EnumSource("java.time.DayOfWeek", List.of("MONDAY", "TUESDAY"), null),
                null,
                null,
                null,
                null,
                null,
                null);

        List<ChoiceOption> options = resolver.resolve(input, context());

        assertEquals(2, options.size());
        assertEquals("MONDAY", options.get(0).value());
        assertEquals("java.time/DayOfWeek.MONDAY", options.get(0).textKey());
        assertEquals("TUESDAY", options.get(1).value());
        assertEquals("java.time/DayOfWeek.TUESDAY", options.get(1).textKey());
    }

    @Test
    void resolvesEnumSourceWithTextKeyPattern() {
        DefaultChoiceOptionsResolver resolver = new DefaultChoiceOptionsResolver(new ChoiceProviderRegistry());
        ScenarioInputDefinition input = new ScenarioInputDefinition(
                ScenarioInputType.CHOICE,
                "day",
                new ChoiceSourceSpec.EnumSource(
                        "java.time.DayOfWeek",
                        List.of("FRIDAY"),
                        "day.{lower}"),
                null,
                null,
                null,
                null,
                null,
                null);

        List<ChoiceOption> options = resolver.resolve(input, context());

        assertEquals("day.friday", options.get(0).textKey());
    }

    @Test
    void resolvesStaticOptions() {
        DefaultChoiceOptionsResolver resolver = new DefaultChoiceOptionsResolver(new ChoiceProviderRegistry());
        ScenarioInputDefinition input = new ScenarioInputDefinition(
                ScenarioInputType.CHOICE,
                "role",
                new ChoiceSourceSpec.StaticOptions(List.of(
                        new ChoiceOption("CHILD", "role.child"),
                        new ChoiceOption("ADULT", "role.adult"))),
                null,
                null,
                null,
                null,
                null,
                null);

        List<ChoiceOption> options = resolver.resolve(input, context());

        assertEquals(List.of("CHILD", "ADULT"), options.stream().map(ChoiceOption::value).toList());
        assertEquals("role.child", options.get(0).textKey());
        assertTrue(resolver.isValidSelection("ADULT", options));
    }

    @Test
    void nonChoiceInputStaysAnEmptyList() {
        ChoiceProviderRegistry registry = new ChoiceProviderRegistry();
        registry.freeze();
        DefaultChoiceOptionsResolver resolver = new DefaultChoiceOptionsResolver(registry);

        ScenarioInputDefinition text = new ScenarioInputDefinition(ScenarioInputType.TEXT, "item.name");

        assertEquals(List.of(), resolver.resolve(text, context()));
    }

    private static ScenarioInputDefinition choiceInput(String source) {
        return new ScenarioInputDefinition(ScenarioInputType.CHOICE, "item.id", source);
    }

    private static ChoiceProviderContext context() {
        return new ChoiceProviderContext() {
            @Override
            public String scenarioId() {
                return "catalog";
            }

            @Override
            public String stepId() {
                return "list";
            }

            @Override
            public Locale locale() {
                return Locale.ENGLISH;
            }

            @Override
            public ScenarioContext scenarioContext() {
                return null;
            }
        };
    }
}
