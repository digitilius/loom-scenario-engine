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

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

class InputValidatorTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-07-12T10:00:00Z"), ZoneId.of("UTC"));

    @Test
    void textValidatorChecksMinLengthBeforeMaxLength() {
        TextInputValidator validator = new TextInputValidator();
        InputValidationRules.Text rules = new InputValidationRules.Text(3, 5);

        ValidationResult shortAndLong = validator.validate("ab", rules);
        assertInstanceOf(ValidationResult.Failure.class, shortAndLong);
        assertEquals(ValidationErrorKeys.TEXT_MIN_LENGTH, ((ValidationResult.Failure) shortAndLong).errorKey());

        ValidationResult tooLong = validator.validate("abcdef", rules);
        assertInstanceOf(ValidationResult.Failure.class, tooLong);
        assertEquals(ValidationErrorKeys.TEXT_MAX_LENGTH, ((ValidationResult.Failure) tooLong).errorKey());

        assertInstanceOf(ValidationResult.Success.class, validator.validate("abc", rules));
    }

    @Test
    void numberValidatorChecksMinBeforeMax() {
        NumberInputValidator validator = new NumberInputValidator();
        InputValidationRules.Number rules = new InputValidationRules.Number(0L, 100L);

        ValidationResult belowMin = validator.validate(-1L, rules);
        assertEquals(ValidationErrorKeys.NUMBER_MIN, ((ValidationResult.Failure) belowMin).errorKey());

        ValidationResult aboveMax = validator.validate(101L, rules);
        assertEquals(ValidationErrorKeys.NUMBER_MAX, ((ValidationResult.Failure) aboveMax).errorKey());

        assertInstanceOf(ValidationResult.Success.class, validator.validate(50L, rules));
    }

    @Test
    void dateValidatorChecksInclusiveBounds() {
        DateInputValidator validator = new DateInputValidator(CLOCK);
        InputValidationRules.Date rules = new InputValidationRules.Date("today", "+30d");

        ValidationResult beforeMin = validator.validate(LocalDate.of(2026, 7, 11), rules);
        assertEquals(ValidationErrorKeys.DATE_MIN_DATE, ((ValidationResult.Failure) beforeMin).errorKey());

        ValidationResult afterMax = validator.validate(LocalDate.of(2026, 8, 12), rules);
        assertEquals(ValidationErrorKeys.DATE_MAX_DATE, ((ValidationResult.Failure) afterMax).errorKey());

        assertInstanceOf(ValidationResult.Success.class, validator.validate(LocalDate.of(2026, 7, 12), rules));
        assertInstanceOf(ValidationResult.Success.class, validator.validate(LocalDate.of(2026, 8, 11), rules));
    }
}
