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

package online.digitilius.loom.engine.model.text;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextEntityJsonTest {

    @Test
    void parsesCanonicalFieldOrder() {
        String json = """
                [ { "offset" : 0, "length" : 4, "style" : "BOLD" } ]
                """;
        List<TextEntity> entities = TextEntityJson.parse(json, 10);
        assertEquals(1, entities.size());
        assertEquals(0, entities.get(0).offset());
        assertEquals(4, entities.get(0).length());
        assertEquals(TextStyle.BOLD, entities.get(0).style());
    }

    @Test
    void parsesReorderedKeys() {
        String json = """
                [ { "style" : "ITALIC", "length" : 3, "offset" : 2 } ]
                """;
        List<TextEntity> entities = TextEntityJson.parse(json, 10);
        assertEquals(1, entities.size());
        assertEquals(2, entities.get(0).offset());
        assertEquals(3, entities.get(0).length());
        assertEquals(TextStyle.ITALIC, entities.get(0).style());
    }

    @Test
    void parsesEscapedLinkUrl() {
        String json = """
                [ {
                  "offset" : 0,
                  "length" : 4,
                  "style" : "LINK",
                  "url" : "https://example.com/path?q=\\"1\\""
                } ]
                """;
        List<TextEntity> entities = TextEntityJson.parse(json, 5);
        assertEquals(1, entities.size());
        assertEquals(TextStyle.LINK, entities.get(0).style());
        assertEquals("https://example.com/path?q=\"1\"", entities.get(0).url());
    }

    @Test
    void clipsOutOfRangeSpans() {
        String json = """
                [ { "offset" : 8, "length" : 10, "style" : "BOLD" } ]
                """;
        List<TextEntity> entities = TextEntityJson.parse(json, 10);
        assertEquals(1, entities.size());
        assertEquals(8, entities.get(0).offset());
        assertEquals(2, entities.get(0).length());
    }

    @Test
    void skipsOverflowingOffsetPlusLength() {
        String json = """
                [ { "offset" : %d, "length" : 1, "style" : "BOLD" } ]
                """.formatted(Integer.MAX_VALUE);
        assertTrue(TextEntityJson.parse(json, Integer.MAX_VALUE).isEmpty());
    }

    @Test
    void returnsEmptyForInvalidJson() {
        assertTrue(TextEntityJson.parse("{not json", 5).isEmpty());
    }
}