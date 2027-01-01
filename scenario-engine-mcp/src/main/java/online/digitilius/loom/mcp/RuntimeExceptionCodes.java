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
 * Stable runtime MCP error codes. These live in the MCP module, not in core
 * {@code DiagnosticCode}.
 */
public final class RuntimeExceptionCodes {

    /** Unknown or foreign session handle. */
    public static final String SESSION_NOT_FOUND = "SESSION_NOT_FOUND";
    /** Submit is not allowed on the current screen. */
    public static final String ACTION_NOT_ALLOWED = "ACTION_NOT_ALLOWED";
    /** Seed key rejected by the host allowlist or {@code __ui.*} rule. */
    public static final String SEED_DENIED = "SEED_DENIED";
    /** Session cap, text length, or another runtime ceiling. */
    public static final String INPUT_LIMIT = "INPUT_LIMIT";
    /** Other tool refusal the model can correct. */
    public static final String TOOL_ERROR = "TOOL_ERROR";

    private RuntimeExceptionCodes() {
    }
}
