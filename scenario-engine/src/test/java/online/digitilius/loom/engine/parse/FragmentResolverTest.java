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

import online.digitilius.loom.engine.fragment.FragmentRegistry;
import online.digitilius.loom.engine.model.fragment.ScenarioFragment;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers {@link FragmentResolver} on the raw node level: which call-site forms it accepts, what the
 * expanded rows look like, and that a registered fragment is never mutated by an expansion.
 */
class FragmentResolverTest {

    @Test
    void expandsBodyRowsAndSubstitutesArguments() {
        FragmentResolver resolver = resolverWith(fragment(
                "task.summary",
                Set.of("title"),
                rows("""
                        - row:
                            - message: ${title}
                        """),
                List.of()));

        List<Map<String, Object>> expanded = resolver.expand(
                node("""
                        name: task.summary
                        arguments:
                          title: task.label.summary
                        """),
                FragmentResolver.Section.BODY,
                "body[0].fragment");

        assertEquals(
                rows("""
                        - row:
                            - message: task.label.summary
                        """),
                expanded);
    }

    @Test
    void expandsActionRowsFromTheActionsSection() {
        FragmentResolver resolver = resolverWith(fragment(
                "nav.cancel",
                Set.of(),
                rows("""
                        - row:
                            - message: body-only
                        """),
                rows("""
                        - row:
                            - button:
                                textKey: nav.cancel
                                action:
                                  type: cancel
                        """)));

        List<Map<String, Object>> expanded = resolver.expand(
                node("name: nav.cancel\n"), FragmentResolver.Section.ACTIONS, "actions[0].fragment");

        assertEquals(1, expanded.size());
        assertTrue(expanded.get(0).toString().contains("nav.cancel"));
    }

    @Test
    void stringifiesNumericAndBooleanArguments() {
        FragmentResolver resolver = resolverWith(fragment(
                "ui.separator",
                Set.of("repeat", "visible"),
                rows("""
                        - row:
                            id: sep
                            visible: ${visible}
                            items:
                              - separator:
                                  repeat: ${repeat}
                        """),
                List.of()));

        List<Map<String, Object>> expanded = resolver.expand(
                node("""
                        name: ui.separator
                        arguments:
                          repeat: 16
                          visible: true
                        """),
                FragmentResolver.Section.BODY,
                "body[0].fragment");

        Map<?, ?> row = (Map<?, ?>) expanded.get(0).get("row");
        assertEquals("true", row.get("visible"));
        Map<?, ?> separator = (Map<?, ?>) ((List<?>) row.get("items")).get(0);
        assertEquals(Map.of("repeat", "16"), separator.get("separator"));
    }

    @Test
    void appliesCallSiteIdAndVisibleToAListShapedRow() {
        FragmentResolver resolver = resolverWith(fragment(
                "task.summary",
                Set.of(),
                rows("""
                        - row:
                            - message: task.label.summary
                        """),
                List.of()));

        List<Map<String, Object>> expanded = resolver.expand(
                node("""
                        name: task.summary
                        id: summary-row
                        visible: false
                        """),
                FragmentResolver.Section.BODY,
                "body[0].fragment");

        Map<?, ?> row = (Map<?, ?>) expanded.get(0).get("row");
        assertEquals("summary-row", row.get("id"));
        assertEquals(false, row.get("visible"));
        assertEquals(1, ((List<?>) row.get("items")).size());
    }

    @Test
    void rejectsCallSiteIdWhenTheFragmentRowAlreadyHasOne() {
        FragmentResolver resolver = resolverWith(fragment(
                "task.summary",
                Set.of(),
                rows("""
                        - row:
                            id: fragment-row
                            items:
                              - message: task.label.summary
                        """),
                List.of()));

        assertMessage(
                "body[0].fragment.id conflicts with fragment row id",
                () -> resolver.expand(
                        node("""
                                name: task.summary
                                id: summary-row
                                """),
                        FragmentResolver.Section.BODY,
                        "body[0].fragment"));
    }

    @Test
    void rejectsCallSiteVisibleWhenTheFragmentRowAlreadyHasOne() {
        FragmentResolver resolver = resolverWith(fragment(
                "task.summary",
                Set.of(),
                rows("""
                        - row:
                            visible: true
                            items:
                              - message: task.label.summary
                        """),
                List.of()));

        assertMessage(
                "body[0].fragment.visible conflicts with fragment row visible",
                () -> resolver.expand(
                        node("""
                                name: task.summary
                                visible: false
                                """),
                        FragmentResolver.Section.BODY,
                        "body[0].fragment"));
    }

    @Test
    void rejectsUnknownFragmentName() {
        FragmentResolver resolver = new FragmentResolver(new FragmentRegistry());

        assertMessage(
                "Unknown fragment: missing",
                () -> resolver.expand(
                        node("name: missing\n"), FragmentResolver.Section.BODY, "body[0].fragment"));
    }

    @Test
    void rejectsCallSiteWithoutName() {
        FragmentResolver resolver = new FragmentResolver(new FragmentRegistry());

        assertMessage(
                "body[0].fragment.name is required",
                () -> resolver.expand(
                        node("arguments: {}\n"), FragmentResolver.Section.BODY, "body[0].fragment"));
    }

    @Test
    void rejectsBlankName() {
        FragmentResolver resolver = new FragmentResolver(new FragmentRegistry());

        assertMessage(
                "body[0].fragment.name must be a non-blank string",
                () -> resolver.expand(
                        node("name: \"  \"\n"), FragmentResolver.Section.BODY, "body[0].fragment"));
    }

    /**
     * The DSL names a fragment with {@code name}, so the {@code ref} spelling a reader might expect
     * is reported as an unknown field rather than silently ignored.
     */
    @Test
    void rejectsUnknownCallSiteField() {
        FragmentResolver resolver = new FragmentResolver(new FragmentRegistry());

        assertMessage(
                "body[0].fragment has unknown field: ref",
                () -> resolver.expand(
                        node("ref: task.summary\n"), FragmentResolver.Section.BODY, "body[0].fragment"));
    }

    @Test
    void rejectsExpansionOfAnEmptySection() {
        FragmentResolver resolver = resolverWith(fragment(
                "nav.cancel",
                Set.of(),
                List.of(),
                rows("""
                        - row:
                            - button:
                                textKey: nav.cancel
                                action:
                                  type: cancel
                        """)));

        assertMessage(
                "body[0].fragment references fragment 'nav.cancel' which has no body rows",
                () -> resolver.expand(
                        node("name: nav.cancel\n"), FragmentResolver.Section.BODY, "body[0].fragment"));
    }

    @Test
    void rejectsArgumentsThatDoNotMatchTheDeclaredParams() {
        FragmentResolver resolver = resolverWith(summaryFragment());

        assertMessage(
                "body[0].fragment arguments mismatch for fragment 'task.summary': declared=[title], provided=[]",
                () -> resolver.expand(
                        node("name: task.summary\n"), FragmentResolver.Section.BODY, "body[0].fragment"));
    }

    @Test
    void rejectsNonMappingArguments() {
        FragmentResolver resolver = resolverWith(summaryFragment());

        assertMessage(
                "body[0].fragment.arguments must be a mapping",
                () -> resolver.expand(
                        node("""
                                name: task.summary
                                arguments:
                                  - title
                                """),
                        FragmentResolver.Section.BODY,
                        "body[0].fragment"));
    }

    @Test
    void rejectsNullArgumentValue() {
        FragmentResolver resolver = resolverWith(summaryFragment());

        assertMessage(
                "body[0].fragment.arguments.title must not be null",
                () -> resolver.expand(
                        node("""
                                name: task.summary
                                arguments:
                                  title:
                                """),
                        FragmentResolver.Section.BODY,
                        "body[0].fragment"));
    }

    @Test
    void rejectsNonScalarArgumentValue() {
        FragmentResolver resolver = resolverWith(summaryFragment());

        assertMessage(
                "body[0].fragment.arguments.title must be a scalar",
                () -> resolver.expand(
                        node("""
                                name: task.summary
                                arguments:
                                  title:
                                    - a
                                """),
                        FragmentResolver.Section.BODY,
                        "body[0].fragment"));
    }

    @Test
    void rejectsNonStringCallSiteId() {
        FragmentResolver resolver = new FragmentResolver(new FragmentRegistry());

        assertMessage(
                "body[0].fragment.id must be a non-blank string",
                () -> resolver.expand(
                        node("""
                                name: task.summary
                                id: 7
                                """),
                        FragmentResolver.Section.BODY,
                        "body[0].fragment"));
    }

    @Test
    void rejectsNonBooleanCallSiteVisible() {
        FragmentResolver resolver = new FragmentResolver(new FragmentRegistry());

        assertMessage(
                "body[0].fragment.visible must be a boolean",
                () -> resolver.expand(
                        node("""
                                name: task.summary
                                visible: "false"
                                """),
                        FragmentResolver.Section.BODY,
                        "body[0].fragment"));
    }

    @Test
    void rejectsAnUnresolvedPlaceholderLeftByTheFragmentBody() {
        FragmentResolver resolver = resolverWith(fragment(
                "task.summary",
                Set.of(),
                rows("""
                        - row:
                            - message: ${title}
                        """),
                List.of()));

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () -> resolver.expand(
                node("name: task.summary\n"), FragmentResolver.Section.BODY, "body[0].fragment"));
        assertTrue(ex.getMessage().contains("Unresolved fragment placeholder"), ex.getMessage());
    }

    /**
     * Every expansion works on a deep copy, so the same fragment can be expanded twice with
     * different arguments.
     */
    @Test
    void leavesTheRegisteredFragmentUntouched() {
        ScenarioFragment declared = fragment(
                "task.summary",
                Set.of("title"),
                rows("""
                        - row:
                            - message: ${title}
                        """),
                List.of());
        FragmentResolver resolver = resolverWith(declared);

        List<Map<String, Object>> first = resolver.expand(
                node("""
                        name: task.summary
                        arguments:
                          title: first
                        """),
                FragmentResolver.Section.BODY,
                "body[0].fragment");
        List<Map<String, Object>> second = resolver.expand(
                node("""
                        name: task.summary
                        arguments:
                          title: second
                        """),
                FragmentResolver.Section.BODY,
                "body[1].fragment");

        assertEquals(rows("""
                - row:
                    - message: first
                """), first);
        assertEquals(rows("""
                - row:
                    - message: second
                """), second);
        assertEquals(rows("""
                - row:
                    - message: ${title}
                """), declared.bodyRowsRaw());
    }

    @Test
    void refusesAnExpandedRowThatIsNotARow() {
        FragmentResolver resolver = resolverWith(fragment(
                "broken",
                Set.of(),
                rows("""
                        - row: plain-scalar
                        """),
                List.of()));

        assertMessage(
                "body[0].fragment expanded row.row must be a list or a mapping",
                () -> resolver.expand(
                        node("""
                                name: broken
                                id: x
                                """),
                        FragmentResolver.Section.BODY,
                        "body[0].fragment"));
    }

    private static ScenarioFragment summaryFragment() {
        return fragment(
                "task.summary",
                Set.of("title"),
                rows("""
                        - row:
                            - message: ${title}
                        """),
                List.of());
    }

    private static FragmentResolver resolverWith(ScenarioFragment fragment) {
        FragmentRegistry registry = new FragmentRegistry();
        registry.register(fragment);
        registry.freeze();
        return new FragmentResolver(registry);
    }

    private static ScenarioFragment fragment(
            String name,
            Set<String> declaredParams,
            List<Map<String, Object>> bodyRows,
            List<Map<String, Object>> actionsRows) {
        return new ScenarioFragment(name, declaredParams, bodyRows, actionsRows);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> rows(String yaml) {
        return (List<Map<String, Object>>) ScenarioYamlFactory.newYaml().load(yaml);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> node(String yaml) {
        return new LinkedHashMap<>((Map<String, Object>) ScenarioYamlFactory.newYaml().load(yaml));
    }

    private static void assertMessage(String expectedMessage, Runnable expansion) {
        ScenarioParseException ex = assertThrows(ScenarioParseException.class, expansion::run);
        assertEquals(expectedMessage, ex.getMessage());
    }
}
