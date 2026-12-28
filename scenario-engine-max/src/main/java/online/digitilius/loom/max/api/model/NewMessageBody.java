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
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * Outbound message body for {@code POST /messages}, {@code PUT /messages}, and callback answers.
 *
 * @param text        message text (up to 4000 characters)
 * @param attachments attachments such as inline keyboard or image; {@code null} preserves on edit
 * @param format      {@code markdown} or {@code html}
 * @param notifyUser  whether to notify the user
 * @param link        optional reply/forward reference to another message
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record NewMessageBody(
        String text,
        List<Attachment> attachments,
        String format,
        @JsonProperty("notify") Boolean notifyUser,
        NewMessageLink link
) {
}
