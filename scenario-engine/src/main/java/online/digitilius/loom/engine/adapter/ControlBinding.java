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

import java.util.List;
import java.util.Optional;

/**
 * Opaque token store keyed by {@code instanceId}.
 * {@link #bind} replaces all tokens for that instance so a previous keyboard dies.
 * Platforms that can carry structured payloads may skip this and send
 * {@link ScreenControl} through {@link InputEvents#from(ScreenControl)} directly.
 */
public interface ControlBinding {

    List<List<BoundButton>> bind(String instanceId, ScreenKeyboard keyboard);

    Optional<ScreenControl> resolve(String instanceId, String token);

    /**
     * Drops every token of that instance, so a later {@link #resolve} returns an empty result.
     * Adapters call this when a session ends (scenario completed, chat closed, user blocked the bot)
     * to keep the binding from growing with one entry per instance forever.
     *
     * <p>The default implementation does nothing, which is exactly how implementations written
     * before this method behaved: tokens simply stay resolvable. Implementations that hold state
     * per instance should override it.</p>
     *
     * @param instanceId instance whose tokens are released; ignored when {@code null}
     */
    default void unbind(String instanceId) {
        // Optional cleanup hint: implementations without per-instance state have nothing to release.
    }
}
