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

import online.digitilius.loom.engine.model.text.TextEntity;
import online.digitilius.loom.engine.model.text.TextStyle;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextStyleDegradationTest {

    @Test
    void stripsSpoilerOnMax() {
        BodySegment.Rich rich = new BodySegment.Rich(
                "secret",
                List.of(new TextEntity(0, 6, TextStyle.SPOILER)));
        BodySegment degraded = TextStyleDegradation.degrade(rich, ChannelCapabilities.MAX);
        assertInstanceOf(BodySegment.Rich.class, degraded);
        assertTrue(((BodySegment.Rich) degraded).entities().isEmpty());
    }

    @Test
    void preservesSpoilerOnTelegram() {
        BodySegment.Rich rich = new BodySegment.Rich(
                "secret",
                List.of(new TextEntity(0, 6, TextStyle.SPOILER)));
        BodySegment degraded = TextStyleDegradation.degrade(rich, ChannelCapabilities.TELEGRAM);
        assertEquals(rich, degraded);
    }

    @Test
    void degradesQuoteAndPreOnCli() {
        BodySegment quote = new BodySegment.Quote("q");
        BodySegment pre = new BodySegment.Pre("code", "java");
        assertEquals(
                new BodySegment.Plain("q"),
                TextStyleDegradation.degrade(quote, ChannelCapabilities.CLI));
        assertEquals(
                new BodySegment.Plain("code"),
                TextStyleDegradation.degrade(pre, ChannelCapabilities.CLI));
    }

    @Test
    void preservesQuoteOnTelegram() {
        BodySegment.Quote quote = new BodySegment.Quote("q", List.of(new TextEntity(0, 1, TextStyle.BOLD)));
        assertEquals(quote, TextStyleDegradation.degrade(quote, ChannelCapabilities.TELEGRAM));
    }
}