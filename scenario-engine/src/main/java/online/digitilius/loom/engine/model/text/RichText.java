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

import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

public record RichText(String plain, List<TextEntity> entities) {

    public static final RichText EMPTY = new RichText("", List.of());

    public RichText {
        Objects.requireNonNull(plain, "plain");
        entities = List.copyOf(Objects.requireNonNull(entities, "entities"));
        for (TextEntity entity : entities) {
            if (entity.offset() + entity.length() > plain.length()) {
                throw new IllegalArgumentException("entity exceeds plain text");
            }
        }
    }

    public static RichText plain(String text) {
        return new RichText(text == null ? "" : text, List.of());
    }

    public static RichText styled(String text, TextStyle style) {
        return plain(text).withStyles(style == null ? List.of() : List.of(style));
    }

    public RichText withStyles(List<TextStyle> styles) {
        if (styles == null || styles.isEmpty() || plain.isEmpty()) {
            return this;
        }
        List<TextEntity> merged = new ArrayList<>(entities);
        for (TextStyle style : styles) {
            if (style != null) {
                merged.add(new TextEntity(0, plain.length(), style));
            }
        }
        if (merged.size() == entities.size()) {
            return this;
        }
        return new RichText(plain, merged);
    }

    public boolean isEmpty() {
        return plain.isEmpty();
    }

    public boolean hasMarkup() {
        return !entities.isEmpty();
    }

    public RichText concat(RichText other) {
        Objects.requireNonNull(other, "other");
        if (other.isEmpty()) {
            return this;
        }
        if (isEmpty()) {
            return other;
        }
        List<TextEntity> merged = new ArrayList<>(entities);
        int delta = plain.length();
        for (TextEntity entity : other.entities) {
            merged.add(entity.shifted(delta));
        }
        return new RichText(plain + other.plain, merged);
    }

    public RichText applyMessageFormat(Object[] args, Locale locale) {
        if (args == null || args.length == 0) {
            return this;
        }
        List<int[]> placeholders = findPlaceholders(plain);
        if (placeholders.isEmpty()) {
            return this;
        }
        Locale effective = locale == null ? Locale.getDefault() : locale;
        StringBuilder out = new StringBuilder();
        int[] map = new int[plain.length() + 1];
        int s = 0;
        int f = 0;
        for (int[] ph : placeholders) {
            while (s < ph[0]) {
                map[s] = f;
                out.append(plain.charAt(s));
                s++;
                f++;
            }
            String replacement = new MessageFormat(plain.substring(ph[0], ph[1]), effective).format(args);
            for (int k = ph[0]; k < ph[1]; k++) {
                map[k] = f;
            }
            out.append(replacement);
            f += replacement.length();
            s = ph[1];
            map[ph[1]] = f;
        }
        while (s < plain.length()) {
            map[s] = f;
            out.append(plain.charAt(s));
            s++;
            f++;
        }
        map[plain.length()] = f;
        List<TextEntity> remapped = new ArrayList<>(entities.size());
        for (TextEntity entity : entities) {
            int start = map[entity.offset()];
            int end = map[entity.offset() + entity.length()];
            int length = end - start;
            if (length > 0) {
                remapped.add(new TextEntity(start, length, entity.style(), entity.url()));
            }
        }
        return new RichText(out.toString(), remapped);
    }

    static List<int[]> findPlaceholders(String pattern) {
        List<int[]> placeholders = new ArrayList<>();
        int i = 0;
        while (i < pattern.length()) {
            if (pattern.charAt(i) != '{') {
                i++;
                continue;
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
            if (depth == 0) {
                placeholders.add(new int[]{i, j});
                i = j;
            } else {
                i++;
            }
        }
        return placeholders;
    }
}
