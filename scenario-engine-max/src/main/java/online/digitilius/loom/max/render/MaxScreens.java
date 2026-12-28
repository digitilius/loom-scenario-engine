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

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import online.digitilius.loom.engine.adapter.BoundButton;
import online.digitilius.loom.engine.adapter.ChannelCapabilities;
import online.digitilius.loom.engine.adapter.KeyboardPacker;
import online.digitilius.loom.engine.adapter.ScreenView;
import online.digitilius.loom.max.api.model.Attachment;
import online.digitilius.loom.max.api.model.NewMessageBody;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Deque;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Objects;

/**
 * Maps a {@link ScreenView} to a Max {@link NewMessageBody} (HTML text, keyboard, optional image).
 */
public final class MaxScreens {

    private static final Logger LOG = LoggerFactory.getLogger(MaxScreens.class);
    private static final String FALLBACK_TEXT = "…";

    private final MaxHtmlFormatter htmlFormatter;
    private final ObjectMapper mapper;
    private final String disabledPrefix;
    private final int maxTextLength;

    public MaxScreens(ObjectMapper mapper) {
        this(mapper, "· ");
    }

    public MaxScreens(ObjectMapper mapper, String disabledPrefix) {
        this.htmlFormatter = new MaxHtmlFormatter();
        this.mapper = Objects.requireNonNull(mapper, "mapper");
        this.disabledPrefix = disabledPrefix == null ? "· " : disabledPrefix;
        this.maxTextLength = ChannelCapabilities.MAX.maxTextLength();
    }

    /**
     * Builds the outbound message body for a composed screen.
     *
     * @param view                 painted screen
     * @param keyboard             bound keyboard rows
     * @param inlineFeedbackQuotes degraded callback/bubble feedback as blockquotes
     * @param imageToken           optional uploaded image token
     * @return message body with {@code format=html}
     */
    public NewMessageBody toBody(
            ScreenView view,
            List<List<BoundButton>> keyboard,
            List<String> inlineFeedbackQuotes,
            String imageToken
    ) {
        Objects.requireNonNull(view, "view");
        StringBuilder text = new StringBuilder(htmlFormatter.formatBody(view.body()));
        if (view.promptMessage() != null && !view.promptMessage().isBlank()) {
            appendLine(text, htmlFormatter.formatPlainLine(view.promptMessage(), view.promptFormat()));
        }
        if (inlineFeedbackQuotes != null) {
            for (String quote : inlineFeedbackQuotes) {
                if (quote == null || quote.isBlank()) {
                    continue;
                }
                appendLine(text, htmlFormatter.formatInlineQuote(quote));
            }
        }
        if (view.emptyMessage() != null && !view.emptyMessage().isBlank()) {
            appendLine(text, htmlFormatter.formatPlainLine(view.emptyMessage(), view.emptyFormat()));
        }
        String raw = text.toString();
        if (raw.isBlank()) {
            raw = view.emptyMessage() != null && !view.emptyMessage().isBlank()
                    ? htmlFormatter.formatPlainLine(view.emptyMessage(), view.emptyFormat())
                    : FALLBACK_TEXT;
        }
        String trimmed = truncateHtml(raw, maxTextLength);
        if (trimmed.length() < raw.length()) {
            LOG.warn("Truncated screen text from {} to {} characters for Max", raw.length(), trimmed.length());
        }
        List<Attachment> attachments = new ArrayList<>(2);
        if (imageToken != null && !imageToken.isBlank()) {
            attachments.add(imageAttachment(imageToken));
        }
        List<List<BoundButton>> packed = keyboard == null
                ? List.of()
                : KeyboardPacker.pack(keyboard, ChannelCapabilities.MAX);
        Attachment keyboardAttachment = keyboardAttachment(packed);
        if (keyboardAttachment != null) {
            attachments.add(keyboardAttachment);
        }
        List<Attachment> attachmentList = List.copyOf(attachments);
        boolean hasMedia = !attachmentList.isEmpty();
        if (trimmed.isBlank() && hasMedia) {
            trimmed = FALLBACK_TEXT;
        }
        return new NewMessageBody(trimmed, attachmentList, "html", null, null);
    }

    private void appendLine(StringBuilder target, String line) {
        if (line == null || line.isEmpty()) {
            return;
        }
        if (!target.isEmpty()) {
            target.append('\n');
        }
        target.append(line);
    }

    private Attachment imageAttachment(String token) {
        ObjectNode payload = mapper.createObjectNode();
        payload.put("token", token);
        return new Attachment("image", payload);
    }

    private Attachment keyboardAttachment(List<List<BoundButton>> rows) {
        if (rows == null || rows.isEmpty()) {
            return null;
        }
        ArrayNode buttonRows = mapper.createArrayNode();
        for (List<BoundButton> row : rows) {
            if (row == null || row.isEmpty()) {
                continue;
            }
            ArrayNode rowNode = mapper.createArrayNode();
            for (BoundButton button : row) {
                ObjectNode buttonNode = mapper.createObjectNode();
                buttonNode.put("type", "callback");
                String label = button.enabled() ? button.label() : disabledPrefix + button.label();
                buttonNode.put("text", label);
                buttonNode.put("payload", button.token());
                rowNode.add(buttonNode);
            }
            if (!rowNode.isEmpty()) {
                buttonRows.add(rowNode);
            }
        }
        if (buttonRows.isEmpty()) {
            return null;
        }
        ObjectNode payload = mapper.createObjectNode();
        payload.set("buttons", buttonRows);
        return new Attachment("inline_keyboard", payload);
    }

    private static final char ELLIPSIS = '…';

    /**
     * Truncates HTML to at most {@code maxLen} characters without leaving unclosed tags.
     */
    static String truncateHtml(String html, int maxLen) {
        if (html == null || html.isEmpty() || maxLen <= 0) {
            return "";
        }
        if (html.length() <= maxLen) {
            return html;
        }
        StringBuilder out = new StringBuilder(maxLen);
        Deque<String> openTags = new ArrayDeque<>();
        int i = 0;
        boolean truncated = false;
        int lastNewlineOut = -1;

        while (i < html.length() && !truncated) {
            int closingReserve = closingReserve(openTags);
            int ellipsisReserve = 1;
            if (html.charAt(i) == '<') {
                int tagEnd = html.indexOf('>', i);
                if (tagEnd < 0) {
                    truncated = true;
                    break;
                }
                String tagToken = html.substring(i, tagEnd + 1);
                int tokenLen = tagToken.length();
                boolean closingTag = isClosingTagToken(tagToken);
                int addLen = tokenLen + (closingTag ? 0 : extraClosingReserve(tagToken));
                int reserveAfter = closingTag
                        ? Math.max(0, closingReserve - tokenLen)
                        : closingReserve;
                if (fits(out.length(), addLen, reserveAfter, ellipsisReserve, maxLen)) {
                    out.append(tagToken);
                    applyTagToken(tagToken, openTags);
                    i = tagEnd + 1;
                    continue;
                }
                truncated = true;
                break;
            }
            if (html.charAt(i) == '&') {
                int semi = html.indexOf(';', i + 1);
                if (semi > i) {
                    String entity = html.substring(i, semi + 1);
                    if (fits(out.length(), entity.length(), closingReserve, ellipsisReserve, maxLen)) {
                        out.append(entity);
                        i = semi + 1;
                        continue;
                    }
                    truncated = true;
                    break;
                }
            }
            int codeUnits = 1;
            char ch = html.charAt(i);
            if (Character.isHighSurrogate(ch) && i + 1 < html.length()
                    && Character.isLowSurrogate(html.charAt(i + 1))) {
                codeUnits = 2;
            }
            String text = html.substring(i, i + codeUnits);
            if (!fits(out.length(), text.length(), closingReserve, ellipsisReserve, maxLen)) {
                truncated = true;
                break;
            }
            out.append(text);
            if (text.charAt(0) == '\n') {
                lastNewlineOut = out.length() - 1;
            }
            i += codeUnits;
        }

        if (truncated) {
            int preferred = out.length() + 1 + closingReserve(openTags);
            if (lastNewlineOut > 0 && preferred > maxLen) {
                int windowStart = Math.max(0, lastNewlineOut - 200);
                if (lastNewlineOut >= windowStart) {
                    Deque<String> replayTags = new ArrayDeque<>();
                    StringBuilder shortened = rebuildUntilNewline(out.toString(), lastNewlineOut, replayTags);
                    int shortReserve = shortened.length() + 1 + closingReserve(replayTags);
                    if (shortReserve <= maxLen) {
                        out = shortened;
                        openTags = replayTags;
                    }
                }
            }
            out.append(ELLIPSIS);
        }

        while (!openTags.isEmpty()) {
            String name = openTags.pollLast();
            String closer = "</" + name + ">";
            if (out.length() + closer.length() + closingReserve(openTags) > maxLen) {
                openTags.addLast(name);
                break;
            }
            out.append(closer);
        }
        if (out.length() > maxLen) {
            return out.substring(0, maxLen);
        }
        return out.toString();
    }

    private static boolean isClosingTagToken(String tagToken) {
        if (tagToken.length() < 4) {
            return false;
        }
        String inner = tagToken.substring(1, tagToken.length() - 1).trim();
        return inner.startsWith("/");
    }

    private static int extraClosingReserve(String tagToken) {
        if (tagToken.length() < 3) {
            return 0;
        }
        String inner = tagToken.substring(1, tagToken.length() - 1).trim();
        if (inner.isEmpty() || inner.startsWith("!") || inner.startsWith("/")) {
            return 0;
        }
        boolean selfClosing = inner.endsWith("/");
        if (selfClosing) {
            inner = inner.substring(0, inner.length() - 1).trim();
        }
        String name = inner.split("\\s+")[0].toLowerCase();
        if (name.isEmpty() || selfClosing || isVoidTag(name)) {
            return 0;
        }
        return 3 + name.length();
    }

    private static boolean fits(int currentLen, int addLen, int closingReserve, int ellipsisReserve, int maxLen) {
        return currentLen + addLen + closingReserve + ellipsisReserve <= maxLen;
    }

    private static int closingReserve(Deque<String> openTags) {
        int reserve = 0;
        for (String name : openTags) {
            reserve += 3 + name.length();
        }
        return reserve;
    }

    private static StringBuilder rebuildUntilNewline(String built, int newlineIndex, Deque<String> openTags) {
        StringBuilder shortened = new StringBuilder(newlineIndex + 1);
        shortened.append(built, 0, newlineIndex + 1);
        boolean inTag = false;
        StringBuilder tagName = new StringBuilder();
        boolean closing = false;
        for (int p = 0; p < shortened.length(); p++) {
            char ch = shortened.charAt(p);
            if (!inTag) {
                if (ch == '<') {
                    inTag = true;
                    closing = false;
                    tagName.setLength(0);
                }
                continue;
            }
            if (ch == '/' && tagName.isEmpty()) {
                closing = true;
                continue;
            }
            if (ch == '>') {
                String raw = tagName.toString().trim();
                if (!raw.isEmpty()) {
                    applyTagName(raw, closing, openTags);
                }
                inTag = false;
                closing = false;
                tagName.setLength(0);
                continue;
            }
            if (!Character.isWhitespace(ch)) {
                tagName.append(ch);
            }
        }
        return shortened;
    }

    private static void applyTagToken(String tagToken, Deque<String> openTags) {
        String inner = tagToken.substring(1, tagToken.length() - 1).trim();
        boolean closing = inner.startsWith("/");
        if (closing) {
            inner = inner.substring(1).trim();
        }
        applyTagName(inner, closing, openTags);
    }

    private static void applyTagName(String rawName, boolean closing, Deque<String> openTags) {
        String name = rawName.split("\\s+")[0].toLowerCase();
        if (name.isEmpty() || name.startsWith("!")) {
            return;
        }
        if (closing) {
            if (!openTags.isEmpty()) {
                openTags.pollLast();
            }
            return;
        }
        if (!name.endsWith("/") && !isVoidTag(name)) {
            openTags.addLast(name);
        }
    }

    private static boolean isVoidTag(String name) {
        return switch (name) {
            case "br", "hr", "img", "input", "meta", "link" -> true;
            default -> false;
        };
    }
}
