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

import online.digitilius.loom.engine.adapter.ScreenView;
import online.digitilius.loom.engine.choice.ChoiceOptionsResolver;
import online.digitilius.loom.engine.choice.ChoiceProviderContext;
import online.digitilius.loom.engine.model.ChoiceOption;
import online.digitilius.loom.engine.model.ChoicePaginationDefinition;
import online.digitilius.loom.engine.model.ChoicePaginationRender;
import online.digitilius.loom.engine.model.InputRender;
import online.digitilius.loom.engine.model.InteractionMode;
import online.digitilius.loom.engine.model.ScenarioInputDefinition;
import online.digitilius.loom.engine.model.ScenarioInputType;
import online.digitilius.loom.engine.model.ScenarioStep;
import online.digitilius.loom.engine.model.dsl.ResolvableText;
import online.digitilius.loom.engine.model.dsl.ScenarioRow;
import online.digitilius.loom.engine.model.dsl.ScenarioTextItem;
import online.digitilius.loom.engine.model.text.TextStyle;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LabelFormatRenderTest {

    @Test
    void emptyChoiceCarriesEmptyStateStylesOntoTheScreen() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioTextItem("Title")))),
                List.of(),
                new ScenarioInputDefinition(
                        ScenarioInputType.CHOICE,
                        "task.id",
                        "family-tasks",
                        null,
                        null,
                        ResolvableText.key("scenario.wishTemplates.empty"),
                        List.of(TextStyle.BOLD, TextStyle.ITALIC)));
        ChoiceOptionsResolver emptyResolver = new ChoiceOptionsResolver() {
            @Override
            public List<ChoiceOption> resolve(ScenarioInputDefinition input, ChoiceProviderContext context) {
                return List.of();
            }

            @Override
            public boolean isValidSelection(String value, List<ChoiceOption> options) {
                return false;
            }
        };

        InputRender input = RenderModelBuilder.build(
                step, Map.of(), Map.of(), InteractionMode.CHOICE, null, emptyResolver, choiceContext(), null)
                .input();
        ScreenView view = ScreenView.compose(
                RenderModelBuilder.build(
                        step, Map.of(), Map.of(), InteractionMode.CHOICE, null, emptyResolver, choiceContext(), null),
                null);

        assertEquals(List.of(TextStyle.BOLD, TextStyle.ITALIC), input.emptyFormat());
        assertEquals(List.of(TextStyle.BOLD, TextStyle.ITALIC), view.emptyFormat());
    }

    @Test
    void paginationRenderCopiesEachLabelStyle() {
        ChoicePaginationDefinition pagination = new ChoicePaginationDefinition(
                "items.page",
                "list.pageSize",
                ResolvableText.key("nav.first"),
                ResolvableText.key("nav.prev"),
                ResolvableText.key("nav.next"),
                ResolvableText.key("nav.last"),
                ResolvableText.key("nav.no_page"),
                List.of(TextStyle.BOLD),
                List.of(TextStyle.ITALIC),
                List.of(TextStyle.UNDERLINE),
                List.of(TextStyle.STRIKETHROUGH),
                List.of(TextStyle.SPOILER));

        ChoicePaginationRender render = ChoicePagination.buildRender(
                pagination, Map.of(), Map.of(), 4, 0, 2, null);

        assertEquals(List.of(TextStyle.BOLD), render.firstFormat());
        assertEquals(List.of(TextStyle.ITALIC), render.prevFormat());
        assertEquals(List.of(TextStyle.UNDERLINE), render.nextFormat());
        assertEquals(List.of(TextStyle.STRIKETHROUGH), render.lastFormat());
        assertEquals(List.of(TextStyle.SPOILER), render.inactiveFormat());
    }

    private static ChoiceProviderContext choiceContext() {
        return ChoiceProviderContexts.from("labels", "select", Map.of(), Map.of(), null);
    }
}
