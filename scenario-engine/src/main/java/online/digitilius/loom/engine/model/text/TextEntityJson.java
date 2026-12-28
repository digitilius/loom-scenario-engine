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

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Compact JSON for a list of {@link TextEntity} spans.
 *
 * <p>The accepted shape is an array of objects with {@code offset}, {@code length}, {@code style},
 * and an optional {@code url}. Spans that fall outside {@code textLength} are dropped.
 */
public final class TextEntityJson {

    private static final Logger LOG = Logger.getLogger(TextEntityJson.class.getName());
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private TextEntityJson() {
    }

    public static List<TextEntity> parse(String json, int textLength) {
        if (json == null || json.isBlank() || textLength <= 0) {
            return List.of();
        }
        JsonNode root;
        try {
            root = JSON.readTree(json.trim());
        } catch (JacksonException ex) {
            LOG.log(Level.FINE, "Ignoring invalid text entities JSON", ex);
            return List.of();
        }
        if (!root.isArray()) {
            return List.of();
        }
        List<TextEntity> entities = new ArrayList<>();
        for (JsonNode item : root) {
            TextEntity entity = toEntity(item, textLength);
            if (entity != null) {
                entities.add(entity);
            }
        }
        return List.copyOf(entities);
    }

    private static TextEntity toEntity(JsonNode item, int textLength) {
        if (!item.isObject()) {
            return null;
        }
        JsonNode offsetNode = item.get("offset");
        JsonNode lengthNode = item.get("length");
        JsonNode styleNode = item.get("style");
        if (offsetNode == null || !offsetNode.isIntegralNumber()
                || lengthNode == null || !lengthNode.isIntegralNumber()
                || styleNode == null || !styleNode.isString()) {
            return null;
        }
        long offsetLong = offsetNode.longValue();
        long lengthLong = lengthNode.longValue();
        if (offsetLong < 0 || lengthLong <= 0) {
            return null;
        }
        if (offsetLong >= textLength) {
            return null;
        }
        long endLong;
        try {
            endLong = Math.addExact(offsetLong, lengthLong);
        } catch (ArithmeticException ex) {
            return null;
        }
        long clippedEnd = Math.min(textLength, endLong);
        long clippedLength = clippedEnd - offsetLong;
        if (clippedLength <= 0 || clippedLength > Integer.MAX_VALUE || offsetLong > Integer.MAX_VALUE) {
            return null;
        }
        int offset = (int) offsetLong;
        int clipped = (int) clippedLength;
        TextStyle style;
        try {
            style = TextStyle.valueOf(styleNode.asString());
        } catch (IllegalArgumentException ex) {
            return null;
        }
        String url = null;
        JsonNode urlNode = item.get("url");
        if (urlNode != null && !urlNode.isNull()) {
            if (!urlNode.isString()) {
                return null;
            }
            url = urlNode.asString();
        }
        if (style == TextStyle.LINK) {
            if (url == null || url.isBlank()) {
                return null;
            }
            return new TextEntity(offset, clipped, style, url);
        }
        return new TextEntity(offset, clipped, style);
    }
}
