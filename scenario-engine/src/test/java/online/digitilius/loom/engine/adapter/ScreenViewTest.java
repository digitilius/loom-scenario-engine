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

import online.digitilius.loom.engine.model.InputRender;
import online.digitilius.loom.engine.model.InteractionMode;
import online.digitilius.loom.engine.model.PollKind;
import online.digitilius.loom.engine.model.PollRender;
import online.digitilius.loom.engine.model.RenderModel;
import online.digitilius.loom.engine.model.RenderTextBlock;
import online.digitilius.loom.engine.model.ScenarioInputType;
import online.digitilius.loom.engine.model.text.TextEntity;
import online.digitilius.loom.engine.model.text.TextStyle;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScreenViewTest {

    @Test
    void composeLoadsMarkdownSkipsMissingAndJoinsPlain() {
        MapClasspathAssets assets = new MapClasspathAssets()
                .putUtf8("help/note.md", "# Hello");
        RenderModel model = new RenderModel(
                List.of(
                        new RenderTextBlock.Plain("Intro"),
                        new RenderTextBlock.Markdown("help/missing.md"),
                        new RenderTextBlock.Markdown("help/note.md"),
                        new RenderTextBlock.Plain("Outro")),
                List.of(),
                List.of(),
                new InputRender(
                        ScenarioInputType.TEXT,
                        "title",
                        null,
                        "prefill",
                        "Enter title",
                        "Nothing here"),
                InteractionMode.INPUT,
                "images/missing.png",
                null);

        ScreenView view = ScreenView.compose(model, null, assets);

        assertEquals(3, view.body().size());
        assertEquals("Intro", ((BodySegment.Plain) view.body().get(0)).text());
        assertEquals("# Hello", ((BodySegment.Markdown) view.body().get(1)).source());
        assertEquals("Outro", ((BodySegment.Plain) view.body().get(2)).text());
        assertEquals("Intro\n# Hello\nOutro", view.joinedPlain());
        assertEquals("Enter title", view.promptMessage());
        assertEquals(List.of(), view.promptFormat());
        assertEquals("Nothing here", view.emptyMessage());
        assertEquals("prefill", view.initialValue());
        assertTrue(view.image().isEmpty());
        assertEquals(InteractionMode.INPUT, view.mode());
    }

    @Test
    void composeLoadsImageBytesAndPassesPoll() {
        byte[] png = {1, 2, 3, 4};
        MapClasspathAssets assets = new MapClasspathAssets()
                .putBytes("images/banner.png", png);
        PollRender poll = new PollRender(
                PollKind.REGULAR,
                "Color?",
                List.of("Red", "Blue"),
                true,
                false,
                null,
                null);
        RenderModel model = new RenderModel(
                List.of(new RenderTextBlock.Plain("Body")),
                List.of(),
                List.of(),
                null,
                InteractionMode.COMMAND,
                "images/banner.png",
                poll);

        ScreenView view = ScreenView.compose(model, null, assets);

        assertArrayEquals(png, view.image().orElseThrow());
        assertEquals(poll, view.poll());
        assertEquals("Body", view.joinedPlain());
    }

    @Test
    void contextClassLoaderReadsClasspathMarkdown() {
        RenderModel model = new RenderModel(
                List.of(new RenderTextBlock.Markdown("adapter-kit/help.md")),
                List.of(),
                List.of(),
                null,
                InteractionMode.COMMAND);

        ScreenView view = ScreenView.compose(model, null);

        BodySegment.Markdown markdown = assertInstanceOf(BodySegment.Markdown.class, view.body().get(0));
        assertTrue(markdown.source().startsWith("# Kit help"));
        assertTrue(view.joinedPlain().startsWith("# Kit help"));
    }

    @Test
    void composeMapsQuoteSegmentsIntoJoinedPlain() {
        RenderModel model = new RenderModel(
                List.of(
                        new RenderTextBlock.Plain("Before"),
                        new RenderTextBlock.Quote("Toast text"),
                        new RenderTextBlock.Plain("After")),
                List.of(),
                List.of(),
                null,
                InteractionMode.COMMAND);

        ScreenView view = ScreenView.compose(model, null);

        assertInstanceOf(BodySegment.Quote.class, view.body().get(1));
        assertEquals("Before\nToast text\nAfter", view.joinedPlain());
    }

    @Test
    void composeMapsRichAndPre() {
        RenderModel model = new RenderModel(
                List.of(
                        new RenderTextBlock.Rich(
                                "Hi",
                                List.of(new TextEntity(0, 2, TextStyle.BOLD))),
                        new RenderTextBlock.Pre("GET /", "http")),
                List.of(),
                List.of(),
                null,
                InteractionMode.COMMAND);

        ScreenView view = ScreenView.compose(model, null);

        assertInstanceOf(BodySegment.Rich.class, view.body().get(0));
        BodySegment.Pre pre = assertInstanceOf(BodySegment.Pre.class, view.body().get(1));
        assertEquals("http", pre.language());
        assertEquals("Hi\nGET /", view.joinedPlain());
    }
}
