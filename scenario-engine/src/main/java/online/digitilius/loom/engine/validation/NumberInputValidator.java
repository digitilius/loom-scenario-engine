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

public final class NumberInputValidator implements InputValidator {

    @Override
    public ScenarioInputType supportedType() {
        return ScenarioInputType.NUMBER;
    }

    @Override
    public ValidationResult validate(Object parsedValue, InputValidationRules rules) {
        if (!(rules instanceof InputValidationRules.Number numberRules)) {
            return new ValidationResult.Failure(ValidationErrorKeys.NUMBER_MIN);
        }
        if (!(parsedValue instanceof Long value)) {
            return new ValidationResult.Failure(ValidationErrorKeys.NUMBER_MIN);
        }
        if (numberRules.min() != null && value < numberRules.min()) {
            return new ValidationResult.Failure(ValidationErrorKeys.NUMBER_MIN);
        }
        if (numberRules.max() != null && value > numberRules.max()) {
            return new ValidationResult.Failure(ValidationErrorKeys.NUMBER_MAX);
        }
        return new ValidationResult.Success();
    }
}
