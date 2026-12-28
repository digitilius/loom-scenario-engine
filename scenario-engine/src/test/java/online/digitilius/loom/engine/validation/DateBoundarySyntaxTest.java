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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DateBoundarySyntaxTest {

    @Test
    void acceptsTodayAndRelativeTokens() {
        assertTrue(DateBoundarySyntax.isValid("today"));
        assertTrue(DateBoundarySyntax.isValid("+7d"));
        assertTrue(DateBoundarySyntax.isValid("-30d"));
        assertTrue(DateBoundarySyntax.isValid("+1m"));
        assertTrue(DateBoundarySyntax.isValid("-18y"));
        assertTrue(DateBoundarySyntax.isValid("+5y"));
    }

    @Test
    void rejectsInvalidTokens() {
        assertFalse(DateBoundarySyntax.isValid(null));
        assertFalse(DateBoundarySyntax.isValid(""));
        assertFalse(DateBoundarySyntax.isValid("2026-07-12"));
        assertFalse(DateBoundarySyntax.isValid("+0d"));
        assertFalse(DateBoundarySyntax.isValid("7d"));
        assertFalse(DateBoundarySyntax.isValid("+7w"));
    }
}
