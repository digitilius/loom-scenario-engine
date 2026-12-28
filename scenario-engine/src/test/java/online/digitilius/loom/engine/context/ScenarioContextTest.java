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

package online.digitilius.loom.engine.context;

import online.digitilius.loom.engine.engine.ContextHelper;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ScenarioContextTest {

    @Test
    void getPrefersLocalValueOverGlobal() {
        ScenarioContext context = ContextHelper.createContext(
                Map.of("invite.name", "Old"),
                Map.of("invite.name", "John"));

        assertEquals("John", context.get("invite.name"));
        assertEquals("John", context.getString("invite.name"));
    }

    @Test
    void getReturnsBlankLocalWithoutFallingBackToGlobal() {
        ScenarioContext context = ContextHelper.createContext(
                Map.of("onboarding.locale", "ENGLISH"),
                Map.of("onboarding.locale", ""));

        assertEquals("", context.get("onboarding.locale"));
        assertEquals("", context.getString("onboarding.locale"));
    }

    @Test
    void getReturnsNullWhenKeyMissingInBothLayers() {
        ScenarioContext context = ContextHelper.createContext(Map.of(), Map.of());

        assertNull(context.get("missing.key"));
        assertNull(context.getString("missing.key"));
    }

    @Test
    void effectiveValuesSkipsBlankLocalOverrides() {
        Map<String, Object> merged = ContextHelper.effectiveValues(
                Map.of(
                        "onboarding.telegramId", "95869302",
                        "onboarding.locale", "ENGLISH",
                        "onboarding.timezone", "Europe/Moscow"
                ),
                new HashMap<>(Map.of(
                        "onboarding.spaceName", "Rabbits",
                        "onboarding.actorName", "Peter",
                        "onboarding.locale", "",
                        "onboarding.timezone", ""
                )));

        assertEquals("95869302", merged.get("onboarding.telegramId"));
        assertEquals("Rabbits", merged.get("onboarding.spaceName"));
        assertEquals("Peter", merged.get("onboarding.actorName"));
        assertEquals("", merged.get("onboarding.locale"));
        assertEquals("", merged.get("onboarding.timezone"));
    }
}
