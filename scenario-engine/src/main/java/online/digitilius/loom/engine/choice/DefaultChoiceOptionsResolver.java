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

import online.digitilius.loom.engine.engine.ScenarioRuntimeException;
import online.digitilius.loom.engine.model.ChoiceOption;
import online.digitilius.loom.engine.model.ChoiceSourceSpec;
import online.digitilius.loom.engine.model.ScenarioInputDefinition;
import online.digitilius.loom.engine.model.ScenarioInputType;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

@Component
public class DefaultChoiceOptionsResolver implements ChoiceOptionsResolver {

    private final ChoiceProviderRegistry registry;

    public DefaultChoiceOptionsResolver(ChoiceProviderRegistry registry) {
        this.registry = registry;
    }

    @Override
    public List<ChoiceOption> resolve(ScenarioInputDefinition input, ChoiceProviderContext context) {
        if (input == null || input.type() != ScenarioInputType.CHOICE) {
            return List.of();
        }
        ChoiceSourceSpec source = input.source();
        if (source == null) {
            throw new ScenarioRuntimeException(
                    "Choice input has no source at " + location(context)
                            + "; declare source on the input or supply the options programmatically");
        }
        List<ChoiceOption> options = optionsFor(source, context);
        if (options == null || options.isEmpty()) {
            return List.of();
        }
        String duplicate = firstDuplicateValue(options, source);
        if (duplicate != null) {
            throw new ScenarioRuntimeException(
                    "Choice source " + describeSource(source) + " returned an ambiguous option value "
                            + duplicate + " at " + location(context)
                            + "; option values must be non-null and unique");
        }
        return List.copyOf(options);
    }

    /**
     * Asks the registered provider for its count instead of materializing the option list, so a
     * provider that pages against a database is not forced to read every row to render the
     * pagination controls.
     */
    @Override
    public long count(ScenarioInputDefinition input, ChoiceProviderContext context) {
        if (input == null || input.type() != ScenarioInputType.CHOICE) {
            return 0L;
        }
        ChoiceSourceSpec source = input.source();
        if (source == null) {
            return 0L;
        }
        if (source instanceof ChoiceSourceSpec.ProviderId provider) {
            return requireProvider(provider.id(), context).count(context);
        }
        if (source instanceof ChoiceSourceSpec.EnumSource enumSource) {
            return EnumChoiceSources.options(enumSource).size();
        }
        if (source instanceof ChoiceSourceSpec.StaticOptions staticOptions) {
            return staticOptions.options().size();
        }
        return 0L;
    }

    @Override
    public boolean isValidSelection(String value, List<ChoiceOption> options) {
        if (value == null || value.isBlank() || options == null || options.isEmpty()) {
            return false;
        }
        for (ChoiceOption option : options) {
            if (value.equals(option.value())) {
                return true;
            }
        }
        return false;
    }

    private List<ChoiceOption> optionsFor(ChoiceSourceSpec source, ChoiceProviderContext context) {
        if (source instanceof ChoiceSourceSpec.ProviderId provider) {
            return requireProvider(provider.id(), context).getOptions(context);
        }
        if (source instanceof ChoiceSourceSpec.EnumSource enumSource) {
            return EnumChoiceSources.options(enumSource);
        }
        if (source instanceof ChoiceSourceSpec.StaticOptions staticOptions) {
            return staticOptions.options();
        }
        return List.of();
    }

    private ChoiceProvider requireProvider(String source, ChoiceProviderContext context) {
        if (source == null || source.isBlank()) {
            throw new ScenarioRuntimeException(
                    "Choice input has no source at " + location(context)
                            + "; declare source on the input or supply the options programmatically");
        }
        ChoiceProvider provider = registry.get(source);
        if (provider == null) {
            throw new ScenarioRuntimeException(
                    "No ChoiceProvider registered for source=" + source + " at " + location(context)
                            + "; known sources: " + new TreeSet<>(registry.providersView().keySet()));
        }
        return provider;
    }

    private static String firstDuplicateValue(List<ChoiceOption> options, ChoiceSourceSpec source) {
        Set<String> seen = new HashSet<>();
        for (ChoiceOption option : options) {
            if (option.value() == null) {
                return "null";
            }
            if (!seen.add(option.value())) {
                return "'" + option.value() + "'";
            }
        }
        return null;
    }

    private static String describeSource(ChoiceSourceSpec source) {
        if (source instanceof ChoiceSourceSpec.ProviderId provider) {
            return "source=" + provider.id();
        }
        if (source instanceof ChoiceSourceSpec.EnumSource enumSource) {
            return "enum=" + enumSource.className();
        }
        return "options";
    }

    private static String location(ChoiceProviderContext context) {
        if (context == null) {
            return "an unknown step (no ChoiceProviderContext was supplied)";
        }
        return "scenario " + context.scenarioId() + " step " + context.stepId();
    }
}
