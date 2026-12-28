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

import java.util.Objects;

/**
 * A styled span of a {@link RichText}.
 *
 * <p>{@code offset} and {@code length} are counted in UTF-16 code units of the plain text, exactly
 * as the Telegram Bot API counts message entities. A character outside the Basic Multilingual Plane
 * (an emoji, for instance) therefore contributes two units, not one. Adapters must not reinterpret
 * these numbers as code points or grapheme clusters.
 */
public record TextEntity(int offset, int length, TextStyle style, String url) {

    public TextEntity {
        if (offset < 0) {
            throw new IllegalArgumentException("offset must not be negative");
        }
        if (length <= 0) {
            throw new IllegalArgumentException("length must be positive");
        }
        Objects.requireNonNull(style, "style");
        if (style == TextStyle.LINK) {
            if (url == null || url.isBlank()) {
                throw new IllegalArgumentException("link url must not be blank");
            }
        } else if (url != null) {
            throw new IllegalArgumentException("url is only valid for LINK");
        }
    }

    public TextEntity(int offset, int length, TextStyle style) {
        this(offset, length, style, null);
    }

    public TextEntity shifted(int delta) {
        return new TextEntity(offset + delta, length, style, url);
    }
}
