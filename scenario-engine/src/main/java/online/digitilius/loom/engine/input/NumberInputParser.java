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

public final class NumberInputParser implements InputParser {

    @Override
    public ScenarioInputType supportedType() {
        return ScenarioInputType.NUMBER;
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
        String normalized = trimmed.replace(" ", "");
        if (normalized.isEmpty()) {
            return new ParseResult.Empty();
        }
        try {
            return new ParseResult.Success(Long.parseLong(normalized));
        } catch (NumberFormatException ex) {
            return new ParseResult.Failure();
        }
    }
}
