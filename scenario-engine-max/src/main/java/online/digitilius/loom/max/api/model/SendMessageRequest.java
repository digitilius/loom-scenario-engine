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

package online.digitilius.loom.max.api.model;

/**
 * Convenience wrapper for sending a message to a chat or user.
 *
 * @param chatId             target chat id (dialog), optional when {@code userId} is set
 * @param userId             target user id, optional when {@code chatId} is set
 * @param body               message body
 * @param disableLinkPreview when {@code true}, sets {@code disable_link_preview} query parameter
 */
public record SendMessageRequest(
        Long chatId,
        Long userId,
        NewMessageBody body,
        Boolean disableLinkPreview
) {
    /**
     * Sends without {@code disable_link_preview} query parameter.
     */
    public SendMessageRequest(Long chatId, Long userId, NewMessageBody body) {
        this(chatId, userId, body, null);
    }
}
