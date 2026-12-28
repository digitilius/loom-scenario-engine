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

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps one token map per instance in memory. Each {@link #bind} replaces the map of that instance,
 * so only the latest keyboard resolves, but the entry itself stays until {@link #unbind} removes it.
 */
public final class InMemoryControlBinding implements ControlBinding {

    private static final int TOKEN_BYTES = 16;

    private final SecureRandom random = new SecureRandom();
    private final ConcurrentHashMap<String, Map<String, ScreenControl>> bindings = new ConcurrentHashMap<>();

    @Override
    public List<List<BoundButton>> bind(String instanceId, ScreenKeyboard keyboard) {
        Objects.requireNonNull(instanceId, "instanceId");
        Objects.requireNonNull(keyboard, "keyboard");
        Map<String, ScreenControl> next = new ConcurrentHashMap<>();
        List<List<BoundButton>> bound = new ArrayList<>();
        for (List<ScreenButton> row : keyboard.rows()) {
            if (row == null || row.isEmpty()) {
                continue;
            }
            List<BoundButton> boundRow = new ArrayList<>(row.size());
            for (ScreenButton button : row) {
                String token = newToken();
                next.put(token, button.control());
                boundRow.add(new BoundButton(
                        button.label(), token, button.enabled(), button.control(), button.format()));
            }
            bound.add(List.copyOf(boundRow));
        }
        bindings.put(instanceId, next);
        return List.copyOf(bound);
    }

    @Override
    public Optional<ScreenControl> resolve(String instanceId, String token) {
        if (instanceId == null || token == null || token.isBlank()) {
            return Optional.empty();
        }
        Map<String, ScreenControl> map = bindings.get(instanceId);
        if (map == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(map.get(token));
    }

    @Override
    public void unbind(String instanceId) {
        if (instanceId == null) {
            return;
        }
        bindings.remove(instanceId);
    }

    private String newToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }
}
