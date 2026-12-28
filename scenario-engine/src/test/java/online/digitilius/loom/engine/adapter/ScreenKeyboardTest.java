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
import online.digitilius.loom.engine.model.ActionRender;
import online.digitilius.loom.engine.model.BooleanInputOptions;
import online.digitilius.loom.engine.model.ChoiceOption;
import online.digitilius.loom.engine.model.ChoicePaginationRender;
import online.digitilius.loom.engine.model.InputRender;
import online.digitilius.loom.engine.model.InteractionMode;
import online.digitilius.loom.engine.model.RenderModel;
import online.digitilius.loom.engine.model.ScenarioInputType;
import online.digitilius.loom.engine.model.action.CancelAction;
import online.digitilius.loom.engine.model.action.GotoAction;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScreenKeyboardTest {

    @Test
    void choiceThenPaginationThenActions() {
        RenderModel model = new RenderModel(
                List.of(),
                List.of(),
                List.of(List.of(
                        new ActionRender("Next", new GotoAction("confirm")),
                        new ActionRender("Cancel", new CancelAction()))),
                new InputRender(
                        ScenarioInputType.CHOICE,
                        "item.id",
                        List.of(
                                new ChoiceOption("v0", null, "Alpha"),
                                new ChoiceOption("v1", "choice.one")),
                        null,
                        "Pick",
                        null,
                        new ChoicePaginationRender("First", "Prev", "Next", "Last", "·", true, false)),
                InteractionMode.CHOICE);

        SimpleRenderContext renderContext = new SimpleRenderContext(
                Locale.ENGLISH,
                (key, locale) -> "choice.one".equals(key) ? "Beta" : key);
        ScreenKeyboard keyboard = ScreenKeyboard.from(model, renderContext);

        assertEquals(4, keyboard.rows().size());

        ScreenButton firstChoice = keyboard.rows().get(0).get(0);
        assertEquals("Alpha", firstChoice.label());
        ScreenControl.Choice choice0 = assertInstanceOf(ScreenControl.Choice.class, firstChoice.control());
        assertEquals("item.id", choice0.target());
        assertEquals("v0", choice0.value());

        ScreenButton secondChoice = keyboard.rows().get(1).get(0);
        assertEquals("Beta", secondChoice.label());
        ScreenControl.Choice choice1 = assertInstanceOf(ScreenControl.Choice.class, secondChoice.control());
        assertEquals("v1", choice1.value());

        List<ScreenButton> pager = keyboard.rows().get(2);
        assertEquals(4, pager.size());
        assertTrue(pager.get(0).enabled());
        assertEquals("First", pager.get(0).label());
        assertEquals(ChoicePagination.PAGE_FIRST, ((ScreenControl.Choice) pager.get(0).control()).value());
        assertTrue(pager.get(1).enabled());
        assertEquals("Prev", pager.get(1).label());
        assertFalse(pager.get(2).enabled());
        assertEquals("·", pager.get(2).label());
        assertEquals(ChoicePagination.PAGE_NEXT, ((ScreenControl.Choice) pager.get(2).control()).value());
        assertFalse(pager.get(3).enabled());
        assertEquals("·", pager.get(3).label());
        assertEquals(ChoicePagination.PAGE_LAST, ((ScreenControl.Choice) pager.get(3).control()).value());

        List<ScreenButton> actions = keyboard.rows().get(3);
        assertEquals(2, actions.size());
        assertEquals("Next", actions.get(0).label());
        assertInstanceOf(GotoAction.class, ((ScreenControl.Action) actions.get(0).control()).action());
        assertEquals("Cancel", actions.get(1).label());
        assertInstanceOf(CancelAction.class, ((ScreenControl.Action) actions.get(1).control()).action());
    }

    @Test
    void emptyChoiceKeepsActionsAndOmitsOptionsAndPagination() {
        RenderModel model = new RenderModel(
                List.of(),
                List.of(),
                List.of(List.of(new ActionRender("Back", new CancelAction()))),
                new InputRender(
                        ScenarioInputType.CHOICE,
                        "item.id",
                        List.of(),
                        null,
                        null,
                        "Nothing here",
                        new ChoicePaginationRender("First", "Prev", "Next", "Last", "·", false, false)),
                InteractionMode.CHOICE);

        ScreenKeyboard keyboard = ScreenKeyboard.from(model, null);

        assertEquals(1, keyboard.rows().size());
        assertEquals("Back", keyboard.rows().get(0).get(0).label());
        assertInstanceOf(ScreenControl.Action.class, keyboard.rows().get(0).get(0).control());
    }

    @Test
    void booleanOptionsUseResolvedKeys() {
        RenderModel model = new RenderModel(
                List.of(),
                List.of(),
                List.of(),
                new InputRender(ScenarioInputType.BOOLEAN, "flag", BooleanInputOptions.OPTIONS),
                InteractionMode.CHOICE);

        SimpleRenderContext renderContext = new SimpleRenderContext(
                Locale.ENGLISH,
                (key, locale) -> BooleanInputOptions.YES_LABEL_KEY.equals(key) ? "Yes" : "No");
        ScreenKeyboard keyboard = ScreenKeyboard.from(model, renderContext);

        assertEquals(2, keyboard.rows().size());
        assertEquals("Yes", keyboard.rows().get(0).get(0).label());
        ScreenControl.Choice yes = assertInstanceOf(
                ScreenControl.Choice.class, keyboard.rows().get(0).get(0).control());
        assertEquals(BooleanInputOptions.TRUE_VALUE, yes.value());
        assertEquals("flag", yes.target());
        assertEquals("No", keyboard.rows().get(1).get(0).label());
        ScreenControl.Choice no = assertInstanceOf(
                ScreenControl.Choice.class, keyboard.rows().get(1).get(0).control());
        assertEquals(BooleanInputOptions.FALSE_VALUE, no.value());
    }

    @Test
    void commandModeOmitsChoiceRows() {
        RenderModel model = new RenderModel(
                List.of(),
                List.of(),
                List.of(List.of(new ActionRender("Done", new CancelAction()))),
                new InputRender(
                        ScenarioInputType.CHOICE,
                        "item.id",
                        List.of(new ChoiceOption("v0", null, "Hidden"))),
                InteractionMode.COMMAND);

        ScreenKeyboard keyboard = ScreenKeyboard.from(model, null);

        assertEquals(1, keyboard.rows().size());
        assertEquals("Done", keyboard.rows().get(0).get(0).label());
    }
}
