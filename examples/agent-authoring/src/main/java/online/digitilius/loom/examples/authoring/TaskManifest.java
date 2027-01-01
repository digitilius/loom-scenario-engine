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

package online.digitilius.loom.examples.authoring;

import java.util.List;

/**
 * Golden expectations for a benchmark task folder under {@code recorded/}.
 *
 * @param taskId directory name, e.g. {@code 01-minimal-greeting}
 * @param level {@code document} or {@code set}
 * @param fragments optional relative path to a fragments file or directory
 * @param attempts ordered recorded YAML attempts (fix-loop sequence)
 */
public record TaskManifest(
        String taskId,
        String level,
        String fragments,
        List<AttemptExpectation> attempts
) {
    boolean setLevel() {
        return "set".equalsIgnoreCase(level);
    }
}