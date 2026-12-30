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
 * Source label and RFC 6901 pointer derived from the dotted engine path already used in messages.
 */
record DocumentLocation(String source, String pointer) {

    static DocumentLocation fromEnginePath(String enginePath) {
        if (enginePath == null || enginePath.isBlank()) {
            return new DocumentLocation("", "");
        }
        int sep = enginePath.indexOf(": ");
        if (sep >= 0) {
            String source = enginePath.substring(0, sep);
            String dotted = enginePath.substring(sep + 2);
            return new DocumentLocation(source, JsonPointers.fromDottedPath(dotted));
        }
        int fragments = enginePath.indexOf(".fragments.");
        if (fragments >= 0) {
            String source = enginePath.substring(0, fragments);
            String dotted = "fragments." + enginePath.substring(fragments + ".fragments.".length());
            return new DocumentLocation(source, JsonPointers.fromDottedPath(dotted));
        }
        if (enginePath.endsWith(".fragments")) {
            String source = enginePath.substring(0, enginePath.length() - ".fragments".length());
            return new DocumentLocation(source, "/fragments");
        }
        return new DocumentLocation(enginePath, "");
    }
}
