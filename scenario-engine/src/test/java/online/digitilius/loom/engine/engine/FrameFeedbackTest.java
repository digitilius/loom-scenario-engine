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

import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.model.Sticker;
import online.digitilius.loom.engine.model.Toast;
import online.digitilius.loom.engine.model.action.InvokeAction;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FrameFeedbackTest {

    @Test
    void controllerResultOverridesActionToastAndSticker() {
        InvokeAction action = new InvokeAction(
                "save",
                null,
                false,
                Toast.info("from-yaml"),
                Sticker.pool("yaml-pool"));
        ControllerResult result = ControllerResult.stay()
                .withToast(Toast.success("from-cr"))
                .withSticker(Sticker.pool("cr-pool"));

        FrameFeedback feedback = FrameFeedback.merge(result, action);

        assertEquals("from-cr", feedback.toast().message().textKey());
        assertEquals("cr-pool", feedback.sticker().poolKey());
    }

    @Test
    void dropsBubbleChannelWhenStickerPresent() {
        FrameFeedback feedback = FrameFeedback.of(
                Toast.info("x").bubble(),
                Sticker.pool("done"));

        assertNull(feedback.toast().channel());
        assertEquals("done", feedback.sticker().poolKey());
    }

    @Test
    void afterRenderKeepsOnlyPersistentToast() {
        FrameFeedback ephemeral = FrameFeedback.of(Toast.info("a"), Sticker.pool("s"));
        assertTrue(ephemeral.afterRender().isEmpty());

        FrameFeedback persistent = FrameFeedback.of(Toast.info("b").persistent(), Sticker.pool("s"));
        assertEquals("b", persistent.afterRender().toast().message().textKey());
        assertNull(persistent.afterRender().sticker());
    }
}
