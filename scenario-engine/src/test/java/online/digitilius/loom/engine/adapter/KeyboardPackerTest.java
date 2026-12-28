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

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeyboardPackerTest {

    @Test
    void splitsRowExceedingMaxButtonsPerRow() {
        List<BoundButton> row = IntStream.range(0, 8)
                .mapToObj(i -> button("b" + i, "t" + i))
                .toList();
        List<List<BoundButton>> packed =
                KeyboardPacker.pack(List.of(row), ChannelCapabilities.MAX);
        assertEquals(2, packed.size());
        assertEquals(7, packed.get(0).size());
        assertEquals(1, packed.get(1).size());
    }

    @Test
    void capsMaxRows() {
        List<List<BoundButton>> rows = new ArrayList<>();
        for (int i = 0; i < 31; i++) {
            rows.add(List.of(button("r" + i, "t" + i)));
        }
        List<List<BoundButton>> packed = KeyboardPacker.pack(rows, ChannelCapabilities.MAX);
        assertEquals(30, packed.size());
    }

    @Test
    void capsMaxButtonsTotal() {
        List<BoundButton> wideRow = IntStream.range(0, 211)
                .mapToObj(i -> button("r" + i, "t" + i))
                .toList();
        List<List<BoundButton>> packed =
                KeyboardPacker.pack(List.of(wideRow), ChannelCapabilities.MAX);
        int buttons = packed.stream().mapToInt(List::size).sum();
        assertEquals(210, buttons);
    }

    @Test
    void truncatesLongLabelWithEllipsisAndSurrogateSafety() {
        String emoji = "\uD83D\uDE00";
        String label = "a".repeat(127) + emoji;
        BoundButton packed = KeyboardPacker.truncateBoundButton(
                button(label, "tok"),
                ChannelCapabilities.MAX.maxButtonLabelLength());
        assertEquals(128, packed.label().length());
        assertTrue(packed.label().endsWith("…"));
        assertFalse(Character.isHighSurrogate(packed.label().charAt(packed.label().length() - 2)));
    }

    @Test
    void truncatesAsciiLabelToMaxLengthWithEllipsis() {
        String label = "x".repeat(129);
        BoundButton packed = KeyboardPacker.truncateBoundButton(
                button(label, "tok"),
                ChannelCapabilities.MAX.maxButtonLabelLength());
        assertEquals(128, packed.label().length());
        assertEquals("x".repeat(127) + "…", packed.label());
    }

    @Test
    void replacesBlankLabelsWithMiddleDot() {
        assertEquals("·", KeyboardPacker.truncateLabel("", ChannelCapabilities.MAX.maxButtonLabelLength()));
        assertEquals("·", KeyboardPacker.truncateLabel("   ", ChannelCapabilities.MAX.maxButtonLabelLength()));
        List<List<BoundButton>> packed = KeyboardPacker.pack(
                List.of(List.of(button("", "t"), button("  ", "t2"))),
                ChannelCapabilities.MAX);
        assertEquals("·", packed.get(0).get(0).label());
        assertEquals("·", packed.get(0).get(1).label());
    }

    @Test
    void rejectsOversizedCallbackToken() {
        String token = "x".repeat(65);
        List<List<BoundButton>> rows = List.of(List.of(button("ok", token)));
        assertThrows(
                IllegalArgumentException.class,
                () -> KeyboardPacker.pack(rows, ChannelCapabilities.TELEGRAM));
    }

    @Test
    void skipsEmptyRows() {
        List<List<BoundButton>> packed = KeyboardPacker.pack(
                List.of(List.of(), List.of(button("a", "t"))),
                ChannelCapabilities.MAX);
        assertEquals(1, packed.size());
        assertEquals(1, packed.get(0).size());
    }

    @Test
    void packScreenKeyboardSplitsRows() {
        List<ScreenButton> row = IntStream.range(0, 8)
                .mapToObj(i -> new ScreenButton(
                        "b" + i,
                        new ScreenControl.Action(new CancelAction()),
                        true))
                .toList();
        ScreenKeyboard packed = KeyboardPacker.pack(new ScreenKeyboard(List.of(row)), ChannelCapabilities.MAX);
        assertEquals(2, packed.rows().size());
        assertEquals(7, packed.rows().get(0).size());
    }

    private static BoundButton button(String label, String token) {
        return new BoundButton(
                label,
                token,
                true,
                new ScreenControl.Action(new CancelAction()));
    }
}