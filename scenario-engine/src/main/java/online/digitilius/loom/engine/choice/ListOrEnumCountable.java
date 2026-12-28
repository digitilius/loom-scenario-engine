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

import online.digitilius.loom.engine.model.ChoiceSourceSpec;
import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.model.ScenarioInputDefinition;
import online.digitilius.loom.engine.model.ScenarioInputType;
import online.digitilius.loom.engine.model.ScenarioStep;
import online.digitilius.loom.engine.model.action.CallScenarioAction;
import online.digitilius.loom.engine.model.action.ScenarioAction;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import org.springframework.stereotype.Component;

@Component
public class ListOrEnumCountable implements Countable {

    private final ScenarioRegistry registry;
    private final ChoiceProviderRegistry providers;

    public ListOrEnumCountable(ScenarioRegistry registry, ChoiceProviderRegistry providers) {
        this.registry = registry;
        this.providers = providers;
    }

    @Override
    public boolean supports(ScenarioAction action, CountContext ctx) {
        return resolve(action, ctx) != null;
    }

    @Override
    public long count(ScenarioAction action, CountContext ctx) {
        Resolved resolved = resolve(action, ctx);
        if (resolved == null) {
            return 0L;
        }
        return resolved.provider().count(resolved.context());
    }

    private Resolved resolve(ScenarioAction action, CountContext ctx) {
        if (!(action instanceof CallScenarioAction call) || !call.count()) {
            return null;
        }
        ScenarioDefinition target = registry.find(call.id()).orElse(null);
        if (target == null) {
            return null;
        }
        ScenarioStep start = target.steps().get(target.startStepId());
        if (start == null || start.input() == null) {
            return null;
        }
        ScenarioInputDefinition input = start.input();
        if (input.type() != ScenarioInputType.CHOICE) {
            return null;
        }
        ChoiceSourceSpec source = input.source();
        if (!(source instanceof ChoiceSourceSpec.ProviderId providerSource)) {
            return null;
        }
        ChoiceProvider provider = providers.get(providerSource.id());
        if (provider == null) {
            return null;
        }
        ChoiceProviderContext current = ctx.providerContext();
        ChoiceProviderContext targetContext = new DefaultChoiceProviderContext(
                target.id(),
                target.startStepId(),
                current == null ? null : current.locale(),
                current == null ? null : current.scenarioContext());
        return new Resolved(provider, targetContext);
    }

    private record Resolved(ChoiceProvider provider, ChoiceProviderContext context) {
    }
}
