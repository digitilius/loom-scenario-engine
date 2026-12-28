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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

class InputParserTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-07-12T10:00:00Z"), ZoneId.of("UTC"));

    @Test
    void textParserTrimsWhitespace() {
        ParseResult result = new TextInputParser().parse("  Buy milk  ");
        assertInstanceOf(ParseResult.Success.class, result);
        assertEquals("Buy milk", ((ParseResult.Success) result).value());
    }

    @Test
    void textParserTreatsWhitespaceOnlyAsEmpty() {
        ParseResult result = new TextInputParser().parse("   ");
        assertInstanceOf(ParseResult.Empty.class, result);
    }

    @Test
    void numberParserParsesGroupingSpaces() {
        ParseResult result = new NumberInputParser().parse("1 000");
        assertInstanceOf(ParseResult.Success.class, result);
        assertEquals(1000L, ((ParseResult.Success) result).value());
    }

    @Test
    void numberParserParsesNegativeInteger() {
        ParseResult result = new NumberInputParser().parse("-10");
        assertInstanceOf(ParseResult.Success.class, result);
        assertEquals(-10L, ((ParseResult.Success) result).value());
    }

    @Test
    void numberParserFailsOnNonNumericInput() {
        ParseResult result = new NumberInputParser().parse("abc");
        assertInstanceOf(ParseResult.Failure.class, result);
    }

    @Test
    void dateParserParsesFullDateWithSlashSeparator() {
        ParseResult result = new DateInputParser(CLOCK).parse("12/07/2026");
        assertInstanceOf(ParseResult.Success.class, result);
        assertEquals(LocalDate.of(2026, 7, 12), ((ParseResult.Success) result).value());
    }

    @Test
    void dateParserUsesCurrentYearWhenYearOmitted() {
        ParseResult result = new DateInputParser(CLOCK).parse("12.07");
        assertInstanceOf(ParseResult.Success.class, result);
        assertEquals(LocalDate.of(2026, 7, 12), ((ParseResult.Success) result).value());
    }

    @Test
    void dateParserAppliesCenturyPivotForTwoDigitYear() {
        ParseResult result = new DateInputParser(CLOCK).parse("12.07.99");
        assertInstanceOf(ParseResult.Success.class, result);
        assertEquals(LocalDate.of(1999, 7, 12), ((ParseResult.Success) result).value());
    }

    @Test
    void dateParserFailsOnInvalidCalendarDate() {
        ParseResult result = new DateInputParser(CLOCK).parse("31.02.2026");
        assertInstanceOf(ParseResult.Failure.class, result);
    }

    @Test
    void dateParserAcceptsMixedSeparators() {
        ParseResult result = new DateInputParser(CLOCK).parse("12.07/2026");
        assertInstanceOf(ParseResult.Success.class, result);
        assertEquals(LocalDate.of(2026, 7, 12), ((ParseResult.Success) result).value());
    }

    @Test
    void dateParserIgnoresSurroundingWhitespace() {
        ParseResult result = new DateInputParser(CLOCK).parse("  12-07-2026  ");
        assertInstanceOf(ParseResult.Success.class, result);
        assertEquals(LocalDate.of(2026, 7, 12), ((ParseResult.Success) result).value());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "12..-/07/2026",
            "12 . 07 . 26",
            "12  07  2026",
            ".12.07.2026",
            "12.07.2026.",
            "12.07.",
            "+12.07.2026",
            "012.07.2026"
    })
    void dateParserFailsOnRepeatedOrDanglingSeparators(String rawValue) {
        assertInstanceOf(ParseResult.Failure.class, new DateInputParser(CLOCK).parse(rawValue));
    }

    @Test
    void timeParserParsesHourOnly() {
        ParseResult result = new TimeInputParser().parse("9");
        assertInstanceOf(ParseResult.Success.class, result);
        assertEquals(LocalTime.of(9, 0), ((ParseResult.Success) result).value());
    }

    @Test
    void timeParserParsesHourMinuteWithDotSeparator() {
        ParseResult result = new TimeInputParser().parse("9.30");
        assertInstanceOf(ParseResult.Success.class, result);
        assertEquals(LocalTime.of(9, 30), ((ParseResult.Success) result).value());
    }

    @Test
    void dateTimeParserComposesDateAndTimeParsers() {
        DateInputParser dateParser = new DateInputParser(CLOCK);
        TimeInputParser timeParser = new TimeInputParser();
        ParseResult result = new DateTimeInputParser(dateParser, timeParser).parse("12.07 09:30");
        assertInstanceOf(ParseResult.Success.class, result);
        assertEquals(LocalDateTime.of(2026, 7, 12, 9, 30), ((ParseResult.Success) result).value());
    }
}
