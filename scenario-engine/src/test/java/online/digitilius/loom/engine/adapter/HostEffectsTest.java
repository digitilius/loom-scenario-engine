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

import online.digitilius.loom.engine.engine.EngineResult;
import online.digitilius.loom.engine.engine.HostEffect;
import online.digitilius.loom.engine.model.InteractionMode;
import online.digitilius.loom.engine.model.RenderModel;
import online.digitilius.loom.engine.model.Sticker;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HostEffectsTest {

    @Test
    void appliesDismissInboundFromRender() {
        RenderModel model = new RenderModel(List.of(), List.of(), List.of(), null, InteractionMode.COMMAND);
        EngineResult result = new EngineResult.Render(
                model,
                "user-1",
                List.of(new HostEffect.DismissInbound("msg-9")));
        List<Object> dismissed = new ArrayList<>();

        HostEffects.apply(result, ref -> dismissed.add(ref));

        assertEquals(List.of("msg-9"), dismissed);
    }

    @Test
    void ignoresDoneAndEmptyEffects() {
        List<Object> dismissed = new ArrayList<>();
        HostEffects.apply(new EngineResult.Done(), ref -> dismissed.add(ref));
        HostEffects.apply(
                new EngineResult.Render(
                        new RenderModel(List.of(), List.of(), List.of(), null, InteractionMode.COMMAND),
                        "user-1"),
                ref -> dismissed.add(ref));
        assertTrue(dismissed.isEmpty());
    }

    @Test
    void appliesCallbackBubbleAndSticker() {
        List<String> callbacks = new ArrayList<>();
        List<String> bubbles = new ArrayList<>();
        List<Sticker> stickers = new ArrayList<>();
        HostEffectSink sink = new HostEffectSink() {
            @Override
            public void dismissInbound(Object ref) {
            }

            @Override
            public void callbackToast(String text) {
                callbacks.add(text);
            }

            @Override
            public void bubbleToast(String text, Duration ttl) {
                bubbles.add(text + ":" + ttl);
            }

            @Override
            public void showSticker(Sticker sticker) {
                stickers.add(sticker);
            }
        };

        Sticker sticker = Sticker.pool("task.done");
        EngineResult result = new EngineResult.Render(
                new RenderModel(List.of(), List.of(), List.of(), null, InteractionMode.COMMAND),
                "user-1",
                List.of(
                        new HostEffect.CallbackToast("saved"),
                        new HostEffect.BubbleToast("hi", Duration.ofSeconds(3)),
                        new HostEffect.ShowSticker(sticker)));

        HostEffects.apply(result, sink);

        assertEquals(List.of("saved"), callbacks);
        assertEquals(List.of("hi:PT3S"), bubbles);
        assertEquals(List.of(sticker), stickers);
    }
}
