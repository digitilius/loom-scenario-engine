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

package online.digitilius.loom.mcp;

/**
 * Domain refusal mapped to {@code isError: true}. Messages never include session
 * context or stack traces.
 */
final class RuntimeToolException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final String code;

    RuntimeToolException(String code, String message) {
        super(message);
        this.code = code;
    }

    String code() {
        return code;
    }

    static RuntimeToolException sessionNotFound() {
        return new RuntimeToolException(
                RuntimeExceptionCodes.SESSION_NOT_FOUND,
                "Session not found");
    }

    static RuntimeToolException actionNotAllowed(String message) {
        return new RuntimeToolException(RuntimeExceptionCodes.ACTION_NOT_ALLOWED, message);
    }

    static RuntimeToolException seedDenied(String message) {
        return new RuntimeToolException(RuntimeExceptionCodes.SEED_DENIED, message);
    }

    static RuntimeToolException inputLimit(String message) {
        return new RuntimeToolException(RuntimeExceptionCodes.INPUT_LIMIT, message);
    }

    static RuntimeToolException toolError(String message) {
        return new RuntimeToolException(RuntimeExceptionCodes.TOOL_ERROR, message);
    }
}
