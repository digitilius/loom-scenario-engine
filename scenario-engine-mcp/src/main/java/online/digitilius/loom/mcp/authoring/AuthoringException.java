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

package online.digitilius.loom.mcp.authoring;

/**
 * Tool refusal that the model cannot fix by editing YAML: path escape, size limit, or a
 * dry-run argument the graph walker rejected. Mapped to {@code isError: true}.
 */
final class AuthoringException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    static final String PATH_DENIED = "PATH_DENIED";
    static final String INPUT_LIMIT = "INPUT_LIMIT";
    static final String TOOL_ERROR = "TOOL_ERROR";

    private final String code;

    AuthoringException(String code, String message) {
        super(message);
        this.code = code;
    }

    String code() {
        return code;
    }

    static AuthoringException pathDenied(String message) {
        return new AuthoringException(PATH_DENIED, message);
    }

    static AuthoringException inputLimit(String message) {
        return new AuthoringException(INPUT_LIMIT, message);
    }

    static AuthoringException toolError(String message) {
        return new AuthoringException(TOOL_ERROR, message);
    }
}
