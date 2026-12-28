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
import java.time.LocalDate;

public final class DateInputValidator implements InputValidator {

    private final DateBoundaryResolver boundaryResolver;

    public DateInputValidator(Clock clock) {
        this.boundaryResolver = new DateBoundaryResolver(clock);
    }

    @Override
    public ScenarioInputType supportedType() {
        return ScenarioInputType.DATE;
    }

    @Override
    public ValidationResult validate(Object parsedValue, InputValidationRules rules) {
        if (!(rules instanceof InputValidationRules.Date dateRules)) {
            return new ValidationResult.Failure(ValidationErrorKeys.DATE_MIN_DATE);
        }
        if (!(parsedValue instanceof LocalDate value)) {
            return new ValidationResult.Failure(ValidationErrorKeys.DATE_MIN_DATE);
        }
        if (dateRules.minDate() != null) {
            LocalDate min = boundaryResolver.resolve(dateRules.minDate());
            if (value.isBefore(min)) {
                return new ValidationResult.Failure(ValidationErrorKeys.DATE_MIN_DATE);
            }
        }
        if (dateRules.maxDate() != null) {
            LocalDate max = boundaryResolver.resolve(dateRules.maxDate());
            if (value.isAfter(max)) {
                return new ValidationResult.Failure(ValidationErrorKeys.DATE_MAX_DATE);
            }
        }
        return new ValidationResult.Success();
    }
}
