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

import java.util.List;
import java.util.Optional;

/**
 * Synthetic Yes/No options for {@link ScenarioInputType#BOOLEAN}.
 * Option {@code value} tokens are internal identifiers only; the engine converts them to
 * {@link Boolean} before writing scenario context.
 */
public final class BooleanInputOptions {

    public static final String TRUE_VALUE = "true";
    public static final String FALSE_VALUE = "false";
    public static final String YES_LABEL_KEY = "nav.yes";
    public static final String NO_LABEL_KEY = "nav.no";

    public static final List<ChoiceOption> OPTIONS = List.of(
            new ChoiceOption(TRUE_VALUE, YES_LABEL_KEY),
            new ChoiceOption(FALSE_VALUE, NO_LABEL_KEY)
    );

    private BooleanInputOptions() {
    }

    /**
     * Converts a selection token to {@link Boolean}. An unrecognised token yields an empty
     * {@link Optional} rather than a {@code null} {@link Boolean}, which would unbox into a
     * {@link NullPointerException} at the call site. Only the two exact tokens are accepted;
     * {@link Boolean#valueOf(String)} is never used.
     *
     * @param value selection token, may be {@code null}
     * @return the converted value, or an empty {@link Optional} for any non-exact match
     */
    public static Optional<Boolean> parse(String value) {
        if (TRUE_VALUE.equals(value)) {
            return Optional.of(Boolean.TRUE);
        }
        if (FALSE_VALUE.equals(value)) {
            return Optional.of(Boolean.FALSE);
        }
        return Optional.empty();
    }

    /**
     * Converts a selection token to {@link Boolean}, returning {@code null} for any non-exact
     * match. Prefer {@link #parse(String)}: this form is kept because the method is part of the
     * stable surface, and a caller that unboxes the result directly gets a
     * {@link NullPointerException} on an unrecognised token.
     *
     * @param value selection token, may be {@code null}
     * @return the converted value, or {@code null} for any non-exact match
     * @deprecated use {@link #parse(String)}, which reports an unrecognised token as an empty
     *         {@link Optional} instead of a {@code null} that unboxes into a
     *         {@link NullPointerException}
     */
    @Deprecated(forRemoval = true)
    public static Boolean toBoolean(String value) {
        return parse(value).orElse(null);
    }
}
