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

package online.digitilius.loom.engine.markup;

import online.digitilius.loom.engine.model.text.RichText;
import online.digitilius.loom.engine.model.text.TextEntity;
import online.digitilius.loom.engine.model.text.TextStyle;
import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MarkupParserTest {

    @Test
    void parsesTelegramSubset() {
        RichText rich = MarkupParser.parse("*bold* _italic_ __under__ ~strike~ ||hide|| `code` [go](https://ex)");
        assertEquals("bold italic under strike hide code go", rich.plain());
        assertTrue(has(rich, TextStyle.BOLD, 0, 4));
        assertTrue(has(rich, TextStyle.ITALIC, 5, 6));
        assertTrue(has(rich, TextStyle.UNDERLINE, 12, 5));
        assertTrue(has(rich, TextStyle.STRIKETHROUGH, 18, 6));
        assertTrue(has(rich, TextStyle.SPOILER, 25, 4));
        assertTrue(has(rich, TextStyle.CODE, 30, 4));
        assertTrue(has(rich, TextStyle.LINK, 35, 2));
    }

    @Test
    void nestsBoldItalic() {
        RichText rich = MarkupParser.parse("*_both_*");
        assertEquals("both", rich.plain());
        assertTrue(has(rich, TextStyle.ITALIC, 0, 4));
        assertTrue(has(rich, TextStyle.BOLD, 0, 4));
    }

    @Test
    void leavesUnmatchedAndSpacedAsterisks() {
        assertEquals("*hello", MarkupParser.parse("*hello").plain());
        assertFalse(MarkupParser.parse("*hello").hasMarkup());
        RichText spaced = MarkupParser.parse("2 * 3");
        assertEquals("2 * 3", spaced.plain());
        assertFalse(spaced.hasMarkup());
    }

    @Test
    void escapesMarkers() {
        RichText rich = MarkupParser.parse("\\*not\\*");
        assertEquals("*not*", rich.plain());
        assertFalse(rich.hasMarkup());
    }

    @Test
    void keepsPlaceholdersAtomic() {
        RichText rich = MarkupParser.parse("*Hello {0}*");
        assertEquals("Hello {0}", rich.plain());
        assertTrue(has(rich, TextStyle.BOLD, 0, 9));
        RichText formatted = rich.applyMessageFormat(new Object[]{"foo*bar"}, Locale.US);
        assertEquals("Hello foo*bar", formatted.plain());
        assertTrue(has(formatted, TextStyle.BOLD, 0, 13));
    }

    @Test
    void keepsBalancedParenthesesInsideLinkUrl() {
        RichText rich = MarkupParser.parse("[Foo](https://ru.wikipedia.org/wiki/Foo_(bar))");
        assertEquals("Foo", rich.plain());
        assertEquals(1, rich.entities().size());
        TextEntity link = rich.entities().get(0);
        assertEquals(TextStyle.LINK, link.style());
        assertEquals("https://ru.wikipedia.org/wiki/Foo_(bar)", link.url());
    }

    @Test
    void keepsEscapedParenthesisInsideLinkUrl() {
        RichText rich = MarkupParser.parse("[Foo](https://ex/a\\)b)");
        assertEquals("Foo", rich.plain());
        assertEquals("https://ex/a)b", rich.entities().get(0).url());
    }

    @Test
    void skipsMarkupInsideCode() {
        RichText rich = MarkupParser.parse("`a*b*`");
        assertEquals("a*b*", rich.plain());
        assertEquals(1, rich.entities().size());
        assertEquals(TextStyle.CODE, rich.entities().get(0).style());
    }

    @Test
    void concatenatesWithShiftedEntities() {
        RichText a = MarkupParser.parse("*A*");
        RichText b = MarkupParser.parse("_B_");
        RichText c = a.concat(b);
        assertEquals("AB", c.plain());
        assertTrue(has(c, TextStyle.BOLD, 0, 1));
        assertTrue(has(c, TextStyle.ITALIC, 1, 1));
    }

    private static boolean has(RichText rich, TextStyle style, int offset, int length) {
        for (TextEntity entity : rich.entities()) {
            if (entity.style() == style && entity.offset() == offset && entity.length() == length) {
                return true;
            }
        }
        return false;
    }
}
