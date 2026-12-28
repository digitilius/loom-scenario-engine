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

/**
 * Ephemeral toast/sticker for the next result frame. Not stored on the scenario stack.
 * Priority: {@link ControllerResult} overrides {@link InvokeAction} YAML feedback.
 */
public record FrameFeedback(Toast toast, Sticker sticker) {

    public static final FrameFeedback NONE = new FrameFeedback(null, null);

    public boolean isEmpty() {
        return toast == null && sticker == null;
    }

    public static FrameFeedback merge(ControllerResult result, InvokeAction action) {
        Toast toast = result != null && result.toast() != null
                ? result.toast()
                : action != null ? action.toast() : null;
        Sticker sticker = result != null && result.sticker() != null
                ? result.sticker()
                : action != null ? action.sticker() : null;
        return of(toast, sticker);
    }

    public static FrameFeedback from(ControllerResult result) {
        if (result == null) {
            return NONE;
        }
        return of(result.toast(), result.sticker());
    }

    /**
     * Nested (child / follow-up) toast and sticker win when present; otherwise keep the outer ones.
     */
    public static FrameFeedback overlay(FrameFeedback nested, FrameFeedback outer) {
        if (nested == null || nested.isEmpty()) {
            return outer == null ? NONE : outer;
        }
        if (outer == null || outer.isEmpty()) {
            return nested;
        }
        return of(
                nested.toast() != null ? nested.toast() : outer.toast(),
                nested.sticker() != null ? nested.sticker() : outer.sticker());
    }

    public static FrameFeedback of(Toast toast, Sticker sticker) {
        if (toast == null && sticker == null) {
            return NONE;
        }
        if (toast != null && toast.channel() == Toast.Channel.BUBBLE && sticker != null) {
            // Below-screen overlay: sticker wins; drop bubble channel (host default / inline).
            toast = new Toast(toast.type(), toast.message(), null, toast.ttl(), toast.persist());
        }
        return new FrameFeedback(toast, sticker);
    }

    /**
     * After a paint: keep only a persistent toast for subsequent re-renders of the same step.
     *
     * <p>The two kinds are deliberately not symmetric. A {@link Toast} carries {@code persist} and
     * survives here when it is set; a {@link Sticker} has no such flag and is always dropped,
     * because repeating its host effect on every later render would stack overlays the engine
     * cannot take back.</p>
     */
    public FrameFeedback afterRender() {
        if (toast != null && toast.persist()) {
            return new FrameFeedback(toast, null);
        }
        return NONE;
    }
}
