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

/**
 * Validation SPI for one parsed scenario input type.
 */
public interface InputValidator {

    /**
     * @return input type handled by this validator
     */
    ScenarioInputType supportedType();

    /**
     * Validates a parsed value against scenario rules.
     *
     * @param parsedValue value produced by an input parser
     * @param rules configured validation rules
     * @return validation outcome
     */
    ValidationResult validate(Object parsedValue, InputValidationRules rules);
}
