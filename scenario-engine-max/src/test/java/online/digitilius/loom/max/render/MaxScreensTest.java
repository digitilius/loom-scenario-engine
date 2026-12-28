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

import online.digitilius.loom.engine.adapter.BoundButton;
import online.digitilius.loom.engine.adapter.ScreenButton;
import online.digitilius.loom.engine.adapter.ScreenControl;
import online.digitilius.loom.engine.adapter.ScreenKeyboard;
import online.digitilius.loom.engine.adapter.ScreenView;
import online.digitilius.loom.engine.model.InteractionMode;
import online.digitilius.loom.engine.model.action.CancelAction;
import online.digitilius.loom.max.api.MaxJson;
import online.digitilius.loom.max.api.model.NewMessageBody;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class MaxScreensTest {

  private static final int MAX_LEN = 4000;

  private final MaxScreens screens = new MaxScreens(MaxJson.createMapper());

    @Test
    void truncateReturnsEmptyForNonPositiveMaxLen() {
        assertThat(MaxScreens.truncateHtml("hello", 0)).isEmpty();
        assertThat(MaxScreens.truncateHtml("hello", -3)).isEmpty();
    }

    @Test
    void truncateHandlesSelfClosingAndVoidTags() {
        String html = "<br><hr/>" + "x".repeat(5000);
        String cut = MaxScreens.truncateHtml(html, 80);
        assertThat(cut.length()).isLessThanOrEqualTo(80);
        assertThat(cut).contains("<br>");
    }

    @Test
    void truncatesHtmlSafelyAt4000() {
        String longText = "<b>" + "x".repeat(3995) + "</b>";
        String cut = MaxScreens.truncateHtml(longText, MAX_LEN);
        assertThat(cut.length()).isLessThanOrEqualTo(MAX_LEN);
        assertThat(cut).startsWith("<b>");
    }

    @Test
    void truncatesNestedTagsWithoutLeavingUnclosedMarkup() {
        String longText = "<blockquote><b>" + "y".repeat(4500) + "</b></blockquote>";
        String cut = MaxScreens.truncateHtml(longText, MAX_LEN);
        assertThat(cut.length()).isLessThanOrEqualTo(MAX_LEN);
        assertThat(cut).endsWith("…</b></blockquote>");
        assertThat(cut).startsWith("<blockquote><b>");
    }

    @Test
    void truncateHandlesIncompleteTagAndEmptyInput() {
        assertThat(MaxScreens.truncateHtml(null, 100)).isEmpty();
        String cut = MaxScreens.truncateHtml("hello<blockquote", 12);
        assertThat(cut.length()).isLessThanOrEqualTo(12);
        assertThat(cut).endsWith("…");
    }

    @ParameterizedTest
    @MethodSource("lateBoldLengths")
    void truncateNearLimitWithLateBoldTagDoesNotThrow(int n) {
        String html = "x".repeat(n) + "<b>yyyyyyyyyy</b>";
        assertThatCode(() -> MaxScreens.truncateHtml(html, MAX_LEN)).doesNotThrowAnyException();
        String cut = MaxScreens.truncateHtml(html, MAX_LEN);
        assertThat(cut.length()).isLessThanOrEqualTo(MAX_LEN);
        assertThat(hasBalancedSimpleTags(cut)).isTrue();
    }

    @ParameterizedTest
    @MethodSource("blockquoteAnchorLengths")
    void truncateBlockquoteAnchorNearLimitDoesNotThrow(int n) {
        String html = "<blockquote>" + "x".repeat(n)
                + "<a href=\"https://example.com/path\">…</a></blockquote>";
        assertThatCode(() -> MaxScreens.truncateHtml(html, MAX_LEN)).doesNotThrowAnyException();
        String cut = MaxScreens.truncateHtml(html, MAX_LEN);
        assertThat(cut.length()).isLessThanOrEqualTo(MAX_LEN);
        assertThat(hasBalancedSimpleTags(cut)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10})
    void truncateTinyLimitsStayWithinBudget(int maxLen) {
        String html = "<b><blockquote>hello</blockquote></b>";
        assertThatCode(() -> MaxScreens.truncateHtml(html, maxLen)).doesNotThrowAnyException();
        String cut = MaxScreens.truncateHtml(html, maxLen);
        if (maxLen <= 0) {
            assertThat(cut).isEmpty();
        } else {
            assertThat(cut.length()).isLessThanOrEqualTo(maxLen);
            assertThat(hasBalancedSimpleTags(cut)).isTrue();
        }
    }

  static Stream<Arguments> lateBoldLengths() {
    return IntStream.rangeClosed(3990, 4000).mapToObj(Arguments::of);
  }

  static Stream<Arguments> blockquoteAnchorLengths() {
    return IntStream.rangeClosed(3930, 3945).mapToObj(Arguments::of);
  }

  private static final Pattern SIMPLE_TAG = Pattern.compile("</?([a-z][a-z0-9]*)\\b[^>]*>", Pattern.CASE_INSENSITIVE);

  private static boolean hasBalancedSimpleTags(String html) {
    java.util.Deque<String> open = new java.util.ArrayDeque<>();
    Matcher matcher = SIMPLE_TAG.matcher(html);
    while (matcher.find()) {
      String token = matcher.group();
      String name = matcher.group(1).toLowerCase();
      if (token.startsWith("</")) {
        if (open.isEmpty() || !open.pop().equals(name)) {
          return false;
        }
      } else if (!token.endsWith("/>") && !isVoid(name)) {
        open.push(name);
      }
    }
    return open.isEmpty();
  }

  private static boolean isVoid(String name) {
    return switch (name) {
      case "area", "base", "br", "col", "embed", "hr", "img", "input", "link", "meta", "param", "source", "track", "wbr" -> true;
      default -> false;
    };
  }

    @Test
    void truncatesWithoutSplittingEntitiesOrSurrogates() {
        String withEntity = "x".repeat(3998) + "&amp;";
        String cutEntity = MaxScreens.truncateHtml(withEntity, MAX_LEN);
        assertThat(cutEntity).doesNotContain("&am");
        assertThat(cutEntity.length()).isLessThanOrEqualTo(MAX_LEN);

        String emoji = "x".repeat(3999) + "😀";
        String cutEmoji = MaxScreens.truncateHtml(emoji, MAX_LEN);
        assertThat(cutEmoji.length()).isLessThanOrEqualTo(MAX_LEN);
        if (!cutEmoji.isEmpty()) {
            char last = cutEmoji.charAt(cutEmoji.length() - 1);
            assertThat(Character.isHighSurrogate(last)).isFalse();
        }
    }

    @Test
    void skipsBlankInlineFeedbackAndEmptyKeyboardRows() {
        ScreenControl.Action action = new ScreenControl.Action(new CancelAction());
        ScreenView view = new ScreenView(
                List.of(new online.digitilius.loom.engine.adapter.BodySegment.Plain("x")),
                null,
                List.of(),
                null,
                List.of(),
                Optional.empty(),
                null,
                new ScreenKeyboard(List.of()),
                InteractionMode.COMMAND,
                null);
        BoundButton button = new BoundButton("Go", "t", true, action);
        NewMessageBody body = screens.toBody(
                view,
                List.of(List.of(), List.of(button)),
                List.of(" ", ""),
                null);
        assertThat(body.attachments()).hasSize(1);
    }

    @Test
    void serializesEmptyAttachmentsArrayWhenNoKeyboardOrImage() throws Exception {
        ScreenView view = new ScreenView(
                List.of(new online.digitilius.loom.engine.adapter.BodySegment.Plain("plain")),
                null,
                List.of(),
                null,
                List.of(),
                Optional.empty(),
                null,
                new ScreenKeyboard(List.of()),
                InteractionMode.COMMAND,
                null);
        NewMessageBody body = screens.toBody(view, List.of(), List.of(), null);
        assertThat(body.attachments()).isEmpty();
        String json = MaxJson.createMapper().writeValueAsString(body);
        assertThat(json).contains("\"attachments\":[]");
    }

    @Test
    void blankBodyUsesFallback() {
        ScreenView view = new ScreenView(
                List.of(),
                null,
                List.of(),
                " ",
                List.of(),
                Optional.empty(),
                null,
                new ScreenKeyboard(List.of()),
                InteractionMode.COMMAND,
                null);
        NewMessageBody body = screens.toBody(view, List.of(), List.of(), null);
        assertThat(body.text()).isEqualTo("…");
        assertThat(body.format()).isEqualTo("html");
    }

    @Test
    void packsKeyboardAndDisabledPrefix() {
        ScreenControl.Action action = new ScreenControl.Action(new CancelAction());
        BoundButton enabled = new BoundButton("OK", "tok1", true, action);
        BoundButton disabled = new BoundButton("No", "tok2", false, action);
        ScreenView view = new ScreenView(
                List.of(new online.digitilius.loom.engine.adapter.BodySegment.Plain("menu")),
                null,
                List.of(),
                null,
                List.of(),
                Optional.empty(),
                null,
                new ScreenKeyboard(List.of(List.of(
                        new ScreenButton("OK", action, true),
                        new ScreenButton("No", action, false)))),
                InteractionMode.COMMAND,
                null);
        NewMessageBody body = screens.toBody(view, List.of(List.of(enabled, disabled)), List.of("toast"), null);
        assertThat(body.attachments()).hasSize(1);
        assertThat(body.attachments().getFirst().type()).isEqualTo("inline_keyboard");
        assertThat(body.text()).contains("menu").contains("<blockquote>toast</blockquote>");
    }

    @Test
    void imageOnlyScreenUsesFallbackText() {
        ScreenView view = new ScreenView(
                List.of(),
                null,
                List.of(),
                " ",
                List.of(),
                Optional.empty(),
                null,
                new ScreenKeyboard(List.of()),
                InteractionMode.COMMAND,
                null);
        NewMessageBody body = screens.toBody(view, List.of(), List.of(), "img-token");
        assertThat(body.text()).isEqualTo("…");
        assertThat(body.attachments()).hasSize(1);
    }

    @Test
    void includesImageAttachment() {
        ScreenView view = new ScreenView(
                List.of(new online.digitilius.loom.engine.adapter.BodySegment.Plain("pic")),
                null,
                List.of(),
                null,
                List.of(),
                Optional.empty(),
                null,
                new ScreenKeyboard(List.of()),
                InteractionMode.COMMAND,
                null);
        NewMessageBody body = screens.toBody(view, List.of(), List.of(), "img-token");
        assertThat(body.attachments()).hasSize(1);
        assertThat(body.attachments().getFirst().type()).isEqualTo("image");
    }
}
