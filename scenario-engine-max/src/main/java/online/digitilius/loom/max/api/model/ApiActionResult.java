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

/**
 * Result body for some mutating endpoints (for example {@code PUT} / {@code DELETE} /messages)
 * that may return HTTP 200 with {@code success: false}.
 *
 * @param success whether the action succeeded
 * @param message optional human-readable detail
 * @param code    optional API error code when {@code success} is false
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ApiActionResult(boolean success, String message, String code) {
}
