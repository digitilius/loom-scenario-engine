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
import online.digitilius.loom.engine.model.ChoiceOption;
import online.digitilius.loom.engine.model.ScenarioInputDefinition;
import online.digitilius.loom.engine.model.ScenarioInputType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A provider that can count cheaply must be able to say so without the engine measuring its option
 * list, and a provider written before {@code count} existed must keep working unchanged.
 */
class ChoiceProviderCountTest {

    @Test
    void defaultCountIsTheSizeOfTheFullOptionList() {
        ChoiceProvider provider = context -> List.of(
                new ChoiceOption("v1", null, "First"),
                new ChoiceOption("v2", null, "Second"),
                new ChoiceOption("v3", null, "Third"));

        assertEquals(3L, provider.count(context()));
    }

    @Test
    void defaultCountTreatsANullOptionListAsEmpty() {
        ChoiceProvider provider = context -> null;

        assertEquals(0L, provider.count(context()));
    }

    @Test
    void resolverAsksTheProviderInsteadOfMaterializingTheOptions() {
        AtomicInteger optionCalls = new AtomicInteger();
        ChoiceProvider provider = new ChoiceProvider() {
            @Override
            public List<ChoiceOption> getOptions(ChoiceProviderContext context) {
                optionCalls.incrementAndGet();
                throw new AssertionError("counting must not read the option list");
            }

            @Override
            public long count(ChoiceProviderContext context) {
                return 12_000L;
            }
        };
        ChoiceProviderRegistry registry = new ChoiceProviderRegistry();
        registry.register("items", provider);
        registry.freeze();

        long total = new DefaultChoiceOptionsResolver(registry).count(choiceInput("items"), context());

        assertEquals(12_000L, total);
        assertEquals(0, optionCalls.get());
    }

    @Test
    void resolverCountFallsBackToTheOptionListForProvidersWithoutAnOverride() {
        ChoiceProviderRegistry registry = new ChoiceProviderRegistry();
        registry.register("items", context -> List.of(
                new ChoiceOption("v1", null, "First"),
                new ChoiceOption("v2", null, "Second")));
        registry.freeze();

        assertEquals(2L, new DefaultChoiceOptionsResolver(registry).count(choiceInput("items"), context()));
    }

    @Test
    void resolverCountOfANonChoiceInputIsZero() {
        ChoiceProviderRegistry registry = new ChoiceProviderRegistry();
        registry.freeze();
        ScenarioInputDefinition text = new ScenarioInputDefinition(ScenarioInputType.TEXT, "item.name");

        assertEquals(0L, new DefaultChoiceOptionsResolver(registry).count(text, context()));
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
