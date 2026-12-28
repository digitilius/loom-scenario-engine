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

import online.digitilius.loom.engine.model.ChoicePaginationDefinition;
import online.digitilius.loom.engine.model.ScenarioInputDefinition;
import online.digitilius.loom.engine.model.dsl.TextArg;
import online.digitilius.loom.engine.model.text.TextStyle;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LabelFormatLoaderTest {

    @Test
    void emptyStateFormatRoundTripsBesideAnArgumentFormat() {
        ScenarioInputDefinition input = load("""
                emptyState:
                  textKey: projects.empty
                  format: bold
                  args:
                    - ref: n
                      format: number
                """).steps().get("select").input();

        assertEquals(List.of(TextStyle.BOLD), input.emptyStateFormat());
        TextArg.RefArg arg = assertInstanceOf(TextArg.RefArg.class, input.emptyState().args().get(0));
        assertEquals("n", arg.path());
        assertEquals("number", arg.format());
    }

    @Test
    void emptyStateFormatListRoundTrips() {
        ScenarioInputDefinition input = load("""
                emptyState:
                  textKey: projects.empty
                  format: [bold, italic]
                """).steps().get("select").input();

        assertEquals(List.of(TextStyle.BOLD, TextStyle.ITALIC), input.emptyStateFormat());
    }

    @Test
    void scalarEmptyStateHasNoStyle() {
        ScenarioInputDefinition input = load("emptyState: projects.empty").steps().get("select").input();

        assertEquals("projects.empty", input.emptyState().textKey());
        assertEquals(List.of(), input.emptyStateFormat());
    }

    @Test
    void badEmptyStateFormatNamesFormat() {
        assertFormatRejected("format: bald", "emptyState.format");
        assertFormatRejected("format: []", "emptyState.format");
        assertFormatRejected("format: [bold, code]", "emptyState.format");
    }

    @Test
    void paginationFormatsRoundTripAndDefaultToEmpty() {
        ChoicePaginationDefinition pagination = load("""
                pagination:
                  page: projects.page
                  first:
                    textKey: nav.first
                    format: bold
                  prev:
                    textKey: nav.prev
                    format: [italic, underline]
                  next: nav.next
                  last:
                    textKey: nav.last
                    format: spoiler
                  inactiveLabel:
                    textKey: nav.unavailable
                    format: strikethrough
                """).steps().get("select").input().pagination();

        assertEquals(List.of(TextStyle.BOLD), pagination.firstFormat());
        assertEquals(List.of(TextStyle.ITALIC, TextStyle.UNDERLINE), pagination.prevFormat());
        assertEquals(List.of(), pagination.nextFormat());
        assertEquals(List.of(TextStyle.SPOILER), pagination.lastFormat());
        assertEquals(List.of(TextStyle.STRIKETHROUGH), pagination.inactiveFormat());
    }

    @Test
    void paginationWithoutFormatLoadsEmptyStyleLists() {
        ChoicePaginationDefinition pagination = load("""
                pagination:
                  page: projects.page
                  first: nav.first
                  prev: nav.prev
                  next: nav.next
                  last: nav.last
                """).steps().get("select").input().pagination();

        assertEquals(List.of(), pagination.firstFormat());
        assertEquals(List.of(), pagination.prevFormat());
        assertEquals(List.of(), pagination.nextFormat());
        assertEquals(List.of(), pagination.lastFormat());
        assertEquals(List.of(), pagination.inactiveFormat());
        assertEquals("nav.no_page", pagination.inactiveLabel().textKey());
    }

    private static void assertFormatRejected(String formatYaml, String path) {
        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () -> load("""
                emptyState:
                  textKey: projects.empty
                  %s
                """.formatted(formatYaml)));
        assertTrue(ex.getMessage().contains(path), ex.getMessage());
        assertTrue(ex.getMessage().contains("format"), ex.getMessage());
    }

    private static online.digitilius.loom.engine.model.ScenarioDefinition load(String inputBody) {
        String indented = inputBody.stripIndent().indent(6);
        return new ScenarioYamlLoader().loadFromString("""
                id: labels
                start: select
                steps:
                  select:
                    body: []
                    input:
                      type: choice
                      target: project.id
                      source: projects
                %s""".formatted(indented));
    }
}
