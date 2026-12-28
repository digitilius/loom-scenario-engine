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

import java.time.Clock;
import java.util.EnumMap;
import java.util.Map;

public final class InputParserRegistry {

    private final Map<ScenarioInputType, InputParser> parsers;

    public InputParserRegistry(Map<ScenarioInputType, InputParser> parsers) {
        this.parsers = Map.copyOf(parsers);
    }

    public static InputParserRegistry createDefault(Clock clock) {
        DateInputParser dateParser = new DateInputParser(clock);
        TimeInputParser timeParser = new TimeInputParser();
        Map<ScenarioInputType, InputParser> parsers = new EnumMap<>(ScenarioInputType.class);
        parsers.put(ScenarioInputType.TEXT, new TextInputParser());
        parsers.put(ScenarioInputType.NUMBER, new NumberInputParser());
        parsers.put(ScenarioInputType.DATE, dateParser);
        parsers.put(ScenarioInputType.TIME, timeParser);
        parsers.put(ScenarioInputType.DATE_TIME, new DateTimeInputParser(dateParser, timeParser));
        return new InputParserRegistry(parsers);
    }

    public InputParser require(ScenarioInputType type) {
        InputParser parser = parsers.get(type);
        if (parser == null) {
            throw new IllegalArgumentException("No input parser registered for type: " + type);
        }
        return parser;
    }
}
