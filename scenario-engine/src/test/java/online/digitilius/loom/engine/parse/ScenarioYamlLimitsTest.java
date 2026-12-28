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

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers the loader limits pinned in {@code ScenarioYamlFactory}: the code point limit, the alias
 * fan-out limit, and the nesting depth limit. A rejection by snakeyaml surfaces as "is not valid
 * YAML", so every case is paired with an input just under the limit whose failure comes from the DSL
 * instead, which keeps the tests honest about where the document was stopped.
 *
 * <p>All inputs are generated here: a multi-megabyte fixture file has no business in the repository.
 */
class ScenarioYamlLimitsTest {

    private static final int CODE_POINT_LIMIT = 2 * 1024 * 1024;
    private static final int MAX_ALIASES_FOR_COLLECTIONS = 50;
    private static final int NESTING_DEPTH_LIMIT = 50;

    @Test
    void rejectsDocumentOverTheCodePointLimit() {
        String yaml = scenarioWithPadding(CODE_POINT_LIMIT + 1024);

        assertYamlRejection(yaml, "exceeds the limit");
    }

    @Test
    void acceptsDocumentUnderTheCodePointLimit() {
        String yaml = scenarioWithPadding(64 * 1024);

        assertTrue(load(yaml).steps().containsKey("main"));
    }

    @Test
    void rejectsMoreAliasesToCollectionsThanAllowed() {
        String yaml = scenarioWithAliases(MAX_ALIASES_FOR_COLLECTIONS + 10);

        assertYamlRejection(yaml, "aliases for non-scalar nodes exceeds");
    }

    @Test
    void readsAliasFanOutUnderTheLimitAsAnOrdinaryDocument() {
        String yaml = scenarioWithAliases(MAX_ALIASES_FOR_COLLECTIONS - 10);

        assertDslRejection(yaml, "root has unknown field: anchor");
    }

    @Test
    void rejectsNestingDeeperThanAllowed() {
        String yaml = scenarioWithNesting(NESTING_DEPTH_LIMIT + 10);

        assertYamlRejection(yaml, "Nesting Depth exceeded");
    }

    @Test
    void readsNestingUnderTheLimitAsAnOrdinaryDocument() {
        String yaml = scenarioWithNesting(NESTING_DEPTH_LIMIT - 10);

        assertDslRejection(yaml, "root has unknown field: deep");
    }

    private static String scenarioWithPadding(int paddingLength) {
        return """
                id: padded
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - text: "%s"
                """.formatted("x".repeat(paddingLength));
    }

    private static String scenarioWithAliases(int aliasCount) {
        StringBuilder yaml = new StringBuilder("id: aliases\nstart: main\nanchor: &anchor [1, 2]\ndeep:\n");
        for (int i = 0; i < aliasCount; i++) {
            yaml.append("  - *anchor\n");
        }
        return yaml.toString();
    }

    private static String scenarioWithNesting(int depth) {
        return "id: nested\nstart: main\ndeep: " + "[".repeat(depth) + "1" + "]".repeat(depth) + "\n";
    }

    /**
     * Asserts that snakeyaml stopped the document, which the loader reports as invalid YAML and
     * attributes to the named source.
     */
    private static void assertYamlRejection(String yaml, String expectedCause) {
        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () -> load(yaml));
        assertTrue(ex.getMessage().startsWith("limits.yaml is not valid YAML: "), ex.getMessage());
        assertTrue(ex.getMessage().contains(expectedCause), ex.getMessage());
    }

    /**
     * Asserts that the document was parsed as YAML and only then refused by the DSL, proving the
     * limit above it did not fire.
     */
    private static void assertDslRejection(String yaml, String expectedMessagePart) {
        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () -> load(yaml));
        assertTrue(ex.getMessage().contains(expectedMessagePart), ex.getMessage());
    }

    private static ScenarioDefinition load(String yaml) {
        return new ScenarioYamlLoader().load(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)), "limits.yaml");
    }
}
