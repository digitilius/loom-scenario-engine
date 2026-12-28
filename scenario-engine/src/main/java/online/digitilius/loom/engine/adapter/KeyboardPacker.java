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

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Fits a {@link ScreenKeyboard} into channel button limits: row splitting, label truncation, row and
 * button caps, and callback token length validation.
 *
 * <p>Callback tokens are measured in UTF-8 bytes (Telegram and Max document payload limits that way).
 * Button labels are measured in UTF-16 code units, matching {@link String#length()} and surrogate-aware
 * truncation.
 */
public final class KeyboardPacker {

    private KeyboardPacker() {
    }

    public static List<List<BoundButton>> pack(
            List<List<BoundButton>> rows,
            ChannelCapabilities capabilities
    ) {
        Objects.requireNonNull(capabilities, "capabilities");
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<List<BoundButton>> split = splitRows(rows, capabilities);
        List<List<BoundButton>> capped = enforceTotals(split, capabilities);
        validateTokens(capped, capabilities.maxCallbackPayloadLength());
        return truncateLabels(capped, capabilities.maxButtonLabelLength());
    }

    /**
     * Packs unbound keyboard rows (labels and controls only). Skips callback token validation.
     */
    public static ScreenKeyboard pack(ScreenKeyboard keyboard, ChannelCapabilities capabilities) {
        Objects.requireNonNull(keyboard, "keyboard");
        Objects.requireNonNull(capabilities, "capabilities");
        List<List<ScreenButton>> split = new ArrayList<>();
        for (List<ScreenButton> row : keyboard.rows()) {
            if (row == null || row.isEmpty()) {
                continue;
            }
            split.addAll(splitRow(row, capabilities));
        }
        List<List<ScreenButton>> capped = enforceScreenTotals(split, capabilities);
        List<List<ScreenButton>> truncated = new ArrayList<>(capped.size());
        for (List<ScreenButton> row : capped) {
            List<ScreenButton> nextRow = new ArrayList<>(row.size());
            for (ScreenButton button : row) {
                nextRow.add(truncateScreenButton(button, capabilities.maxButtonLabelLength()));
            }
            truncated.add(List.copyOf(nextRow));
        }
        return new ScreenKeyboard(truncated);
    }

    private static List<List<BoundButton>> splitRows(
            List<List<BoundButton>> rows,
            ChannelCapabilities capabilities
    ) {
        List<List<BoundButton>> result = new ArrayList<>();
        for (List<BoundButton> row : rows) {
            if (row == null || row.isEmpty()) {
                continue;
            }
            result.addAll(splitBoundRow(row, capabilities));
        }
        return result;
    }

    private static List<List<BoundButton>> splitBoundRow(
            List<BoundButton> row,
            ChannelCapabilities capabilities
    ) {
        int chunkSize = rowLimitFor(row, capabilities);
        if (row.size() <= chunkSize) {
            return List.of(List.copyOf(row));
        }
        List<List<BoundButton>> chunks = new ArrayList<>();
        for (int i = 0; i < row.size(); i += chunkSize) {
            int end = Math.min(i + chunkSize, row.size());
            chunks.add(List.copyOf(row.subList(i, end)));
        }
        return chunks;
    }

    private static List<List<ScreenButton>> splitRow(
            List<ScreenButton> row,
            ChannelCapabilities capabilities
    ) {
        int chunkSize = rowLimitForScreen(row, capabilities);
        if (row.size() <= chunkSize) {
            return List.of(List.copyOf(row));
        }
        List<List<ScreenButton>> chunks = new ArrayList<>();
        for (int i = 0; i < row.size(); i += chunkSize) {
            int end = Math.min(i + chunkSize, row.size());
            chunks.add(List.copyOf(row.subList(i, end)));
        }
        return chunks;
    }

    private static int rowLimitFor(List<BoundButton> row, ChannelCapabilities capabilities) {
        return rowContainsLinkButton(row)
                ? capabilities.maxButtonsPerRowWithLink()
                : capabilities.maxButtonsPerRow();
    }

    private static int rowLimitForScreen(List<ScreenButton> row, ChannelCapabilities capabilities) {
        return rowContainsLinkButtonScreen(row)
                ? capabilities.maxButtonsPerRowWithLink()
                : capabilities.maxButtonsPerRow();
    }

    /**
     * URL-style keyboard buttons are not part of {@link ScreenControl} yet; this hook returns false
     * until a link control variant exists.
     */
    static boolean rowContainsLinkButton(List<BoundButton> row) {
        return false;
    }

    static boolean rowContainsLinkButtonScreen(List<ScreenButton> row) {
        return false;
    }

    private static List<List<BoundButton>> enforceTotals(
            List<List<BoundButton>> rows,
            ChannelCapabilities capabilities
    ) {
        int maxRows = capabilities.maxRows();
        int maxButtons = capabilities.maxButtons();
        List<List<BoundButton>> keptRows = new ArrayList<>();
        int buttons = 0;
        for (List<BoundButton> row : rows) {
            if (keptRows.size() >= maxRows) {
                break;
            }
            List<BoundButton> keptRow = new ArrayList<>();
            for (BoundButton button : row) {
                if (buttons >= maxButtons) {
                    break;
                }
                keptRow.add(button);
                buttons++;
            }
            if (!keptRow.isEmpty()) {
                keptRows.add(List.copyOf(keptRow));
            }
            if (buttons >= maxButtons) {
                break;
            }
        }
        return List.copyOf(keptRows);
    }

    private static List<List<ScreenButton>> enforceScreenTotals(
            List<List<ScreenButton>> rows,
            ChannelCapabilities capabilities
    ) {
        int maxRows = capabilities.maxRows();
        int maxButtons = capabilities.maxButtons();
        List<List<ScreenButton>> keptRows = new ArrayList<>();
        int buttons = 0;
        for (List<ScreenButton> row : rows) {
            if (keptRows.size() >= maxRows) {
                break;
            }
            List<ScreenButton> keptRow = new ArrayList<>();
            for (ScreenButton button : row) {
                if (buttons >= maxButtons) {
                    break;
                }
                keptRow.add(button);
                buttons++;
            }
            if (!keptRow.isEmpty()) {
                keptRows.add(List.copyOf(keptRow));
            }
            if (buttons >= maxButtons) {
                break;
            }
        }
        return List.copyOf(keptRows);
    }

    private static void validateTokens(List<List<BoundButton>> rows, int maxUtf8Bytes) {
        for (List<BoundButton> row : rows) {
            for (BoundButton button : row) {
                String token = button.token();
                int bytes = token.getBytes(StandardCharsets.UTF_8).length;
                if (bytes > maxUtf8Bytes) {
                    throw new IllegalArgumentException(
                            "callback token exceeds channel limit: "
                                    + bytes
                                    + " UTF-8 bytes (max "
                                    + maxUtf8Bytes
                                    + ")");
                }
            }
        }
    }

    private static List<List<BoundButton>> truncateLabels(List<List<BoundButton>> rows, int maxLabelLength) {
        List<List<BoundButton>> result = new ArrayList<>(rows.size());
        for (List<BoundButton> row : rows) {
            List<BoundButton> nextRow = new ArrayList<>(row.size());
            for (BoundButton button : row) {
                nextRow.add(truncateBoundButton(button, maxLabelLength));
            }
            result.add(List.copyOf(nextRow));
        }
        return List.copyOf(result);
    }

    static BoundButton truncateBoundButton(BoundButton button, int maxLabelLength) {
        String label = truncateLabel(button.label(), maxLabelLength);
        if (label.equals(button.label())) {
            return button;
        }
        return new BoundButton(
                label,
                button.token(),
                button.enabled(),
                button.control(),
                button.format());
    }

    static ScreenButton truncateScreenButton(ScreenButton button, int maxLabelLength) {
        String label = truncateLabel(button.label(), maxLabelLength);
        if (label.equals(button.label())) {
            return button;
        }
        return new ScreenButton(label, button.control(), button.enabled(), button.format());
    }

    private static final String ELLIPSIS = "…";
    private static final String BLANK_LABEL = "·";

    static String truncateLabel(String label, int maxLength) {
        String normalized = (label == null || label.isBlank()) ? BLANK_LABEL : label;
        if (normalized.length() <= maxLength) {
            return normalized;
        }
        if (maxLength == 1) {
            return ELLIPSIS;
        }
        int contentMax = maxLength - ELLIPSIS.length();
        int end = contentMax;
        if (Character.isHighSurrogate(normalized.charAt(end - 1))) {
            end--;
        }
        return normalized.substring(0, end) + ELLIPSIS;
    }
}