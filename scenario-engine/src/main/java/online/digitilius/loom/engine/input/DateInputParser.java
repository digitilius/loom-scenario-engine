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
import java.time.LocalDate;

public final class DateInputParser implements InputParser {

    private final Clock clock;

    public DateInputParser(Clock clock) {
        this.clock = clock;
    }

    @Override
    public ScenarioInputType supportedType() {
        return ScenarioInputType.DATE;
    }

    @Override
    public ParseResult parse(String rawValue) {
        if (InputParsing.isEmptyInput(rawValue)) {
            return new ParseResult.Empty();
        }
        if (InputParsing.trim(rawValue).isEmpty()) {
            return new ParseResult.Empty();
        }
        LocalDate date = DateComponentParser.parse(rawValue, clock);
        if (date == null) {
            return new ParseResult.Failure();
        }
        return new ParseResult.Success(date);
    }
}
