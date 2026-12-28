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

import online.digitilius.loom.engine.model.ChoiceOption;
import online.digitilius.loom.engine.model.ChoicePaginationRender;
import online.digitilius.loom.engine.model.InputRender;
import online.digitilius.loom.engine.model.InteractionMode;
import online.digitilius.loom.engine.model.RenderModel;
import online.digitilius.loom.engine.model.ScenarioInputType;
import online.digitilius.loom.engine.model.text.TextStyle;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LabelFormatKeyboardTest {

    @Test
    void enabledPageButtonUsesItsLabelStyleAndDisabledUsesInactiveStyle() {
        ScreenKeyboard keyboard = keyboard(pagination(true, false, "·"), List.of(TextStyle.BOLD));
        List<ScreenButton> pager = keyboard.rows().get(1);

        assertEquals(List.of(), keyboard.rows().get(0).get(0).format());
        assertEquals("First", pager.get(0).label());
        assertEquals(List.of(TextStyle.BOLD), pager.get(0).format());
        assertEquals("·", pager.get(2).label());
        assertEquals(List.of(TextStyle.SPOILER), pager.get(2).format());
        assertEquals(List.of(TextStyle.SPOILER), pager.get(3).format());

        BoundButton bound = new InMemoryControlBinding().bind("user-1", keyboard).get(1).get(2);
        assertEquals("·", bound.label());
        assertEquals(List.of(TextStyle.SPOILER), bound.format());
        BoundButton enabled = new InMemoryControlBinding().bind("user-1", keyboard).get(1).get(0);
        assertEquals(List.of(TextStyle.BOLD), enabled.format());
    }

    @Test
    void blankInactiveLabelKeepsTheDisabledButtonStyle() {
        ScreenButton first = keyboard(pagination(false, false, "  "), null).rows().get(1).get(0);

        assertEquals("First", first.label());
        assertEquals(List.of(TextStyle.BOLD), first.format());
    }

    private static ScreenKeyboard keyboard(ChoicePaginationRender pagination, List<TextStyle> emptyFormat) {
        RenderModel model = new RenderModel(
                List.of(),
                List.of(),
                List.of(),
                new InputRender(
                        ScenarioInputType.CHOICE,
                        "item.id",
                        List.of(new ChoiceOption("v0", null, "Alpha")),
                        null,
                        null,
                        List.of(),
                        "Nothing",
                        emptyFormat,
                        pagination),
                InteractionMode.CHOICE);
        return ScreenKeyboard.from(model, null);
    }

    private static ChoicePaginationRender pagination(boolean prevEnabled, boolean nextEnabled, String inactive) {
        return new ChoicePaginationRender(
                "First",
                "Prev",
                "Next",
                "Last",
                inactive,
                prevEnabled,
                nextEnabled,
                List.of(TextStyle.BOLD),
                List.of(TextStyle.ITALIC),
                List.of(TextStyle.UNDERLINE),
                List.of(TextStyle.STRIKETHROUGH),
                List.of(TextStyle.SPOILER));
    }
}
