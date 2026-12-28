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
import online.digitilius.loom.engine.engine.format.BooleanFieldFormatter;
import online.digitilius.loom.engine.i18n.ScenarioRenderContext;
import online.digitilius.loom.engine.markup.MarkupParser;
import online.digitilius.loom.engine.model.ActionRender;
import online.digitilius.loom.engine.model.BooleanInputOptions;
import online.digitilius.loom.engine.model.ChoiceOption;
import online.digitilius.loom.engine.model.ChoicePaginationRender;
import online.digitilius.loom.engine.model.FieldRender;
import online.digitilius.loom.engine.model.InputRender;
import online.digitilius.loom.engine.model.InteractionMode;
import online.digitilius.loom.engine.model.PollKind;
import online.digitilius.loom.engine.model.PollRender;
import online.digitilius.loom.engine.model.RenderModel;
import online.digitilius.loom.engine.model.RenderTextBlock;
import online.digitilius.loom.engine.model.ScenarioInputDefinition;
import online.digitilius.loom.engine.model.ScenarioInputType;
import online.digitilius.loom.engine.model.ScenarioStack;
import online.digitilius.loom.engine.model.ScenarioStep;
import online.digitilius.loom.engine.model.ScenarioStepImage;
import online.digitilius.loom.engine.model.Toast;
import online.digitilius.loom.engine.model.dsl.MarkdownSource;
import online.digitilius.loom.engine.model.dsl.PollDefinition;
import online.digitilius.loom.engine.model.dsl.ResolvableText;
import online.digitilius.loom.engine.model.dsl.ScenarioButtonItem;
import online.digitilius.loom.engine.model.dsl.FieldBooleanFormat;
import online.digitilius.loom.engine.model.dsl.FieldValueStyle;
import online.digitilius.loom.engine.model.dsl.ScenarioFieldItem;
import online.digitilius.loom.engine.model.dsl.ScenarioItem;
import online.digitilius.loom.engine.model.dsl.ScenarioMarkdownItem;
import online.digitilius.loom.engine.model.dsl.ScenarioMessageItem;
import online.digitilius.loom.engine.model.dsl.ScenarioPollItem;
import online.digitilius.loom.engine.model.dsl.ScenarioPreItem;
import online.digitilius.loom.engine.model.dsl.ScenarioQuizItem;
import online.digitilius.loom.engine.model.dsl.ScenarioQuoteItem;
import online.digitilius.loom.engine.model.dsl.ScenarioRow;
import online.digitilius.loom.engine.model.dsl.ScenarioSeparatorItem;
import online.digitilius.loom.engine.model.dsl.ScenarioTextItem;
import online.digitilius.loom.engine.model.dsl.ScenarioToastSlotItem;
import online.digitilius.loom.engine.model.text.RichText;
import online.digitilius.loom.engine.model.text.TextEntityJson;
import online.digitilius.loom.engine.model.text.TextStyle;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

final class RenderModelBuilder {

    private RenderModelBuilder() {
    }

    public static InteractionMode deriveMode(
            ScenarioStep step,
            Map<String, Object> globalContext,
            Map<String, Object> localContext
    ) {
        ScenarioInputDefinition input = step.input();
        if (input != null && input.type() != ScenarioInputType.NONE) {
            if (input.commit() != null) {
                if (input.type() == ScenarioInputType.CHOICE || input.type() == ScenarioInputType.BOOLEAN) {
                    return InteractionMode.CHOICE;
                }
                return InteractionMode.INPUT;
            }
            if (!ContextHelper.isFilled(globalContext, localContext, input.target())) {
                if (input.type() == ScenarioInputType.CHOICE || input.type() == ScenarioInputType.BOOLEAN) {
                    return InteractionMode.CHOICE;
                }
                return InteractionMode.INPUT;
            }
        }
        return InteractionMode.COMMAND;
    }

    public static RenderModel build(
            ScenarioStep step,
            Map<String, Object> globalContext,
            Map<String, Object> localContext,
            InteractionMode mode
    ) {
        return build(step, globalContext, localContext, mode, null);
    }

    public static RenderModel build(
            ScenarioStep step,
            Map<String, Object> globalContext,
            Map<String, Object> localContext,
            InteractionMode mode,
            ScenarioRenderContext renderContext
    ) {
        return build(List.of(), step, globalContext, localContext, mode, renderContext, null, null, null);
    }

    public static RenderModel build(
            ScenarioStep step,
            Map<String, Object> globalContext,
            Map<String, Object> localContext,
            InteractionMode mode,
            ScenarioRenderContext renderContext,
            ChoiceOptionsResolver choiceResolver,
            ChoiceProviderContext providerContext
    ) {
        return build(List.of(), step, globalContext, localContext, mode, renderContext, choiceResolver, providerContext, null);
    }

    public static RenderModel build(
            ScenarioStep step,
            Map<String, Object> globalContext,
            Map<String, Object> localContext,
            InteractionMode mode,
            ScenarioRenderContext renderContext,
            ChoiceOptionsResolver choiceResolver,
            ChoiceProviderContext providerContext,
            DefaultValueResolver defaultValueResolver
    ) {
        return build(
                List.of(),
                step,
                globalContext,
                localContext,
                mode,
                renderContext,
                choiceResolver,
                providerContext,
                defaultValueResolver);
    }

    public static RenderModel build(
            List<ScenarioRow> headerRows,
            ScenarioStep step,
            Map<String, Object> globalContext,
            Map<String, Object> localContext,
            InteractionMode mode,
            ScenarioRenderContext renderContext
    ) {
        return build(headerRows, step, globalContext, localContext, mode, renderContext, null, null, null);
    }

    public static RenderModel build(
            List<ScenarioRow> headerRows,
            ScenarioStep step,
            Map<String, Object> globalContext,
            Map<String, Object> localContext,
            InteractionMode mode
    ) {
        return build(headerRows, step, globalContext, localContext, mode, null, null, null, null);
    }

    public static RenderModel build(
            List<ScenarioRow> headerRows,
            ScenarioStep step,
            Map<String, Object> globalContext,
            Map<String, Object> localContext,
            InteractionMode mode,
            ScenarioRenderContext renderContext,
            ChoiceOptionsResolver choiceResolver,
            ChoiceProviderContext providerContext,
            DefaultValueResolver defaultValueResolver
    ) {
        return build(
                headerRows,
                null,
                step,
                globalContext,
                localContext,
                mode,
                renderContext,
                choiceResolver,
                providerContext,
                defaultValueResolver);
    }

    public static RenderModel build(
            List<ScenarioRow> headerRows,
            ScenarioStepImage headerImage,
            ScenarioStep step,
            Map<String, Object> globalContext,
            Map<String, Object> localContext,
            InteractionMode mode,
            ScenarioRenderContext renderContext,
            ChoiceOptionsResolver choiceResolver,
            ChoiceProviderContext providerContext,
            DefaultValueResolver defaultValueResolver
    ) {
        return build(
                headerRows,
                headerImage,
                step,
                globalContext,
                localContext,
                mode,
                renderContext,
                choiceResolver,
                providerContext,
                defaultValueResolver,
                null);
    }

    public static RenderModel build(
            List<ScenarioRow> headerRows,
            ScenarioStepImage headerImage,
            ScenarioStep step,
            Map<String, Object> globalContext,
            Map<String, Object> localContext,
            InteractionMode mode,
            ScenarioRenderContext renderContext,
            ChoiceOptionsResolver choiceResolver,
            ChoiceProviderContext providerContext,
            DefaultValueResolver defaultValueResolver,
            Toast toast
    ) {
        return build(
                headerRows,
                headerImage,
                step,
                globalContext,
                localContext,
                mode,
                renderContext,
                choiceResolver,
                providerContext,
                defaultValueResolver,
                toast,
                null);
    }

    /**
     * Builds the frame: the header rows, then the body rows, then the actions.
     *
     * <p>An inline {@code toast} fills the placeholder of the body when the step declares one. A
     * step without a placeholder gets the quote in front of its first body block and never above
     * the header, which is chrome shared by every step of the frame and must not move when
     * feedback appears.</p>
     *
     * @param stack session whose global context receives the resolved choice page, or {@code null}
     *              when the caller only renders and must not write back
     */
    public static RenderModel build(
            List<ScenarioRow> headerRows,
            ScenarioStepImage headerImage,
            ScenarioStep step,
            Map<String, Object> globalContext,
            Map<String, Object> localContext,
            InteractionMode mode,
            ScenarioRenderContext renderContext,
            ChoiceOptionsResolver choiceResolver,
            ChoiceProviderContext providerContext,
            DefaultValueResolver defaultValueResolver,
            Toast toast,
            ScenarioStack stack
    ) {
        Map<String, Object> renderLocal = localContext == null
                ? new java.util.LinkedHashMap<>()
                : new java.util.LinkedHashMap<>(localContext);
        RenderScope scope = RenderScope.legacyMergedLocal(globalContext, renderLocal);
        List<HeaderSegment> headerParts = headerRows == null || headerRows.isEmpty()
                ? List.of()
                : List.of(new HeaderSegment(headerRows, scope));
        return buildFromHeaderParts(
                headerParts,
                headerImage,
                step,
                scope,
                mode,
                renderContext,
                choiceResolver,
                providerContext,
                defaultValueResolver,
                toast,
                stack);
    }

    static RenderModel buildFromHeaderParts(
            List<HeaderSegment> headerParts,
            ScenarioStepImage headerImage,
            ScenarioStep step,
            RenderScope scope,
            InteractionMode mode,
            ScenarioRenderContext renderContext,
            ChoiceOptionsResolver choiceResolver,
            ChoiceProviderContext providerContext,
            DefaultValueResolver defaultValueResolver,
            Toast toast,
            ScenarioStack stack
    ) {
        List<ScenarioRow> bodyRows = RowVisibility.visibleRows(step.body(), scope);
        List<ScenarioRow> actionSourceRows = RowVisibility.visibleRows(step.actions(), scope);

        InputRender input = buildInputRender(
                step,
                mode,
                scope,
                renderContext,
                choiceResolver,
                providerContext,
                defaultValueResolver,
                stack);

        RichText inlineQuote = null;
        if (toast != null && toast.isInlineRenderable()) {
            inlineQuote = ResolvableTextRenderer.renderRich(
                    toast.message(), scope, renderContext);
        }

        List<RenderTextBlock> textBlocks = new ArrayList<>();
        List<FieldRender> fields = new ArrayList<>();
        boolean[] slotFilled = {false};
        if (headerParts != null) {
            for (HeaderSegment part : headerParts) {
                RenderScope headerScope = part.scope() == null ? scope : part.scope();
                List<ScenarioRow> visibleHeaderRows = RowVisibility.visibleRows(part.rows(), headerScope);
                appendRows(
                        visibleHeaderRows,
                        textBlocks,
                        fields,
                        headerScope,
                        renderContext,
                        null,
                        slotFilled);
            }
        }
        int bodyStart = textBlocks.size();
        appendRows(bodyRows, textBlocks, fields, scope, renderContext, inlineQuote, slotFilled);
        if (inlineQuote != null && !slotFilled[0]) {
            textBlocks.add(bodyStart, RenderTextBlock.quote(inlineQuote));
        }

        List<List<ActionRender>> actionRows = new ArrayList<>();
        for (ScenarioRow row : actionSourceRows) {
            List<ActionRender> rowActions = new ArrayList<>();
            for (ScenarioItem item : row.items()) {
                if (item instanceof ScenarioButtonItem button
                        && RowVisibility.isVisible(
                                button.id(), button.visible(), button.visibleWhen(), scope)) {
                    rowActions.add(new ActionRender(
                            ResolvableTextRenderer.render(
                                    button.text(), scope, renderContext),
                            button.action()));
                }
            }
            if (!rowActions.isEmpty()) {
                actionRows.add(rowActions);
            }
        }

        String imageClasspath = step.image() != null
                ? step.image().classpath()
                : headerImage != null ? headerImage.classpath() : null;
        PollRender poll = resolvePoll(bodyRows, scope, renderContext);
        return new RenderModel(
                textBlocks,
                fields,
                actionRows,
                input,
                mode,
                imageClasspath,
                poll);
    }

    private static PollRender resolvePoll(
            List<ScenarioRow> bodyRows,
            RenderScope scope,
            ScenarioRenderContext renderContext
    ) {
        PollDefinition definition = null;
        for (ScenarioRow row : bodyRows) {
            for (ScenarioItem item : row.items()) {
                if (item instanceof ScenarioPollItem pollItem) {
                    definition = pollItem.poll();
                } else if (item instanceof ScenarioQuizItem quizItem) {
                    definition = quizItem.poll();
                }
            }
        }
        if (definition == null) {
            return null;
        }
        List<String> options = definition.options().stream()
                .map(option -> ResolvableTextRenderer.render(option, scope, renderContext))
                .toList();
        String explanation = definition.explanation() == null
                ? null
                : ResolvableTextRenderer.render(definition.explanation(), scope, renderContext);
        return new PollRender(
                definition.kind(),
                ResolvableTextRenderer.render(definition.question(), scope, renderContext),
                options,
                definition.isAnonymous(),
                definition.allowsMultipleAnswers(),
                definition.correctOptionIndex(),
                explanation);
    }

    private static void appendRows(
            List<ScenarioRow> rows,
            List<RenderTextBlock> textBlocks,
            List<FieldRender> fields,
            RenderScope scope,
            ScenarioRenderContext renderContext,
            RichText inlineQuote,
            boolean[] slotFilled
    ) {
        for (ScenarioRow row : rows) {
            RichText line = RichText.EMPTY;
            for (ScenarioItem item : row.items()) {
                if (item instanceof ScenarioMarkdownItem markdownItem) {
                    flushLine(line, textBlocks);
                    line = RichText.EMPTY;
                    resolveMarkdownClasspath(markdownItem, scope)
                            .ifPresent(classpath -> textBlocks.add(new RenderTextBlock.Markdown(classpath)));
                } else if (item instanceof ScenarioQuoteItem quoteItem) {
                    flushLine(line, textBlocks);
                    line = RichText.EMPTY;
                    textBlocks.add(RenderTextBlock.quote(ResolvableTextRenderer.renderRich(
                            quoteItem.text(), scope, renderContext)));
                } else if (item instanceof ScenarioPreItem preItem) {
                    flushLine(line, textBlocks);
                    line = RichText.EMPTY;
                    textBlocks.add(new RenderTextBlock.Pre(
                            ResolvableTextRenderer.render(
                                    preItem.text(), scope, renderContext),
                            preItem.language()));
                } else if (item instanceof ScenarioTextItem textItem) {
                    line = line.concat(ResolvableTextRenderer.renderRich(
                            textItem.text(), scope, renderContext)
                            .withStyles(textItem.format()));
                } else if (item instanceof ScenarioMessageItem messageItem) {
                    line = line.concat(ResolvableTextRenderer.renderRich(
                            messageItem.text(), scope, renderContext)
                            .withStyles(messageItem.format()));
                } else if (item instanceof ScenarioFieldItem fieldItem) {
                    if (fieldItem.hideWhenEmpty()
                            && !scope.isFilled(fieldItem.source())) {
                        continue;
                    }
                    Object raw = scope.get(fieldItem.source());
                    String value = resolveFieldValue(
                            raw, fieldItem, scope, renderContext);
                    String label = resolveFieldLabel(fieldItem, scope, renderContext);
                    FieldRender fieldRender = new FieldRender(label, value, fieldItem.showLabel());
                    fields.add(fieldRender);
                    if (fieldItem.valueStyle() == FieldValueStyle.QUOTE) {
                        flushLine(line, textBlocks);
                        line = RichText.EMPTY;
                        Object entitiesRaw = scope.get(fieldItem.source() + ".entities");
                        String entitiesJson = entitiesRaw == null ? "" : entitiesRaw.toString();
                        appendQuotedField(fieldRender, textBlocks, entitiesJson);
                    } else {
                        line = line.concat(formatField(fieldRender, fieldItem.valueStyle()));
                    }
                } else if (item instanceof ScenarioSeparatorItem separator) {
                    if (separator.repeat() > 0) {
                        line = line.concat(RichText.plain(separator.symbol().repeat(separator.repeat())));
                    }
                } else if (item instanceof ScenarioToastSlotItem) {
                    flushLine(line, textBlocks);
                    line = RichText.EMPTY;
                    if (inlineQuote != null) {
                        textBlocks.add(RenderTextBlock.quote(inlineQuote));
                        slotFilled[0] = true;
                    }
                } else if (item instanceof ScenarioPollItem || item instanceof ScenarioQuizItem) {
                    // Native poll/quiz is rendered by the platform adapter.
                }
            }
            flushLine(line, textBlocks);
        }
    }

    private static void flushLine(RichText line, List<RenderTextBlock> textBlocks) {
        if (line == null || line.isEmpty()) {
            return;
        }
        RenderTextBlock block = RenderTextBlock.line(line);
        if (block != null) {
            textBlocks.add(block);
        }
    }

    private static Optional<String> resolveMarkdownClasspath(
            ScenarioMarkdownItem markdownItem,
            RenderScope scope
    ) {
        MarkdownSource source = markdownItem.source();
        if (source instanceof MarkdownSource.Literal literal) {
            return Optional.of(literal.classpath());
        }
        if (source instanceof MarkdownSource.Ref ref) {
            Object value = scope.get(ref.key());
            if (value == null) {
                return Optional.empty();
            }
            String classpath = String.valueOf(value).trim();
            if (classpath.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(classpath);
        }
        return Optional.empty();
    }

    private static InputRender buildInputRender(
            ScenarioStep step,
            InteractionMode mode,
            RenderScope scope,
            ScenarioRenderContext renderContext,
            ChoiceOptionsResolver choiceResolver,
            ChoiceProviderContext providerContext,
            DefaultValueResolver defaultValueResolver,
            ScenarioStack stack
    ) {
        ScenarioInputDefinition inputDef = step.input();
        if (inputDef == null || inputDef.type() == ScenarioInputType.NONE) {
            return null;
        }
        Map<String, Object> session = scope.session();
        Map<String, Object> frame = scope.frameWithoutOverlay();
        Object initialValue = resolveInitialValue(inputDef, session, frame, defaultValueResolver);
        if (mode == InteractionMode.COMMAND) {
            return new InputRender(inputDef.type(), inputDef.target(), null, initialValue);
        }
        String promptMessage = inputDef.prompt() != null
                ? ResolvableTextRenderer.render(inputDef.prompt(), scope, renderContext)
                : null;
        if (inputDef.type() == ScenarioInputType.CHOICE) {
            List<ChoiceOption> allOptions = List.of();
            ChoiceProviderContext resolveContext = providerContext;
            long totalOptions = 0L;
            if (choiceResolver != null && providerContext != null) {
                if (inputDef.pagination() != null) {
                    totalOptions = choiceResolver.count(inputDef, providerContext);
                    int pageSize = ChoicePagination.resolvePageSize(
                            session, frame, inputDef.pagination().pageSizeKey());
                    int page = ChoicePagination.clampPage(
                            ChoicePagination.resolvePage(
                                    session, frame, inputDef.pagination().pageKey()),
                            ChoicePagination.clampTotal(totalOptions),
                            pageSize);
                    resolveContext = ChoiceProviderContexts.withPage(providerContext, page, pageSize);
                }
                allOptions = choiceResolver.resolve(inputDef, resolveContext);
                if (inputDef.pagination() == null) {
                    totalOptions = allOptions.size();
                }
            }
            List<ChoiceOption> options = allOptions;
            ChoicePaginationRender paginationRender = null;
            if (inputDef.pagination() != null) {
                ChoicePagination.PaginatedChoice paginated = ChoicePagination.paginate(
                        inputDef.pagination(),
                        allOptions,
                        totalOptions,
                        session,
                        frame,
                        renderContext);
                options = paginated.pageOptions();
                paginationRender = paginated.paginationRender();
                syncPage(stack, session, frame, inputDef.pagination().pageKey(), paginated.page());
                ChoicePagination.syncPageMetadata(
                        scope.overlay(),
                        inputDef.pagination().pageKey(),
                        paginated);
            }
            String emptyMessage = null;
            if ((inputDef.pagination() != null ? totalOptions == 0 : allOptions.isEmpty())
                    && inputDef.emptyState() != null) {
                emptyMessage = ResolvableTextRenderer.render(
                        inputDef.emptyState(), scope, renderContext);
            }
            return new InputRender(
                    inputDef.type(),
                    inputDef.target(),
                    options,
                    initialValue,
                    promptMessage,
                    inputDef.promptFormat(),
                    emptyMessage,
                    inputDef.emptyStateFormat(),
                    paginationRender);
        }
        if (inputDef.type() == ScenarioInputType.BOOLEAN) {
            return new InputRender(
                    inputDef.type(),
                    inputDef.target(),
                    BooleanInputOptions.OPTIONS,
                    initialValue,
                    promptMessage,
                    inputDef.promptFormat(),
                    null,
                    List.of(),
                    null);
        }
        return new InputRender(
                inputDef.type(),
                inputDef.target(),
                null,
                initialValue,
                promptMessage,
                inputDef.promptFormat(),
                null,
                List.of(),
                null);
    }

    /**
     * Prefill only. Never writes into context. Not used by submit / transition logic.
     */
    private static Object resolveInitialValue(
            ScenarioInputDefinition inputDef,
            Map<String, Object> globalContext,
            Map<String, Object> localContext,
            DefaultValueResolver defaultValueResolver
    ) {
        if (ContextHelper.isFilled(globalContext, localContext, inputDef.target())) {
            return ContextHelper.resolveObject(globalContext, localContext, inputDef.target());
        }
        if (inputDef.defaultValue() == null || defaultValueResolver == null) {
            return null;
        }
        return defaultValueResolver.resolve(inputDef.defaultValue());
    }

    private static String resolveFieldLabel(
            ScenarioFieldItem fieldItem,
            RenderScope scope,
            ScenarioRenderContext renderContext
    ) {
        if (fieldItem.labelText() != null) {
            return ResolvableTextRenderer.render(
                    fieldItem.labelText(), scope, renderContext);
        }
        return fieldItem.source();
    }

    private static String resolveFieldValue(
            Object raw,
            ScenarioFieldItem fieldItem,
            RenderScope scope,
            ScenarioRenderContext renderContext
    ) {
        FieldBooleanFormat customFormat = fieldItem.booleanFormat();
        if (customFormat != null) {
            return BooleanFieldFormatter.format(
                    raw, customFormat, fieldItem.source(), renderContext);
        }
        if (raw instanceof Boolean || isBooleanKeyPresent(scope, fieldItem.source(), raw)) {
            return BooleanFieldFormatter.format(
                    raw, FieldBooleanFormat.defaults(), fieldItem.source(), renderContext);
        }
        return raw == null ? "" : raw.toString();
    }

    private static boolean isBooleanKeyPresent(RenderScope scope, String key, Object raw) {
        return raw == null && scope != null && (scope.step().containsKey(key)
                || scope.scenario().containsKey(key)
                || scope.session().containsKey(key)
                || scope.overlay().containsKey(key));
    }

    private static void appendQuotedField(
            FieldRender field,
            List<RenderTextBlock> textBlocks,
            String entitiesJson
    ) {
        if (field.showLabel() && field.label() != null && !field.label().isBlank()) {
            RenderTextBlock label = RenderTextBlock.line(MarkupParser.parse(field.label()));
            if (label != null) {
                textBlocks.add(label);
            }
        }
        if (field.value() == null || field.value().isEmpty()) {
            return;
        }
        var entities = TextEntityJson.parse(entitiesJson, field.value().length());
        RichText quoted = entities.isEmpty()
                ? RichText.plain(field.value())
                : new RichText(field.value(), entities);
        textBlocks.add(RenderTextBlock.quote(quoted));
    }

    private static RichText formatField(FieldRender field, FieldValueStyle valueStyle) {
        if (valueStyle == FieldValueStyle.PLAIN) {
            return RichText.plain(plainFieldLine(field));
        }
        TextStyle style = valueStyle == FieldValueStyle.CODE ? TextStyle.CODE : TextStyle.BOLD;
        RichText value = RichText.styled(field.value(), style);
        if (!field.showLabel()) {
            return value;
        }
        RichText labelText = MarkupParser.parse(field.label());
        String separator = labelText.plain().endsWith(":") ? " " : ": ";
        return labelText.concat(RichText.plain(separator)).concat(value);
    }

    private static String plainFieldLine(FieldRender field) {
        if (!field.showLabel()) {
            return field.value();
        }
        String label = field.label();
        String separator = label.endsWith(":") ? " " : ": ";
        return label + separator + field.value();
    }

    private static void syncPage(
            ScenarioStack stack,
            Map<String, Object> globalContext,
            Map<String, Object> localContext,
            String pageKey,
            int page
    ) {
        if (stack == null || stack.isEmpty() || pageKey == null || pageKey.isBlank()) {
            return;
        }
        Object current = ContextHelper.resolveObject(globalContext, localContext, pageKey);
        if (current != null) {
            try {
                if (Integer.parseInt(current.toString()) == page) {
                    return;
                }
            } catch (NumberFormatException ignored) {
                // fall through and overwrite
            }
        }
        stack.top().putStep(pageKey, page);
    }
}
