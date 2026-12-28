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

public final class ValidationErrorKeys {

    public static final String TEXT_MIN_LENGTH = "scenario.input.validation.text.minLength";
    public static final String TEXT_MAX_LENGTH = "scenario.input.validation.text.maxLength";
    public static final String NUMBER_MIN = "scenario.input.validation.number.min";
    public static final String NUMBER_MAX = "scenario.input.validation.number.max";
    public static final String DATE_MIN_DATE = "scenario.input.validation.date.minDate";
    public static final String DATE_MAX_DATE = "scenario.input.validation.date.maxDate";

    private ValidationErrorKeys() {
    }
}
