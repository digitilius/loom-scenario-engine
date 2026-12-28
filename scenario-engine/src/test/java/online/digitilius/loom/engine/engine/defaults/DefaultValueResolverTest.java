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

package online.digitilius.loom.engine.engine.defaults;

import online.digitilius.loom.engine.model.ExpressionDefaultValue;
import online.digitilius.loom.engine.model.LiteralDefaultValue;
import online.digitilius.loom.engine.validation.DateBoundaryResolver;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class DefaultValueResolverTest {

    private final Clock clock = Clock.fixed(Instant.parse("2026-07-12T10:00:00Z"), ZoneOffset.UTC);
    private final DefaultValueResolver resolver = new DefaultValueResolver(new DateBoundaryResolver(clock));

    @Test
    void literalReturnedUnchanged() {
        assertEquals(10, resolver.resolve(new LiteralDefaultValue(10)));
        assertEquals(Boolean.TRUE, resolver.resolve(new LiteralDefaultValue(Boolean.TRUE)));
        assertEquals(LocalDate.of(2026, 7, 15), resolver.resolve(new LiteralDefaultValue(LocalDate.of(2026, 7, 15))));
    }

    @Test
    void todayResolvesViaDateBoundaryResolver() {
        assertEquals(LocalDate.of(2026, 7, 12), resolver.resolve(new ExpressionDefaultValue("today")));
    }

    @Test
    void relativeDateResolvesViaDateBoundaryResolver() {
        assertEquals(LocalDate.of(2026, 7, 19), resolver.resolve(new ExpressionDefaultValue("+7d")));
    }

    @Test
    void nullDefaultReturnsNull() {
        assertNull(resolver.resolve(null));
    }
}
