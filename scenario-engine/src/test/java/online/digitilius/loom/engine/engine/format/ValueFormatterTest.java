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

package online.digitilius.loom.engine.engine.format;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ValueFormatterTest {

    private static final Locale US = Locale.US;

    @Test
    void formatsNumberWithLocale() {
        String expected = NumberFormat.getIntegerInstance(US).format(1500L);
        assertEquals(expected, ValueFormatter.format(1500, "number", US, "task.points"));
        assertEquals(expected, ValueFormatter.format(1500L, "number", US, "task.points"));
    }

    @Test
    void formatsDecimalNumberWithLocale() {
        String expected = NumberFormat.getInstance(US).format(new BigDecimal("12.5"));
        assertEquals(expected, ValueFormatter.format(new BigDecimal("12.5"), "number", US, "task.score"));
    }

    @Test
    void formatsDateWithLocale() {
        LocalDate date = LocalDate.of(2026, 7, 9);
        String expected = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(US).format(date);
        assertEquals(expected, ValueFormatter.format(date, "date", US, "task.dueDate"));
    }

    @Test
    void formatsDateTimeWithLocale() {
        LocalDateTime dateTime = LocalDateTime.of(2026, 7, 9, 14, 30);
        String expected = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
                .withLocale(US)
                .format(dateTime);
        assertEquals(expected, ValueFormatter.format(dateTime, "datetime", US, "task.createdAt"));
    }

    @Test
    void formatsTimeWithLocale() {
        LocalTime time = LocalTime.of(14, 30);
        String expected = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(US).format(time);
        assertEquals(expected, ValueFormatter.format(time, "time", US, "task.dueTime"));
    }

    @Test
    void typeMismatchFailsFastWithPathFormatAndType() {
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> ValueFormatter.format("abc", "date", US, "task.title"));
        assertTrue(ex.getMessage().contains("task.title"));
        assertTrue(ex.getMessage().contains("date"));
        assertTrue(ex.getMessage().contains("String"));
    }
}
