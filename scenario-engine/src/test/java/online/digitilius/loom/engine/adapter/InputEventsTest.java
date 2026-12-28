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

import online.digitilius.loom.engine.engine.InputEvent;
import online.digitilius.loom.engine.model.action.CancelAction;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;

class InputEventsTest {

    @Test
    void mapsActionAndChoice() {
        InputEvent.CallbackInput callback = assertInstanceOf(
                InputEvent.CallbackInput.class,
                InputEvents.from(new ScreenControl.Action(new CancelAction())));
        assertInstanceOf(CancelAction.class, callback.action());

        InputEvent.ChoiceInput choice = assertInstanceOf(
                InputEvent.ChoiceInput.class,
                InputEvents.from(new ScreenControl.Choice("item.id", "v0")));
        assertEquals("item.id", choice.target());
        assertEquals("v0", choice.value());
    }

    @Test
    void unknownControlAndTokenBecomeRender() {
        assertInstanceOf(InputEvent.SystemEvent.Render.class, InputEvents.from((ScreenControl) null));
        assertInstanceOf(InputEvent.SystemEvent.Render.class, InputEvents.from(Optional.empty()));
        assertInstanceOf(
                InputEvent.SystemEvent.Render.class,
                InputEvents.fromToken(new InMemoryControlBinding(), "user-1", "missing"));
    }

    @Test
    void textKeepsInboundRef() {
        InputEvent.TextInput text = assertInstanceOf(
                InputEvent.TextInput.class,
                InputEvents.text("hello", "msg-1"));
        assertEquals("hello", text.value());
        assertEquals("msg-1", text.inboundRef());
        assertNull(assertInstanceOf(InputEvent.TextInput.class, InputEvents.text("x", null)).inboundRef());
    }
}
