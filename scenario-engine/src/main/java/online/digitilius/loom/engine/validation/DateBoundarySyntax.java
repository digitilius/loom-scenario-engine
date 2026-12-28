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

import java.util.regex.Pattern;

public final class DateBoundarySyntax {

    private static final Pattern RELATIVE = Pattern.compile("^[+-][1-9]\\d*[dmy]$");

    private DateBoundarySyntax() {
    }

    public static boolean isValid(String token) {
        if (token == null || token.isBlank()) {
            return false;
        }
        if ("today".equals(token)) {
            return true;
        }
        return RELATIVE.matcher(token).matches();
    }
}
