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

package online.digitilius.loom.engine.model.dsl;

public record ScenarioFieldItem(
        String source,
        ResolvableText labelText,
        boolean showLabel,
        boolean hideWhenEmpty,
        FieldBooleanFormat booleanFormat,
        FieldValueStyle valueStyle) implements ScenarioItem {

    public ScenarioFieldItem {
        if (source == null || source.isBlank()) {
            throw new IllegalArgumentException("field source must not be blank");
        }
        if (valueStyle == null) {
            valueStyle = FieldValueStyle.PLAIN;
        }
    }

    public ScenarioFieldItem(String source, ResolvableText labelText, boolean showLabel) {
        this(source, labelText, showLabel, false, null, FieldValueStyle.PLAIN);
    }

    public ScenarioFieldItem(String source, ResolvableText labelText, boolean showLabel, boolean hideWhenEmpty) {
        this(source, labelText, showLabel, hideWhenEmpty, null, FieldValueStyle.PLAIN);
    }

    public ScenarioFieldItem(
            String source,
            ResolvableText labelText,
            boolean showLabel,
            boolean hideWhenEmpty,
            FieldBooleanFormat booleanFormat
    ) {
        this(source, labelText, showLabel, hideWhenEmpty, booleanFormat, FieldValueStyle.PLAIN);
    }

    public ScenarioFieldItem(String source, String label, String labelKey, boolean showLabel) {
        this(source, toLabelText(label, labelKey), showLabel, false, null, FieldValueStyle.PLAIN);
    }

    public String label() {
        return labelText == null ? null : labelText.text();
    }

    public String labelKey() {
        return labelText == null ? null : labelText.textKey();
    }

    private static ResolvableText toLabelText(String label, String labelKey) {
        if (labelKey != null) {
            return ResolvableText.key(labelKey);
        }
        if (label != null) {
            return ResolvableText.literal(label);
        }
        return null;
    }
}
