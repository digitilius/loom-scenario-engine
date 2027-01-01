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

package online.digitilius.loom.validate;

import online.digitilius.loom.engine.choice.ChoiceOptionsResolver;
import online.digitilius.loom.engine.choice.ChoiceProviderContext;
import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.controller.ScenarioControllerDispatcher;
import online.digitilius.loom.engine.load.LoaderContext;
import online.digitilius.loom.engine.load.ScenarioLoadMethod;
import online.digitilius.loom.engine.load.ScenarioLoadRegistry;
import online.digitilius.loom.engine.model.ChoiceOption;
import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.model.ScenarioInputDefinition;
import online.digitilius.loom.engine.model.ScenarioStep;
import online.digitilius.loom.engine.model.action.InvokeAction;
import online.digitilius.loom.engine.model.dsl.ScenarioButtonItem;
import online.digitilius.loom.engine.model.dsl.ScenarioItem;
import online.digitilius.loom.engine.model.dsl.ScenarioRow;
import online.digitilius.loom.engine.registry.ScenarioHandlerMethod;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;

import java.lang.reflect.Method;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * In-process stubs for L4: empty loads, empty choice lists, and {@code invoke}/{@code commit}
 * handlers that {@code stay()}. No host controllers and no Spring.
 */
final class DryRunStubs {

    private DryRunStubs() {
    }

    static ScenarioControllerDispatcher dispatcher(List<ScenarioDefinition> definitions) {
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        StayController controller = new StayController();
        Method stay = stayMethod();
        ScenarioHandlerMethod handler = new ScenarioHandlerMethod(controller, stay);
        for (String name : handlerNames(definitions)) {
            handlers.registerAction(ScenarioHandlerRegistry.GENERIC_SCENARIO_ID, name, handler);
        }
        return ScenarioControllerDispatcher.forTesting(handlers);
    }

    static ScenarioLoadRegistry loads(List<ScenarioDefinition> definitions) {
        ScenarioLoadRegistry registry = new ScenarioLoadRegistry();
        EmptyLoader loader = new EmptyLoader();
        Method method = emptyLoadMethod();
        ScenarioLoadMethod loadMethod = new ScenarioLoadMethod(loader, method);
        for (String name : loadNames(definitions)) {
            registry.register(name, loadMethod);
        }
        return registry;
    }

    static ChoiceOptionsResolver emptyChoices() {
        return new EmptyChoiceOptionsResolver();
    }

    private static Set<String> handlerNames(List<ScenarioDefinition> definitions) {
        Set<String> names = new LinkedHashSet<>();
        for (ScenarioDefinition definition : definitions) {
            collectInvokes(definition.header(), names);
            for (ScenarioStep step : definition.steps().values()) {
                ScenarioInputDefinition input = step.input();
                if (input != null && input.commit() != null && !input.commit().isBlank()) {
                    names.add(input.commit());
                }
                collectInvokes(step.body(), names);
                collectInvokes(step.actions(), names);
            }
        }
        return names;
    }

    private static Set<String> loadNames(List<ScenarioDefinition> definitions) {
        Set<String> names = new LinkedHashSet<>();
        for (ScenarioDefinition definition : definitions) {
            for (ScenarioStep step : definition.steps().values()) {
                if (step.load() != null && step.load().name() != null && !step.load().name().isBlank()) {
                    names.add(step.load().name());
                }
            }
        }
        return names;
    }

    private static void collectInvokes(List<ScenarioRow> rows, Set<String> names) {
        if (rows == null) {
            return;
        }
        for (ScenarioRow row : rows) {
            for (ScenarioItem item : row.items()) {
                if (item instanceof ScenarioButtonItem button && button.action() instanceof InvokeAction invoke) {
                    names.add(invoke.name());
                }
            }
        }
    }

    private static Method stayMethod() {
        try {
            return StayController.class.getMethod("stay");
        } catch (NoSuchMethodException ex) {
            throw new IllegalStateException("Dry-run stay stub is missing", ex);
        }
    }

    private static Method emptyLoadMethod() {
        try {
            return EmptyLoader.class.getMethod("emptyLoad", LoaderContext.class);
        } catch (NoSuchMethodException ex) {
            throw new IllegalStateException("Dry-run load stub is missing", ex);
        }
    }

    /**
     * Handler stub: every registered invoke and commit stays on the current step.
     */
    public static final class StayController {

        /**
         * @return {@link ControllerResult#stay()}
         */
        public ControllerResult stay() {
            return ControllerResult.stay();
        }
    }

    /**
     * Load stub: every declared {@code load} returns an empty overlay.
     */
    public static final class EmptyLoader {

        /**
         * @param context unused loader context
         * @return empty overlay
         */
        public Map<String, Object> emptyLoad(LoaderContext context) {
            return Map.of();
        }
    }

    private static final class EmptyChoiceOptionsResolver implements ChoiceOptionsResolver {

        @Override
        public List<ChoiceOption> resolve(ScenarioInputDefinition input, ChoiceProviderContext context) {
            return List.of();
        }

        @Override
        public boolean isValidSelection(String value, List<ChoiceOption> options) {
            if (value == null || options == null) {
                return false;
            }
            for (ChoiceOption option : options) {
                if (value.equals(option.value())) {
                    return true;
                }
            }
            return false;
        }
    }
}
