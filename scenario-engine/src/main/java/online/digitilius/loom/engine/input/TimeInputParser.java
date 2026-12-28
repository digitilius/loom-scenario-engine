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

import java.time.LocalTime;

public final class TimeInputParser implements InputParser {

    @Override
    public ScenarioInputType supportedType() {
        return ScenarioInputType.TIME;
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
        LocalTime time = parseTime(trimmed);
        if (time == null) {
            return new ParseResult.Failure();
        }
        return new ParseResult.Success(time);
    }

    private static LocalTime parseTime(String input) {
        if (input.matches("\\d{1,2}")) {
            int hour = Integer.parseInt(input);
            if (hour < 0 || hour > 23) {
                return null;
            }
            return LocalTime.of(hour, 0);
        }
        String[] parts = input.split("[:.]");
        int count = 0;
        for (String part : parts) {
            if (!part.isEmpty()) {
                count++;
            }
        }
        if (count != 2) {
            return null;
        }
        try {
            int hour = nextComponent(parts, 0);
            int minute = nextComponent(parts, 1);
            if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
                return null;
            }
            return LocalTime.of(hour, minute);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static int nextComponent(String[] tokens, int startIndex) {
        for (int i = startIndex; i < tokens.length; i++) {
            String token = tokens[i];
            if (!token.isEmpty()) {
                return Integer.parseInt(token);
            }
        }
        throw new IllegalArgumentException("missing component");
    }
}
