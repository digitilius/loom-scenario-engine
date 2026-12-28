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

import java.util.List;
import java.util.Objects;

public record ResolvableText(String text, String textKey, List<TextArg> args) {

    public ResolvableText {
        boolean hasText = text != null;
        boolean hasTextKey = textKey != null;
        if (hasText == hasTextKey) {
            throw new IllegalArgumentException("ResolvableText requires exactly one of text or textKey");
        }
        if (hasTextKey && textKey.isBlank()) {
            throw new IllegalArgumentException("textKey must not be blank");
        }
        args = List.copyOf(Objects.requireNonNull(args, "args"));
    }

    public static ResolvableText literal(String text) {
        return new ResolvableText(text, null, List.of());
    }

    public static ResolvableText key(String textKey) {
        return new ResolvableText(null, textKey, List.of());
    }

    public static ResolvableText literal(String text, List<TextArg> args) {
        return new ResolvableText(text, null, args);
    }

    public static ResolvableText key(String textKey, List<TextArg> args) {
        return new ResolvableText(null, textKey, args);
    }
}
