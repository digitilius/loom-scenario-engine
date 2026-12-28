/*
 * Copyright 2026 Stanislav Makarov
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package online.digitilius.loom.cafe.telegram;

import online.digitilius.loom.engine.adapter.HostEffectSink;

import java.util.function.Consumer;

final class TelegramHostEffectSink implements HostEffectSink {

    private final Consumer<String> callbackText;

    TelegramHostEffectSink(Consumer<String> callbackText) {
        this.callbackText = callbackText;
    }

    @Override
    public void dismissInbound(Object ref) {
    }

    @Override
    public void callbackToast(String text) {
        callbackText.accept(text);
    }

    @Override
    public void bubbleToast(String text, java.time.Duration ttl) {
        callbackText.accept(text);
    }
}
