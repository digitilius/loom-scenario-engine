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

import online.digitilius.loom.engine.model.ChoiceSourceSpec;
import online.digitilius.loom.engine.model.ExpressionDefaultValue;
import online.digitilius.loom.engine.model.LiteralDefaultValue;
import online.digitilius.loom.engine.model.PollKind;
import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.model.ScenarioInputType;
import online.digitilius.loom.engine.model.text.TextStyle;
import online.digitilius.loom.engine.model.dsl.MarkdownSource;
import online.digitilius.loom.engine.model.dsl.ScenarioButtonItem;
import online.digitilius.loom.engine.model.dsl.ScenarioItem;
import online.digitilius.loom.engine.model.dsl.VisibleWhen;
import online.digitilius.loom.engine.model.dsl.ScenarioMarkdownItem;
import online.digitilius.loom.engine.model.dsl.ScenarioPollItem;
import online.digitilius.loom.engine.model.dsl.ScenarioPreItem;
import online.digitilius.loom.engine.model.dsl.ScenarioQuizItem;
import online.digitilius.loom.engine.model.dsl.ScenarioQuoteItem;
import online.digitilius.loom.engine.fragment.FragmentRegistry;
import online.digitilius.loom.engine.validation.InputValidationRules;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScenarioYamlLoaderTest {

    private static final String FIXTURE_ROOT = "/loader-fixtures/";

    @Test
    void loadsMultiStepScenarioFromClasspath() {
        ScenarioDefinition definition = loadFixture("scenario-loader-home.yaml");

        assertEquals("home", definition.id());
        assertEquals("main", definition.startStepId());
        assertFalse(definition.resumable());
        assertTrue(definition.steps().containsKey("members"));
        assertTrue(definition.steps().containsKey("settings"));
    }

    @Test
    void loadsResumableScenarioWithFragmentsFromClasspath() {
        ScenarioDefinition definition = loadFixture("scenario-loader-create-task.yaml", loadFixtureFragments());

        assertEquals("create-task", definition.id());
        assertEquals("assignee", definition.startStepId());
        assertTrue(definition.resumable());
        assertEquals("due-date", definition.steps().get("points").next());
        assertEquals("summary", definition.steps().get("due-date").next());
    }

    @Test
    void rejectsMissingStartStep(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad.yaml");
        Files.writeString(file, """
                id: bad
                start: missing
                steps:
                  main:
                    body:
                      - row:
                          - text: "x"
                """);

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
        assertTrue(ex.getMessage().contains("start step not found"));
    }

    @Test
    void loadsSeparatorItem(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("separator.yaml");
        Files.writeString(file, """
                id: home
                start: landing
                steps:
                  landing:
                    body:
                      - row:
                          - separator:
                              symbol: "+"
                              repeat: 30
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var step = definition.steps().get("landing");
        assertTrue(step.body().get(0).items().get(0) instanceof online.digitilius.loom.engine.model.dsl.ScenarioSeparatorItem);
    }

    @Test
    void loadsSeparatorWithZeroRepeat(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("separator-zero.yaml");
        Files.writeString(file, """
                id: home
                start: landing
                steps:
                  landing:
                    body:
                      - row:
                          - separator:
                              symbol: "—"
                              repeat: 0
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var separator = (online.digitilius.loom.engine.model.dsl.ScenarioSeparatorItem) definition.steps()
                .get("landing").body().get(0).items().get(0);
        assertEquals(0, separator.repeat());
    }

    @Test
    void rejectsSeparatorWithNegativeRepeat(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("separator-negative.yaml");
        Files.writeString(file, """
                id: home
                start: landing
                steps:
                  landing:
                    body:
                      - row:
                          - separator:
                              repeat: -1
                """);

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
        assertTrue(ex.getMessage().contains("non-negative integer"));
    }

    @Test
    void rejectsSeparatorWithQuotedRepeat(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("separator-quoted.yaml");
        Files.writeString(file, """
                id: home
                start: landing
                steps:
                  landing:
                    body:
                      - row:
                          - separator:
                              repeat: "30"
                """);

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
        assertTrue(ex.getMessage().contains("separator.repeat must be a non-negative integer"), ex.getMessage());
    }

    @Test
    void loadsSeparatorFragmentWithZeroRepeatFromClasspath() {
        ScenarioDefinition definition = loadFixture("scenario-loader-create-task.yaml", loadFixtureFragments());

        var separator = (online.digitilius.loom.engine.model.dsl.ScenarioSeparatorItem) definition.steps()
                .get("summary").body().get(0).items().get(0);
        assertEquals(0, separator.repeat());
    }

    @Test
    void rejectsButtonWithoutCommand(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - text: "x"
                    actions:
                      - row:
                          - button:
                              text: "Go"
                """);

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void loadsMessageLabelKeyAndTextKey(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("i18n.yaml");
        Files.writeString(file, """
                id: onboarding
                start: menu
                steps:
                  menu:
                    body:
                      - row:
                          - message: welcome.unregistered.start
                      - row:
                          - field:
                              source: home.greeting
                              labelKey: scenario.home.welcome
                    actions:
                      - row:
                          - button:
                              textKey: nav.back
                              action:
                                type: exit
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var step = definition.steps().get("menu");
        assertTrue(step.body().get(0).items().get(0) instanceof online.digitilius.loom.engine.model.dsl.ScenarioMessageItem);
        var message = (online.digitilius.loom.engine.model.dsl.ScenarioMessageItem) step.body().get(0).items().get(0);
        assertEquals("welcome.unregistered.start", message.text().textKey());
        assertEquals(List.of(), message.format());
        assertTrue(message.text().args().isEmpty());
        var field = (online.digitilius.loom.engine.model.dsl.ScenarioFieldItem) step.body().get(1).items().get(0);
        assertEquals("scenario.home.welcome", field.labelKey());
        assertEquals(online.digitilius.loom.engine.model.dsl.FieldValueStyle.PLAIN, field.valueStyle());
        var button = (online.digitilius.loom.engine.model.dsl.ScenarioButtonItem) step.actions().get(0).items().get(0);
        assertEquals("nav.back", button.textKey());
    }

    @Test
    void loadsMessageFormatScalarAndList(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("message-format.yaml");
        Files.writeString(file, """
                id: titles
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - message:
                              textKey: scenario.create_task.title
                              format: bold
                      - row:
                          - message:
                              textKey: nav.select_section
                              format: [bold, italic]
                      - row:
                          - text:
                              text: "Literal title"
                              format: italic
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var body = definition.steps().get("main").body();
        var title = (online.digitilius.loom.engine.model.dsl.ScenarioMessageItem) body.get(0).items().get(0);
        assertEquals(List.of(TextStyle.BOLD), title.format());
        var promptLike = (online.digitilius.loom.engine.model.dsl.ScenarioMessageItem) body.get(1).items().get(0);
        assertEquals(List.of(TextStyle.BOLD, TextStyle.ITALIC), promptLike.format());
        var text = (online.digitilius.loom.engine.model.dsl.ScenarioTextItem) body.get(2).items().get(0);
        assertEquals(List.of(TextStyle.ITALIC), text.format());
    }

    @Test
    void rejectsMessageFormatCodeWithBold(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad-message-format.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - message:
                              textKey: scenario.create_task.title
                              format: [code, bold]
                """);

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> new ScenarioYamlLoader().load(file));
        assertTrue(ex.getMessage().contains("code cannot be combined"));
    }

    @Test
    void loadsFieldValueStyle(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("value-style.yaml");
        Files.writeString(file, """
                id: card
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - field:
                              source: task.description
                              labelKey: scenario.label.details
                              valueStyle: quote
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var field = (online.digitilius.loom.engine.model.dsl.ScenarioFieldItem)
                definition.steps().get("main").body().get(0).items().get(0);
        assertEquals(online.digitilius.loom.engine.model.dsl.FieldValueStyle.QUOTE, field.valueStyle());
    }

    @Test
    void omittedFieldValueStyleDefaultsToPlain(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("value-style-default.yaml");
        Files.writeString(file, """
                id: card
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - field:
                              source: task.title
                              label: "Title"
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var field = (online.digitilius.loom.engine.model.dsl.ScenarioFieldItem)
                definition.steps().get("main").body().get(0).items().get(0);
        assertEquals(online.digitilius.loom.engine.model.dsl.FieldValueStyle.PLAIN, field.valueStyle());
    }

    @Test
    void loadsExplicitPlainBoldAndCodeValueStyles(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("value-styles.yaml");
        Files.writeString(file, """
                id: card
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - field:
                              source: task.title
                              valueStyle: plain
                      - row:
                          - field:
                              source: task.points
                              valueStyle: bold
                      - row:
                          - field:
                              source: task.number
                              valueStyle: code
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var body = definition.steps().get("main").body();
        assertEquals(
                online.digitilius.loom.engine.model.dsl.FieldValueStyle.PLAIN,
                ((online.digitilius.loom.engine.model.dsl.ScenarioFieldItem) body.get(0).items().get(0)).valueStyle());
        assertEquals(
                online.digitilius.loom.engine.model.dsl.FieldValueStyle.BOLD,
                ((online.digitilius.loom.engine.model.dsl.ScenarioFieldItem) body.get(1).items().get(0)).valueStyle());
        assertEquals(
                online.digitilius.loom.engine.model.dsl.FieldValueStyle.CODE,
                ((online.digitilius.loom.engine.model.dsl.ScenarioFieldItem) body.get(2).items().get(0)).valueStyle());
    }

    @Test
    void rejectsUnknownFieldValueStyle(@TempDir Path tempDir) throws IOException {
        for (String style : List.of("italic", "PLAIN")) {
            Path file = tempDir.resolve("bad-value-style-" + style + ".yaml");
            Files.writeString(file, """
                    id: card
                    start: main
                    steps:
                      main:
                        body:
                          - row:
                              - field:
                                  source: task.title
                                  valueStyle: %s
                    """.formatted(style));

            ScenarioParseException ex = assertThrows(
                    ScenarioParseException.class,
                    () -> new ScenarioYamlLoader().load(file));
            assertTrue(
                    ex.getMessage().contains("must be plain, bold, code, or quote"),
                    ex.getMessage());
        }
    }

    @Test
    void loadsTypedArgsOnMessageButtonAndField(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("args.yaml");
        Files.writeString(file, """
                id: args
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - message:
                              textKey: greet.hello
                              args:
                                - ref: actor.name
                                - literal: "actor.name"
                                - literal: 30
                                - literal: true
                      - row:
                          - field:
                              source: task.title
                              label: "Title {0}"
                              args:
                                - ref: task.points
                    actions:
                      - row:
                          - button:
                              text: "Medium ({0})"
                              args:
                                - ref: points.medium
                              action:
                                type: invoke
                                name: select
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var step = definition.steps().get("main");
        var message = (online.digitilius.loom.engine.model.dsl.ScenarioMessageItem) step.body().get(0).items().get(0);
        assertEquals("greet.hello", message.text().textKey());
        assertEquals(4, message.text().args().size());
        assertEquals(new online.digitilius.loom.engine.model.dsl.TextArg.RefArg("actor.name"), message.text().args().get(0));
        assertEquals(new online.digitilius.loom.engine.model.dsl.TextArg.LiteralArg("actor.name"), message.text().args().get(1));
        assertEquals(new online.digitilius.loom.engine.model.dsl.TextArg.LiteralArg(30), message.text().args().get(2));
        assertEquals(new online.digitilius.loom.engine.model.dsl.TextArg.LiteralArg(true), message.text().args().get(3));

        var field = (online.digitilius.loom.engine.model.dsl.ScenarioFieldItem) step.body().get(1).items().get(0);
        assertEquals("Title {0}", field.label());
        assertEquals(1, field.labelText().args().size());

        var button = (online.digitilius.loom.engine.model.dsl.ScenarioButtonItem) step.actions().get(0).items().get(0);
        assertEquals("Medium ({0})", button.literalText());
        assertEquals(1, button.text().args().size());
    }

    @Test
    void rejectsBareScalarArgs(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad-args.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - message:
                              text: "Hello {0}"
                              args:
                                - actor.name
                """);

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
        assertTrue(ex.getMessage().contains("ref or literal"));
    }

    @Test
    void rejectsArgWithBothRefAndLiteral(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad-both.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - message:
                              text: "Hello {0}"
                              args:
                                - ref: actor.name
                                  literal: "x"
                """);

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void loadsRefArgWithFormat(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("arg-format.yaml");
        Files.writeString(file, """
                id: ok
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - message:
                              textKey: task.points.label
                              args:
                                - ref: task.points
                                  format: number
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var message = (online.digitilius.loom.engine.model.dsl.ScenarioMessageItem)
                definition.steps().get("main").body().get(0).items().get(0);
        assertEquals(
                new online.digitilius.loom.engine.model.dsl.TextArg.RefArg("task.points", "number"),
                message.text().args().get(0));
    }

    @Test
    void rejectsLiteralArgWithFormat(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad-literal-format.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - message:
                              text: "Hello {0}"
                              args:
                                - literal: "value"
                                  format: number
                """);

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void rejectsUnknownArgFormat(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad-format.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - message:
                              text: "Hello {0}"
                              args:
                                - ref: task.points
                                  format: money
                """);

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
        assertTrue(ex.getMessage().contains("format"));
    }

    @Test
    void rejectsUnknownArgKey(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad-arg-key.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - message:
                              text: "Hello {0}"
                              args:
                                - ref: task.points
                                  style: bold
                """);

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void loadsStepNext(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("step-next.yaml");
        Files.writeString(file, """
                id: step-next
                start: first
                steps:
                  first:
                    next: second
                    body:
                      - row:
                          - text: "First"
                    input:
                      type: text
                      target: form.name
                  second:
                    body:
                      - row:
                          - text: "Second"
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var step = definition.steps().get("first");
        assertEquals("second", step.next());
    }

    @Test
    void loadsChoicePagination(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("choice-pagination.yaml");
        Files.writeString(file, """
                id: paged
                start: main
                steps:
                  main:
                    next: done
                    body: []
                    input:
                      type: choice
                      target: item.id
                      source: items
                      pagination:
                        page: items.page
                        pageSizeKey: list.pageSize
                        first: nav.first_page
                        prev: nav.prev_page
                        next: nav.next_page
                        last: nav.last_page
                  done:
                    body: []
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var input = definition.steps().get("main").input();
        assertEquals("items.page", input.pagination().pageKey());
        assertEquals("list.pageSize", input.pagination().pageSizeKey());
        assertEquals("nav.first_page", input.pagination().first().textKey());
        assertEquals("nav.prev_page", input.pagination().prev().textKey());
        assertEquals("nav.next_page", input.pagination().next().textKey());
        assertEquals("nav.last_page", input.pagination().last().textKey());
        assertEquals("nav.no_page", input.pagination().inactiveLabel().textKey());
    }

    @Test
    void rejectsPaginationOnNonChoiceInput(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad-pagination.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                steps:
                  main:
                    next: done
                    body: []
                    input:
                      type: text
                      target: form.name
                      pagination:
                        page: form.page
                        first: nav.first_page
                        prev: nav.prev_page
                        next: nav.next_page
                        last: nav.last_page
                  done:
                    body: []
                """);

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void rejectsInputNext(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad-input-next.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                steps:
                  main:
                    next: done
                    body:
                      - row:
                          - text: "Main"
                    input:
                      type: text
                      target: form.name
                      next: done
                  done:
                    body:
                      - row:
                          - text: "Done"
                """);

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void loadsChoiceInput(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("choice.yaml");
        Files.writeString(file, """
                id: test-choice
                start: select
                steps:
                  select:
                    next: done
                    body:
                      - row:
                          - text: "Pick"
                    input:
                      type: choice
                      target: test.value
                      source: colors
                  done:
                    body:
                      - row:
                          - text: "Done"
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var input = definition.steps().get("select").input();
        assertEquals(ScenarioInputType.CHOICE, input.type());
        assertEquals("test.value", input.target());
        assertEquals(new ChoiceSourceSpec.ProviderId("colors"), input.source());
    }

    @Test
    void loadsEnumChoiceSource(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("enum-choice.yaml");
        Files.writeString(file, """
                id: test-enum-choice
                start: select
                steps:
                  select:
                    body:
                      - row:
                          - text: "Pick"
                    input:
                      type: choice
                      target: test.value
                      source:
                        enum: java.time.DayOfWeek
                        values: [MONDAY, FRIDAY]
                        textKeyPattern: day.{lower}
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var source = definition.steps().get("select").input().source();
        var enumSource = assertInstanceOf(ChoiceSourceSpec.EnumSource.class, source);
        assertEquals("java.time.DayOfWeek", enumSource.className());
        assertEquals(List.of("MONDAY", "FRIDAY"), enumSource.values());
        assertEquals("day.{lower}", enumSource.textKeyPattern());
    }

    @Test
    void loadsStaticOptionsChoiceSource(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("static-choice.yaml");
        Files.writeString(file, """
                id: test-static-choice
                start: select
                steps:
                  select:
                    body:
                      - row:
                          - text: "Pick"
                    input:
                      type: choice
                      target: invite.role
                      source:
                        options:
                          - value: CHILD
                            textKey: role.child
                          - value: ADULT
                            textKey: role.adult
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var source = definition.steps().get("select").input().source();
        var options = assertInstanceOf(ChoiceSourceSpec.StaticOptions.class, source);
        assertEquals(2, options.options().size());
        assertEquals("CHILD", options.options().get(0).value());
        assertEquals("role.child", options.options().get(0).textKey());
        assertEquals("ADULT", options.options().get(1).value());
        assertEquals("role.adult", options.options().get(1).textKey());
    }

    @Test
    void rejectsChoiceSourceWithBothEnumAndOptions(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad-choice.yaml");
        Files.writeString(file, """
                id: test-bad-choice
                start: select
                steps:
                  select:
                    body:
                      - row:
                          - text: "Pick"
                    input:
                      type: choice
                      target: test.value
                      source:
                        enum: java.time.DayOfWeek
                        options:
                          - value: X
                            textKey: x
                """);

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
        assertTrue(ex.getMessage().contains("must not contain both enum and options"));
    }

    @Test
    void loadsChoiceEmptyState(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("choice-empty.yaml");
        Files.writeString(file, """
                id: test-choice-empty
                start: select
                steps:
                  select:
                    next: done
                    body:
                      - row:
                          - text: "Pick"
                    input:
                      type: choice
                      target: test.value
                      source: colors
                      emptyState: invite.empty.list
                  done:
                    body:
                      - row:
                          - text: "Done"
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var input = definition.steps().get("select").input();
        assertEquals("invite.empty.list", input.emptyState().textKey());
    }

    @Test
    void loadsChoiceEmptyStateMap(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("choice-empty-map.yaml");
        Files.writeString(file, """
                id: test-choice-empty-map
                start: select
                steps:
                  select:
                    next: done
                    body: []
                    input:
                      type: choice
                      target: test.value
                      source: colors
                      emptyState:
                        textKey: scenario.wishTemplates.empty
                  done:
                    body: []
""");

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var input = definition.steps().get("select").input();
        assertEquals("scenario.wishTemplates.empty", input.emptyState().textKey());
    }

    @Test
    void loadsInputPromptScalar(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("input-prompt-scalar.yaml");
        Files.writeString(file, """
                id: input-prompt
                start: main
                steps:
                  main:
                    next: done
                    body: []
                    input:
                      type: text
                      target: task.title
                      prompt: scenario.create_task.enter_title
                  done:
                    body: []
""");

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var input = definition.steps().get("main").input();
        assertEquals("scenario.create_task.enter_title", input.prompt().textKey());
        assertEquals(List.of(), input.promptFormat());
    }

    @Test
    void loadsInputPromptFormatScalar(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("input-prompt-format-scalar.yaml");
        Files.writeString(file, """
                id: input-prompt
                start: main
                steps:
                  main:
                    next: done
                    body: []
                    input:
                      type: text
                      target: task.title
                      prompt:
                        message: scenario.create_task.enter_title
                        format: italic
                  done:
                    body: []
""");

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var input = definition.steps().get("main").input();
        assertEquals("scenario.create_task.enter_title", input.prompt().textKey());
        assertEquals(List.of(TextStyle.ITALIC), input.promptFormat());
    }

    @Test
    void loadsInputPromptFormatList(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("input-prompt-format-list.yaml");
        Files.writeString(file, """
                id: input-prompt
                start: main
                steps:
                  main:
                    next: done
                    body: []
                    input:
                      type: text
                      target: task.title
                      prompt:
                        message: scenario.create_task.enter_title
                        format: [bold, italic]
                  done:
                    body: []
""");

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var input = definition.steps().get("main").input();
        assertEquals(List.of(TextStyle.BOLD, TextStyle.ITALIC), input.promptFormat());
    }

    @Test
    void rejectsInputPromptFormatCodeWithBold(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad-prompt-format-code.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                steps:
                  main:
                    body: []
                    input:
                      type: text
                      target: task.title
                      prompt:
                        message: scenario.create_task.enter_title
                        format: [code, bold]
""");

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void rejectsInputPromptFormatGarbage(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad-prompt-format-garbage.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                steps:
                  main:
                    body: []
                    input:
                      type: text
                      target: task.title
                      prompt:
                        message: scenario.create_task.enter_title
                        format: bald
""");

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void rejectsInputPromptFormatCommaString(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad-prompt-format-comma.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                steps:
                  main:
                    body: []
                    input:
                      type: text
                      target: task.title
                      prompt:
                        message: scenario.create_task.enter_title
                        format: "bold, italic"
""");

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void rejectsInputPromptFormatEmptyList(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad-prompt-format-empty.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                steps:
                  main:
                    body: []
                    input:
                      type: text
                      target: task.title
                      prompt:
                        message: scenario.create_task.enter_title
                        format: []
""");

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void loadsInputPromptMessage(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("input-prompt-message.yaml");
        Files.writeString(file, """
                id: input-prompt
                start: main
                steps:
                  main:
                    next: done
                    body: []
                    input:
                      type: text
                      target: task.title
                      prompt:
                        message: scenario.create_task.enter_title
                  done:
                    body: []
""");

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var input = definition.steps().get("main").input();
        assertEquals("scenario.create_task.enter_title", input.prompt().textKey());
    }

    @Test
    void loadsInputPromptTextKey(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("input-prompt-text-key.yaml");
        Files.writeString(file, """
                id: input-prompt
                start: main
                steps:
                  main:
                    next: done
                    body: []
                    input:
                      type: text
                      target: task.title
                      prompt:
                        textKey: scenario.create_task.enter_title
                  done:
                    body: []
""");

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var input = definition.steps().get("main").input();
        assertEquals("scenario.create_task.enter_title", input.prompt().textKey());
    }

    @Test
    void loadsInputPromptText(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("input-prompt-text.yaml");
        Files.writeString(file, """
                id: input-prompt
                start: main
                steps:
                  main:
                    next: done
                    body: []
                    input:
                      type: text
                      target: task.title
                      prompt:
                        text: "Enter title"
                  done:
                    body: []
""");

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var input = definition.steps().get("main").input();
        assertEquals("Enter title", input.prompt().text());
    }

    @Test
    void rejectsPromptOnNone(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad-prompt-none.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                steps:
                  main:
                    body: []
                    input:
                      type: none
                      prompt: scenario.create_task.enter_title
                """);

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void rejectsPromptWithConflictingKeys(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad-prompt-keys.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                steps:
                  main:
                    next: done
                    body: []
                    input:
                      type: text
                      target: task.title
                      prompt:
                        message: scenario.create_task.enter_title
                        textKey: scenario.create_task.enter_title
                  done:
                    body: []
""");

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void rejectsEmptyStateOnBoolean(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad-boolean-empty.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                steps:
                  main:
                    next: done
                    body:
                      - row:
                          - text: "x"
                    input:
                      type: boolean
                      target: task.flag
                      emptyState: invite.empty.list
                  done:
                    body: []
""");

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void loadsBooleanInput(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("boolean.yaml");
        Files.writeString(file, """
                id: test-boolean
                start: ask
                steps:
                  ask:
                    next: done
                    body:
                      - row:
                          - text: "Requires approval?"
                    input:
                      type: boolean
                      target: task.requiresApproval
                  done:
                    body:
                      - row:
                          - text: "Done"
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var input = definition.steps().get("ask").input();
        assertEquals(ScenarioInputType.BOOLEAN, input.type());
        assertEquals("task.requiresApproval", input.target());
        assertEquals("done", definition.steps().get("ask").next());
    }

    @Test
    void rejectsBooleanWithoutTarget(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad-boolean.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                steps:
                  main:
                    next: done
                    body:
                      - row:
                          - text: "x"
                    input:
                      type: boolean
                  done:
                    body: []
""");

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void rejectsBooleanWithSource(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad-boolean-source.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                steps:
                  main:
                    next: done
                    body:
                      - row:
                          - text: "x"
                    input:
                      type: boolean
                      target: task.flag
                      source: colors
                  done:
                    body: []
""");

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void rejectsBooleanWithValidation(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad-boolean-validation.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                steps:
                  main:
                    next: done
                    body:
                      - row:
                          - text: "x"
                    input:
                      type: boolean
                      target: task.flag
                      validation:
                        minLength: 1
                  done:
                    body: []
""");

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void loadsBooleanWithDefault(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("boolean-default.yaml");
        Files.writeString(file, """
                id: ok
                start: main
                steps:
                  main:
                    next: done
                    body:
                      - row:
                          - text: "x"
                    input:
                      type: boolean
                      target: task.flag
                      default: true
                  done:
                    body: []
""");

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var input = definition.steps().get("main").input();
        assertInstanceOf(LiteralDefaultValue.class, input.defaultValue());
        assertEquals(Boolean.TRUE, ((LiteralDefaultValue) input.defaultValue()).value());
    }

    @Test
    void loadsLiteralNumberDefault(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("number-default.yaml");
        Files.writeString(file, """
                id: ok
                start: main
                steps:
                  main:
                    next: done
                    body:
                      - row:
                          - text: "x"
                    input:
                      type: number
                      target: task.points
                      default: 10
                  done:
                    body: []
""");

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var input = definition.steps().get("main").input();
        assertInstanceOf(LiteralDefaultValue.class, input.defaultValue());
        assertEquals(10, ((LiteralDefaultValue) input.defaultValue()).value());
    }

    @Test
    void loadsDateExpressionDefault(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("date-expr-default.yaml");
        Files.writeString(file, """
                id: ok
                start: main
                steps:
                  main:
                    next: done
                    body:
                      - row:
                          - text: "x"
                    input:
                      type: date
                      target: task.dueDate
                      default: today
                  done:
                    body: []
""");

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var input = definition.steps().get("main").input();
        assertInstanceOf(ExpressionDefaultValue.class, input.defaultValue());
        assertEquals("today", ((ExpressionDefaultValue) input.defaultValue()).expression());
    }

    @Test
    void loadsDateIsoLiteralDefaultAsLocalDate(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("date-iso-default.yaml");
        Files.writeString(file, """
                id: ok
                start: main
                steps:
                  main:
                    next: done
                    body:
                      - row:
                          - text: "x"
                    input:
                      type: date
                      target: task.dueDate
                      default: "2026-07-15"
                  done:
                    body: []
""");

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var input = definition.steps().get("main").input();
        assertInstanceOf(LiteralDefaultValue.class, input.defaultValue());
        assertEquals(LocalDate.of(2026, 7, 15), ((LiteralDefaultValue) input.defaultValue()).value());
    }

    @Test
    void rejectsInvalidDateDefault(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad-date-default.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                steps:
                  main:
                    next: done
                    body:
                      - row:
                          - text: "x"
                    input:
                      type: date
                      target: task.dueDate
                      default: not-a-date
                  done:
                    body: []
""");

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void inputWithoutDefaultHasNullDefaultValue(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("no-default.yaml");
        Files.writeString(file, """
                id: ok
                start: main
                steps:
                  main:
                    next: done
                    body:
                      - row:
                          - text: "x"
                    input:
                      type: text
                      target: task.title
                  done:
                    body: []
""");

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        assertNull(definition.steps().get("main").input().defaultValue());
    }

    @Test
    void rejectsChoiceWithoutSource(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad-choice.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                steps:
                  main:
                    next: done
                    body:
                      - row:
                          - text: "x"
                    input:
                      type: choice
                      target: test.value
                  done:
                    body: []
""");

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void loadsDateTimeInputTypes(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("typed.yaml");
        Files.writeString(file, """
                id: typed
                start: main
                steps:
                  main:
                    next: done
                    body:
                      - row:
                          - text: "x"
                    input:
                      type: date_time
                      target: task.startsAt
                  done:
                    body: []
""");

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        assertEquals(ScenarioInputType.DATE_TIME, definition.steps().get("main").input().type());
    }

    @Test
    void loadsDateTimeInputTypeDatetimeAlias(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("typed.yaml");
        Files.writeString(file, """
                id: typed
                start: main
                steps:
                  main:
                    body: []
                    input:
                      type: datetime
                      target: task.createdAt
""");

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        assertEquals(ScenarioInputType.DATE_TIME, definition.steps().get("main").input().type());
    }

    @Test
    void loadsDateAndTimeInputTypes(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("typed.yaml");
        Files.writeString(file, """
                id: typed
                start: date
                steps:
                  date:
                    next: done
                    body:
                      - row:
                          - text: "d"
                    input:
                      type: date
                      target: task.dueDate
                  time:
                    next: done
                    body:
                      - row:
                          - text: "t"
                    input:
                      type: time
                      target: task.time
                  done:
                    body: []
""");

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        assertEquals(ScenarioInputType.DATE, definition.steps().get("date").input().type());
        assertEquals(ScenarioInputType.TIME, definition.steps().get("time").input().type());
    }

    @Test
    void loadsNestedInputValidation(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("validated.yaml");
        Files.writeString(file, """
                id: validated
                start: points
                steps:
                  points:
                    next: done
                    body:
                      - row:
                          - text: "x"
                    input:
                      type: number
                      target: task.points
                      validation:
                        min: 0
                        max: 100
                  due:
                    next: done
                    body:
                      - row:
                          - text: "d"
                    input:
                      type: date
                      target: task.dueDate
                      validation:
                        minDate: today
                        maxDate: +30d
                  done:
                    body: []
""");

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        InputValidationRules.Number numberRules =
                (InputValidationRules.Number) definition.steps().get("points").input().validation();
        assertEquals(0L, numberRules.min());
        assertEquals(100L, numberRules.max());

        InputValidationRules.Date dateRules =
                (InputValidationRules.Date) definition.steps().get("due").input().validation();
        assertEquals("today", dateRules.minDate());
        assertEquals("+30d", dateRules.maxDate());
    }

    @Test
    void rejectsValidationOnUnsupportedInputType(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                steps:
                  main:
                    next: done
                    body:
                      - row:
                          - text: "x"
                    input:
                      type: time
                      target: task.time
                      validation:
                        min: 0
                  done:
                    body: []
""");

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void rejectsUnknownValidationKey(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                steps:
                  main:
                    next: done
                    body:
                      - row:
                          - text: "x"
                    input:
                      type: text
                      target: task.title
                      validation:
                        min: 0
                  done:
                    body: []
""");

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void rejectsMinGreaterThanMax(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                steps:
                  main:
                    next: done
                    body:
                      - row:
                          - text: "x"
                    input:
                      type: number
                      target: task.points
                      validation:
                        min: 10
                        max: 5
                  done:
                    body: []
""");

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void rejectsInvalidDateBoundarySyntax(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                steps:
                  main:
                    next: done
                    body:
                      - row:
                          - text: "x"
                    input:
                      type: date
                      target: task.dueDate
                      validation:
                        maxDate: 2026-07-12
                  done:
                    body: []
""");

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void explainsUnquotedDateBoundary(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                steps:
                  main:
                    next: done
                    body:
                      - row:
                          - text: "x"
                    input:
                      type: date
                      target: task.dueDate
                      validation:
                        maxDate: 2026-07-12
                  done:
                    body: []
""");

        ScenarioParseException ex =
                assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
        assertTrue(
                ex.getMessage().contains("validation.maxDate must be a quoted date boundary expression"),
                ex.getMessage());
        assertTrue(ex.getMessage().contains("\"today\""), ex.getMessage());
        assertTrue(ex.getMessage().contains("YAML timestamp"), ex.getMessage());
    }

    @Test
    void loadsLegacyListFormRow(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("legacy-row.yaml");
        Files.writeString(file, """
                id: legacy
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - text: "Hello"
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var row = definition.steps().get("main").body().get(0);
        assertEquals(null, row.id());
        assertTrue(row.visible());
        assertEquals(1, row.items().size());
    }

    @Test
    void loadsMappingFormRowWithIdAndVisible(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("mapping-row.yaml");
        Files.writeString(file, """
                id: mapping
                start: main
                steps:
                  main:
                    body:
                      - row:
                          id: details
                          visible: false
                          items:
                            - text: "Details"
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var row = definition.steps().get("main").body().get(0);
        assertEquals("details", row.id());
        assertFalse(row.visible());
        assertEquals(1, row.items().size());
    }

    @Test
    void mappingFormIdWithoutVisibleDefaultsToTrue(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("id-only.yaml");
        Files.writeString(file, """
                id: id-only
                start: main
                steps:
                  main:
                    body:
                      - row:
                          id: details
                          items:
                            - text: "Details"
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var row = definition.steps().get("main").body().get(0);
        assertEquals("details", row.id());
        assertTrue(row.visible());
    }

    @Test
    void loadsButtonWithIdAndVisible(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("button-id.yaml");
        Files.writeString(file, """
                id: button-id
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - text: "Menu"
                    actions:
                      - row:
                          items:
                            - button:
                                id: bonus
                                visible: false
                                textKey: nav.bonus
                                action:
                                  type: invoke
                                  name: bonus
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var button = (online.digitilius.loom.engine.model.dsl.ScenarioButtonItem)
                definition.steps().get("main").actions().get(0).items().get(0);
        assertEquals("bonus", button.id());
        assertFalse(button.visible());
    }

    @Test
    @SuppressWarnings("deprecation")
    void loadsChoiceDetailsShorthand(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("details-shorthand.yaml");
        Files.writeString(file, """
                id: members
                start: list
                steps:
                  list:
                    body: []
                    input:
                      type: choice
                      target: actor.id
                      source: family-members
                      details: actor-details
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var input = definition.steps().get("list").input();
        assertEquals("actor-details", input.details().scenarioId());
        assertNull(input.details().globalTarget());
    }

    @Test
    @SuppressWarnings("deprecation")
    void loadsChoiceDetailsExtended(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("details-extended.yaml");
        Files.writeString(file, """
                id: home
                start: attention
                steps:
                  attention:
                    body: []
                    input:
                      type: choice
                      target: attention.entityId
                      source: attention-items
                      details:
                        scenario: task-details
                        globalTarget: task.id
                """);

        ScenarioDefinition[] definition = new ScenarioDefinition[1];
        List<String> warnings = captureDetailsWarnings(() -> {
            try {
                definition[0] = new ScenarioYamlLoader().load(file);
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        });
        var input = definition[0].steps().get("attention").input();
        assertEquals("task-details", input.details().scenarioId());
        assertEquals("task.id", input.details().globalTarget());
        assertEquals("task.id", input.details().as());
        assertFalse(input.details().headerInherit());
        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).contains("deprecated key globalTarget"), warnings.get(0));
    }

    @Test
    void loadsChoiceDetailsAs(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("details-as.yaml");
        Files.writeString(file, """
                id: home
                start: attention
                steps:
                  attention:
                    body: []
                    input:
                      type: choice
                      target: attention.entityId
                      source: attention-items
                      details:
                        scenario: task-details
                        as: task.id
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var input = definition.steps().get("attention").input();
        assertEquals("task-details", input.details().scenarioId());
        assertEquals("task.id", input.details().as());
    }

    @Test
    void loadsChoiceDetailsInKeys(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("details-in.yaml");
        Files.writeString(file, """
                id: home
                start: list
                steps:
                  list:
                    body: []
                    input:
                      type: choice
                      target: entity.id
                      source: entities
                      details:
                        scenario: child
                        in: [task.id, family.id]
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        assertEquals(List.of("task.id", "family.id"), definition.steps().get("list").input().details().in());
    }

    @Test
    void loadsStepCallInKeys(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("call-in.yaml");
        Files.writeString(file, """
                id: parent
                start: entry
                steps:
                  entry:
                    call:
                      type: scenario
                      id: child
                      in: [order.id]
                    body: []
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        assertEquals(List.of("order.id"), definition.steps().get("entry").call().in());
    }

    @Test
    void rejectsChoiceDetailsAsAndGlobalTarget(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("details-both.yaml");
        Files.writeString(file, """
                id: home
                start: attention
                steps:
                  attention:
                    body: []
                    input:
                      type: choice
                      target: attention.entityId
                      source: attention-items
                      details:
                        scenario: task-details
                        as: task.id
                        globalTarget: task.id
                """);

        ScenarioParseException ex =
                org.junit.jupiter.api.Assertions.assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
        assertTrue(ex.getMessage().contains("must not contain both as and globalTarget"), ex.getMessage());
    }

    @Test
    void rejectsBlankChoiceDetailsAs(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("details-blank-as.yaml");
        Files.writeString(file, """
                id: home
                start: attention
                steps:
                  attention:
                    body: []
                    input:
                      type: choice
                      target: attention.entityId
                      source: attention-items
                      details:
                        scenario: task-details
                        as: "   "
                """);

        ScenarioParseException ex =
                org.junit.jupiter.api.Assertions.assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
        assertTrue(ex.getMessage().contains(".as"), ex.getMessage());
    }

    @Test
    void loadsChoiceDetailsWithHeaderInherit(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("details-header-inherit.yaml");
        Files.writeString(file, """
                id: home
                start: members
                steps:
                  members:
                    body: []
                    input:
                      type: choice
                      target: actor.id
                      source: family-members
                      details:
                        scenario: actor-details
                        header:
                          inherit: true
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var input = definition.steps().get("members").input();
        assertEquals("actor-details", input.details().scenarioId());
        assertTrue(input.details().headerInherit());
    }

    @Test
    void rejectsDetailsOnNonChoiceInput(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("details-text.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                steps:
                  main:
                    body: []
                    input:
                      type: text
                      target: task.title
                      details: task-details
                """);

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void rejectsStepNextWithChoiceDetails(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("details-next.yaml");
        Files.writeString(file, """
                id: bad
                start: list
                steps:
                  list:
                    next: open-details
                    body: []
                    input:
                      type: choice
                      target: actor.id
                      source: family-members
                      details: actor-details
                  open-details:
                    body: []
                """);

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void rejectsStringVisibleOnRow(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad-visible.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                steps:
                  main:
                    body:
                      - row:
                          id: details
                          visible: "false"
                          items:
                            - text: "x"
                """);

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void rejectsMappingRowWithoutItems(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("no-items.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                steps:
                  main:
                    body:
                      - row:
                          id: details
                          visible: false
                """);

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void rejectsDuplicateRowIdsInSameStep(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("dup-ids.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                steps:
                  main:
                    body:
                      - row:
                          id: details
                          items:
                            - text: "a"
                    actions:
                      - row:
                          id: details
                          items:
                            - button:
                                text: "Go"
                                action:
                                  type: goto
                                  step: main
                """);

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void loadsScenarioHeader(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("header.yaml");
        Files.writeString(file, """
                id: with-header
                start: main
                header:
                  - row:
                      - message: scenario.create_task.title
                  - row:
                      - field:
                          source: task.title
                          labelKey: scenario.label.title
                          hideWhenEmpty: true
                steps:
                  main:
                    body:
                      - row:
                          - text: "Step content"
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        assertEquals(2, definition.header().size());
        assertEquals("scenario.create_task.title", definition.header().get(0).items().get(0) instanceof online.digitilius.loom.engine.model.dsl.ScenarioMessageItem message
                ? message.text().textKey()
                : null);
        var field = (online.digitilius.loom.engine.model.dsl.ScenarioFieldItem) definition.header().get(1).items().get(0);
        assertEquals("task.title", field.source());
        assertTrue(field.hideWhenEmpty());
    }

    @Test
    void loadsFieldHideWhenEmpty(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("hide-when-empty.yaml");
        Files.writeString(file, """
                id: hide-empty
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - field:
                              source: task.title
                              labelKey: scenario.label.title
                              hideWhenEmpty: false
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var field = (online.digitilius.loom.engine.model.dsl.ScenarioFieldItem) definition.steps().get("main").body().get(0).items().get(0);
        assertFalse(field.hideWhenEmpty());
    }

    @Test
    void rejectsFieldBooleanTrueScalar(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("field-boolean-true.yaml");
        Files.writeString(file, """
                id: field-boolean
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - field:
                              source: family.allowAdultTasks
                              boolean: true
                """);

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void loadsFieldBooleanExplicit(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("field-boolean-explicit.yaml");
        Files.writeString(file, """
                id: field-boolean
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - field:
                              source: profile.owner
                              labelKey: scenario.label.owner
                              boolean:
                                yes: actor.details.owner.yes
                                no: actor.details.owner.no
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var field = (online.digitilius.loom.engine.model.dsl.ScenarioFieldItem) definition.steps().get("main").body().get(0).items().get(0);
        assertEquals("actor.details.owner.yes", field.booleanFormat().yesKey());
        assertEquals("actor.details.owner.no", field.booleanFormat().noKey());
    }

    @Test
    void rejectsFieldBooleanFalse(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("field-boolean-false.yaml");
        Files.writeString(file, """
                id: field-boolean
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - field:
                              source: family.allowAdultTasks
                              boolean: false
                """);

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void rejectsFieldBooleanMissingYes(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("field-boolean-missing-yes.yaml");
        Files.writeString(file, """
                id: field-boolean
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - field:
                              source: family.allowAdultTasks
                              boolean:
                                no: nav.no
                """);

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void rejectsButtonInHeader(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad-header-button.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                header:
                  - row:
                      - button:
                          text: "Go"
                          action:
                            type: goto
                            step: main
                steps:
                  main:
                    body:
                      - row:
                          - text: "x"
                """);

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void rejectsDuplicateHeaderRowId(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad-header-id.yaml");
        Files.writeString(file, """
                id: bad
                start: main
                header:
                  - row:
                      id: top
                      items:
                        - text: "a"
                  - row:
                      id: top
                      items:
                        - text: "b"
                steps:
                  main:
                    body:
                      - row:
                          - text: "x"
                """);

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void loadsStepCallWithHeaderInherit(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("step-call.yaml");
        Files.writeString(file, """
                id: parent
                start: main
                steps:
                  main:
                    body: []
                    call:
                      type: scenario
                      id: child
                      header:
                        inherit: true
                  child-step:
                    body:
                      - row:
                          - text: "unused"
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var call = definition.steps().get("main").call();
        assertEquals("child", call.childScenarioId());
        assertTrue(call.headerInherit());
    }

    @Test
    void rejectsStepCallUnknownField(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad-call.yaml");
        Files.writeString(file, """
                id: parent
                start: main
                steps:
                  main:
                    body: []
                    call:
                      type: scenario
                      id: child
                      extra: true
                """);

        assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
    }

    @Test
    void loadsScenarioActionHeaderInherit(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("action-header.yaml");
        Files.writeString(file, """
                id: test
                start: main
                steps:
                  main:
                    body: []
                    actions:
                      - row:
                          - button:
                              text: "Go"
                              action:
                                type: scenario
                                id: child
                                header:
                                  inherit: true
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var button = (online.digitilius.loom.engine.model.dsl.ScenarioButtonItem) definition.steps()
                .get("main").actions().get(0).items().get(0);
        assertTrue(((online.digitilius.loom.engine.model.action.CallScenarioAction) button.action()).headerInherit());
        assertFalse(((online.digitilius.loom.engine.model.action.CallScenarioAction) button.action()).count());
    }

    @Test
    void loadsScenarioActionCount(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("action-count.yaml");
        Files.writeString(file, """
                id: test
                start: main
                steps:
                  main:
                    body: []
                    actions:
                      - row:
                          - button:
                              text: "Customers"
                              action:
                                type: scenario
                                id: customer-list
                                count: true
                          - button:
                              text: "Open"
                              action:
                                type: invoke
                                name: open-child-list
                                argument: lines
                                count: true
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var row = definition.steps().get("main").actions().get(0).items();
        var scenario = (online.digitilius.loom.engine.model.action.CallScenarioAction)
                ((online.digitilius.loom.engine.model.dsl.ScenarioButtonItem) row.get(0)).action();
        var invoke = (online.digitilius.loom.engine.model.action.InvokeAction)
                ((online.digitilius.loom.engine.model.dsl.ScenarioButtonItem) row.get(1)).action();
        assertTrue(scenario.count());
        assertTrue(invoke.count());
    }

    @Test
    void rejectsCountOnExitAction(@TempDir Path tempDir) {
        Path file = tempDir.resolve("bad-count.yaml");
        assertThrows(ScenarioParseException.class, () -> {
            Files.writeString(file, """
                    id: test
                    start: main
                    steps:
                      main:
                        body: []
                        actions:
                          - row:
                              - button:
                                  text: "Back"
                                  action:
                                    type: exit
                                    count: true
                    """);
            new ScenarioYamlLoader().load(file);
        });
    }

    @Test
    void loadsStepImageClasspath(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("image.yaml");
        Files.writeString(file, """
                id: home
                start: main
                steps:
                  main:
                    image:
                      classpath: images/home-header.png
                    body:
                      - row:
                          - text: "Hello"
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        assertEquals("images/home-header.png", definition.steps().get("main").image().classpath());
    }

    @Test
    void loadsHeaderImageClasspath(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("header-image.yaml");
        Files.writeString(file, """
                id: wishes
                start: list
                header:
                  - image:
                      classpath: images/wishes-banner.png
                  - row:
                      - text: "Wishes"
                steps:
                  list:
                    body:
                      - row:
                          - text: "List"
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        assertEquals("images/wishes-banner.png", definition.headerImage().classpath());
        assertEquals(1, definition.header().size());
    }

    @Test
    void loadsStepImageOnlyForTheStepThatDeclaresItFromClasspath() {
        ScenarioDefinition definition = loadFixture("scenario-loader-images.yaml");

        assertEquals("images/main-menu-banner.png", definition.steps().get("mainMenu").image().classpath());
        assertNull(definition.steps().get("landing").image());
        assertNull(definition.headerImage());
    }

    @Test
    void rejectsStepImageUnknownField(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad-image.yaml");
        Files.writeString(file, """
                id: home
                start: main
                steps:
                  main:
                    image:
                      classpath: images/home-header.png
                      fileId: abc
                    body:
                      - row:
                          - text: "Hello"
                """);

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
        assertTrue(ex.getMessage().contains("unknown field"));
    }

    @Test
    void rejectsStepImageMissingClasspath(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad-image.yaml");
        Files.writeString(file, """
                id: home
                start: main
                steps:
                  main:
                    image: {}
                    body:
                      - row:
                          - text: "Hello"
                """);

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
        assertTrue(ex.getMessage().contains("classpath is required"));
    }

    @Test
    void parsesMarkdownLiteralAndRef(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("markdown.yaml");
        Files.writeString(file, """
                id: help
                start: view
                steps:
                  view:
                    body:
                      - row:
                          - markdown: help/en/adult.md
                      - row:
                          - markdown:
                              ref: currentHelpFile
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        List<ScenarioItem> first = definition.steps().get("view").body().get(0).items();
        List<ScenarioItem> second = definition.steps().get("view").body().get(1).items();

        assertEquals(1, first.size());
        assertTrue(first.get(0) instanceof ScenarioMarkdownItem);
        assertEquals(
                new MarkdownSource.Literal("help/en/adult.md"),
                ((ScenarioMarkdownItem) first.get(0)).source());
        assertEquals(
                new MarkdownSource.Ref("currentHelpFile"),
                ((ScenarioMarkdownItem) second.get(0)).source());
    }

    @Test
    void parsesQuoteAndPre(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("quote-pre.yaml");
        Files.writeString(file, """
                id: help
                start: view
                header:
                  - row:
                      - quote: "Header note"
                steps:
                  view:
                    body:
                      - row:
                          - quote:
                              text: "Was: _{0}_"
                              args:
                                - ref: old.value
                      - row:
                          - pre:
                              text: |
                                GET /orders/{0}
                              language: http
                              args:
                                - ref: order.id
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        ScenarioQuoteItem header = (ScenarioQuoteItem) definition.header().get(0).items().get(0);
        ScenarioQuoteItem quote = (ScenarioQuoteItem) definition.steps().get("view").body().get(0).items().get(0);
        ScenarioPreItem pre = (ScenarioPreItem) definition.steps().get("view").body().get(1).items().get(0);

        assertEquals("Header note", header.text().text());
        assertEquals("Was: _{0}_", quote.text().text());
        assertEquals("GET /orders/{0}\n", pre.text().text());
        assertEquals("http", pre.language());
        assertEquals(1, pre.text().args().size());
    }

    @Test
    void rejectsQuoteInActions(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("quote-actions.yaml");
        Files.writeString(file, """
                id: help
                start: view
                steps:
                  view:
                    body:
                      - row:
                          - text: "Help"
                    actions:
                      - row:
                          - quote: "No"
                """);

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
        assertTrue(ex.getMessage().contains("quote items are allowed only in body"));
    }

    @Test
    void rejectsQuoteWithSibling(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("quote-sibling.yaml");
        Files.writeString(file, """
                id: help
                start: view
                steps:
                  view:
                    body:
                      - row:
                          - quote: "Alone"
                          - text: "Nope"
                """);

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
        assertTrue(ex.getMessage().contains("quote, or pre must contain only that item"));
    }

    @Test
    void rejectsMarkdownInActions(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("markdown-actions.yaml");
        Files.writeString(file, """
                id: help
                start: view
                steps:
                  view:
                    body:
                      - row:
                          - text: "Help"
                    actions:
                      - row:
                          - markdown: help/en/adult.md
                """);

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
        assertTrue(
                ex.getMessage().contains("markdown items are allowed only in body"),
                () -> "unexpected message: " + ex.getMessage());
    }

    @Test
    void rejectsMarkdownUnknownField(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("markdown-bad.yaml");
        Files.writeString(file, """
                id: help
                start: view
                steps:
                  view:
                    body:
                      - row:
                          - markdown:
                              ref: currentHelpFile
                              locale: en
                """);

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
        assertTrue(ex.getMessage().contains("unknown field"));
    }

    @Test
    void parsesPollAndQuiz(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("poll-quiz.yaml");
        Files.writeString(file, """
                id: survey
                start: vote
                steps:
                  vote:
                    body:
                      - row:
                          - poll:
                              question: scenario.survey.color
                              options:
                                - Red
                                - Blue
                              isAnonymous: false
                  quiz-step:
                    body:
                      - row:
                          - quiz:
                              question:
                                text: "2+2=?"
                              options:
                                - "3"
                                - "4"
                              correct: 2
                              explanation: scenario.quiz.explanation
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        ScenarioPollItem poll = (ScenarioPollItem) definition.steps().get("vote").body().get(0).items().get(0);
        ScenarioQuizItem quiz = (ScenarioQuizItem) definition.steps().get("quiz-step").body().get(0).items().get(0);

        assertEquals(PollKind.REGULAR, poll.poll().kind());
        assertEquals("scenario.survey.color", poll.poll().question().textKey());
        assertEquals(List.of("Red", "Blue"), poll.poll().options().stream().map(o -> o.text()).toList());
        assertEquals(Boolean.FALSE, poll.poll().isAnonymous());

        assertEquals(PollKind.QUIZ, quiz.poll().kind());
        assertEquals(1, quiz.poll().correctOptionIndex());
        assertEquals("scenario.quiz.explanation", quiz.poll().explanation().textKey());
    }

    @Test
    void rejectsQuizCorrectZero(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("quiz-correct-zero.yaml");
        Files.writeString(file, """
                id: survey
                start: quiz
                steps:
                  quiz:
                    body:
                      - row:
                          - quiz:
                              question:
                                text: "2+2=?"
                              options:
                                - "3"
                                - "4"
                              correct: 0
                """);

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
        assertTrue(ex.getMessage().contains(".correct must be a positive integer"));
    }

    @Test
    void rejectsQuizCorrectAsQuotedNumber(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("quiz-correct-quoted.yaml");
        Files.writeString(file, """
                id: survey
                start: quiz
                steps:
                  quiz:
                    body:
                      - row:
                          - quiz:
                              question:
                                text: "2+2=?"
                              options:
                                - "3"
                                - "4"
                              correct: "2"
                """);

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
        assertTrue(ex.getMessage().contains(".correct must be a positive integer"), ex.getMessage());
    }

    @Test
    void rejectsQuizCorrectOutOfRange(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("quiz-correct-range.yaml");
        Files.writeString(file, """
                id: survey
                start: quiz
                steps:
                  quiz:
                    body:
                      - row:
                          - quiz:
                              question:
                                text: "2+2=?"
                              options:
                                - "3"
                                - "4"
                              correct: 3
                """);

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
        assertTrue(ex.getMessage().contains(".correct must be between 1 and 2"));
    }

    @Test
    void rejectsQuizWithoutCorrect(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("quiz-bad.yaml");
        Files.writeString(file, """
                id: survey
                start: quiz
                steps:
                  quiz:
                    body:
                      - row:
                          - quiz:
                              question: "2+2=?"
                              options:
                                - "3"
                                - "4"
                """);

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
        assertTrue(ex.getMessage().contains(".correct is required"));
    }

    @Test
    void rejectsMultiplePollItems(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("poll-dup.yaml");
        Files.writeString(file, """
                id: survey
                start: vote
                steps:
                  vote:
                    body:
                      - row:
                          - poll:
                              question: Q1
                              options: [A, B]
                      - row:
                          - poll:
                              question: Q2
                              options: [C, D]
                """);

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
        assertTrue(ex.getMessage().contains("at most one poll or quiz"));
    }

    @Test
    void loadsToastSlotTrueAndEmptyAndNamed(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("toast-slot.yaml");
        Files.writeString(file, """
                id: toast-slot
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - text: "Q"
                      - row:
                          - toast: true
                    actions: []
                  named:
                    body:
                      - row:
                          - toast: {}
                    actions: []
                  with-id:
                    body:
                      - row:
                          - toast:
                              id: feedback
                    actions: []
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var mainSlot = (online.digitilius.loom.engine.model.dsl.ScenarioToastSlotItem)
                definition.steps().get("main").body().get(1).items().get(0);
        assertNull(mainSlot.id());

        var emptySlot = (online.digitilius.loom.engine.model.dsl.ScenarioToastSlotItem)
                definition.steps().get("named").body().get(0).items().get(0);
        assertNull(emptySlot.id());

        var namedSlot = (online.digitilius.loom.engine.model.dsl.ScenarioToastSlotItem)
                definition.steps().get("with-id").body().get(0).items().get(0);
        assertEquals("feedback", namedSlot.id());
    }

    @Test
    void rejectsMultipleToastSlots(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("toast-dup.yaml");
        Files.writeString(file, """
                id: toast-dup
                start: main
                steps:
                  main:
                    body:
                      - row:
                          - toast: true
                      - row:
                          - toast: {}
                """);

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
        assertTrue(ex.getMessage().contains("at most one toast placeholder"));
    }

    @Test
    void rejectsToastSlotInActions(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("toast-actions.yaml");
        Files.writeString(file, """
                id: toast-actions
                start: main
                steps:
                  main:
                    body: []
                    actions:
                      - row:
                          - toast: true
                """);

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
        assertTrue(ex.getMessage().contains("toast items are allowed only in body"));
    }

    @Test
    void loadsInvokeToastAndSticker(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("invoke-feedback.yaml");
        Files.writeString(file, """
                id: feedback
                start: main
                steps:
                  main:
                    body: []
                    actions:
                      - row:
                          - button:
                              text: "Cancel"
                              action:
                                type: invoke
                                name: cancel-task
                                toast:
                                  type: success
                                  message: task.cancelled
                                  channel: inline
                                  ttl: 3s
                                sticker:
                                  pool: task.done
                                  ttl: 8s
                          - button:
                              text: "Short"
                              action:
                                type: invoke
                                name: short-feedback
                                toast: points.saved
                                sticker: answer.correct
                """);

        ScenarioDefinition definition = new ScenarioYamlLoader().load(file);
        var items = definition.steps().get("main").actions().get(0).items();
        var full = (online.digitilius.loom.engine.model.action.InvokeAction)
                ((online.digitilius.loom.engine.model.dsl.ScenarioButtonItem) items.get(0)).action();
        assertEquals(online.digitilius.loom.engine.model.Toast.Type.SUCCESS, full.toast().type());
        assertEquals("task.cancelled", full.toast().message().textKey());
        assertEquals(online.digitilius.loom.engine.model.Toast.Channel.INLINE, full.toast().channel());
        assertEquals(java.time.Duration.ofSeconds(3), full.toast().ttl());
        assertEquals("task.done", full.sticker().poolKey());
        assertEquals(java.time.Duration.ofSeconds(8), full.sticker().ttl());

        var shortForm = (online.digitilius.loom.engine.model.action.InvokeAction)
                ((online.digitilius.loom.engine.model.dsl.ScenarioButtonItem) items.get(1)).action();
        assertEquals("points.saved", shortForm.toast().message().textKey());
        assertEquals("answer.correct", shortForm.sticker().poolKey());
    }

    @Test
    void rejectsInvokeStickerWithPoolAndSource(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("sticker-both.yaml");
        Files.writeString(file, """
                id: sticker-both
                start: main
                steps:
                  main:
                    body: []
                    actions:
                      - row:
                          - button:
                              text: "X"
                              action:
                                type: invoke
                                name: x
                                sticker:
                                  pool: task.done
                                  source:
                                    type: emoji
                                    value: "✅"
                """);

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
        assertTrue(ex.getMessage().contains("exactly one of pool or source"));
    }

    @Test
    void rejectsEqVisibleWhenOnRow(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("visible-when.yaml");
        Files.writeString(file, """
                id: test-visible-when
                start: view
                steps:
                  view:
                    body: []
                    actions:
                      - row:
                          id: pause-row
                          visibleWhen:
                            key: recurring.status
                            eq: ACTIVE
                          items:
                            - button:
                                text: Pause
                                action:
                                  type: goto
                                  step: view
                """);

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
        assertTrue(ex.getMessage().contains("has unknown key: eq"), ex.getMessage());
    }

    @Test
    void rejectsDeprecatedVisibleWhenOnButton(@TempDir Path tempDir) throws IOException {
        rejectDeprecatedOperatorOnButton(tempDir, "neq", "OFF");
        rejectDeprecatedOperatorOnButton(tempDir, "isTrue", "false");
        rejectDeprecatedOperatorOnButton(tempDir, "isFalse", "true");
    }

    @Test
    void rejectsVisibleWhenWithTwoOperators(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bad-visible-when.yaml");
        Files.writeString(file, """
                id: test-bad-visible-when
                start: view
                steps:
                  view:
                    body:
                      - row:
                          id: row
                          visibleWhen:
                            key: task.id
                            filled:
                            empty:
                          items:
                            - text: "x"
                """);

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
        assertTrue(ex.getMessage().contains("exactly one operator"));
    }

    @Test
    void loadsFilledAndEmptyBooleans(@TempDir Path tempDir) throws IOException {
        assertEquals(VisibleWhen.Operator.FILLED, loadBodyWhen(tempDir, "filled-true", "filled: true").operator());
        assertEquals(VisibleWhen.Operator.EMPTY, loadBodyWhen(tempDir, "filled-false", "filled: false").operator());
        assertEquals(VisibleWhen.Operator.EMPTY, loadBodyWhen(tempDir, "empty-true", "empty: true").operator());
        assertEquals(VisibleWhen.Operator.FILLED, loadBodyWhen(tempDir, "empty-false", "empty: false").operator());
    }

    @Test
    void loadsEmptyTrueOnAButton(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("button-empty.yaml");
        Files.writeString(file, """
                id: button-empty
                start: view
                steps:
                  view:
                    body: []
                    actions:
                      - row:
                          items:
                            - button:
                                text: Pause
                                visibleWhen:
                                  key: user.name
                                  empty: true
                                action:
                                  type: goto
                                  step: view
                """);
        var button = (ScenarioButtonItem) new ScenarioYamlLoader().load(file)
                .steps().get("view").actions().get(0).items().get(0);
        assertEquals(VisibleWhen.Operator.EMPTY, button.visibleWhen().operator());
        assertEquals("user.name", button.visibleWhen().key());
    }

    @Test
    void nullFilledInYamlMeansFilledAndWarnsOnce(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bare-filled.yaml");
        Files.writeString(file, """
                id: bare-filled
                start: view
                steps:
                  view:
                    body:
                      - row:
                          visibleWhen:
                            key: user.name
                            filled:
                          items:
                            - text: "x"
                """);
        List<String> warnings = captureVisibleWhenWarnings(() -> {
            try {
                VisibleWhen first = new ScenarioYamlLoader().load(file)
                        .steps().get("view").body().get(0).visibleWhen();
                VisibleWhen second = new ScenarioYamlLoader().load(file)
                        .steps().get("view").body().get(0).visibleWhen();
                assertEquals(VisibleWhen.Operator.FILLED, first.operator());
                assertEquals(VisibleWhen.Operator.FILLED, second.operator());
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        });
        assertEquals(1, warnings.size(), warnings.toString());
        assertTrue(warnings.get(0).contains("filled: true"), warnings.get(0));
        assertTrue(warnings.get(0).contains(file.toString()), warnings.get(0));
    }

    @Test
    void nullEmptyInYamlMeansEmptyAndWarnsOnce(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("bare-empty.yaml");
        Files.writeString(file, """
                id: bare-empty
                start: view
                steps:
                  view:
                    body:
                      - row:
                          visibleWhen:
                            key: user.name
                            empty:
                          items:
                            - text: "x"
                """);
        List<String> warnings = captureVisibleWhenWarnings(() -> {
            try {
                assertEquals(
                        VisibleWhen.Operator.EMPTY,
                        new ScenarioYamlLoader().load(file).steps().get("view").body().get(0).visibleWhen().operator());
                new ScenarioYamlLoader().load(file);
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        });
        assertEquals(1, warnings.size(), warnings.toString());
        assertTrue(warnings.get(0).contains("empty: true"), warnings.get(0));
    }

    @Test
    void rejectsNonBooleanFilledAndEmpty(@TempDir Path tempDir) throws IOException {
        assertVisibleWhenBoolean(tempDir, "filled-string", "filled: \"true\"");
        assertVisibleWhenBoolean(tempDir, "filled-number", "filled: 1");
        assertVisibleWhenBoolean(tempDir, "filled-map", "filled: { nested: 1 }");
        assertVisibleWhenBoolean(tempDir, "filled-list", "filled: [1]");
        assertVisibleWhenBoolean(tempDir, "empty-string", "empty: \"no\"");
        assertVisibleWhenBoolean(tempDir, "empty-number", "empty: 0");
        assertVisibleWhenBoolean(tempDir, "empty-map", "empty: { nested: 1 }");
        assertVisibleWhenBoolean(tempDir, "empty-list", "empty: [1]");
    }

    private static void rejectDeprecatedOperatorOnButton(Path tempDir, String operator, String value)
            throws IOException {
        Path file = tempDir.resolve("button-" + operator + ".yaml");
        Files.writeString(file, """
                id: button-%s
                start: view
                steps:
                  view:
                    body: []
                    actions:
                      - row:
                          items:
                            - button:
                                text: Pause
                                visibleWhen:
                                  key: user.name
                                  %s: %s
                                action:
                                  type: goto
                                  step: view
                """.formatted(operator, operator, value));
        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
        assertTrue(ex.getMessage().contains("has unknown key: " + operator), ex.getMessage());
    }

    private static VisibleWhen loadBodyWhen(Path dir, String name, String operatorYaml) throws IOException {
        Path file = dir.resolve(name + ".yaml");
        Files.writeString(file, """
                id: %s
                start: view
                steps:
                  view:
                    body:
                      - row:
                          visibleWhen:
                            key: user.name
                            %s
                          items:
                            - text: "x"
                """.formatted(name, operatorYaml));
        return new ScenarioYamlLoader().load(file).steps().get("view").body().get(0).visibleWhen();
    }

    private static void assertVisibleWhenBoolean(Path dir, String name, String operatorYaml) throws IOException {
        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> loadBodyWhen(dir, name, operatorYaml));
        assertTrue(ex.getMessage().contains("must be a boolean"), ex.getMessage());
    }

    private static List<String> captureDetailsWarnings(Runnable action) {
        Logger logger = Logger.getLogger(ScenarioInputParser.class.getName());
        return captureLoggerWarnings(logger, action);
    }

    private static List<String> captureVisibleWhenWarnings(Runnable action) {
        Logger logger = Logger.getLogger(VisibleWhenParser.class.getName());
        return captureLoggerWarnings(logger, action);
    }

    private static List<String> captureLoggerWarnings(Logger logger, Runnable action) {
        List<String> messages = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record.getMessage() != null) {
                    messages.add(record.getMessage());
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        Level previous = logger.getLevel();
        boolean previousUseParent = logger.getUseParentHandlers();
        logger.setUseParentHandlers(false);
        logger.setLevel(Level.WARNING);
        logger.addHandler(handler);
        try {
            action.run();
        } finally {
            logger.removeHandler(handler);
            logger.setLevel(previous);
            logger.setUseParentHandlers(previousUseParent);
        }
        return messages;
    }

    private static ScenarioDefinition loadFixture(String name) {
        return loadFixture(name, new FragmentRegistry());
    }

    @Test
    void rejectsMappingFormLoad(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("scenario.yaml");
        Files.writeString(file, """
                id: demo
                start: main
                steps:
                  main:
                    load:
                      name: items
                      scope: global
                    body: []
                """);
        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () -> new ScenarioYamlLoader().load(file));
        assertTrue(ex.getMessage().contains("steps.main.load must be a string"), ex.getMessage());
    }

    private static ScenarioDefinition loadFixture(String name, FragmentRegistry fragmentRegistry) {
        try (InputStream in = openFixture(name)) {
            return new ScenarioYamlLoader(fragmentRegistry).load(in, FIXTURE_ROOT + name);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private static FragmentRegistry loadFixtureFragments() {
        FragmentRegistry registry = new FragmentRegistry();
        String name = "fragments-loader-nav.yaml";
        try (InputStream in = openFixture(name)) {
            new FragmentYamlLoader().loadInto(registry, in, FIXTURE_ROOT + name);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        registry.freeze();
        return registry;
    }

    private static InputStream openFixture(String name) {
        InputStream in = ScenarioYamlLoaderTest.class.getResourceAsStream(FIXTURE_ROOT + name);
        if (in == null) {
            throw new IllegalStateException("Missing test fixture: " + FIXTURE_ROOT + name);
        }
        return in;
    }
}
