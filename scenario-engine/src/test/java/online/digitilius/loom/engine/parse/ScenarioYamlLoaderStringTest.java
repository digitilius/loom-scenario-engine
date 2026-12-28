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

package online.digitilius.loom.engine.parse;

import online.digitilius.loom.engine.model.ScenarioDefinition;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScenarioYamlLoaderStringTest {

    @Test
    void loadFromStringParsesScenario() {
        ScenarioDefinition definition = new ScenarioYamlLoader().loadFromString("""
                id: challenge-x
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - text: "Q"
                """);

        assertEquals("challenge-x", definition.id());
        assertEquals("main", definition.startStepId());
        assertTrue(definition.steps().containsKey("main"));
    }

    @Test
    void loadFromStringRejectsBlank() {
        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> new ScenarioYamlLoader().loadFromString("  \n"));
        assertTrue(ex.getMessage().contains("must not be blank"));
    }
}
