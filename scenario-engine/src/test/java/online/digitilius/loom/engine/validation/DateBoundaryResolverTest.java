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

class DateBoundaryResolverTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-07-12T10:00:00Z"), ZoneId.of("UTC"));

    @Test
    void resolvesTodayAndRelativeBoundaries() {
        DateBoundaryResolver resolver = new DateBoundaryResolver(CLOCK);

        assertEquals(LocalDate.of(2026, 7, 12), resolver.resolve("today"));
        assertEquals(LocalDate.of(2026, 8, 11), resolver.resolve("+30d"));
        assertEquals(LocalDate.of(2008, 7, 12), resolver.resolve("-18y"));
        assertEquals(LocalDate.of(2026, 8, 12), resolver.resolve("+1m"));
    }
}
