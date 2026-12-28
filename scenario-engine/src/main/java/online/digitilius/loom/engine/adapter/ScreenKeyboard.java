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

import online.digitilius.loom.engine.engine.ChoicePagination;
import online.digitilius.loom.engine.i18n.ScenarioMessageResolver;
import online.digitilius.loom.engine.i18n.ScenarioRenderContext;
import online.digitilius.loom.engine.model.ActionRender;
import online.digitilius.loom.engine.model.ChoiceOption;
import online.digitilius.loom.engine.model.ChoicePaginationRender;
import online.digitilius.loom.engine.model.InputRender;
import online.digitilius.loom.engine.model.InteractionMode;
import online.digitilius.loom.engine.model.RenderModel;
import online.digitilius.loom.engine.model.text.TextStyle;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Choice rows, then pagination, then YAML action rows.
 * Empty choice keeps {@code actionRows} and omits option and pagination rows.
 */
public record ScreenKeyboard(List<List<ScreenButton>> rows) {

    public ScreenKeyboard {
        if (rows == null) {
            rows = List.of();
        } else {
            rows = rows.stream()
                    .map(row -> row == null ? List.<ScreenButton>of() : List.copyOf(row))
                    .toList();
        }
    }

    public static ScreenKeyboard from(RenderModel model, ScenarioRenderContext renderContext) {
        Objects.requireNonNull(model, "model");
        List<List<ScreenButton>> rows = new ArrayList<>();
        InputRender input = model.input();
        if (model.interactionMode() == InteractionMode.CHOICE && input != null) {
            List<ChoiceOption> options = input.options();
            if (options != null && !options.isEmpty()) {
                String target = input.target();
                for (ChoiceOption option : options) {
                    rows.add(List.of(new ScreenButton(
                            choiceLabel(option, renderContext),
                            new ScreenControl.Choice(target, option.value()),
                            true)));
                }
                ChoicePaginationRender pagination = input.pagination();
                if (pagination != null) {
                    rows.add(paginationRow(pagination, target));
                }
            }
        }
        List<List<ActionRender>> actionRows = model.actionRows();
        if (actionRows != null) {
            for (List<ActionRender> actionRow : actionRows) {
                if (actionRow == null || actionRow.isEmpty()) {
                    continue;
                }
                List<ScreenButton> buttons = new ArrayList<>(actionRow.size());
                for (ActionRender action : actionRow) {
                    buttons.add(new ScreenButton(
                            action.text(),
                            new ScreenControl.Action(action.action()),
                            true));
                }
                rows.add(List.copyOf(buttons));
            }
        }
        return new ScreenKeyboard(List.copyOf(rows));
    }

    static String choiceLabel(ChoiceOption option, ScenarioRenderContext renderContext) {
        if (option == null) {
            return "";
        }
        String text = option.text();
        if (text != null && !text.isBlank()) {
            return text;
        }
        String textKey = option.textKey();
        if (textKey != null && !textKey.isBlank()) {
            return resolveKey(textKey, renderContext);
        }
        return option.value() == null ? "" : option.value();
    }

    private static String resolveKey(String key, ScenarioRenderContext renderContext) {
        if (renderContext == null) {
            return key;
        }
        ScenarioMessageResolver messages = renderContext.messages();
        Locale locale = renderContext.locale();
        if (messages == null || locale == null) {
            return key;
        }
        String resolved = messages.resolve(key, locale);
        return resolved == null ? key : resolved;
    }

    private static List<ScreenButton> paginationRow(ChoicePaginationRender pagination, String target) {
        return List.of(
                pageButton(
                        pagination.firstLabel(),
                        pagination.firstFormat(),
                        pagination.inactiveLabel(),
                        pagination.inactiveFormat(),
                        pagination.prevEnabled(),
                        target,
                        ChoicePagination.PAGE_FIRST),
                pageButton(
                        pagination.prevLabel(),
                        pagination.prevFormat(),
                        pagination.inactiveLabel(),
                        pagination.inactiveFormat(),
                        pagination.prevEnabled(),
                        target,
                        ChoicePagination.PAGE_PREV),
                pageButton(
                        pagination.nextLabel(),
                        pagination.nextFormat(),
                        pagination.inactiveLabel(),
                        pagination.inactiveFormat(),
                        pagination.nextEnabled(),
                        target,
                        ChoicePagination.PAGE_NEXT),
                pageButton(
                        pagination.lastLabel(),
                        pagination.lastFormat(),
                        pagination.inactiveLabel(),
                        pagination.inactiveFormat(),
                        pagination.nextEnabled(),
                        target,
                        ChoicePagination.PAGE_LAST));
    }

    private static ScreenButton pageButton(
            String label,
            List<TextStyle> labelFormat,
            String inactiveLabel,
            List<TextStyle> inactiveFormat,
            boolean enabled,
            String target,
            String value
    ) {
        boolean useInactive = !enabled && inactiveLabel != null && !inactiveLabel.isBlank();
        String text = useInactive ? inactiveLabel : (label == null ? "" : label);
        List<TextStyle> format = useInactive ? inactiveFormat : labelFormat;
        return new ScreenButton(text, new ScreenControl.Choice(target, value), enabled, format);
    }
}
