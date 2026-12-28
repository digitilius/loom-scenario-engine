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

import online.digitilius.loom.engine.model.action.CancelAction;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InMemoryControlBindingTest {

    @Test
    void bindReplacesTokensForInstanceAndIgnoresForeignInstance() {
        InMemoryControlBinding binding = new InMemoryControlBinding();
        ScreenKeyboard first = new ScreenKeyboard(List.of(List.of(
                new ScreenButton("Cancel", new ScreenControl.Action(new CancelAction()), true))));

        List<List<BoundButton>> bound = binding.bind("user-1", first);
        String token = bound.get(0).get(0).token();
        assertEquals(32, token.length());
        assertEquals(new ScreenControl.Action(new CancelAction()), binding.resolve("user-1", token).orElseThrow());
        assertTrue(binding.resolve("user-2", token).isEmpty());

        ScreenKeyboard second = new ScreenKeyboard(List.of(List.of(
                new ScreenButton("Still cancel", new ScreenControl.Action(new CancelAction()), true))));
        List<List<BoundButton>> rebound = binding.bind("user-1", second);
        String nextToken = rebound.get(0).get(0).token();

        assertTrue(binding.resolve("user-1", token).isEmpty());
        assertEquals(new ScreenControl.Action(new CancelAction()), binding.resolve("user-1", nextToken).orElseThrow());
    }

    @Test
    void unbindInvalidatesTokensOfThatInstanceOnly() {
        InMemoryControlBinding binding = new InMemoryControlBinding();
        ScreenKeyboard keyboard = new ScreenKeyboard(List.of(List.of(
                new ScreenButton("Cancel", new ScreenControl.Action(new CancelAction()), true))));
        String first = binding.bind("user-1", keyboard).get(0).get(0).token();
        String second = binding.bind("user-2", keyboard).get(0).get(0).token();

        binding.unbind("user-1");

        assertTrue(binding.resolve("user-1", first).isEmpty());
        assertEquals(new ScreenControl.Action(new CancelAction()), binding.resolve("user-2", second).orElseThrow());
    }

    @Test
    void unbindOfUnknownInstanceIsIgnored() {
        InMemoryControlBinding binding = new InMemoryControlBinding();

        assertDoesNotThrow(() -> binding.unbind("never-bound"));
        assertDoesNotThrow(() -> binding.unbind(null));
    }

    @Test
    void unbindDefaultsToNoOpForImplementationsWithoutState() {
        ControlBinding stateless = new ControlBinding() {
            @Override
            public List<List<BoundButton>> bind(String instanceId, ScreenKeyboard keyboard) {
                return List.of();
            }

            @Override
            public Optional<ScreenControl> resolve(String instanceId, String token) {
                return Optional.of(new ScreenControl.Action(new CancelAction()));
            }
        };

        assertDoesNotThrow(() -> stateless.unbind("user-1"));
        assertTrue(stateless.resolve("user-1", "token").isPresent());
    }

    @Test
    void emptyKeyboardClearsPreviousTokens() {
        InMemoryControlBinding binding = new InMemoryControlBinding();
        ScreenKeyboard first = new ScreenKeyboard(List.of(List.of(
                new ScreenButton("Cancel", new ScreenControl.Action(new CancelAction()), true))));
        String token = binding.bind("user-1", first).get(0).get(0).token();

        binding.bind("user-1", new ScreenKeyboard(List.of()));

        assertTrue(binding.resolve("user-1", token).isEmpty());
    }
}
