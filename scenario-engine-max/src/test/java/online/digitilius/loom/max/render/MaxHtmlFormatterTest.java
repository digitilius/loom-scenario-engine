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

package online.digitilius.loom.max.render;

import online.digitilius.loom.engine.adapter.BodySegment;
import online.digitilius.loom.engine.model.text.TextEntity;
import online.digitilius.loom.engine.model.text.TextStyle;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MaxHtmlFormatterTest {

    private final MaxHtmlFormatter formatter = new MaxHtmlFormatter();

    @Test
    void formatPlainLineRejectsBlank() {
        assertThat(formatter.formatPlainLine("  ", List.of(TextStyle.BOLD))).isEmpty();
    }

    @Test
    void escapesHtmlAndAppliesStyles() {
        BodySegment.Rich rich = new BodySegment.Rich(
                "A & B <ok>",
                List.of(
                        new TextEntity(0, 1, TextStyle.BOLD),
                        new TextEntity(2, 1, TextStyle.ITALIC),
                        new TextEntity(4, 2, TextStyle.CODE)));
        String html = formatter.formatBody(List.of(rich));
        assertThat(html).contains("<b>A</b>");
        assertThat(html).contains("<i>&amp;</i>");
        assertThat(html).contains("&amp;");
        assertThat(html).contains("<code>B </code>");
        assertThat(html).contains("&lt;ok&gt;");
    }

    @Test
    void stripsSpoilerToPlainText() {
        BodySegment.Rich rich = new BodySegment.Rich(
                "hidden",
                List.of(new TextEntity(0, 6, TextStyle.SPOILER)));
        String html = formatter.formatBody(List.of(rich));
        assertThat(html).isEqualTo("hidden");
    }

    @Test
    void rendersQuoteAndPre() {
        String html = formatter.formatBody(List.of(
                new BodySegment.Quote("quoted", List.of(new TextEntity(0, 7, TextStyle.BOLD))),
                new BodySegment.Pre("code()", "java")));
        assertThat(html).contains("<blockquote><b>quoted</b></blockquote>");
        assertThat(html).contains("<pre>code()</pre>");
    }

    @Test
    void overlappingLinksUseValidUrlOnly() {
        BodySegment.Rich rich = new BodySegment.Rich(
                "ab",
                List.of(new TextEntity(0, 2, TextStyle.LINK, "https://outer.com")));
        assertThat(formatter.formatBody(List.of(rich)))
                .isEqualTo("<a href=\"https://outer.com\">ab</a>");
    }

    @Test
    void linkRequiresHttpScheme() {
        BodySegment.Rich rich = new BodySegment.Rich(
                "go",
                List.of(new TextEntity(0, 2, TextStyle.LINK, "https://example.com")));
        assertThat(formatter.formatBody(List.of(rich)))
                .contains("<a href=\"https://example.com\">go</a>");

        BodySegment.Rich bad = new BodySegment.Rich(
                "ftp",
                List.of(new TextEntity(0, 3, TextStyle.LINK, "ftp://x")));
        assertThat(formatter.formatBody(List.of(bad))).isEqualTo("ftp");
    }

    @Test
    void nestedOverlappingSpans() {
        BodySegment.Rich rich = new BodySegment.Rich(
                "ab",
                List.of(
                        new TextEntity(0, 2, TextStyle.BOLD),
                        new TextEntity(1, 1, TextStyle.ITALIC)));
        assertThat(formatter.formatBody(List.of(rich))).isEqualTo("<b>a</b><i><b>b</b></i>");
    }

    @Test
    void linkPreservesEscapedAmpersandInLabel() {
        BodySegment.Rich rich = new BodySegment.Rich(
                "a & b",
                List.of(new TextEntity(0, 5, TextStyle.LINK, "https://example.com")));
        assertThat(formatter.formatBody(List.of(rich)))
                .isEqualTo("<a href=\"https://example.com\">a &amp; b</a>");
    }

    @Test
    void boldInsideLinkRendersSingleAnchor() {
        BodySegment.Rich rich = new BodySegment.Rich(
                "click here",
                List.of(
                        new TextEntity(0, 10, TextStyle.LINK, "https://example.com"),
                        new TextEntity(6, 4, TextStyle.BOLD)));
        assertThat(formatter.formatBody(List.of(rich)))
                .isEqualTo("<a href=\"https://example.com\">click <b>here</b></a>");
    }

    @Test
    void skipsInvalidEntitiesAndAppliesStrikeAndCode() {
        BodySegment.Rich rich = new BodySegment.Rich(
                "xy",
                List.of(
                        new TextEntity(0, 1, TextStyle.STRIKETHROUGH),
                        new TextEntity(1, 1, TextStyle.CODE)));
        assertThat(formatter.formatBody(List.of(rich))).contains("<s>").contains("<code>");
        assertThat(formatter.formatBody(List.of(new BodySegment.Rich("", List.of())))).isEmpty();
    }

    @Test
    void markdownSubsetToHtml() {
        assertThat(formatter.formatMarkdown("**bold** and [x](https://a.test) and `c`"))
                .contains("<b>bold</b>")
                .contains("<a href=\"https://a.test\">x</a>")
                .contains("<code>c</code>");
        assertThat(formatter.formatMarkdown("a <tag> & more")).contains("&lt;tag&gt;").contains("&amp;");
    }
}
