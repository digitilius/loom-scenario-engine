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

package online.digitilius.loom.engine.engine;

import online.digitilius.loom.engine.choice.ChoiceOptionsResolver;
import online.digitilius.loom.engine.choice.ChoiceProviderContext;
import online.digitilius.loom.engine.engine.defaults.DefaultValueResolver;
import online.digitilius.loom.engine.model.BooleanInputOptions;
import online.digitilius.loom.engine.model.ChoicePaginationDefinition;
import online.digitilius.loom.engine.model.ChoiceOption;
import online.digitilius.loom.engine.model.ExpressionDefaultValue;
import online.digitilius.loom.engine.model.PollKind;
import online.digitilius.loom.engine.model.PollRender;
import online.digitilius.loom.engine.model.InteractionMode;
import online.digitilius.loom.engine.model.LiteralDefaultValue;
import online.digitilius.loom.engine.model.RenderModel;
import online.digitilius.loom.engine.model.RenderTextBlock;
import online.digitilius.loom.engine.model.ScenarioInputDefinition;
import online.digitilius.loom.engine.model.ScenarioInputType;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import online.digitilius.loom.engine.model.ScenarioStep;
import online.digitilius.loom.engine.model.ScenarioStepImage;
import online.digitilius.loom.engine.model.Toast;
import online.digitilius.loom.engine.model.action.GotoAction;
import online.digitilius.loom.engine.model.action.InvokeAction;
import online.digitilius.loom.engine.model.action.CallScenarioAction;
import online.digitilius.loom.engine.model.dsl.MarkdownSource;
import online.digitilius.loom.engine.model.dsl.ResolvableText;
import online.digitilius.loom.engine.model.dsl.ScenarioButtonItem;
import online.digitilius.loom.engine.model.dsl.FieldBooleanFormat;
import online.digitilius.loom.engine.model.dsl.ScenarioFieldItem;
import online.digitilius.loom.engine.model.dsl.ScenarioMarkdownItem;
import online.digitilius.loom.engine.model.dsl.ScenarioRow;
import online.digitilius.loom.engine.model.dsl.ScenarioSeparatorItem;
import online.digitilius.loom.engine.model.dsl.ScenarioTextItem;
import online.digitilius.loom.engine.model.dsl.ScenarioToastSlotItem;
import online.digitilius.loom.engine.model.dsl.PollDefinition;
import online.digitilius.loom.engine.model.dsl.ScenarioPollItem;
import online.digitilius.loom.engine.model.dsl.ScenarioPreItem;
import online.digitilius.loom.engine.model.dsl.ScenarioQuizItem;
import online.digitilius.loom.engine.model.dsl.ScenarioQuoteItem;
import online.digitilius.loom.engine.model.dsl.ScenarioMessageItem;
import online.digitilius.loom.engine.model.dsl.FieldValueStyle;
import online.digitilius.loom.engine.model.text.TextEntity;
import online.digitilius.loom.engine.model.text.TextStyle;
import online.digitilius.loom.engine.model.dsl.TextArg;
import online.digitilius.loom.engine.i18n.ScenarioMessageResolver;
import online.digitilius.loom.engine.i18n.ScenarioRenderContext;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RenderModelBuilderTest {

    @Test
    void derivesInputModeWhenTargetMissing() {
        ScenarioStep step = stepWithInputAndActions();
        Map<String, Object> global = new HashMap<>();
        Map<String, Object> local = new HashMap<>();

        InteractionMode mode = RenderModelBuilder.deriveMode(step, global, local);

        assertEquals(InteractionMode.INPUT, mode);
    }

    @Test
    void derivesCommandModeWhenTargetFilled() {
        ScenarioStep step = stepWithInputAndActions();
        Map<String, Object> global = Map.of();
        Map<String, Object> local = Map.of("task.title", "Buy milk");

        InteractionMode mode = RenderModelBuilder.deriveMode(step, global, local);

        assertEquals(InteractionMode.COMMAND, mode);
    }

    @Test
    void derivesCommandModeWhenTargetFilledInGlobalContext() {
        ScenarioStep step = stepWithInputAndActions();
        Map<String, Object> global = Map.of("task.title", "Inherited");
        Map<String, Object> local = Map.of();

        InteractionMode mode = RenderModelBuilder.deriveMode(step, global, local);

        assertEquals(InteractionMode.COMMAND, mode);
    }

    @Test
    void derivesChoiceModeForUnfilledBoolean() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioTextItem("Requires approval?")))),
                List.of(),
                new ScenarioInputDefinition(ScenarioInputType.BOOLEAN, "task.requiresApproval")
        );

        assertEquals(InteractionMode.CHOICE, RenderModelBuilder.deriveMode(step, Map.of(), Map.of()));
    }

    @Test
    void derivesCommandModeWhenBooleanFalseIsFilled() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioTextItem("Requires approval?")))),
                List.of(),
                new ScenarioInputDefinition(ScenarioInputType.BOOLEAN, "task.requiresApproval")
        );

        assertEquals(
                InteractionMode.COMMAND,
                RenderModelBuilder.deriveMode(step, Map.of(), Map.of("task.requiresApproval", Boolean.FALSE)));
    }

    @Test
    void buildsBooleanInputWithSyntheticYesNoOptions() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioTextItem("Requires approval?")))),
                List.of(),
                new ScenarioInputDefinition(ScenarioInputType.BOOLEAN, "task.requiresApproval")
        );

        RenderModel model = RenderModelBuilder.build(step, Map.of(), Map.of(), InteractionMode.CHOICE);

        assertEquals(ScenarioInputType.BOOLEAN, model.input().type());
        assertEquals("task.requiresApproval", model.input().target());
        assertEquals(BooleanInputOptions.OPTIONS, model.input().options());
        assertNull(model.input().initialValue());
    }

    @Test
    void emptyTargetUsesResolvedDefaultAsInitialValueWithoutFillingContext() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioTextItem("Points")))),
                List.of(),
                new ScenarioInputDefinition(
                        ScenarioInputType.NUMBER,
                        "task.points",
                        null,
                        null,
                        new LiteralDefaultValue(10))
        );
        DefaultValueResolver resolver = new DefaultValueResolver(Clock.systemDefaultZone());
        Map<String, Object> local = new HashMap<>();

        RenderModel model = RenderModelBuilder.build(
                step, Map.of(), local, InteractionMode.INPUT, null, null, null, resolver);

        assertEquals(10, model.input().initialValue());
        assertNull(local.get("task.points"));
        assertEquals(InteractionMode.INPUT, RenderModelBuilder.deriveMode(step, Map.of(), local));
    }

    @Test
    void filledTargetWinsOverDefaultForInitialValue() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioTextItem("Points")))),
                List.of(),
                new ScenarioInputDefinition(
                        ScenarioInputType.NUMBER,
                        "task.points",
                        null,
                        null,
                        new LiteralDefaultValue(10))
        );
        DefaultValueResolver resolver = new DefaultValueResolver(Clock.systemDefaultZone());

        RenderModel model = RenderModelBuilder.build(
                step,
                Map.of(),
                Map.of("task.points", 20),
                InteractionMode.COMMAND,
                null,
                null,
                null,
                resolver);

        assertEquals(20, model.input().initialValue());
    }

    @Test
    void booleanFalseDefaultPrefillsWithoutFillingContext() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioTextItem("Requires approval?")))),
                List.of(),
                new ScenarioInputDefinition(
                        ScenarioInputType.BOOLEAN,
                        "task.requiresApproval",
                        null,
                        null,
                        new LiteralDefaultValue(Boolean.FALSE))
        );
        DefaultValueResolver resolver = new DefaultValueResolver(Clock.systemDefaultZone());
        Map<String, Object> local = new HashMap<>();

        RenderModel model = RenderModelBuilder.build(
                step, Map.of(), local, InteractionMode.CHOICE, null, null, null, resolver);

        assertEquals(Boolean.FALSE, model.input().initialValue());
        assertNull(local.get("task.requiresApproval"));
        assertEquals(InteractionMode.CHOICE, RenderModelBuilder.deriveMode(step, Map.of(), local));
    }

    @Test
    void dateExpressionDefaultResolvesAtRenderTime() {
        Clock clock = Clock.fixed(Instant.parse("2026-07-12T10:00:00Z"), ZoneOffset.UTC);
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioTextItem("Due")))),
                List.of(),
                new ScenarioInputDefinition(
                        ScenarioInputType.DATE,
                        "task.dueDate",
                        null,
                        null,
                        new ExpressionDefaultValue("today"))
        );

        RenderModel model = RenderModelBuilder.build(
                step,
                Map.of(),
                Map.of(),
                InteractionMode.INPUT,
                null,
                null,
                null,
                new DefaultValueResolver(clock));

        assertEquals(LocalDate.of(2026, 7, 12), model.input().initialValue());
    }

    @Test
    void staticVisibleFalseHidesBodyAndActionRows() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow("details", false, List.of(new ScenarioTextItem("Hidden details")))),
                List.of(new ScenarioRow("approve", false, List.of(
                        new ScenarioButtonItem("Approve", null, new InvokeAction("approve", null))))),
                null
        );

        RenderModel model = RenderModelBuilder.build(step, Map.of(), Map.of(), InteractionMode.COMMAND);

        assertEquals(List.of(), model.textBlocks());
        assertEquals(List.of(), model.actionRows());
    }

    @Test
    void yamlVisibleFalseWithRuntimePatchTrueRendersRow() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow("details", false, List.of(new ScenarioTextItem("Details")))),
                List.of(),
                null
        );

        RenderModel model = RenderModelBuilder.build(
                step,
                Map.of(),
                Map.of("__ui.visible.details", Boolean.TRUE),
                InteractionMode.COMMAND);

        assertEquals(List.of(new RenderTextBlock.Plain("Details")), model.textBlocks());
    }

    @Test
    void runtimePatchFalseHidesOtherwiseVisibleRow() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow("details", true, List.of(new ScenarioTextItem("Details")))),
                List.of(),
                null
        );

        RenderModel model = RenderModelBuilder.build(
                step,
                Map.of(),
                Map.of("__ui.visible.details", Boolean.FALSE),
                InteractionMode.COMMAND);

        assertEquals(List.of(), model.textBlocks());
    }

    @Test
    void rowWithoutIdIgnoresRuntimeVisibilityKeys() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioTextItem("Always")))),
                List.of(),
                null
        );

        RenderModel model = RenderModelBuilder.build(
                step,
                Map.of(),
                Map.of("__ui.visible.details", Boolean.FALSE),
                InteractionMode.COMMAND);

        assertEquals(List.of(new RenderTextBlock.Plain("Always")), model.textBlocks());
    }

    @Test
    void nonBooleanVisibilityOverrideFailsFast() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow("details", true, List.of(new ScenarioTextItem("Details")))),
                List.of(),
                null
        );

        assertThrows(IllegalStateException.class, () -> RenderModelBuilder.build(
                step,
                Map.of(),
                Map.of("__ui.visible.details", "false"),
                InteractionMode.COMMAND));
    }

    @Test
    void buildsRenderModelWithSeparator() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioSeparatorItem("+", 30)))),
                List.of(),
                null
        );
        RenderModel model = RenderModelBuilder.build(step, Map.of(), Map.of(), InteractionMode.COMMAND);

        assertEquals(List.of(new RenderTextBlock.Plain("++++++++++++++++++++++++++++++")), model.textBlocks());
    }

    @Test
    void omitsSeparatorWhenRepeatIsZero() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioSeparatorItem("—", 0)))),
                List.of(),
                null
        );
        RenderModel model = RenderModelBuilder.build(step, Map.of(), Map.of(), InteractionMode.COMMAND);

        assertTrue(model.textBlocks().isEmpty());
    }

    @Test
    void buildsRenderModelWithFormattedField() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioFieldItem("task.title", "Title", null, true)))),
                List.of(),
                null
        );
        RenderModel model = RenderModelBuilder.build(
                step,
                Map.of(),
                Map.of("task.title", "Buy milk"),
                InteractionMode.COMMAND
        );

        assertEquals(List.of(new RenderTextBlock.Plain("Title: Buy milk")), model.textBlocks());
        assertEquals(InteractionMode.COMMAND, model.interactionMode());
    }

    @Test
    void buildsRenderModelWithLabelAlreadyContainingColon() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioFieldItem("onboarding.locale", "Language:", null, true)))),
                List.of(),
                null
        );
        RenderModel model = RenderModelBuilder.build(
                step,
                Map.of(),
                Map.of("onboarding.locale", "ENGLISH"),
                InteractionMode.COMMAND
        );

        assertEquals(List.of(new RenderTextBlock.Plain("Language: ENGLISH")), model.textBlocks());
    }

    @Test
    void fieldWithoutLabelFallsBackToSource() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioFieldItem("task.title", null, true)))),
                List.of(),
                null
        );
        RenderModel model = RenderModelBuilder.build(
                step,
                Map.of(),
                Map.of("task.title", "Buy milk"),
                InteractionMode.COMMAND
        );

        assertEquals(List.of(new RenderTextBlock.Plain("task.title: Buy milk")), model.textBlocks());
        assertEquals("task.title", model.fields().get(0).label());
    }

    @Test
    void rendersLiteralTextWithContextRefArg() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioTextItem(
                        ResolvableText.literal("Hello, {0}!", List.of(new TextArg.RefArg("actor.name")))
                )))),
                List.of(),
                null
        );
        RenderModel model = RenderModelBuilder.build(
                step,
                Map.of("actor.name", "Peter"),
                Map.of(),
                InteractionMode.COMMAND
        );

        assertEquals(List.of(new RenderTextBlock.Plain("Hello, Peter!")), model.textBlocks());
    }

    @Test
    void rendersMessageKeyWithArgs() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioMessageItem(
                        ResolvableText.key("task.points.medium", List.of(new TextArg.RefArg("points.medium")))
                )))),
                List.of(),
                null
        );
        ScenarioRenderContext context = renderContext((key, locale) -> "Medium ({0})");
        RenderModel model = RenderModelBuilder.build(
                step,
                Map.of(),
                Map.of("points.medium", 30),
                InteractionMode.COMMAND,
                context
        );

        assertEquals(List.of(new RenderTextBlock.Plain("Medium (30)")), model.textBlocks());
    }

    @Test
    void literalArgThatLooksLikePathIsNotResolved() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioTextItem(
                        ResolvableText.literal("{0}", List.of(new TextArg.LiteralArg("actor.name")))
                )))),
                List.of(),
                null
        );
        RenderModel model = RenderModelBuilder.build(
                step,
                Map.of("actor.name", "Peter"),
                Map.of(),
                InteractionMode.COMMAND
        );

        assertEquals(List.of(new RenderTextBlock.Plain("actor.name")), model.textBlocks());
    }

    @Test
    void missingRefArgBecomesEmptyString() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioTextItem(
                        ResolvableText.literal("Hello, {0}!", List.of(new TextArg.RefArg("actor.name")))
                )))),
                List.of(),
                null
        );
        RenderModel model = RenderModelBuilder.build(step, Map.of(), Map.of(), InteractionMode.COMMAND);

        assertEquals(List.of(new RenderTextBlock.Plain("Hello, !")), model.textBlocks());
    }

    @Test
    void emptyArgsPreserveUnresolvedKeyWhenNoRenderContext() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioMessageItem("welcome.unregistered.start")))),
                List.of(),
                null
        );
        RenderModel model = RenderModelBuilder.build(step, Map.of(), Map.of(), InteractionMode.COMMAND);

        assertEquals(List.of(new RenderTextBlock.Plain("welcome.unregistered.start")), model.textBlocks());
    }

    @Test
    void buttonTextKeyWithArgs() {
        ScenarioStep step = new ScenarioStep(
                List.of(),
                List.of(new ScenarioRow(List.of(new ScenarioButtonItem(
                        ResolvableText.key("task.points.medium", List.of(new TextArg.RefArg("points.medium"))),
                        new InvokeAction("select")
                )))),
                null
        );
        RenderModel model = RenderModelBuilder.build(
                step,
                Map.of("points.medium", 30),
                Map.of(),
                InteractionMode.COMMAND,
                renderContext((key, locale) -> "Medium ({0})")
        );

        assertEquals("Medium (30)", model.actionRows().get(0).get(0).text());
    }

    private static ScenarioRenderContext renderContext(ScenarioMessageResolver resolver) {
        return new ScenarioRenderContext() {
            @Override
            public Locale locale() {
                return Locale.ENGLISH;
            }

            @Override
            public ScenarioMessageResolver messages() {
                return resolver;
            }
        };
    }

    @Test
    void buildsRenderModelWithMessageKey() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioMessageItem("welcome.unregistered.start")))),
                List.of(),
                null
        );
        ScenarioRenderContext context = new ScenarioRenderContext() {
            @Override
            public Locale locale() {
                return Locale.ENGLISH;
            }

            @Override
            public ScenarioMessageResolver messages() {
                return (key, locale) -> "Welcome message";
            }
        };
        RenderModel model = RenderModelBuilder.build(
                step,
                Map.of(),
                Map.of(),
                InteractionMode.COMMAND,
                context
        );

        assertEquals(List.of(new RenderTextBlock.Plain("Welcome message")), model.textBlocks());
    }

    @Test
    void buildsActionRowsFromYamlRows() {
        ScenarioStep step = new ScenarioStep(
                List.of(),
                List.of(
                        new ScenarioRow(List.of(new ScenarioButtonItem("Create family", null, new CallScenarioAction("create-family")))),
                        new ScenarioRow(List.of(new ScenarioButtonItem("Accept invite", null, new CallScenarioAction("accept-invite"))))
                ),
                null
        );
        RenderModel model = RenderModelBuilder.build(step, Map.of(), Map.of(), InteractionMode.COMMAND);

        assertEquals(2, model.actionRows().size());
        assertEquals(1, model.actionRows().get(0).size());
        assertEquals(1, model.actionRows().get(1).size());
        assertEquals(new CallScenarioAction("create-family"), model.actionRows().get(0).get(0).action());
        assertEquals(new CallScenarioAction("accept-invite"), model.actionRows().get(1).get(0).action());
    }

    @Test
    void buildsChoiceEmptyMessageWhenOptionsEmpty() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioTextItem("Title")))),
                List.of(),
                new ScenarioInputDefinition(
                        ScenarioInputType.CHOICE,
                        "task.id",
                        "family-tasks",
                        null,
                        null,
                        ResolvableText.key("scenario.wishTemplates.empty"))
        );
        ChoiceOptionsResolver emptyResolver = new ChoiceOptionsResolver() {
            @Override
            public List<online.digitilius.loom.engine.model.ChoiceOption> resolve(
                    ScenarioInputDefinition input,
                    online.digitilius.loom.engine.choice.ChoiceProviderContext context) {
                return List.of();
            }

            @Override
            public boolean isValidSelection(String value, List<online.digitilius.loom.engine.model.ChoiceOption> options) {
                return false;
            }
        };

        RenderModel model = RenderModelBuilder.build(
                step, Map.of(), Map.of(), InteractionMode.CHOICE, null, emptyResolver, choiceContext(), null);

        assertEquals("scenario.wishTemplates.empty", model.input().emptyMessage());
        assertEquals(0, model.input().options().size());
    }

    @Test
    void omitsChoiceEmptyMessageWhenEmptyStateMissing() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioTextItem("Title")))),
                List.of(),
                new ScenarioInputDefinition(
                        ScenarioInputType.CHOICE,
                        "task.id",
                        "family-tasks")
        );
        ChoiceOptionsResolver emptyResolver = new ChoiceOptionsResolver() {
            @Override
            public List<online.digitilius.loom.engine.model.ChoiceOption> resolve(
                    ScenarioInputDefinition input,
                    online.digitilius.loom.engine.choice.ChoiceProviderContext context) {
                return List.of();
            }

            @Override
            public boolean isValidSelection(String value, List<online.digitilius.loom.engine.model.ChoiceOption> options) {
                return false;
            }
        };

        RenderModel model = RenderModelBuilder.build(
                step, Map.of(), Map.of(), InteractionMode.CHOICE, null, emptyResolver, choiceContext(), null);

        assertNull(model.input().emptyMessage());
    }

    @Test
    void omitsChoiceEmptyMessageWhenOptionsPresent() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioTextItem("Title")))),
                List.of(),
                new ScenarioInputDefinition(
                        ScenarioInputType.CHOICE,
                        "task.id",
                        "family-tasks",
                        null,
                        null,
                        ResolvableText.key("scenario.wishTemplates.empty"))
        );
        ChoiceOptionsResolver populatedResolver = new ChoiceOptionsResolver() {
            @Override
            public List<online.digitilius.loom.engine.model.ChoiceOption> resolve(
                    ScenarioInputDefinition input,
                    online.digitilius.loom.engine.choice.ChoiceProviderContext context) {
                return List.of(new online.digitilius.loom.engine.model.ChoiceOption("1", "task.one"));
            }

            @Override
            public boolean isValidSelection(String value, List<online.digitilius.loom.engine.model.ChoiceOption> options) {
                return options.stream().anyMatch(option -> option.value().equals(value));
            }
        };

        RenderModel model = RenderModelBuilder.build(
                step, Map.of(), Map.of(), InteractionMode.CHOICE, null, populatedResolver, choiceContext(), null);

        assertNull(model.input().emptyMessage());
        assertEquals(1, model.input().options().size());
    }

    @Test
    void buildsInputPromptMessageInInputMode() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioTextItem("Create task")))),
                List.of(),
                new ScenarioInputDefinition(
                        ScenarioInputType.TEXT,
                        "task.title",
                        null,
                        null,
                        null,
                        null,
                        ResolvableText.key("scenario.create_task.enter_title"))
        );
        ScenarioRenderContext context = new ScenarioRenderContext() {
            @Override
            public java.util.Locale locale() {
                return java.util.Locale.ENGLISH;
            }

            @Override
            public ScenarioMessageResolver messages() {
                return (key, locale) -> "Enter task title";
            }
        };

        RenderModel model = RenderModelBuilder.build(
                step, Map.of(), Map.of(), InteractionMode.INPUT, context);

        assertEquals("Enter task title", model.input().promptMessage());
        assertEquals(List.of(), model.input().promptFormat());
    }

    @Test
    void attachesPromptFormatStylesCoveringFullPromptMessage() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioTextItem("Create task")))),
                List.of(),
                new ScenarioInputDefinition(
                        ScenarioInputType.TEXT,
                        "task.title",
                        null,
                        null,
                        null,
                        null,
                        ResolvableText.key("scenario.create_task.enter_title"),
                        List.of(TextStyle.BOLD, TextStyle.ITALIC))
        );
        ScenarioRenderContext context = new ScenarioRenderContext() {
            @Override
            public java.util.Locale locale() {
                return java.util.Locale.ENGLISH;
            }

            @Override
            public ScenarioMessageResolver messages() {
                return (key, locale) -> "Enter task title";
            }
        };

        RenderModel model = RenderModelBuilder.build(
                step, Map.of(), Map.of(), InteractionMode.INPUT, context);

        assertEquals("Enter task title", model.input().promptMessage());
        assertEquals(List.of(TextStyle.BOLD, TextStyle.ITALIC), model.input().promptFormat());
        assertEquals(model.input().promptMessage().length(), "Enter task title".length());
    }

    @Test
    void omitsInputPromptMessageInCommandMode() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioTextItem("Create task")))),
                List.of(),
                new ScenarioInputDefinition(
                        ScenarioInputType.TEXT,
                        "task.title",
                        null,
                        null,
                        null,
                        null,
                        ResolvableText.key("scenario.create_task.enter_title"))
        );

        RenderModel model = RenderModelBuilder.build(
                step, Map.of(), Map.of("task.title", "Done"), InteractionMode.COMMAND);

        assertNull(model.input().promptMessage());
        assertEquals(List.of(), model.input().promptFormat());
    }

    @Test
    void prependsHeaderRowsBeforeBody() {
        List<ScenarioRow> header = List.of(
                new ScenarioRow(List.of(new ScenarioMessageItem("scenario.create_task.title"))),
                new ScenarioRow(List.of(new ScenarioTextItem("---")))
        );
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioTextItem("Step content")))),
                List.of(),
                null
        );
        ScenarioRenderContext context = new ScenarioRenderContext() {
            @Override
            public java.util.Locale locale() {
                return java.util.Locale.ENGLISH;
            }

            @Override
            public ScenarioMessageResolver messages() {
                return (key, locale) -> "Create task";
            }
        };

        RenderModel model = RenderModelBuilder.build(
                header, step, Map.of(), Map.of(), InteractionMode.COMMAND, context);

        assertEquals(List.of(new RenderTextBlock.Plain("Create task"), new RenderTextBlock.Plain("---"), new RenderTextBlock.Plain("Step content")), model.textBlocks());
    }

    @Test
    void hidesFieldWhenHideWhenEmptyAndSourceUnfilled() {
        List<ScenarioRow> header = List.of(new ScenarioRow(List.of(
                new ScenarioFieldItem("task.title", ResolvableText.literal("Title"), true, true)
        )));
        ScenarioStep step = new ScenarioStep(List.of(), List.of(), null);

        RenderModel model = RenderModelBuilder.build(
                header, step, Map.of(), Map.of(), InteractionMode.COMMAND);

        assertTrue(model.textBlocks().isEmpty());
        assertTrue(model.fields().isEmpty());
    }

    @Test
    void showsFieldWhenHideWhenEmptyAndSourceFilled() {
        List<ScenarioRow> header = List.of(new ScenarioRow(List.of(
                new ScenarioFieldItem("task.title", ResolvableText.literal("Title"), true, true)
        )));
        ScenarioStep step = new ScenarioStep(List.of(), List.of(), null);

        RenderModel model = RenderModelBuilder.build(
                header, step, Map.of(), Map.of("task.title", "Homework"), InteractionMode.COMMAND);

        assertEquals(List.of(new RenderTextBlock.Plain("Title: Homework")), model.textBlocks());
        assertEquals(1, model.fields().size());
    }

    @Test
    void formatsBooleanFieldTrueAsYesLabel() {
        ScenarioRenderContext context = booleanFieldContext();
        ScenarioStep step = new ScenarioStep(List.of(new ScenarioRow(List.of(
                new ScenarioFieldItem(
                        "family.allowAdultTasks",
                        ResolvableText.key("family.settings.label.allow_adult_tasks"),
                        true,
                        false,
                        null)
        ))), List.of(), null);

        RenderModel model = RenderModelBuilder.build(
                step, Map.of("family.allowAdultTasks", Boolean.TRUE), Map.of(), InteractionMode.COMMAND, context);

        assertEquals(new RenderTextBlock.Plain("Allow adult tasks: Yes"), model.textBlocks().get(0));
    }

    @Test
    void formatsBooleanFieldNullAsNoLabelWhenKeyPresent() {
        ScenarioRenderContext context = booleanFieldContext();
        ScenarioStep step = new ScenarioStep(List.of(new ScenarioRow(List.of(
                new ScenarioFieldItem(
                        "family.allowAdultTasks",
                        ResolvableText.literal("Allow adult tasks"),
                        true,
                        false,
                        null)
        ))), List.of(), null);

        Map<String, Object> global = new HashMap<>();
        global.put("family.allowAdultTasks", null);
        RenderModel model = RenderModelBuilder.build(
                step, global, Map.of(), InteractionMode.COMMAND, context);

        assertEquals(new RenderTextBlock.Plain("Allow adult tasks: No"), model.textBlocks().get(0));
    }

    @Test
    void leavesMissingNonBooleanFieldEmpty() {
        ScenarioStep step = new ScenarioStep(List.of(new ScenarioRow(List.of(
                new ScenarioFieldItem(
                        "family.name",
                        ResolvableText.literal("Name"),
                        true,
                        false,
                        null)
        ))), List.of(), null);

        RenderModel model = RenderModelBuilder.build(
                step, Map.of(), Map.of(), InteractionMode.COMMAND);

        assertEquals(new RenderTextBlock.Plain("Name: "), model.textBlocks().get(0));
    }

    @Test
    void hidesBooleanFieldWhenHideWhenEmptyAndNull() {
        ScenarioStep step = new ScenarioStep(List.of(new ScenarioRow(List.of(
                new ScenarioFieldItem(
                        "family.allowAdultTasks",
                        ResolvableText.literal("Allow adult tasks"),
                        true,
                        true,
                        null)
        ))), List.of(), null);

        Map<String, Object> global = new HashMap<>();
        global.put("family.allowAdultTasks", null);
        RenderModel model = RenderModelBuilder.build(
                step, global, Map.of(), InteractionMode.COMMAND);

        assertTrue(model.textBlocks().isEmpty());
    }

    private static ScenarioRenderContext booleanFieldContext() {
        return new ScenarioRenderContext() {
            @Override
            public java.util.Locale locale() {
                return java.util.Locale.ENGLISH;
            }

            @Override
            public ScenarioMessageResolver messages() {
                return (key, locale) -> switch (key) {
                    case "family.settings.label.allow_adult_tasks" -> "Allow adult tasks";
                    case "nav.yes" -> "Yes";
                    case "nav.no" -> "No";
                    default -> key;
                };
            }
        };
    }

    @Test
    void buildsSingleActionRowWithMultipleButtons() {
        ScenarioStep step = new ScenarioStep(
                List.of(),
                List.of(new ScenarioRow(List.of(
                        new ScenarioButtonItem("Tasks", null, new CallScenarioAction("tasks")),
                        new ScenarioButtonItem("Create task", null, new CallScenarioAction("create-task"))
                ))),
                null
        );
        RenderModel model = RenderModelBuilder.build(step, Map.of(), Map.of(), InteractionMode.COMMAND);

        assertEquals(1, model.actionRows().size());
        assertEquals(2, model.actionRows().get(0).size());
    }

    @Test
    void hidesIndividualButtonsInSameRow() {
        ScenarioStep step = new ScenarioStep(
                List.of(),
                List.of(new ScenarioRow(List.of(
                        new ScenarioButtonItem(
                                "bonus",
                                true,
                                ResolvableText.literal("Bonus"),
                                new InvokeAction("bonus", null)),
                        new ScenarioButtonItem(
                                "penalty",
                                true,
                                ResolvableText.literal("Penalty"),
                                new InvokeAction("penalty", null))
                ))),
                null
        );

        RenderModel model = RenderModelBuilder.build(
                step,
                Map.of(),
                Map.of("__ui.visible.penalty", Boolean.FALSE),
                InteractionMode.COMMAND);

        assertEquals(1, model.actionRows().size());
        assertEquals(1, model.actionRows().get(0).size());
        assertEquals("Bonus", model.actionRows().get(0).get(0).text());
    }

    @Test
    void omitsActionRowWhenAllButtonsHidden() {
        ScenarioStep step = new ScenarioStep(
                List.of(),
                List.of(new ScenarioRow(List.of(
                        new ScenarioButtonItem(
                                "bonus",
                                true,
                                ResolvableText.literal("Bonus"),
                                new InvokeAction("bonus", null))
                ))),
                null
        );

        RenderModel model = RenderModelBuilder.build(
                step,
                Map.of(),
                Map.of("__ui.visible.bonus", Boolean.FALSE),
                InteractionMode.COMMAND);

        assertEquals(List.of(), model.actionRows());
    }

    @Test
    void slicesPaginatedChoiceOptions() {
        ChoicePaginationDefinition pagination = new ChoicePaginationDefinition(
                "items.page",
                ResolvableText.key("nav.first_page"),
                ResolvableText.key("nav.prev_page"),
                ResolvableText.key("nav.next_page"),
                ResolvableText.key("nav.last_page"));
        ScenarioStep step = new ScenarioStep(
                List.of(),
                List.of(),
                new ScenarioInputDefinition(
                        ScenarioInputType.CHOICE,
                        "item.id",
                        "items",
                        null,
                        null,
                        null,
                        null,
                        pagination));
        ChoiceOptionsResolver resolver = new ChoiceOptionsResolver() {
            @Override
            public List<ChoiceOption> resolve(
                    ScenarioInputDefinition input,
                    ChoiceProviderContext context) {
                return List.of(
                        new ChoiceOption("a", null, "A"),
                        new ChoiceOption("b", null, "B"),
                        new ChoiceOption("c", null, "C"));
            }

            @Override
            public boolean isValidSelection(String value, List<ChoiceOption> options) {
                return options.stream().anyMatch(option -> option.value().equals(value));
            }
        };

        RenderModel model = RenderModelBuilder.build(
                step,
                new java.util.HashMap<>(Map.of("items.page", 1, "list.pageSize", 2)),
                Map.of(),
                InteractionMode.CHOICE,
                null,
                resolver,
                choiceContext(),
                null);

        assertEquals(1, model.input().options().size());
        assertEquals("c", model.input().options().get(0).value());
        assertTrue(model.input().pagination().prevEnabled());
        assertFalse(model.input().pagination().nextEnabled());
    }

    @Test
    void paginatedChoiceWritesPageMetadataBeforeHeaderRender() {
        ChoicePaginationDefinition pagination = new ChoicePaginationDefinition(
                "items.page",
                ResolvableText.key("nav.first_page"),
                ResolvableText.key("nav.prev_page"),
                ResolvableText.key("nav.next_page"),
                ResolvableText.key("nav.last_page"));
        ScenarioStep step = new ScenarioStep(
                List.of(),
                List.of(),
                new ScenarioInputDefinition(
                        ScenarioInputType.CHOICE,
                        "item.id",
                        "items",
                        null,
                        null,
                        null,
                        null,
                        pagination));
        ChoiceOptionsResolver resolver = new ChoiceOptionsResolver() {
            @Override
            public List<ChoiceOption> resolve(
                    ScenarioInputDefinition input,
                    ChoiceProviderContext context) {
                return List.of(
                        new ChoiceOption("a", null, "A"),
                        new ChoiceOption("b", null, "B"),
                        new ChoiceOption("c", null, "C"));
            }

            @Override
            public boolean isValidSelection(String value, List<ChoiceOption> options) {
                return options.stream().anyMatch(option -> option.value().equals(value));
            }
        };
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("paged-list", "main", Map.of(), null));
        stack.putGlobal("items.page", 1);
        stack.putGlobal("list.pageSize", 2);

        RenderModelBuilder.build(
                List.of(),
                null,
                step,
                stack.globalContext(),
                Map.of(),
                InteractionMode.CHOICE,
                null,
                resolver,
                choiceContext(),
                null,
                null,
                stack);

        assertNull(stack.globalContext().get("items.page.current"));
        assertNull(stack.globalContext().get("items.page.total"));
    }

    @Test
    void paginatedChoiceWithoutStackDoesNotWritePageMetadata() {
        ChoicePaginationDefinition pagination = new ChoicePaginationDefinition(
                "items.page",
                ResolvableText.key("nav.first_page"),
                ResolvableText.key("nav.prev_page"),
                ResolvableText.key("nav.next_page"),
                ResolvableText.key("nav.last_page"));
        ScenarioStep step = new ScenarioStep(
                List.of(),
                List.of(),
                new ScenarioInputDefinition(
                        ScenarioInputType.CHOICE,
                        "item.id",
                        "items",
                        null,
                        null,
                        null,
                        null,
                        pagination));
        ChoiceOptionsResolver resolver = new ChoiceOptionsResolver() {
            @Override
            public List<ChoiceOption> resolve(
                    ScenarioInputDefinition input,
                    ChoiceProviderContext context) {
                return List.of(
                        new ChoiceOption("a", null, "A"),
                        new ChoiceOption("b", null, "B"),
                        new ChoiceOption("c", null, "C"));
            }

            @Override
            public boolean isValidSelection(String value, List<ChoiceOption> options) {
                return options.stream().anyMatch(option -> option.value().equals(value));
            }
        };

        RenderModel model = RenderModelBuilder.build(
                step,
                Map.of("items.page", 1, "list.pageSize", 2),
                Map.of(),
                InteractionMode.CHOICE,
                null,
                resolver,
                choiceContext(),
                null);

        assertEquals(1, model.input().options().size());
    }

    private static ChoiceProviderContext choiceContext() {
        return ChoiceProviderContexts.from("test", "main", Map.of(), Map.of(), null);
    }

    @Test
    void includesHeaderImageClasspathWhenStepHasNoImage() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioTextItem("Wishes")))),
                List.of(),
                null
        );

        RenderModel model = RenderModelBuilder.build(
                List.of(new ScenarioRow(List.of(new ScenarioMessageItem(
                        online.digitilius.loom.engine.model.dsl.ResolvableText.key("scenario.wishes.title"))))),
                new ScenarioStepImage("images/wishes-banner.png"),
                step,
                Map.of(),
                Map.of(),
                InteractionMode.CHOICE,
                null,
                null,
                null,
                null);

        assertEquals("images/wishes-banner.png", model.imageClasspath());
    }

    @Test
    void prefersStepImageOverHeaderImage() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioTextItem("Home")))),
                List.of(),
                null,
                null,
                null,
                null,
                new ScenarioStepImage("images/step.png")
        );

        RenderModel model = RenderModelBuilder.build(
                List.of(),
                new ScenarioStepImage("images/header.png"),
                step,
                Map.of(),
                Map.of(),
                InteractionMode.COMMAND,
                null,
                null,
                null,
                null);

        assertEquals("images/step.png", model.imageClasspath());
    }

    @Test
    void includesStepImageClasspathInRenderModel() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioTextItem("Home")))),
                List.of(),
                null,
                null,
                null,
                null,
                new ScenarioStepImage("images/home-header.png")
        );

        RenderModel model = RenderModelBuilder.build(step, Map.of(), Map.of(), InteractionMode.COMMAND);

        assertEquals("images/home-header.png", model.imageClasspath());
        assertEquals(List.of(new RenderTextBlock.Plain("Home")), model.textBlocks());
    }

    @Test
    void rendersMarkdownLiteralAndRefAsClasspathBlocks() {
        ScenarioStep step = new ScenarioStep(
                List.of(
                        new ScenarioRow(List.of(new ScenarioMarkdownItem(new MarkdownSource.Literal("help/en/adult.md")))),
                        new ScenarioRow(List.of(new ScenarioMarkdownItem(new MarkdownSource.Ref("currentHelpFile"))))
                ),
                List.of(),
                null
        );

        RenderModel model = RenderModelBuilder.build(
                step,
                Map.of(),
                Map.of("currentHelpFile", "help/en/child.md"),
                InteractionMode.COMMAND
        );

        assertEquals(
                List.of(
                        new RenderTextBlock.Markdown("help/en/adult.md"),
                        new RenderTextBlock.Markdown("help/en/child.md")),
                model.textBlocks());
    }

    @Test
    void skipsMarkdownRefWhenContextMissing() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioMarkdownItem(new MarkdownSource.Ref("currentHelpFile"))))),
                List.of(),
                null
        );

        RenderModel model = RenderModelBuilder.build(step, Map.of(), Map.of(), InteractionMode.COMMAND);

        assertTrue(model.textBlocks().isEmpty());
    }

    @Test
    void buildsPollAndQuizRender() {
        ScenarioStep pollStep = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioPollItem(new PollDefinition(
                        PollKind.REGULAR,
                        ResolvableText.literal("Favorite color?"),
                        List.of(ResolvableText.literal("Red"), ResolvableText.literal("Blue")),
                        false,
                        true,
                        null,
                        null))))),
                List.of(),
                null);
        ScenarioStep quizStep = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioQuizItem(new PollDefinition(
                        PollKind.QUIZ,
                        ResolvableText.literal("2+2=?"),
                        List.of(ResolvableText.literal("3"), ResolvableText.literal("4")),
                        null,
                        null,
                        1,
                        ResolvableText.literal("It is 4")))))),
                List.of(),
                null);

        PollRender poll = RenderModelBuilder.build(
                pollStep, Map.of(), Map.of(), InteractionMode.COMMAND).poll();
        PollRender quiz = RenderModelBuilder.build(
                quizStep, Map.of(), Map.of(), InteractionMode.COMMAND).poll();

        assertEquals(PollKind.REGULAR, poll.kind());
        assertEquals("Favorite color?", poll.question());
        assertEquals(List.of("Red", "Blue"), poll.options());
        assertEquals(Boolean.FALSE, poll.isAnonymous());
        assertEquals(Boolean.TRUE, poll.allowsMultipleAnswers());

        assertEquals(PollKind.QUIZ, quiz.kind());
        assertEquals(1, quiz.correctOptionIndex());
        assertEquals("It is 4", quiz.explanation());
    }

    @Test
    void fillsToastSlotWithQuoteAndSkipsWhenAbsent() {
        ScenarioStep withSlot = new ScenarioStep(
                List.of(
                        new ScenarioRow(List.of(new ScenarioTextItem("Q"))),
                        new ScenarioRow(List.of(new ScenarioToastSlotItem(null))),
                        new ScenarioRow(List.of(new ScenarioTextItem("Hint")))),
                List.of(),
                null);

        RenderModel filled = RenderModelBuilder.build(
                List.of(),
                null,
                withSlot,
                Map.of(),
                Map.of(),
                InteractionMode.COMMAND,
                null,
                null,
                null,
                null,
                Toast.success(ResolvableText.literal("Nice")).inline());
        assertEquals(3, filled.textBlocks().size());
        assertEquals(new RenderTextBlock.Plain("Q"), filled.textBlocks().get(0));
        assertEquals(new RenderTextBlock.Quote("Nice"), filled.textBlocks().get(1));
        assertEquals(new RenderTextBlock.Plain("Hint"), filled.textBlocks().get(2));

        RenderModel empty = RenderModelBuilder.build(withSlot, Map.of(), Map.of(), InteractionMode.COMMAND);
        assertEquals(2, empty.textBlocks().size());
        assertEquals(new RenderTextBlock.Plain("Q"), empty.textBlocks().get(0));
        assertEquals(new RenderTextBlock.Plain("Hint"), empty.textBlocks().get(1));
    }

    @Test
    void prependsQuoteWhenStepHasNoToastSlot() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioTextItem("Body")))),
                List.of(),
                null);

        RenderModel model = RenderModelBuilder.build(
                List.of(),
                null,
                step,
                Map.of(),
                Map.of(),
                InteractionMode.COMMAND,
                null,
                null,
                null,
                null,
                Toast.info(ResolvableText.literal("Saved")));

        assertEquals(new RenderTextBlock.Quote("Saved"), model.textBlocks().get(0));
        assertEquals(new RenderTextBlock.Plain("Body"), model.textBlocks().get(1));
    }

    @Test
    void prependsQuoteToBodyWithoutMovingHeader() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioTextItem("Body")))),
                List.of(),
                null);

        RenderModel model = RenderModelBuilder.build(
                List.of(new ScenarioRow(List.of(new ScenarioTextItem("Header")))),
                null,
                step,
                Map.of(),
                Map.of(),
                InteractionMode.COMMAND,
                null,
                null,
                null,
                null,
                Toast.info(ResolvableText.literal("Saved")));

        assertEquals(3, model.textBlocks().size());
        assertEquals(new RenderTextBlock.Plain("Header"), model.textBlocks().get(0));
        assertEquals(new RenderTextBlock.Quote("Saved"), model.textBlocks().get(1));
        assertEquals(new RenderTextBlock.Plain("Body"), model.textBlocks().get(2));
    }

    @Test
    void rendersInlineMarkupAsRichAndKeepsPlainWithoutMarkers() {
        ScenarioStep step = new ScenarioStep(
                List.of(
                        new ScenarioRow(List.of(
                                new ScenarioTextItem("*Hi* "),
                                new ScenarioTextItem(ResolvableText.literal(
                                        "_{0}_", List.of(new TextArg.RefArg("name")))))),
                        new ScenarioRow(List.of(new ScenarioTextItem("Plain")))),
                List.of(),
                null);

        RenderModel model = RenderModelBuilder.build(
                step,
                Map.of(),
                Map.of("name", "Ada"),
                InteractionMode.COMMAND);

        assertInstanceOf(RenderTextBlock.Rich.class, model.textBlocks().get(0));
        RenderTextBlock.Rich rich = (RenderTextBlock.Rich) model.textBlocks().get(0);
        assertEquals("Hi Ada", rich.text());
        assertEquals(TextStyle.BOLD, rich.entities().get(0).style());
        assertEquals(TextStyle.ITALIC, rich.entities().get(1).style());
        assertEquals(new RenderTextBlock.Plain("Plain"), model.textBlocks().get(1));
    }

    @Test
    void overlaysMessageFormatOnWholeResolvedLine() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(
                        new ScenarioMessageItem(ResolvableText.literal("Create task"), List.of(TextStyle.BOLD))))),
                List.of(),
                null);

        RenderModel model = RenderModelBuilder.build(step, Map.of(), Map.of(), InteractionMode.COMMAND);

        RenderTextBlock.Rich rich = assertInstanceOf(RenderTextBlock.Rich.class, model.textBlocks().get(0));
        assertEquals("Create task", rich.text());
        assertEquals(1, rich.entities().size());
        assertEquals(TextStyle.BOLD, rich.entities().get(0).style());
        assertEquals(0, rich.entities().get(0).offset());
        assertEquals("Create task".length(), rich.entities().get(0).length());
    }

    @Test
    void overlaysFormatAroundInlineCode() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(List.of(
                        new ScenarioTextItem(ResolvableText.literal("Edit `#2301`"), List.of(TextStyle.BOLD))))),
                List.of(),
                null);

        RenderModel model = RenderModelBuilder.build(step, Map.of(), Map.of(), InteractionMode.COMMAND);

        RenderTextBlock.Rich rich = assertInstanceOf(RenderTextBlock.Rich.class, model.textBlocks().get(0));
        assertEquals("Edit #2301", rich.text());
        assertEquals(TextStyle.CODE, rich.entities().get(0).style());
        assertEquals(TextStyle.BOLD, rich.entities().get(1).style());
        assertEquals(0, rich.entities().get(1).offset());
        assertEquals("Edit #2301".length(), rich.entities().get(1).length());
    }

    @Test
    void rendersQuotePreAndMarkedToast() {
        ScenarioStep step = new ScenarioStep(
                List.of(
                        new ScenarioRow(List.of(new ScenarioQuoteItem(
                                ResolvableText.literal("*Note*")))),
                        new ScenarioRow(List.of(new ScenarioPreItem(
                                ResolvableText.literal("GET {0}", List.of(new TextArg.RefArg("id"))),
                                "http"))),
                        new ScenarioRow(List.of(new ScenarioTextItem("Body")))),
                List.of(),
                null);

        RenderModel model = RenderModelBuilder.build(
                List.of(),
                null,
                step,
                Map.of(),
                Map.of("id", "1"),
                InteractionMode.COMMAND,
                null,
                null,
                null,
                null,
                Toast.info(ResolvableText.literal("_Saved_")));

        RenderTextBlock.Quote toast = (RenderTextBlock.Quote) model.textBlocks().get(0);
        assertEquals("Saved", toast.text());
        assertEquals(TextStyle.ITALIC, toast.entities().get(0).style());
        RenderTextBlock.Quote quote = (RenderTextBlock.Quote) model.textBlocks().get(1);
        assertEquals("Note", quote.text());
        assertEquals(TextStyle.BOLD, quote.entities().get(0).style());
        assertEquals(new RenderTextBlock.Pre("GET 1", "http"), model.textBlocks().get(2));
        assertEquals(new RenderTextBlock.Plain("Body"), model.textBlocks().get(3));
    }

    @Test
    void visibleWhenFilledUsesGlobalThenLocal() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(
                        "pause-row",
                        true,
                        new online.digitilius.loom.engine.model.dsl.VisibleWhen(
                                "recurring.status",
                                online.digitilius.loom.engine.model.dsl.VisibleWhen.Operator.FILLED),
                        List.of(new ScenarioTextItem("Pause")))),
                List.of(),
                null
        );

        RenderModel hidden = RenderModelBuilder.build(
                step,
                Map.of("recurring.status", ""),
                Map.of(),
                InteractionMode.COMMAND);
        assertEquals(List.of(), hidden.textBlocks());

        RenderModel shown = RenderModelBuilder.build(
                step,
                Map.of("recurring.status", "ACTIVE"),
                Map.of(),
                InteractionMode.COMMAND);
        assertEquals(List.of(new RenderTextBlock.Plain("Pause")), shown.textBlocks());

        RenderModel localWins = RenderModelBuilder.build(
                step,
                Map.of("recurring.status", ""),
                Map.of("recurring.status", "ACTIVE"),
                InteractionMode.COMMAND);
        assertEquals(List.of(new RenderTextBlock.Plain("Pause")), localWins.textBlocks());
    }

    @Test
    void visibleWhenOverrideStillWins() {
        ScenarioStep step = new ScenarioStep(
                List.of(new ScenarioRow(
                        "pause-row",
                        true,
                        new online.digitilius.loom.engine.model.dsl.VisibleWhen(
                                "recurring.status",
                                online.digitilius.loom.engine.model.dsl.VisibleWhen.Operator.FILLED),
                        List.of(new ScenarioTextItem("Pause")))),
                List.of(),
                null
        );

        RenderModel model = RenderModelBuilder.build(
                step,
                Map.of("recurring.status", "ACTIVE"),
                Map.of("__ui.visible.pause-row", Boolean.FALSE),
                InteractionMode.COMMAND);
        assertEquals(List.of(), model.textBlocks());
    }

    @Test
    void stylesFieldValueWithoutParsingMarkup() {
        ScenarioStep step = new ScenarioStep(List.of(new ScenarioRow(List.of(
                new ScenarioFieldItem(
                        "task.title",
                        ResolvableText.literal("Title"),
                        true,
                        false,
                        null,
                        FieldValueStyle.BOLD)
        ))), List.of(), null);

        RenderModel model = RenderModelBuilder.build(
                step, Map.of(), Map.of("task.title", "*Buy* milk"), InteractionMode.COMMAND);

        assertEquals(boldValue("Title", "*Buy* milk"), model.textBlocks().get(0));
    }

    @Test
    void parsesInlineMarkupOnFieldLabels() {
        ScenarioStep step = new ScenarioStep(List.of(new ScenarioRow(List.of(
                new ScenarioFieldItem(
                        "task.requiresApproval",
                        ResolvableText.literal("*_Approval_*"),
                        true,
                        false,
                        null,
                        FieldValueStyle.BOLD)
        ))), List.of(), null);

        RenderModel model = RenderModelBuilder.build(
                step, Map.of(), Map.of("task.requiresApproval", "Required"), InteractionMode.COMMAND);

        RenderTextBlock.Rich rich = assertInstanceOf(RenderTextBlock.Rich.class, model.textBlocks().get(0));
        assertEquals("Approval: Required", rich.text());
        assertEquals(TextStyle.ITALIC, rich.entities().get(0).style());
        assertEquals(TextStyle.BOLD, rich.entities().get(1).style());
        assertEquals(0, rich.entities().get(0).offset());
        assertEquals("Approval".length(), rich.entities().get(0).length());
        assertEquals(TextStyle.BOLD, rich.entities().get(2).style());
        assertEquals("Approval: ".length(), rich.entities().get(2).offset());
        assertEquals("Required".length(), rich.entities().get(2).length());
    }

    @Test
    void stylesFieldValueAsCode() {
        ScenarioStep step = new ScenarioStep(List.of(new ScenarioRow(List.of(
                new ScenarioFieldItem(
                        "task.number",
                        ResolvableText.literal("Number"),
                        false,
                        false,
                        null,
                        FieldValueStyle.CODE)
        ))), List.of(), null);

        RenderModel model = RenderModelBuilder.build(
                step, Map.of(), Map.of("task.number", "#2301"), InteractionMode.COMMAND);

        assertEquals(
                new RenderTextBlock.Rich("#2301", List.of(new TextEntity(0, 5, TextStyle.CODE))),
                model.textBlocks().get(0));
    }

    @Test
    void rendersQuotedFieldAsLabelAndQuote() {
        ScenarioStep step = new ScenarioStep(List.of(new ScenarioRow(List.of(
                new ScenarioFieldItem(
                        "task.description",
                        ResolvableText.literal("Details"),
                        true,
                        false,
                        null,
                        FieldValueStyle.QUOTE)
        ))), List.of(), null);

        RenderModel model = RenderModelBuilder.build(
                step, Map.of(), Map.of("task.description", "Feed the cat"), InteractionMode.COMMAND);

        assertEquals(List.of(
                new RenderTextBlock.Plain("Details"),
                new RenderTextBlock.Quote("Feed the cat")
        ), model.textBlocks());
    }

    @Test
    void omittedValueStyleRendersLiteralLabelAndValue() {
        ScenarioFieldItem field = new ScenarioFieldItem(
                "task.title",
                ResolvableText.literal("*Title*"),
                true);
        assertEquals(FieldValueStyle.PLAIN, field.valueStyle());
        assertEquals(
                FieldValueStyle.PLAIN,
                new ScenarioFieldItem("task.title", ResolvableText.literal("Title"), true, false, null, null).valueStyle());

        ScenarioStep step = new ScenarioStep(List.of(new ScenarioRow(List.of(field))), List.of(), null);
        RenderModel model = RenderModelBuilder.build(
                step, Map.of(), Map.of("task.title", "*Buy* milk"), InteractionMode.COMMAND);

        assertEquals(List.of(new RenderTextBlock.Plain("*Title*: *Buy* milk")), model.textBlocks());
    }

    @Test
    void plainFieldIgnoresMarkupEscapesAndEntities() {
        ScenarioStep step = new ScenarioStep(List.of(new ScenarioRow(List.of(
                new ScenarioFieldItem(
                        "task.title",
                        ResolvableText.literal("\\*Title\\*"),
                        true,
                        false,
                        null,
                        FieldValueStyle.PLAIN)
        ))), List.of(), null);

        RenderModel model = RenderModelBuilder.build(
                step,
                Map.of(),
                Map.of(
                        "task.title", "Buy",
                        "task.title.entities", "[{\"offset\":0,\"length\":3,\"style\":\"BOLD\"}]"),
                InteractionMode.COMMAND);

        assertEquals(List.of(new RenderTextBlock.Plain("\\*Title\\*: Buy")), model.textBlocks());
    }

    @Test
    void plainFieldWithoutLabelRendersValueOnly() {
        ScenarioStep step = new ScenarioStep(List.of(new ScenarioRow(List.of(
                new ScenarioFieldItem(
                        "task.title",
                        ResolvableText.literal("Title"),
                        false,
                        false,
                        null,
                        FieldValueStyle.PLAIN)
        ))), List.of(), null);

        RenderModel model = RenderModelBuilder.build(
                step, Map.of(), Map.of("task.title", "*Buy*"), InteractionMode.COMMAND);

        assertEquals(List.of(new RenderTextBlock.Plain("*Buy*")), model.textBlocks());
    }

    @Test
    void boldFieldIgnoresStoredEntities() {
        ScenarioStep step = new ScenarioStep(List.of(new ScenarioRow(List.of(
                new ScenarioFieldItem(
                        "task.title",
                        ResolvableText.literal("Title"),
                        true,
                        false,
                        null,
                        FieldValueStyle.BOLD)
        ))), List.of(), null);

        RenderModel model = RenderModelBuilder.build(
                step,
                Map.of(),
                Map.of(
                        "task.title", "Buy",
                        "task.title.entities", "[{\"offset\":0,\"length\":1,\"style\":\"ITALIC\"}]"),
                InteractionMode.COMMAND);

        assertEquals(boldValue("Title", "Buy"), model.textBlocks().get(0));
    }

    @Test
    void quotedFieldAppliesEntitiesFromSourceKey() {
        ScenarioStep step = new ScenarioStep(List.of(new ScenarioRow(List.of(
                new ScenarioFieldItem(
                        "task.description",
                        ResolvableText.literal("Details"),
                        true,
                        false,
                        null,
                        FieldValueStyle.QUOTE)
        ))), List.of(), null);

        RenderModel model = RenderModelBuilder.build(
                step,
                Map.of(),
                Map.of(
                        "task.description", "Feed",
                        "task.description.entities", "[{\"offset\":0,\"length\":4,\"style\":\"BOLD\"}]"),
                InteractionMode.COMMAND);

        assertEquals(List.of(
                new RenderTextBlock.Plain("Details"),
                new RenderTextBlock.Quote("Feed", List.of(new TextEntity(0, 4, TextStyle.BOLD)))
        ), model.textBlocks());
    }

    @Test
    void quotedFieldDropsInvalidEntities() {
        ScenarioStep step = new ScenarioStep(List.of(new ScenarioRow(List.of(
                new ScenarioFieldItem(
                        "task.description",
                        ResolvableText.literal("Details"),
                        true,
                        false,
                        null,
                        FieldValueStyle.QUOTE)
        ))), List.of(), null);

        RenderModel model = RenderModelBuilder.build(
                step,
                Map.of(),
                Map.of("task.description", "Feed the cat", "task.description.entities", "{not json"),
                InteractionMode.COMMAND);

        assertEquals(List.of(
                new RenderTextBlock.Plain("Details"),
                new RenderTextBlock.Quote("Feed the cat")
        ), model.textBlocks());
    }

    @Test
    void quotedFieldWithEmptyValueOmitsQuoteBlock() {
        ScenarioStep step = new ScenarioStep(List.of(new ScenarioRow(List.of(
                new ScenarioFieldItem(
                        "task.description",
                        ResolvableText.literal("Details"),
                        true,
                        false,
                        null,
                        FieldValueStyle.QUOTE)
        ))), List.of(), null);

        RenderModel model = RenderModelBuilder.build(
                step, Map.of(), Map.of("task.description", ""), InteractionMode.COMMAND);

        assertEquals(List.of(new RenderTextBlock.Plain("Details")), model.textBlocks());
        assertEquals(1, model.fields().size());
    }

    private static RenderTextBlock boldValue(String label, String value) {
        String prefix = label.endsWith(":") ? label + " " : label + ": ";
        String plain = prefix + value;
        if (value.isEmpty()) {
            return new RenderTextBlock.Plain(plain);
        }
        return new RenderTextBlock.Rich(plain, List.of(
                new TextEntity(prefix.length(), value.length(), TextStyle.BOLD)));
    }

    private ScenarioStep stepWithInputAndActions() {
        return new ScenarioStep(
                List.of(new ScenarioRow(List.of(new ScenarioTextItem("Create task")))),
                List.of(new ScenarioRow(List.of(new ScenarioButtonItem("Next", null, new GotoAction("points"))))),
                new ScenarioInputDefinition(ScenarioInputType.TEXT, "task.title")
        );
    }
}
