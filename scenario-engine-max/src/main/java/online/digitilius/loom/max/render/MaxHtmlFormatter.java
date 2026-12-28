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
import online.digitilius.loom.engine.adapter.ChannelCapabilities;
import online.digitilius.loom.engine.adapter.TextStyleDegradation;
import online.digitilius.loom.engine.model.text.TextEntity;
import online.digitilius.loom.engine.model.text.TextStyle;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Paints {@link BodySegment}s and styled fragments as Max HTML ({@code format=html}).
 */
public final class MaxHtmlFormatter {

    private static final Map<TextStyle, String> OPEN_TAGS = tagMap();
    private static final Map<TextStyle, String> CLOSE_TAGS = closeTagMap();
    private static final Pattern MARKDOWN_LINK = Pattern.compile("\\[([^\\]]++)]\\(([^)]+)\\)");

    /**
     * Formats screen body segments to a single HTML string (segments joined with newlines).
     *
     * @param segments body fragments (degraded for {@link ChannelCapabilities#MAX})
     * @return HTML text
     */
    public String formatBody(List<BodySegment> segments) {
        if (segments == null || segments.isEmpty()) {
            return "";
        }
        List<BodySegment> degraded = TextStyleDegradation.degrade(segments, ChannelCapabilities.MAX);
        StringBuilder out = new StringBuilder();
        for (BodySegment segment : degraded) {
            if (!out.isEmpty()) {
                out.append('\n');
            }
            appendSegment(out, segment);
        }
        return out.toString();
    }

    /**
     * Formats optional prompt or empty copy with simple style list (no entities).
     *
     * @param text   plain text
     * @param styles optional styles applied to the whole line
     * @return HTML fragment
     */
    public String formatPlainLine(String text, List<TextStyle> styles) {
        if (text == null || text.isBlank()) {
            return "";
        }
        List<TextStyle> active = TextStyleDegradation.degradeStyles(styles, ChannelCapabilities.MAX);
        return wrapStyles(escapeHtml(text), active);
    }

    /**
     * Formats an inline feedback quote.
     *
     * @param text quote text
     * @return HTML blockquote
     */
    public String formatInlineQuote(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        return "<blockquote>" + escapeHtml(text) + "</blockquote>";
    }

    private void appendSegment(StringBuilder out, BodySegment segment) {
        switch (segment) {
            case BodySegment.Plain plain -> out.append(escapeHtml(plain.text()));
            case BodySegment.Markdown markdown -> out.append(formatMarkdown(markdown.source()));
            case BodySegment.Pre pre -> out.append("<pre>").append(escapeHtml(pre.text())).append("</pre>");
            case BodySegment.Quote quote -> {
                out.append("<blockquote>");
                out.append(renderRich(quote.text(), quote.entities()));
                out.append("</blockquote>");
            }
            case BodySegment.Rich rich -> out.append(renderRich(rich.text(), rich.entities()));
        }
    }

    /**
     * Converts a supported Markdown subset (bold, italic, inline code, links) to HTML.
     */
    String formatMarkdown(String source) {
        if (source == null || source.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < source.length()) {
            Matcher link = MARKDOWN_LINK.matcher(source);
            link.region(i, source.length());
            if (link.lookingAt()) {
                String url = link.group(2).trim();
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    out.append("<a href=\"")
                            .append(escapeAttribute(url))
                            .append("\">")
                            .append(formatMarkdown(link.group(1)))
                            .append("</a>");
                    i = link.end();
                    continue;
                }
            }
            if (source.charAt(i) == '`') {
                int end = source.indexOf('`', i + 1);
                if (end > i + 1) {
                    out.append("<code>")
                            .append(escapeHtml(source.substring(i + 1, end)))
                            .append("</code>");
                    i = end + 1;
                    continue;
                }
            }
            if (i + 1 < source.length() && source.charAt(i) == '*' && source.charAt(i + 1) == '*') {
                int end = source.indexOf("**", i + 2);
                if (end > i + 2) {
                    out.append("<b>").append(formatMarkdown(source.substring(i + 2, end))).append("</b>");
                    i = end + 2;
                    continue;
                }
            }
            if (source.charAt(i) == '*'
                    && (i + 1 >= source.length() || source.charAt(i + 1) != '*')) {
                int end = findSingleAsteriskEnd(source, i + 1);
                if (end > i + 1) {
                    out.append("<i>").append(formatMarkdown(source.substring(i + 1, end))).append("</i>");
                    i = end + 1;
                    continue;
                }
            }
            out.append(escapeHtml(Character.toString(source.charAt(i))));
            i++;
        }
        return out.toString();
    }

    private String renderRich(String text, List<TextEntity> entities) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        if (entities == null || entities.isEmpty()) {
            return escapeHtml(text);
        }
        int length = text.length();
        List<TextEntity> normalized = new ArrayList<>();
        for (TextEntity entity : entities) {
            if (entity.offset() < 0 || entity.length() <= 0) {
                continue;
            }
            int start = entity.offset();
            int end = entity.offset() + entity.length();
            if (start >= length) {
                continue;
            }
            if (end > length) {
                end = length;
            }
            if (end <= start) {
                continue;
            }
            normalized.add(new TextEntity(start, end - start, entity.style(), entity.url()));
        }
        if (normalized.isEmpty()) {
            return escapeHtml(text);
        }
        List<TextEntity> links = normalized.stream()
                .filter(entity -> entity.style() == TextStyle.LINK)
                .sorted(Comparator.comparingInt(TextEntity::offset))
                .toList();
        if (links.isEmpty()) {
            return renderStyledRange(text, normalized, 0, length);
        }
        StringBuilder result = new StringBuilder();
        int pos = 0;
        for (TextEntity link : links) {
            int linkStart = link.offset();
            int linkEnd = link.offset() + link.length();
            if (linkStart > pos) {
                result.append(renderStyledRange(text, normalized, pos, linkStart));
            }
            if (linkEnd > pos) {
                String inner = renderStyledRange(text, normalized, Math.max(pos, linkStart), linkEnd);
                String url = link.url();
                if (url != null && (url.startsWith("http://") || url.startsWith("https://"))) {
                    result.append("<a href=\"")
                            .append(escapeAttribute(url))
                            .append("\">")
                            .append(inner)
                            .append("</a>");
                } else {
                    result.append(inner);
                }
                pos = linkEnd;
            }
        }
        if (pos < length) {
            result.append(renderStyledRange(text, normalized, pos, length));
        }
        return result.toString();
    }

    private String renderStyledRange(
            String text,
            List<TextEntity> entities,
            int rangeStart,
            int rangeEnd
    ) {
        if (rangeStart >= rangeEnd) {
            return "";
        }
        TreeSet<Integer> breakpoints = new TreeSet<>();
        breakpoints.add(rangeStart);
        breakpoints.add(rangeEnd);
        for (TextEntity entity : entities) {
            if (entity.style() == TextStyle.LINK) {
                continue;
            }
            int eStart = entity.offset();
            int eEnd = entity.offset() + entity.length();
            if (eEnd <= rangeStart || eStart >= rangeEnd) {
                continue;
            }
            breakpoints.add(Math.max(eStart, rangeStart));
            breakpoints.add(Math.min(eEnd, rangeEnd));
        }
        List<Integer> points = new ArrayList<>(breakpoints);
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < points.size() - 1; i++) {
            int start = points.get(i);
            int end = points.get(i + 1);
            if (start >= end) {
                continue;
            }
            String slice = text.substring(start, end);
            List<TextStyle> active = new ArrayList<>();
            for (TextEntity entity : entities) {
                if (entity.style() == TextStyle.LINK) {
                    continue;
                }
                int eStart = entity.offset();
                int eEnd = entity.offset() + entity.length();
                if (eStart <= start && eEnd >= end) {
                    active.add(entity.style());
                }
            }
            if (active.isEmpty()) {
                result.append(escapeHtml(slice));
                continue;
            }
            active.sort(Comparator.comparingInt(MaxHtmlFormatter::styleNestOrder));
            result.append(wrapStyles(escapeHtml(slice), active));
        }
        return result.toString();
    }

    private String wrapStyles(String escaped, List<TextStyle> styles) {
        String current = escaped;
        for (TextStyle style : styles) {
            if (style == TextStyle.LINK || style == TextStyle.SPOILER) {
                continue;
            }
            String open = OPEN_TAGS.get(style);
            String close = CLOSE_TAGS.get(style);
            if (open != null && close != null) {
                current = open + current + close;
            }
        }
        return current;
    }

    public static String escapeHtml(CharSequence value) {
        if (value == null || value.length() == 0) {
            return "";
        }
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            switch (ch) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                default -> out.append(ch);
            }
        }
        return out.toString();
    }

    private static String escapeAttribute(String value) {
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            switch (ch) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                default -> out.append(ch);
            }
        }
        return out.toString();
    }

    private static int findSingleAsteriskEnd(String source, int from) {
        for (int i = from; i < source.length(); i++) {
            if (source.charAt(i) == '*') {
                return i;
            }
        }
        return -1;
    }

    private static int styleNestOrder(TextStyle style) {
        return switch (style) {
            case CODE -> 0;
            case BOLD -> 1;
            case ITALIC -> 2;
            case UNDERLINE -> 3;
            case STRIKETHROUGH -> 4;
            case LINK -> 5;
            case SPOILER -> 6;
        };
    }

    private static Map<TextStyle, String> tagMap() {
        EnumMap<TextStyle, String> map = new EnumMap<>(TextStyle.class);
        map.put(TextStyle.BOLD, "<b>");
        map.put(TextStyle.ITALIC, "<i>");
        map.put(TextStyle.UNDERLINE, "<u>");
        map.put(TextStyle.STRIKETHROUGH, "<s>");
        map.put(TextStyle.CODE, "<code>");
        return Map.copyOf(map);
    }

    private static Map<TextStyle, String> closeTagMap() {
        EnumMap<TextStyle, String> map = new EnumMap<>(TextStyle.class);
        map.put(TextStyle.BOLD, "</b>");
        map.put(TextStyle.ITALIC, "</i>");
        map.put(TextStyle.UNDERLINE, "</u>");
        map.put(TextStyle.STRIKETHROUGH, "</s>");
        map.put(TextStyle.CODE, "</code>");
        return Map.copyOf(map);
    }
}
