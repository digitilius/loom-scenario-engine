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

import java.util.Locale;

/**
 * Public stable API. Severity of one {@link ValidationIssue}. Wire values are the lowercase names
 * {@code error} and {@code warning}. A warning does not make a {@link ValidationReport} fail.
 */
public enum DiagnosticSeverity {
    ERROR,
    WARNING;

    /**
     * JSON {@code severity} value: {@code error} or {@code warning}.
     */
    public String wireName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
