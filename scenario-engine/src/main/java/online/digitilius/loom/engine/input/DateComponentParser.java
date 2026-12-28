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

package online.digitilius.loom.engine.input;

import java.time.Clock;
import java.time.LocalDate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a day-first date typed in a chat: day, month, and an optional two- or four-digit year.
 *
 * <p>Components are separated by exactly one space, {@code .}, {@code -}, or {@code /}. Separator
 * types may be mixed, because each one still delimits exactly one component, but a repeated
 * separator and a leading or trailing one are rejected: they make the component order ambiguous
 * rather than merely untidy.</p>
 */
final class DateComponentParser {

    private static final Pattern COMPONENTS =
            Pattern.compile("(\\d{1,2})[\\s.\\-/](\\d{1,2})(?:[\\s.\\-/](\\d{1,4}))?");

    private DateComponentParser() {
    }

    static LocalDate parse(String rawValue, Clock clock) {
        if (InputParsing.isEmptyInput(rawValue)) {
            return null;
        }
        int[] parts = parseComponents(InputParsing.trim(rawValue));
        if (parts == null) {
            return null;
        }
        int day = parts[0];
        int month = parts[1];
        int yearPart = parts[2];
        boolean yearOmitted = yearPart < 0;
        int year = yearOmitted ? LocalDate.now(clock).getYear() : yearPart;
        try {
            return LocalDate.of(year, month, day);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static int[] parseComponents(String input) {
        Matcher matcher = COMPONENTS.matcher(input);
        if (!matcher.matches()) {
            return null;
        }
        int day = Integer.parseInt(matcher.group(1));
        int month = Integer.parseInt(matcher.group(2));
        int year = matcher.group(3) == null ? -1 : expandYear(Integer.parseInt(matcher.group(3)));
        if (day < 1 || day > 31 || month < 1 || month > 12) {
            return null;
        }
        return new int[]{day, month, year};
    }

    private static int expandYear(int year) {
        if (year >= 100) {
            return year;
        }
        return year < 50 ? 2000 + year : 1900 + year;
    }
}
