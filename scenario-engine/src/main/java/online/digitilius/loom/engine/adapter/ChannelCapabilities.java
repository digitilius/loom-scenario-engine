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

import online.digitilius.loom.engine.model.text.TextStyle;

import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * Describes host limits and formatting support for a single channel. Adapters use these values to
 * pack keyboards, truncate copy, and choose native or degraded feedback delivery.
 */
public record ChannelCapabilities(
        int maxButtonsPerRow,
        int maxButtonsPerRowWithLink,
        int maxRows,
        int maxButtons,
        int maxButtonLabelLength,
        int maxCallbackPayloadLength,
        int maxTextLength,
        Set<TextStyle> supportedStyles,
        boolean supportsQuote,
        boolean supportsPre,
        boolean supportsEditInPlace,
        boolean supportsCallbackToast,
        boolean supportsTimedBubble,
        boolean supportsDismissInbound,
        boolean supportsImage,
        boolean supportsPoll
) {

    private static final Set<TextStyle> ALL_TEXT_STYLES =
            Set.copyOf(EnumSet.allOf(TextStyle.class));

    private static final Set<TextStyle> MAX_TEXT_STYLES = withoutSpoiler();

    /** Telegram Bot API limits for inline keyboards and messages. */
    public static final ChannelCapabilities TELEGRAM = new ChannelCapabilities(
            8,
            8,
            100,
            100,
            64,
            64,
            4096,
            ALL_TEXT_STYLES,
            true,
            true,
            true,
            true,
            true,
            true,
            true,
            true
    );

    /**
     * Max (VK) messenger limits aligned with {@code scenario-engine-max} and the cafe demo.
     * Callback flash ({@code supportsCallbackToast}) is false until live verification; timed bubble
     * messages (separate send + TTL delete) are supported when the host configures them.
     */
    public static final ChannelCapabilities MAX = new ChannelCapabilities(
            7,
            3,
            30,
            210,
            128,
            1024,
            4000,
            MAX_TEXT_STYLES,
            true,
            true,
            true,
            false,
            true,
            false,
            true,
            false
    );

    /** Plain-text terminal hosts: generous limits, no rich host chrome. */
    public static final ChannelCapabilities CLI = new ChannelCapabilities(
            Integer.MAX_VALUE,
            Integer.MAX_VALUE,
            Integer.MAX_VALUE,
            Integer.MAX_VALUE,
            Integer.MAX_VALUE,
            Integer.MAX_VALUE,
            Integer.MAX_VALUE,
            Set.of(),
            false,
            false,
            false,
            false,
            false,
            false,
            false,
            false
    );

    public ChannelCapabilities {
        if (maxButtonsPerRow < 1) {
            throw new IllegalArgumentException("maxButtonsPerRow must be positive, got " + maxButtonsPerRow);
        }
        if (maxButtonsPerRowWithLink < 1) {
            throw new IllegalArgumentException(
                    "maxButtonsPerRowWithLink must be positive, got " + maxButtonsPerRowWithLink);
        }
        if (maxRows < 1) {
            throw new IllegalArgumentException("maxRows must be positive, got " + maxRows);
        }
        if (maxButtons < 1) {
            throw new IllegalArgumentException("maxButtons must be positive, got " + maxButtons);
        }
        if (maxButtonLabelLength < 1) {
            throw new IllegalArgumentException(
                    "maxButtonLabelLength must be positive, got " + maxButtonLabelLength);
        }
        if (maxCallbackPayloadLength < 1) {
            throw new IllegalArgumentException(
                    "maxCallbackPayloadLength must be positive, got " + maxCallbackPayloadLength);
        }
        if (maxTextLength < 1) {
            throw new IllegalArgumentException("maxTextLength must be positive, got " + maxTextLength);
        }
        Objects.requireNonNull(supportedStyles, "supportedStyles");
        supportedStyles = Set.copyOf(supportedStyles);
    }

    private static Set<TextStyle> withoutSpoiler() {
        EnumSet<TextStyle> styles = EnumSet.allOf(TextStyle.class);
        styles.remove(TextStyle.SPOILER);
        return Set.copyOf(styles);
    }
}