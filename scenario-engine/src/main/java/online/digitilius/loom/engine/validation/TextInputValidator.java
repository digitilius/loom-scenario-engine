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

public final class TextInputValidator implements InputValidator {

    @Override
    public ScenarioInputType supportedType() {
        return ScenarioInputType.TEXT;
    }

    @Override
    public ValidationResult validate(Object parsedValue, InputValidationRules rules) {
        if (!(rules instanceof InputValidationRules.Text textRules)) {
            return new ValidationResult.Failure(ValidationErrorKeys.TEXT_MIN_LENGTH);
        }
        if (!(parsedValue instanceof String value)) {
            return new ValidationResult.Failure(ValidationErrorKeys.TEXT_MIN_LENGTH);
        }
        if (textRules.minLength() != null && value.length() < textRules.minLength()) {
            return new ValidationResult.Failure(ValidationErrorKeys.TEXT_MIN_LENGTH);
        }
        if (textRules.maxLength() != null && value.length() > textRules.maxLength()) {
            return new ValidationResult.Failure(ValidationErrorKeys.TEXT_MAX_LENGTH);
        }
        return new ValidationResult.Success();
    }
}
