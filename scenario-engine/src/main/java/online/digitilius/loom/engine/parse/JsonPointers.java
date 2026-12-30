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

package online.digitilius.loom.engine.parse;

/**
 * RFC 6901 helpers for diagnostic pointers. The document root is the empty string.
 */
final class JsonPointers {

    private JsonPointers() {
    }

    static String escape(String token) {
        return token.replace("~", "~0").replace("/", "~1");
    }

    /**
     * Converts the loader's dotted path ({@code steps.main.body[0].row}) to a JSON Pointer.
     * A leading {@code root} segment is the document root and is omitted.
     */
    static String fromDottedPath(String dotted) {
        if (dotted == null || dotted.isBlank() || "root".equals(dotted)) {
            return "";
        }
        String path = dotted.startsWith("root.") ? dotted.substring("root.".length()) : dotted;
        StringBuilder pointer = new StringBuilder();
        StringBuilder token = new StringBuilder();
        for (int i = 0; i < path.length(); i++) {
            char ch = path.charAt(i);
            if (ch == '.') {
                appendToken(pointer, token);
            } else if (ch == '[') {
                appendToken(pointer, token);
                int end = path.indexOf(']', i);
                if (end < 0) {
                    token.append(ch);
                    continue;
                }
                appendToken(pointer, new StringBuilder(path.substring(i + 1, end)));
                i = end;
            } else {
                token.append(ch);
            }
        }
        appendToken(pointer, token);
        return pointer.toString();
    }

    private static void appendToken(StringBuilder pointer, StringBuilder token) {
        if (token.isEmpty()) {
            return;
        }
        pointer.append('/').append(escape(token.toString()));
        token.setLength(0);
    }
}
