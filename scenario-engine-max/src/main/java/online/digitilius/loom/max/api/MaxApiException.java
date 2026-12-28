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

package online.digitilius.loom.max.api;

import java.util.Objects;
import java.util.OptionalLong;

/**
 * Typed failure from the Max Bot API, including HTTP status, API error code, and retry hints.
 */
@SuppressWarnings("serial")
public final class MaxApiException extends Exception {

    private static final long serialVersionUID = 1L;

    private final int httpStatus;
    private final String code;
    private final boolean retryable;
    private final OptionalLong retryAfterSeconds;

    /**
     * Builds an exception from an HTTP response and API error body.
     *
     * @param httpStatus HTTP status code
     * @param code       API error code, may be {@code null}
     * @param message    human-readable message
     * @param retryAfter optional {@code Retry-After} header value in seconds
     * @return classified exception
     */
    public static MaxApiException from(int httpStatus, String code, String message, OptionalLong retryAfter) {
        boolean retryable = classifiesRetryable(httpStatus, code);
        String detail = message == null || message.isBlank() ? "Max API error" : message;
        return new MaxApiException(httpStatus, code, detail, retryable, retryAfter);
    }

    private MaxApiException(int httpStatus, String code, String message, boolean retryable,
                            OptionalLong retryAfterSeconds) {
        super(message);
        this.httpStatus = httpStatus;
        this.code = code;
        this.retryable = retryable;
        this.retryAfterSeconds = Objects.requireNonNull(retryAfterSeconds);
    }

    /**
     * HTTP status code from the response.
     *
     * @return status code
     */
    public int httpStatus() {
        return httpStatus;
    }

    /**
     * API error {@code code} field when present.
     *
     * @return error code or {@code null}
     */
    public String code() {
        return code;
    }

    /**
     * Whether the caller should retry the operation.
     *
     * @return {@code true} when retry is recommended
     */
    public boolean retryable() {
        return retryable;
    }

    /**
     * Optional {@code Retry-After} hint in seconds.
     *
     * @return retry delay when the server supplied one
     */
    public OptionalLong retryAfterSeconds() {
        return retryAfterSeconds;
    }

    /**
     * Returns {@code true} when the HTTP status or API code indicates a fatal auth failure.
     *
     * @return whether the client should stop polling
     */
    public boolean isAuthFailure() {
        return httpStatus == 401 || httpStatus == 403;
    }

    private static boolean classifiesRetryable(int httpStatus, String code) {
        if (code != null && code.equals("attachment.not.ready")) {
            return true;
        }
        if (httpStatus == 401 || httpStatus == 403 || httpStatus == 400 || httpStatus == 404
                || httpStatus == 405) {
            return false;
        }
        if (httpStatus == 429 || httpStatus == 503 || httpStatus >= 500) {
            return true;
        }
        return false;
    }
}
