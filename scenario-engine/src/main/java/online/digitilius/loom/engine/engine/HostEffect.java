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

import online.digitilius.loom.engine.model.Sticker;
import online.digitilius.loom.engine.model.Toast;

import java.time.Duration;

public sealed interface HostEffect {

    record DismissInbound(Object ref) implements HostEffect {
    }

    /** Native callback flash ({@code answerCallbackQuery}). */
    record CallbackToast(String text) implements HostEffect {
        public CallbackToast {
            if (text == null) {
                throw new IllegalArgumentException("callback toast text must not be null");
            }
        }
    }

    /** Separate below-screen quote message; host deletes after {@code ttl}. */
    record BubbleToast(String text, Duration ttl) implements HostEffect {
        public BubbleToast {
            if (text == null) {
                throw new IllegalArgumentException("bubble toast text must not be null");
            }
        }
    }

    /** Below-screen sticker overlay. */
    record ShowSticker(Sticker sticker) implements HostEffect {
        public ShowSticker {
            if (sticker == null) {
                throw new IllegalArgumentException("sticker must not be null");
            }
        }
    }
}
