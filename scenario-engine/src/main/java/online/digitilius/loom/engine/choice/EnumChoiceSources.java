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

package online.digitilius.loom.engine.choice;

import online.digitilius.loom.engine.model.ChoiceOption;
import online.digitilius.loom.engine.model.ChoiceSourceSpec;
import online.digitilius.loom.engine.parse.ScenarioParseException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class EnumChoiceSources {

    private EnumChoiceSources() {
    }

    public static List<ChoiceOption> options(ChoiceSourceSpec.EnumSource source) {
        Class<? extends Enum<?>> enumClass = loadEnum(source.className());
        List<Enum<?>> constants = selectConstants(enumClass, source.values(), source.className());
        List<ChoiceOption> options = new ArrayList<>(constants.size());
        for (Enum<?> constant : constants) {
            options.add(new ChoiceOption(
                    constant.name(),
                    textKey(enumClass, constant, source.textKeyPattern())));
        }
        return List.copyOf(options);
    }

    public static void validate(ChoiceSourceSpec.EnumSource source) {
        Class<? extends Enum<?>> enumClass = loadEnum(source.className());
        selectConstants(enumClass, source.values(), source.className());
    }

    static Class<? extends Enum<?>> loadEnum(String className) {
        Class<?> raw;
        try {
            raw = Class.forName(className);
        } catch (ClassNotFoundException ex) {
            throw new ScenarioParseException("Choice enum class not found: " + className);
        }
        if (!raw.isEnum()) {
            throw new ScenarioParseException("Choice source class is not an enum: " + className);
        }
        @SuppressWarnings("unchecked")
        Class<? extends Enum<?>> enumClass = (Class<? extends Enum<?>>) raw;
        return enumClass;
    }

    private static List<Enum<?>> selectConstants(
            Class<? extends Enum<?>> enumClass,
            List<String> values,
            String className
    ) {
        Enum<?>[] all = enumClass.getEnumConstants();
        if (values == null || values.isEmpty()) {
            return List.of(all);
        }
        Map<String, Enum<?>> byName = new LinkedHashMap<>();
        for (Enum<?> constant : all) {
            byName.put(constant.name(), constant);
        }
        List<Enum<?>> selected = new ArrayList<>(values.size());
        for (String name : values) {
            Enum<?> constant = byName.get(name);
            if (constant == null) {
                throw new ScenarioParseException(
                        "Unknown enum constant " + name + " for " + className);
            }
            selected.add(constant);
        }
        return List.copyOf(selected);
    }

    static String textKey(Class<? extends Enum<?>> enumClass, Enum<?> constant, String pattern) {
        if (pattern == null || pattern.isBlank()) {
            return enumClass.getPackageName() + "/" + enumClass.getSimpleName() + "." + constant.name();
        }
        return pattern
                .replace("{name}", constant.name())
                .replace("{lower}", constant.name().toLowerCase(Locale.ROOT));
    }
}
