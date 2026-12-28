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

package online.digitilius.loom.engine.validation;

import online.digitilius.loom.engine.model.ScenarioInputType;

import java.time.Clock;
import java.util.EnumMap;
import java.util.Map;

public final class InputValidatorRegistry {

    private final Map<ScenarioInputType, InputValidator> validators;

    public InputValidatorRegistry(Map<ScenarioInputType, InputValidator> validators) {
        this.validators = Map.copyOf(validators);
    }

    public static InputValidatorRegistry createDefault(Clock clock) {
        Map<ScenarioInputType, InputValidator> validators = new EnumMap<>(ScenarioInputType.class);
        validators.put(ScenarioInputType.TEXT, new TextInputValidator());
        validators.put(ScenarioInputType.NUMBER, new NumberInputValidator());
        validators.put(ScenarioInputType.DATE, new DateInputValidator(clock));
        return new InputValidatorRegistry(validators);
    }

    public InputValidator require(ScenarioInputType type) {
        InputValidator validator = validators.get(type);
        if (validator == null) {
            throw new IllegalArgumentException("No input validator registered for type: " + type);
        }
        return validator;
    }
}
