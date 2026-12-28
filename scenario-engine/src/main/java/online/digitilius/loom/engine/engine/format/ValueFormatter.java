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

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

public final class ValueFormatter {

    public static final Set<String> SUPPORTED_FORMATS = Set.of("number", "date", "datetime", "time");

    private ValueFormatter() {
    }

    public static boolean isSupported(String format) {
        return format != null && SUPPORTED_FORMATS.contains(format);
    }

    public static String format(Object value, String format, Locale locale, String argumentPath) {
        Objects.requireNonNull(format, "format");
        Objects.requireNonNull(locale, "locale");
        Objects.requireNonNull(argumentPath, "argumentPath");
        return switch (format) {
            case "number" -> formatNumber(value, locale, argumentPath);
            case "date" -> formatDate(value, locale, argumentPath);
            case "datetime" -> formatDateTime(value, locale, argumentPath);
            case "time" -> formatTime(value, locale, argumentPath);
            default -> throw new IllegalArgumentException(
                    "Cannot apply format '" + format + "' to argument '" + argumentPath
                            + "': unsupported format");
        };
    }

    private static String formatNumber(Object value, Locale locale, String argumentPath) {
        if (!(value instanceof Number number)) {
            throw typeMismatch("number", argumentPath, "Number", value);
        }
        if (number instanceof BigDecimal || number instanceof Double || number instanceof Float) {
            return NumberFormat.getInstance(locale).format(number);
        }
        return NumberFormat.getIntegerInstance(locale).format(number.longValue());
    }

    private static String formatDate(Object value, Locale locale, String argumentPath) {
        if (!(value instanceof LocalDate date)) {
            throw typeMismatch("date", argumentPath, "LocalDate", value);
        }
        return DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(date);
    }

    private static String formatDateTime(Object value, Locale locale, String argumentPath) {
        if (!(value instanceof LocalDateTime dateTime)) {
            throw typeMismatch("datetime", argumentPath, "LocalDateTime", value);
        }
        return DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
                .withLocale(locale)
                .format(dateTime);
    }

    private static String formatTime(Object value, Locale locale, String argumentPath) {
        if (!(value instanceof LocalTime time)) {
            throw typeMismatch("time", argumentPath, "LocalTime", value);
        }
        return DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(time);
    }

    private static IllegalArgumentException typeMismatch(
            String format,
            String argumentPath,
            String expectedType,
            Object value
    ) {
        String actualType = value == null ? "null" : value.getClass().getSimpleName();
        return new IllegalArgumentException(
                "Cannot apply format '" + format + "' to argument '" + argumentPath
                        + "': expected " + expectedType + ", actual " + actualType);
    }
}
