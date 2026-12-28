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

import online.digitilius.loom.engine.model.ScenarioInputType;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

public final class DateTimeInputParser implements InputParser {

    private final DateInputParser dateParser;
    private final TimeInputParser timeParser;

    public DateTimeInputParser(DateInputParser dateParser, TimeInputParser timeParser) {
        this.dateParser = dateParser;
        this.timeParser = timeParser;
    }

    @Override
    public ScenarioInputType supportedType() {
        return ScenarioInputType.DATE_TIME;
    }

    @Override
    public ParseResult parse(String rawValue) {
        if (InputParsing.isEmptyInput(rawValue)) {
            return new ParseResult.Empty();
        }
        String trimmed = InputParsing.trim(rawValue);
        if (trimmed.isEmpty()) {
            return new ParseResult.Empty();
        }
        int separator = trimmed.lastIndexOf(' ');
        if (separator < 0) {
            return new ParseResult.Failure();
        }
        String datePart = trimmed.substring(0, separator).trim();
        String timePart = trimmed.substring(separator + 1).trim();
        if (datePart.isEmpty() || timePart.isEmpty()) {
            return new ParseResult.Failure();
        }
        ParseResult dateResult = dateParser.parse(datePart);
        if (dateResult instanceof ParseResult.Empty || dateResult instanceof ParseResult.Failure) {
            return new ParseResult.Failure();
        }
        ParseResult timeResult = timeParser.parse(timePart);
        if (timeResult instanceof ParseResult.Empty || timeResult instanceof ParseResult.Failure) {
            return new ParseResult.Failure();
        }
        return new ParseResult.Success(LocalDateTime.of(
                (LocalDate) ((ParseResult.Success) dateResult).value(),
                (LocalTime) ((ParseResult.Success) timeResult).value()
        ));
    }
}
