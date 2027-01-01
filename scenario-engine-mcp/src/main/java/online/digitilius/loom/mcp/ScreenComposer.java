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

package online.digitilius.loom.mcp;

import online.digitilius.loom.engine.adapter.BodySegment;
import online.digitilius.loom.engine.adapter.ScreenButton;
import online.digitilius.loom.engine.adapter.ScreenControl;
import online.digitilius.loom.engine.adapter.ScreenView;
import online.digitilius.loom.engine.engine.EngineResult;
import online.digitilius.loom.engine.engine.HostEffect;
import online.digitilius.loom.engine.i18n.ScenarioMessageResolver;
import online.digitilius.loom.engine.i18n.ScenarioRenderContext;
import online.digitilius.loom.engine.model.ChoiceOption;
import online.digitilius.loom.engine.model.InputRender;
import online.digitilius.loom.engine.model.RenderModel;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import online.digitilius.loom.engine.model.action.CallScenarioAction;
import online.digitilius.loom.engine.model.action.CancelAction;
import online.digitilius.loom.engine.model.action.ExitAction;
import online.digitilius.loom.engine.model.action.GotoAction;
import online.digitilius.loom.engine.model.action.InvokeAction;
import online.digitilius.loom.engine.model.action.ScenarioAction;
import online.digitilius.loom.engine.store.ScenarioStore;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Builds {@link AgentScreen} from {@link ScreenView} and the current stack.
 */
final class ScreenComposer {

    static final String PAGE_PREFIX = "__choice:page:";

    private ScreenComposer() {
    }

    static ComposedScreen compose(
            String sessionId,
            EngineResult.Render render,
            ScenarioStore store,
            Locale locale,
            ScenarioMessageResolver messages,
            Set<String> allowlist,
            int maxOptions
    ) {
        ScenarioRenderContext renderContext = renderContext(locale, messages);
        ScreenView view = ScreenView.compose(render.model(), renderContext);
        ScenarioStack stack = store.find(sessionId).orElse(null);
        ScenarioInstance top = stack == null || stack.isEmpty() ? null : stack.top();
        String scenarioId = top == null ? null : top.scenarioId();
        String stepId = top == null ? null : top.stepId();

        Map<String, BoundAction> bound = new LinkedHashMap<>();
        List<Map<String, Object>> actions = new ArrayList<>();
        List<String> pages = new ArrayList<>();
        int actionIndex = 1;
        for (List<ScreenButton> row : view.keyboard().rows()) {
            for (ScreenButton button : row) {
                if (!button.enabled()) {
                    continue;
                }
                ScreenControl control = button.control();
                if (control instanceof ScreenControl.Action action) {
                    String id = "a" + actionIndex++;
                    bound.put(id, new BoundAction(id, action.action(), button.label()));
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("id", id);
                    item.put("label", button.label());
                    item.put("kind", kind(action.action()));
                    actions.add(item);
                } else if (control instanceof ScreenControl.Choice choice
                        && choice.value() != null
                        && choice.value().startsWith(PAGE_PREFIX)) {
                    pages.add(choice.value().substring(PAGE_PREFIX.length()));
                }
            }
        }

        Map<String, Object> input = inputMap(render.model(), view, pages, maxOptions, renderContext);
        List<Map<String, Object>> notices = notices(render, view, stack);
        Map<String, Object> context = allowlistedContext(stack, allowlist);
        AgentScreen screen = new AgentScreen(
                sessionId,
                scenarioId,
                stepId,
                false,
                view.mode() == null ? null : view.mode().name(),
                view.joinedPlain(),
                view.promptMessage(),
                input,
                actions,
                notices,
                context);
        return new ComposedScreen(screen, bound, choiceValues(input), Set.copyOf(pages), view.mode());
    }

    private static Map<String, Object> inputMap(
            RenderModel model,
            ScreenView view,
            List<String> pages,
            int maxOptions,
            ScenarioRenderContext renderContext
    ) {
        InputRender input = model.input();
        if (input == null) {
            return null;
        }
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("type", input.type() == null ? null : input.type().name().toLowerCase(Locale.ROOT));
        if (input.options() != null) {
            List<Map<String, Object>> options = new ArrayList<>();
            int count = 0;
            for (ChoiceOption option : input.options()) {
                if (count >= maxOptions) {
                    break;
                }
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("value", option.value());
                item.put("label", optionLabel(option, view));
                options.add(item);
                count++;
            }
            map.put("options", options);
        }
        if (!pages.isEmpty()) {
            map.put("pages", List.copyOf(pages));
        }
        return map;
    }

    private static String optionLabel(ChoiceOption option, ScreenView view) {
        if (option == null) {
            return "";
        }
        for (List<ScreenButton> row : view.keyboard().rows()) {
            for (ScreenButton button : row) {
                if (button.control() instanceof ScreenControl.Choice choice
                        && option.value() != null
                        && option.value().equals(choice.value())) {
                    return button.label();
                }
            }
        }
        if (option.text() != null && !option.text().isBlank()) {
            return option.text();
        }
        return option.value() == null ? "" : option.value();
    }

    private static List<Map<String, Object>> notices(
            EngineResult.Render render,
            ScreenView view,
            ScenarioStack stack
    ) {
        List<Map<String, Object>> notices = new ArrayList<>();
        if (stack != null) {
            Object error = stack.sessionContext().get("error.message");
            if (error != null) {
                notices.add(notice("error", String.valueOf(error)));
            }
        }
        for (BodySegment segment : view.body()) {
            if (segment instanceof BodySegment.Quote quote && quote.text() != null && !quote.text().isBlank()) {
                notices.add(notice("error", quote.text()));
            }
        }
        for (HostEffect effect : render.effects()) {
            if (effect instanceof HostEffect.CallbackToast toast) {
                notices.add(notice("info", toast.text()));
            } else if (effect instanceof HostEffect.BubbleToast toast) {
                notices.add(notice("info", toast.text()));
            }
        }
        return notices;
    }

    private static Map<String, Object> notice(String kind, String text) {
        Map<String, Object> notice = new LinkedHashMap<>();
        notice.put("kind", kind);
        notice.put("text", text);
        return notice;
    }

    private static Map<String, Object> allowlistedContext(ScenarioStack stack, Set<String> allowlist) {
        if (stack == null || allowlist == null || allowlist.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> context = new LinkedHashMap<>();
        for (String key : allowlist) {
            if (key == null || key.startsWith("__ui.")) {
                continue;
            }
            if (stack.sessionContext().containsKey(key)) {
                context.put(key, stack.sessionContext().get(key));
            }
        }
        return context;
    }

    private static Set<String> choiceValues(Map<String, Object> input) {
        if (input == null || !(input.get("options") instanceof List<?> options)) {
            return Set.of();
        }
        java.util.LinkedHashSet<String> values = new java.util.LinkedHashSet<>();
        for (Object option : options) {
            if (option instanceof Map<?, ?> map && map.get("value") instanceof String value) {
                values.add(value);
            }
        }
        return Set.copyOf(values);
    }

    static String kind(ScenarioAction action) {
        return switch (action) {
            case GotoAction ignored -> "goto";
            case CallScenarioAction ignored -> "call";
            case InvokeAction ignored -> "invoke";
            case CancelAction ignored -> "cancel";
            case ExitAction ignored -> "exit";
        };
    }

    private static ScenarioRenderContext renderContext(Locale locale, ScenarioMessageResolver messages) {
        if (locale == null && messages == null) {
            return null;
        }
        ScenarioMessageResolver resolver = messages;
        return new ScenarioRenderContext() {
            @Override
            public Locale locale() {
                return locale;
            }

            @Override
            public ScenarioMessageResolver messages() {
                return resolver;
            }
        };
    }

    record BoundAction(String id, ScenarioAction action, String label) {
    }

    record ComposedScreen(
            AgentScreen screen,
            Map<String, BoundAction> actions,
            Set<String> choiceValues,
            Set<String> pages,
            online.digitilius.loom.engine.model.InteractionMode mode
    ) {
    }
}
