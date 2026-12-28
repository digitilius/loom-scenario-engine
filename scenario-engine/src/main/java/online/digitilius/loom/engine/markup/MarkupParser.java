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

import online.digitilius.loom.engine.annotation.InternalApi;
import online.digitilius.loom.engine.model.text.RichText;
import online.digitilius.loom.engine.model.text.TextEntity;
import online.digitilius.loom.engine.model.text.TextStyle;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns the inline markup of a rendered body string into {@link RichText}.
 *
 * <p>The accepted syntax is part of the DSL and is documented in {@code docs/scenario-dsl.md}; the
 * parser itself is an engine internal. Adapters consume the resulting {@link RichText} and
 * {@link TextEntity} offsets rather than re-parsing the pattern.</p>
 */
@InternalApi
public final class MarkupParser {

    private static final String SPECIALS = "*_~`|[]()\\";

    private MarkupParser() {
    }

    public static RichText parse(String pattern) {
        if (pattern == null || pattern.isEmpty()) {
            return RichText.plain(pattern == null ? "" : pattern);
        }
        return new Parser(pattern).parseUntil(null);
    }

    private static final class Parser {
        private final String pattern;
        private int i;

        private Parser(String pattern) {
            this.pattern = pattern;
        }

        private RichText parseUntil(String closer) {
            StringBuilder out = new StringBuilder();
            List<TextEntity> entities = new ArrayList<>();
            while (i < pattern.length()) {
                if (closer != null && atCloser(closer)) {
                    i += closer.length();
                    return new RichText(out.toString(), entities);
                }
                if (tryEscape(out) || tryPlaceholder(out) || tryLink(out, entities)
                        || tryPair("||", "||", TextStyle.SPOILER, out, entities)
                        || tryPair("__", "__", TextStyle.UNDERLINE, out, entities)
                        || tryCode(out, entities)
                        || tryPair("*", "*", TextStyle.BOLD, out, entities)
                        || tryPair("_", "_", TextStyle.ITALIC, out, entities)
                        || tryPair("~", "~", TextStyle.STRIKETHROUGH, out, entities)) {
                    continue;
                }
                out.append(pattern.charAt(i));
                i++;
            }
            if (closer != null) {
                return null;
            }
            return new RichText(out.toString(), entities);
        }

        private boolean atCloser(String closer) {
            if (!startsWith(closer)) {
                return false;
            }
            if (closer.length() == 1 && isSingleMarker(closer.charAt(0)) && i > 0
                    && Character.isWhitespace(pattern.charAt(i - 1))) {
                return false;
            }
            return true;
        }

        private boolean tryEscape(StringBuilder out) {
            if (pattern.charAt(i) != '\\' || i + 1 >= pattern.length()) {
                return false;
            }
            char next = pattern.charAt(i + 1);
            if (SPECIALS.indexOf(next) < 0) {
                return false;
            }
            out.append(next);
            i += 2;
            return true;
        }

        private boolean tryPlaceholder(StringBuilder out) {
            if (pattern.charAt(i) != '{') {
                return false;
            }
            int depth = 1;
            int j = i + 1;
            while (j < pattern.length() && depth > 0) {
                char c = pattern.charAt(j);
                if (c == '{') {
                    depth++;
                } else if (c == '}') {
                    depth--;
                }
                j++;
            }
            if (depth != 0) {
                return false;
            }
            out.append(pattern, i, j);
            i = j;
            return true;
        }

        private boolean tryLink(StringBuilder out, List<TextEntity> entities) {
            if (pattern.charAt(i) != '[') {
                return false;
            }
            int saved = i;
            i++;
            RichText label = parseUntil("]");
            if (label == null || !startsWith("(")) {
                i = saved;
                return false;
            }
            i++;
            int urlStart = i;
            // Wikipedia-style URLs carry parentheses, so the closing one is the parenthesis that
            // balances the opener rather than the first one encountered.
            int depth = 1;
            while (i < pattern.length()) {
                char c = pattern.charAt(i);
                if (c == '\\' && i + 1 < pattern.length()) {
                    i += 2;
                    continue;
                }
                if (c == '(') {
                    depth++;
                } else if (c == ')') {
                    depth--;
                    if (depth == 0) {
                        break;
                    }
                }
                i++;
            }
            if (i >= pattern.length() || label.plain().isEmpty()) {
                i = saved;
                return false;
            }
            String rawUrl = pattern.substring(urlStart, i);
            i++;
            String url = unescapeUrl(rawUrl);
            if (url.isBlank()) {
                i = saved;
                return false;
            }
            int start = out.length();
            appendInner(out, entities, label);
            entities.add(new TextEntity(start, label.plain().length(), TextStyle.LINK, url));
            return true;
        }

        private boolean tryCode(StringBuilder out, List<TextEntity> entities) {
            if (pattern.charAt(i) != '`') {
                return false;
            }
            int saved = i;
            i++;
            int start = i;
            while (i < pattern.length() && pattern.charAt(i) != '`') {
                i++;
            }
            if (i >= pattern.length() || i == start) {
                i = saved;
                return false;
            }
            String body = pattern.substring(start, i);
            i++;
            int offset = out.length();
            out.append(body);
            entities.add(new TextEntity(offset, body.length(), TextStyle.CODE));
            return true;
        }

        private boolean tryPair(
                String open,
                String close,
                TextStyle style,
                StringBuilder out,
                List<TextEntity> entities
        ) {
            if (!startsWith(open)) {
                return false;
            }
            int after = i + open.length();
            if (after >= pattern.length()) {
                return false;
            }
            if (isSingleMarker(open.charAt(0)) && open.length() == 1 && Character.isWhitespace(pattern.charAt(after))) {
                return false;
            }
            int saved = i;
            i = after;
            RichText inner = parseUntil(close);
            if (inner == null || inner.plain().isEmpty()) {
                i = saved;
                return false;
            }
            int start = out.length();
            appendInner(out, entities, inner);
            entities.add(new TextEntity(start, inner.plain().length(), style));
            return true;
        }

        private boolean startsWith(String token) {
            return pattern.startsWith(token, i);
        }

        private static boolean isSingleMarker(char c) {
            return c == '*' || c == '_' || c == '~';
        }

        private static void appendInner(StringBuilder out, List<TextEntity> entities, RichText inner) {
            int start = out.length();
            out.append(inner.plain());
            for (TextEntity entity : inner.entities()) {
                entities.add(entity.shifted(start));
            }
        }

        private static String unescapeUrl(String raw) {
            StringBuilder url = new StringBuilder();
            for (int k = 0; k < raw.length(); k++) {
                if (raw.charAt(k) == '\\' && k + 1 < raw.length()) {
                    url.append(raw.charAt(k + 1));
                    k++;
                } else {
                    url.append(raw.charAt(k));
                }
            }
            return url.toString();
        }
    }
}
