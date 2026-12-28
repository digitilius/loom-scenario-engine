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

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Incoming update from long polling or webhook.
 *
 * @param updateType  event type such as {@code message_created}
 * @param timestamp   event timestamp in milliseconds
 * @param chatId      top-level dialog id for lifecycle updates without a {@link Message}
 * @param user        user associated with the update (for example {@code bot_started})
 * @param message     present for message-related updates
 * @param callback    present for {@code message_callback}
 * @param userLocale  locale hint from the client
 * @param payload     deep-link payload for {@code bot_started}
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Update(
        @JsonProperty("update_type") String updateType,
        long timestamp,
        @JsonProperty("chat_id") Long chatId,
        User user,
        Message message,
        Callback callback,
        @JsonProperty("user_locale") String userLocale,
        String payload
) {
}
