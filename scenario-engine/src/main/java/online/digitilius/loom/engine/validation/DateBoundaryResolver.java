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

import java.time.Clock;
import java.time.LocalDate;

public final class DateBoundaryResolver {

    private final Clock clock;

    public DateBoundaryResolver(Clock clock) {
        this.clock = clock;
    }

    public LocalDate resolve(String token) {
        if (!DateBoundarySyntax.isValid(token)) {
            throw new IllegalArgumentException("Invalid date boundary token: " + token);
        }
        LocalDate today = LocalDate.now(clock);
        if ("today".equals(token)) {
            return today;
        }
        char sign = token.charAt(0);
        char unit = token.charAt(token.length() - 1);
        int amount = Integer.parseInt(token.substring(1, token.length() - 1));
        return switch (unit) {
            case 'd' -> sign == '+' ? today.plusDays(amount) : today.minusDays(amount);
            case 'm' -> sign == '+' ? today.plusMonths(amount) : today.minusMonths(amount);
            case 'y' -> sign == '+' ? today.plusYears(amount) : today.minusYears(amount);
            default -> throw new IllegalArgumentException("Invalid date boundary token: " + token);
        };
    }
}
