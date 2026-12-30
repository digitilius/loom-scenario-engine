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

package online.digitilius.loom.engine.docs;

import online.digitilius.loom.engine.parse.ScenarioDocuments;
import online.digitilius.loom.engine.parse.ValidationReport;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Representative YAML copied from {@code docs/scenario-dsl.md} must validate as DSL 2.2.
 */
class ScenarioDslReferenceYamlSnippetsTest {

    @Test
    void operandVisibleWhenExampleIsValid() {
        ValidationReport report = ScenarioDocuments.validateYaml("""
                id: example
                start: welcome
                steps:
                  welcome:
                    body:
                      - row:
                          visibleWhen:
                            filled: user.name
                          items:
                            - field:
                                source: user.name
                """);
        assertTrue(report.ok(), report::toJson);
    }

    @Test
    void detailsAsExampleIsValid() {
        ValidationReport report = ScenarioDocuments.validateYaml("""
                id: example
                start: pick
                steps:
                  pick:
                    body: []
                    input:
                      type: choice
                      target: project.id
                      source:
                        options:
                          - value: a
                            text: A
                      details:
                        scenario: child
                        as: selected.project.id
                """);
        assertTrue(report.ok(), report::toJson);
    }
}