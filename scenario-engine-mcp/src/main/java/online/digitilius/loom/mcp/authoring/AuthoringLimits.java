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

import java.nio.charset.StandardCharsets;

/**
 * Authoring input ceilings. One YAML document uses the core 2 MiB loader limit.
 */
final class AuthoringLimits {

    /** Core loader limit: 2 MiB of source per document. */
    static final int MAX_DOCUMENT_BYTES = 2 * 1024 * 1024;

    /** Maximum files read by one {@code validate_files} or {@code dry_run} call. */
    static final int MAX_FILES = 256;

    /** Maximum combined file size for one {@code validate_files} or {@code dry_run} call. */
    static final int MAX_TOTAL_BYTES = 16 * 1024 * 1024;

    private AuthoringLimits() {
    }

    static int utf8Length(String text) {
        return text == null ? 0 : text.getBytes(StandardCharsets.UTF_8).length;
    }

    static void requireDocumentSize(String label, String text) {
        int size = utf8Length(text);
        if (size > MAX_DOCUMENT_BYTES) {
            throw AuthoringException.inputLimit(
                    label + " exceeds the 2 MiB document limit (" + size + " bytes)");
        }
    }
}
