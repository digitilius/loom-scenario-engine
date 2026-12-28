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

package online.digitilius.loom.engine.model;

import online.digitilius.loom.engine.model.dsl.ResolvableText;
import online.digitilius.loom.engine.model.text.TextStyle;
import online.digitilius.loom.engine.validation.InputValidationRules;

import java.util.List;

public record ScenarioInputDefinition(
        ScenarioInputType type,
        String target,
        ChoiceSourceSpec source,
        InputValidationRules validation,
        InputDefaultValue defaultValue,
        ResolvableText emptyState,
        List<TextStyle> emptyStateFormat,
        ResolvableText prompt,
        List<TextStyle> promptFormat,
        ChoicePaginationDefinition pagination,
        ChoiceDetailsDefinition details,
        String commit) {

    public ScenarioInputDefinition {
        emptyStateFormat = emptyStateFormat == null ? List.of() : List.copyOf(emptyStateFormat);
        promptFormat = promptFormat == null ? List.of() : List.copyOf(promptFormat);
    }

    public ScenarioInputDefinition(
            ScenarioInputType type,
            String target,
            ChoiceSourceSpec source,
            InputValidationRules validation,
            InputDefaultValue defaultValue,
            ResolvableText emptyState,
            ResolvableText prompt,
            ChoicePaginationDefinition pagination,
            ChoiceDetailsDefinition details) {
        this(type, target, source, validation, defaultValue, emptyState, List.of(), prompt, List.of(), pagination, details, null);
    }

    public ScenarioInputDefinition(ScenarioInputType type, String target) {
        this(type, target, (ChoiceSourceSpec) null, null, null, null, List.of(), null, List.of(), null, null, null);
    }

    public ScenarioInputDefinition(ScenarioInputType type, String target, String source) {
        this(type, target, ChoiceSourceSpec.providerId(source), null, null, null, List.of(), null, List.of(), null, null, null);
    }

    public ScenarioInputDefinition(
            ScenarioInputType type,
            String target,
            String source,
            InputValidationRules validation) {
        this(type, target, ChoiceSourceSpec.providerId(source), validation, null, null, List.of(), null, List.of(), null, null, null);
    }

    public ScenarioInputDefinition(
            ScenarioInputType type,
            String target,
            String source,
            InputValidationRules validation,
            InputDefaultValue defaultValue) {
        this(type, target, ChoiceSourceSpec.providerId(source), validation, defaultValue, null, List.of(), null, List.of(), null, null, null);
    }

    public ScenarioInputDefinition(
            ScenarioInputType type,
            String target,
            String source,
            InputValidationRules validation,
            InputDefaultValue defaultValue,
            ResolvableText emptyState) {
        this(type, target, ChoiceSourceSpec.providerId(source), validation, defaultValue, emptyState, List.of(), null, List.of(), null, null, null);
    }

    public ScenarioInputDefinition(
            ScenarioInputType type,
            String target,
            String source,
            InputValidationRules validation,
            InputDefaultValue defaultValue,
            ResolvableText emptyState,
            List<TextStyle> emptyStateFormat) {
        this(type, target, ChoiceSourceSpec.providerId(source), validation, defaultValue, emptyState, emptyStateFormat, null, List.of(), null, null, null);
    }

    public ScenarioInputDefinition(
            ScenarioInputType type,
            String target,
            String source,
            InputValidationRules validation,
            InputDefaultValue defaultValue,
            ResolvableText emptyState,
            ResolvableText prompt) {
        this(type, target, ChoiceSourceSpec.providerId(source), validation, defaultValue, emptyState, List.of(), prompt, List.of(), null, null, null);
    }

    public ScenarioInputDefinition(
            ScenarioInputType type,
            String target,
            String source,
            InputValidationRules validation,
            InputDefaultValue defaultValue,
            ResolvableText emptyState,
            ResolvableText prompt,
            List<TextStyle> promptFormat) {
        this(type, target, ChoiceSourceSpec.providerId(source), validation, defaultValue, emptyState, List.of(), prompt, promptFormat, null, null, null);
    }

    public ScenarioInputDefinition(
            ScenarioInputType type,
            String target,
            String source,
            InputValidationRules validation,
            InputDefaultValue defaultValue,
            ResolvableText emptyState,
            ResolvableText prompt,
            ChoicePaginationDefinition pagination) {
        this(type, target, ChoiceSourceSpec.providerId(source), validation, defaultValue, emptyState, List.of(), prompt, List.of(), pagination, null, null);
    }

    public String providerId() {
        return source instanceof ChoiceSourceSpec.ProviderId provider ? provider.id() : null;
    }
}
