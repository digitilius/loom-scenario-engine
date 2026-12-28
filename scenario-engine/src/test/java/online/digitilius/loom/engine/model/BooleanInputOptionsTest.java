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

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * An unrecognised selection token is a normal outcome, so it is reported as an empty
 * {@link Optional} instead of a {@code null} {@link Boolean} that unboxes into an NPE.
 */
class BooleanInputOptionsTest {

    @Test
    void parseAcceptsOnlyTheTwoExactTokens() {
        assertEquals(Optional.of(Boolean.TRUE), BooleanInputOptions.parse(BooleanInputOptions.TRUE_VALUE));
        assertEquals(Optional.of(Boolean.FALSE), BooleanInputOptions.parse(BooleanInputOptions.FALSE_VALUE));
    }

    @Test
    void parseRejectsEverythingElseWithoutNull() {
        assertTrue(BooleanInputOptions.parse(null).isEmpty());
        assertTrue(BooleanInputOptions.parse("").isEmpty());
        assertTrue(BooleanInputOptions.parse("TRUE").isEmpty());
        assertTrue(BooleanInputOptions.parse("yes").isEmpty());
        assertTrue(BooleanInputOptions.parse("1").isEmpty());
    }

    // Pins the deprecated null contract for as long as the method is still published.
    @SuppressWarnings({"deprecation", "removal"})
    @Test
    void toBooleanKeepsItsNullContractForExistingCallers() {
        assertEquals(Boolean.TRUE, BooleanInputOptions.toBoolean(BooleanInputOptions.TRUE_VALUE));
        assertEquals(Boolean.FALSE, BooleanInputOptions.toBoolean(BooleanInputOptions.FALSE_VALUE));
        assertNull(BooleanInputOptions.toBoolean("maybe"));
        assertNull(BooleanInputOptions.toBoolean(null));
    }
}
