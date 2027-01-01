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

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extracts a specification section or a table of contents from the packaged DSL 2.2 markdown.
 */
final class DslSpecSections {

    private static final Pattern HEADING = Pattern.compile("^##\\s+(.+)$");
    private static final Pattern NUMBERED = Pattern.compile("^(\\d+(?:\\.\\d+)*)\\.?\\s+.*");

    private DslSpecSections() {
    }

    static String tableOfContents(String spec) {
        StringBuilder toc = new StringBuilder();
        for (String line : spec.split("\\R", -1)) {
            Matcher heading = HEADING.matcher(line);
            if (heading.matches()) {
                toc.append(heading.group(1).trim()).append('\n');
            }
        }
        return toc.toString().stripTrailing();
    }

    static String section(String spec, String section) {
        String wanted = section.trim();
        if (wanted.isEmpty()) {
            return tableOfContents(spec);
        }
        if (wanted.chars().filter(ch -> ch == '.').count() == 0 && !wanted.contains(" ")) {
            String headed = headingSection(spec, wanted);
            if (headed != null) {
                return headed;
            }
        }
        String numbered = numberedSection(spec, wanted);
        if (numbered != null) {
            return numbered;
        }
        String headed = headingSection(spec, wanted);
        if (headed != null) {
            return headed;
        }
        throw AuthoringException.toolError("Unknown DSL spec section: " + section);
    }

    private static String headingSection(String spec, String wanted) {
        String[] lines = spec.split("\\R", -1);
        int start = -1;
        for (int i = 0; i < lines.length; i++) {
            Matcher heading = HEADING.matcher(lines[i]);
            if (!heading.matches()) {
                continue;
            }
            String title = heading.group(1).trim();
            if (start < 0 && matchesHeading(title, wanted)) {
                start = i;
                continue;
            }
            if (start >= 0) {
                return join(lines, start, i);
            }
        }
        return start < 0 ? null : join(lines, start, lines.length);
    }

    private static boolean matchesHeading(String title, String wanted) {
        if (title.equalsIgnoreCase(wanted)) {
            return true;
        }
        return title.startsWith(wanted + ".") || title.startsWith(wanted + " ");
    }

    private static String numberedSection(String spec, String wanted) {
        String[] lines = spec.split("\\R", -1);
        int start = -1;
        for (int i = 0; i < lines.length; i++) {
            Matcher numbered = NUMBERED.matcher(lines[i]);
            if (!numbered.matches()) {
                if (start >= 0 && HEADING.matcher(lines[i]).matches()) {
                    return join(lines, start, i);
                }
                continue;
            }
            String id = numbered.group(1);
            if (start < 0 && id.equals(wanted)) {
                start = i;
                continue;
            }
            if (start >= 0 && !id.startsWith(wanted + ".")) {
                return join(lines, start, i);
            }
        }
        return start < 0 ? null : join(lines, start, lines.length);
    }

    private static String join(String[] lines, int start, int end) {
        List<String> slice = new ArrayList<>();
        for (int i = start; i < end; i++) {
            slice.add(lines[i]);
        }
        return String.join("\n", slice).stripTrailing();
    }
}
