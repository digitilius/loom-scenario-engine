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

import java.util.List;
import java.util.Objects;

public final class HostEffects {

    private HostEffects() {
    }

    public static void apply(EngineResult result, HostEffectSink sink) {
        Objects.requireNonNull(sink, "sink");
        if (!(result instanceof EngineResult.Render render)) {
            return;
        }
        List<HostEffect> effects = render.effects();
        if (effects == null || effects.isEmpty()) {
            return;
        }
        for (HostEffect effect : effects) {
            if (effect instanceof HostEffect.DismissInbound dismiss) {
                sink.dismissInbound(dismiss.ref());
            } else if (effect instanceof HostEffect.CallbackToast callback) {
                sink.callbackToast(callback.text());
            } else if (effect instanceof HostEffect.BubbleToast bubble) {
                sink.bubbleToast(bubble.text(), bubble.ttl());
            } else if (effect instanceof HostEffect.ShowSticker show) {
                sink.showSticker(show.sticker());
            }
        }
    }
}
