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
 * Callback query from an inline keyboard press.
 *
 * @param timestamp   event timestamp
 * @param callbackId  opaque id for {@code POST /answers}
 * @param payload     button payload
 * @param user        user who pressed the button
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Callback(
        long timestamp,
        @JsonProperty("callback_id") String callbackId,
        String payload,
        User user
) {
}
