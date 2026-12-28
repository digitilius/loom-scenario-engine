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

import online.digitilius.loom.engine.model.text.TextStyle;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChannelCapabilitiesTest {

    @Test
    void maxConstantMatchesSpec() {
        ChannelCapabilities max = ChannelCapabilities.MAX;
        assertEquals(7, max.maxButtonsPerRow());
        assertEquals(3, max.maxButtonsPerRowWithLink());
        assertEquals(30, max.maxRows());
        assertEquals(210, max.maxButtons());
        assertEquals(128, max.maxButtonLabelLength());
        assertEquals(1024, max.maxCallbackPayloadLength());
        assertEquals(4000, max.maxTextLength());
        assertFalse(max.supportedStyles().contains(TextStyle.SPOILER));
        assertEquals(EnumSet.allOf(TextStyle.class).size() - 1, max.supportedStyles().size());
        assertTrue(max.supportsQuote());
        assertTrue(max.supportsPre());
        assertTrue(max.supportsEditInPlace());
        assertFalse(max.supportsCallbackToast());
        assertTrue(max.supportsTimedBubble());
        assertFalse(max.supportsDismissInbound());
        assertTrue(max.supportsImage());
        assertFalse(max.supportsPoll());
    }

    @Test
    void telegramConstantMatchesExpectations() {
        ChannelCapabilities tg = ChannelCapabilities.TELEGRAM;
        assertEquals(8, tg.maxButtonsPerRow());
        assertEquals(100, tg.maxRows());
        assertEquals(64, tg.maxCallbackPayloadLength());
        assertEquals(4096, tg.maxTextLength());
        assertTrue(tg.supportedStyles().contains(TextStyle.SPOILER));
        assertTrue(tg.supportsCallbackToast());
        assertTrue(tg.supportsDismissInbound());
        assertTrue(tg.supportsPoll());
    }

    @Test
    void cliIsPlainTextOnly() {
        ChannelCapabilities cli = ChannelCapabilities.CLI;
        assertTrue(cli.supportedStyles().isEmpty());
        assertFalse(cli.supportsQuote());
        assertFalse(cli.supportsPre());
        assertFalse(cli.supportsImage());
    }

    @Test
    void rejectsInvalidLimits() {
        Set<TextStyle> styles = Set.of(TextStyle.BOLD);
        assertThrows(IllegalArgumentException.class, () -> new ChannelCapabilities(
                0, 1, 1, 1, 1, 1, 1, styles, true, true, true, true, true, true, true, true));
        assertThrows(NullPointerException.class, () -> new ChannelCapabilities(
                1, 1, 1, 1, 1, 1, 1, null, true, true, true, true, true, true, true, true));
    }

    @Test
    void copiesSupportedStylesDefensively() {
        EnumSet<TextStyle> mutable = EnumSet.of(TextStyle.BOLD);
        ChannelCapabilities caps = new ChannelCapabilities(
                1, 1, 1, 1, 1, 1, 1, mutable, true, true, true, true, true, true, true, true);
        mutable.add(TextStyle.ITALIC);
        assertEquals(Set.of(TextStyle.BOLD), caps.supportedStyles());
    }
}