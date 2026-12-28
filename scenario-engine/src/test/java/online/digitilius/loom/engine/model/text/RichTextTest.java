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

import online.digitilius.loom.engine.markup.MarkupParser;
import online.digitilius.loom.engine.model.RenderTextBlock;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RichTextTest {

    @Test
    void mutatingTheEntityListAfterConstructionDoesNotChangeTheText() {
        List<TextEntity> entities = new ArrayList<>();
        entities.add(new TextEntity(0, 4, TextStyle.BOLD));

        RichText rich = new RichText("bold", entities);
        entities.add(new TextEntity(0, 4, TextStyle.ITALIC));

        assertEquals(1, rich.entities().size());
        assertThrows(UnsupportedOperationException.class,
                () -> rich.entities().add(new TextEntity(0, 1, TextStyle.ITALIC)));
    }

    @Test
    void renderLineCopiesEntitiesIntoARichBlock() {
        List<TextEntity> entities = new ArrayList<>();
        entities.add(new TextEntity(0, 4, TextStyle.BOLD));
        RichText rich = new RichText("bold", entities);

        RenderTextBlock.Rich block = assertInstanceOf(RenderTextBlock.Rich.class, RenderTextBlock.line(rich));
        entities.clear();

        assertEquals(1, block.entities().size());
        assertThrows(UnsupportedOperationException.class, () -> block.entities().clear());
    }

    @Test
    void withStylesOverlaysTheWholePlainSpan() {
        RichText inner = MarkupParser.parse("Edit `#2301`");
        RichText overlay = inner.withStyles(List.of(TextStyle.BOLD));
        assertEquals("Edit #2301", overlay.plain());
        assertEquals(2, overlay.entities().size());
        assertEquals(TextStyle.CODE, overlay.entities().get(0).style());
        assertEquals(TextStyle.BOLD, overlay.entities().get(1).style());
        assertEquals("Edit #2301".length(), overlay.entities().get(1).length());
    }
}
