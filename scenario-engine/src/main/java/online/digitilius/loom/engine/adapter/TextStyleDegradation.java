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

import online.digitilius.loom.engine.model.text.TextEntity;
import online.digitilius.loom.engine.model.text.TextStyle;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Drops or downgrades formatting that a channel cannot render so adapters share one degradation path.
 */
public final class TextStyleDegradation {

    private TextStyleDegradation() {
    }

    public static List<BodySegment> degrade(List<BodySegment> segments, ChannelCapabilities capabilities) {
        Objects.requireNonNull(capabilities, "capabilities");
        if (segments == null || segments.isEmpty()) {
            return List.of();
        }
        List<BodySegment> result = new ArrayList<>(segments.size());
        for (BodySegment segment : segments) {
            if (segment != null) {
                result.add(degrade(segment, capabilities));
            }
        }
        return List.copyOf(result);
    }

    public static BodySegment degrade(BodySegment segment, ChannelCapabilities capabilities) {
        Objects.requireNonNull(segment, "segment");
        Objects.requireNonNull(capabilities, "capabilities");
        return switch (segment) {
            case BodySegment.Plain plain -> plain;
            case BodySegment.Markdown markdown -> markdown;
            case BodySegment.Quote quote -> degradeQuote(quote, capabilities);
            case BodySegment.Rich rich -> degradeRich(rich, capabilities);
            case BodySegment.Pre pre -> degradePre(pre, capabilities);
        };
    }

    public static List<TextStyle> degradeStyles(List<TextStyle> styles, ChannelCapabilities capabilities) {
        if (styles == null || styles.isEmpty()) {
            return List.of();
        }
        Set<TextStyle> supported = capabilities.supportedStyles();
        return styles.stream().filter(supported::contains).toList();
    }

    private static BodySegment degradeQuote(BodySegment.Quote quote, ChannelCapabilities capabilities) {
        if (!capabilities.supportsQuote()) {
            return new BodySegment.Plain(quote.text());
        }
        List<TextEntity> entities = filterEntities(quote.entities(), capabilities.supportedStyles());
        if (entities.equals(quote.entities())) {
            return quote;
        }
        return new BodySegment.Quote(quote.text(), entities);
    }

    private static BodySegment degradeRich(BodySegment.Rich rich, ChannelCapabilities capabilities) {
        List<TextEntity> entities = filterEntities(rich.entities(), capabilities.supportedStyles());
        if (entities.equals(rich.entities())) {
            return rich;
        }
        return new BodySegment.Rich(rich.text(), entities);
    }

    private static BodySegment degradePre(BodySegment.Pre pre, ChannelCapabilities capabilities) {
        if (!capabilities.supportsPre()) {
            return new BodySegment.Plain(pre.text());
        }
        return pre;
    }

    private static List<TextEntity> filterEntities(List<TextEntity> entities, Set<TextStyle> supportedStyles) {
        if (entities == null || entities.isEmpty()) {
            return List.of();
        }
        List<TextEntity> kept = new ArrayList<>(entities.size());
        for (TextEntity entity : entities) {
            if (supportedStyles.contains(entity.style())) {
                kept.add(entity);
            }
        }
        return List.copyOf(kept);
    }
}