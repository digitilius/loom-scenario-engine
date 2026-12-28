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

package online.digitilius.loom.cafe.cli;

import online.digitilius.loom.engine.adapter.HostEffectSink;
import online.digitilius.loom.engine.model.Sticker;

import java.time.Duration;

final class CliHostEffectSink implements HostEffectSink {

    @Override
    public void dismissInbound(Object ref) {
    }

    @Override
    public void callbackToast(String text) {
        if (text != null && !text.isBlank()) {
            System.out.println("[toast] " + text);
        }
    }

    @Override
    public void bubbleToast(String text, Duration ttl) {
        if (text != null && !text.isBlank()) {
            System.out.println("[toast] " + text);
        }
    }

    @Override
    public void showSticker(Sticker sticker) {
        if (sticker != null) {
            System.out.println("[sticker]");
        }
    }
}
