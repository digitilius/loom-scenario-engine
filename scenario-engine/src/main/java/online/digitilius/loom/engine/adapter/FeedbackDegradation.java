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

import online.digitilius.loom.engine.engine.HostEffect;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Maps engine {@link HostEffect}s to what a channel can show natively, inline on the screen, or not at
 * all. The engine keeps emitting raw effects; adapters apply these plans at the sink boundary.
 */
public final class FeedbackDegradation {

    private FeedbackDegradation() {
    }

    public static List<FeedbackPlan> plan(List<HostEffect> effects, ChannelCapabilities capabilities) {
        Objects.requireNonNull(capabilities, "capabilities");
        if (effects == null || effects.isEmpty()) {
            return List.of();
        }
        List<FeedbackPlan> plans = new ArrayList<>(effects.size());
        for (HostEffect effect : effects) {
            if (effect != null) {
                plans.add(plan(effect, capabilities));
            }
        }
        return List.copyOf(plans);
    }

    public static FeedbackPlan plan(HostEffect effect, ChannelCapabilities capabilities) {
        Objects.requireNonNull(effect, "effect");
        Objects.requireNonNull(capabilities, "capabilities");
        return switch (effect) {
            case HostEffect.DismissInbound dismiss -> planDismiss(dismiss, capabilities);
            case HostEffect.CallbackToast callback -> planCallback(callback, capabilities);
            case HostEffect.BubbleToast bubble -> planBubble(bubble, capabilities);
            case HostEffect.ShowSticker sticker -> planSticker(sticker, capabilities);
        };
    }

    private static FeedbackPlan planDismiss(HostEffect.DismissInbound dismiss, ChannelCapabilities capabilities) {
        if (capabilities.supportsDismissInbound()) {
            return new FeedbackPlan.Native(dismiss);
        }
        return new FeedbackPlan.Drop(dismiss);
    }

    private static FeedbackPlan planCallback(HostEffect.CallbackToast callback, ChannelCapabilities capabilities) {
        if (capabilities.supportsCallbackToast()) {
            return new FeedbackPlan.Native(callback);
        }
        return new FeedbackPlan.InlineQuote(callback.text(), callback);
    }

    private static FeedbackPlan planBubble(HostEffect.BubbleToast bubble, ChannelCapabilities capabilities) {
        if (capabilities.supportsTimedBubble()) {
            return new FeedbackPlan.Native(bubble);
        }
        return new FeedbackPlan.InlineQuote(bubble.text(), bubble);
    }

    private static FeedbackPlan planSticker(HostEffect.ShowSticker sticker, ChannelCapabilities capabilities) {
        if (capabilities.supportsImage()) {
            return new FeedbackPlan.Native(sticker);
        }
        return new FeedbackPlan.Drop(sticker);
    }

    /**
     * How one host effect should be delivered after channel degradation.
     */
    public sealed interface FeedbackPlan {

        HostEffect source();

        /** Deliver through {@link HostEffectSink} unchanged. */
        record Native(HostEffect source) implements FeedbackPlan {
            public Native {
                Objects.requireNonNull(source, "source");
            }
        }

        /** Append or merge into the painted screen (for example a {@link BodySegment.Quote}). */
        record InlineQuote(String text, HostEffect source) implements FeedbackPlan {
            public InlineQuote {
                Objects.requireNonNull(text, "text");
                Objects.requireNonNull(source, "source");
            }
        }

        /** Omit; the channel has no suitable surface. */
        record Drop(HostEffect source) implements FeedbackPlan {
            public Drop {
                Objects.requireNonNull(source, "source");
            }
        }
    }
}