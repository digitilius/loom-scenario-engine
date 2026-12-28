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
import online.digitilius.loom.engine.context.ContextResolver;
import online.digitilius.loom.engine.choice.ChoiceProviderContext;
import online.digitilius.loom.engine.choice.CountContext;
import online.digitilius.loom.engine.choice.Countable;
import online.digitilius.loom.engine.engine.defaults.DefaultValueResolver;
import online.digitilius.loom.engine.i18n.ScenarioRenderContext;
import online.digitilius.loom.engine.input.InputParserRegistry;
import online.digitilius.loom.engine.input.ParseResult;
import online.digitilius.loom.engine.validation.InputValidatorRegistry;
import online.digitilius.loom.engine.validation.ValidationResult;
import online.digitilius.loom.engine.model.ActionRender;
import online.digitilius.loom.engine.model.InputRender;
import online.digitilius.loom.engine.model.InteractionMode;
import online.digitilius.loom.engine.model.RenderModel;
import online.digitilius.loom.engine.model.BooleanInputOptions;
import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.model.ScenarioInputDefinition;
import online.digitilius.loom.engine.model.ScenarioInputType;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import online.digitilius.loom.engine.model.ScenarioStep;
import online.digitilius.loom.engine.model.ScenarioStepImage;
import online.digitilius.loom.engine.model.Toast;
import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.model.dsl.ResolvableText;
import online.digitilius.loom.engine.model.dsl.ScenarioRow;
import online.digitilius.loom.engine.model.action.GotoAction;
import online.digitilius.loom.engine.model.action.ScenarioAction;
import online.digitilius.loom.engine.load.ScenarioLoadRegistry;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.render.ResumeDecision;
import online.digitilius.loom.engine.render.ScenarioRenderer;
import online.digitilius.loom.engine.render.ScriptExhaustedException;
import online.digitilius.loom.engine.store.ScenarioStore;

import java.io.IOException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Stateful runtime for one scenario adapter context.
 *
 * <p>Adapters submit {@link InputEvent input events} through {@link #dispatch(InputEvent)}
 * and render the returned {@link EngineResult}. Calls for the same runtime instance are
 * serialized internally.</p>
 */
public class ScenarioEngine {

    /**
     * Message key stored in {@code error.message} after input parsing fails. The engine resolves it
     * through the {@link online.digitilius.loom.engine.i18n.ScenarioMessageResolver}
     * of the adapter render context.
     */
    public static final String PARSE_ERROR_MESSAGE_KEY = "scenario.input.parse-error";

    /**
     * Fallback text stored in {@code error.message} when the adapter exposes no render context, no
     * message resolver or no translation for {@link #PARSE_ERROR_MESSAGE_KEY}. Hosts with i18n should
     * translate the key instead of relying on this literal; it stays public so hosts without i18n can
     * keep matching on the exact string the engine writes.
     */
    public static final String PARSE_ERROR_MESSAGE = "Invalid input";

    /**
     * Message key stored in {@code error.message} after a handler throws. The exception
     * itself is delivered only to {@link ScenarioDiagnostics}.
     */
    public static final String HANDLER_FAILED_MESSAGE_KEY = "scenario.handler.failed";

    /**
     * Fallback text stored in {@code error.message} when a handler throws and the key
     * cannot be resolved.
     */
    public static final String HANDLER_FAILED_MESSAGE = "Something went wrong";

    /**
     * Message key stored in {@code error.message} when an invoke names no handler.
     */
    public static final String UNKNOWN_ACTION_MESSAGE_KEY = "scenario.action.unknown";

    /**
     * Fallback text stored in {@code error.message} when {@link #UNKNOWN_ACTION_MESSAGE_KEY}
     * cannot be resolved.
     */
    public static final String UNKNOWN_ACTION_MESSAGE = "This action is not available";

    /**
     * Message key for the generic error toast after a loader failure (spec §5.10).
     */
    public static final String GENERIC_ERROR_MESSAGE_KEY = "scenario.error.generic";

    /**
     * Fallback text when {@link #GENERIC_ERROR_MESSAGE_KEY} cannot be resolved.
     */
    public static final String GENERIC_ERROR_MESSAGE = "Something went wrong. Please try again.";

    private final ScenarioRegistry registry;
    private final ScenarioStore store;
    private final ScenarioTransitionAlgorithm transitionAlgorithm;
    private final ScenarioAdapterContext adapterContext;
    private final ChoiceOptionsResolver choiceOptionsResolver;
    private final InputParserRegistry inputParserRegistry;
    private final InputValidatorRegistry inputValidatorRegistry;
    private final DefaultValueResolver defaultValueResolver;
    private final InstanceGuard instanceGuard;
    private final List<Countable> countables;
    private final ScenarioDiagnostics diagnostics;
    private final ScenarioLoadRegistry loadRegistry;
    private ScenarioStack stack;
    private FrameFeedback frameFeedback = FrameFeedback.NONE;
    private RenderOverlay renderOverlay;

    /**
     * Creates an engine without additional action counters.
     */
    public ScenarioEngine(
            ScenarioRegistry registry,
            ScenarioStore store,
            ScenarioTransitionAlgorithm transitionAlgorithm,
            ScenarioAdapterContext adapterContext,
            ChoiceOptionsResolver choiceOptionsResolver,
            InputParserRegistry inputParserRegistry,
            InputValidatorRegistry inputValidatorRegistry
    ) {
        this(
                registry,
                store,
                transitionAlgorithm,
                adapterContext,
                choiceOptionsResolver,
                inputParserRegistry,
                inputValidatorRegistry,
                List.of());
    }

    /**
     * Creates an engine with all runtime collaborators.
     */
    public ScenarioEngine(
            ScenarioRegistry registry,
            ScenarioStore store,
            ScenarioTransitionAlgorithm transitionAlgorithm,
            ScenarioAdapterContext adapterContext,
            ChoiceOptionsResolver choiceOptionsResolver,
            InputParserRegistry inputParserRegistry,
            InputValidatorRegistry inputValidatorRegistry,
            List<Countable> countables
    ) {
        this(
                registry,
                store,
                transitionAlgorithm,
                adapterContext,
                choiceOptionsResolver,
                inputParserRegistry,
                inputValidatorRegistry,
                countables,
                ScenarioDiagnostics.noop(),
                new ScenarioLoadRegistry());
    }

    /**
     * Creates an engine with host diagnostics. {@code diagnostics} may be {@code null}
     * (treated as a no-op).
     */
    public ScenarioEngine(
            ScenarioRegistry registry,
            ScenarioStore store,
            ScenarioTransitionAlgorithm transitionAlgorithm,
            ScenarioAdapterContext adapterContext,
            ChoiceOptionsResolver choiceOptionsResolver,
            InputParserRegistry inputParserRegistry,
            InputValidatorRegistry inputValidatorRegistry,
            List<Countable> countables,
            ScenarioDiagnostics diagnostics
    ) {
        this(
                registry,
                store,
                transitionAlgorithm,
                adapterContext,
                choiceOptionsResolver,
                inputParserRegistry,
                inputValidatorRegistry,
                countables,
                diagnostics,
                new ScenarioLoadRegistry());
    }

    /**
     * Creates an engine with diagnostics and the loader registry used at render time.
     */
    public ScenarioEngine(
            ScenarioRegistry registry,
            ScenarioStore store,
            ScenarioTransitionAlgorithm transitionAlgorithm,
            ScenarioAdapterContext adapterContext,
            ChoiceOptionsResolver choiceOptionsResolver,
            InputParserRegistry inputParserRegistry,
            InputValidatorRegistry inputValidatorRegistry,
            List<Countable> countables,
            ScenarioDiagnostics diagnostics,
            ScenarioLoadRegistry loadRegistry
    ) {
        this.registry = registry;
        this.store = store;
        this.transitionAlgorithm = transitionAlgorithm;
        this.adapterContext = adapterContext;
        this.choiceOptionsResolver = choiceOptionsResolver;
        this.inputParserRegistry = inputParserRegistry;
        this.inputValidatorRegistry = inputValidatorRegistry;
        this.countables = List.copyOf(countables == null ? List.of() : countables);
        this.diagnostics = diagnostics == null ? ScenarioDiagnostics.noop() : diagnostics;
        this.loadRegistry = loadRegistry == null ? new ScenarioLoadRegistry() : loadRegistry;

        this.defaultValueResolver = new DefaultValueResolver(Clock.systemDefaultZone());
        this.instanceGuard = new InstanceGuard();
    }


    /**
     * Applies an input event and returns either a render model or a completion signal.
     *
     * @param event adapter input event
     * @return next engine result
     */
    public EngineResult dispatch(InputEvent event) {
        return instanceGuard.execute(
                adapterContext.runtimeContext().instanceId(),
                () -> observeDispatch(() -> registry.pinDeployed(() -> dispatchLocked(event)))
        );
    }

    /**
     * Runs the blocking renderer loop until the scenario completes.
     *
     * @param renderer renderer and input source
     * @throws IOException when the renderer cannot read or display data
     */
    public void run(ScenarioRenderer renderer) throws IOException {
        stack = startup(renderer);
        registry.pinDeployed(() -> transitionAlgorithm.bootstrapEnter(stack, adapterContext));
        EngineResult result = observeDispatch(() -> registry.pinDeployed(
                () -> dispatchLocked(new InputEvent.SystemEvent.Render())));
        while (!(result instanceof EngineResult.Done)) {
            EngineResult.Render render = (EngineResult.Render) result;
            renderer.display(render.model());

            InputEvent nextEvent;
            try {
                nextEvent = switch (render.model().interactionMode()) {
                    case INPUT -> new InputEvent.TextInput(renderer.readInput(render.model()));
                    case CHOICE -> {
                        RenderModel model = render.model();
                        InputRender input = model.input();
                        if (input != null
                                && (input.options() == null || input.options().isEmpty())) {
                            yield new InputEvent.CallbackInput(renderer.readAction(render.model()));
                        }
                        String target = input == null ? null : input.target();
                        yield new InputEvent.ChoiceInput(target, renderer.readChoice(render.model()));
                    }
                    case COMMAND -> new InputEvent.CallbackInput(renderer.readAction(render.model()));
                };
            } catch (ScriptExhaustedException endOfScript) {
                return;
            }
            result = observeDispatch(() -> registry.pinDeployed(() -> dispatchLocked(nextEvent)));
        }
    }

    private EngineResult observeDispatch(Supplier<EngineResult> body) {
        try {
            return body.get();
        } finally {
            notifyDispatchEnd();
        }
    }

    private EngineResult dispatchLocked(InputEvent event) {
        ensureStackLoaded();
        notifyDispatchStart();
        renderOverlay = new RenderOverlay(
                registry,
                loadRegistry,
                stack,
                adapterContext,
                diagnostics,
                dispatchContext());
        try {
            return dispatchLockedBody(event);
        } finally {
            renderOverlay = null;
        }
    }

    private EngineResult dispatchLockedBody(InputEvent event) {
        if (event instanceof InputEvent.SystemEvent.Render) {
            return renderCurrent();
        }
        if (event instanceof InputEvent.TextInput text) {
            return withDismissInbound(text, handleTextInput(text));
        }
        if (event instanceof InputEvent.CallbackInput callback) {
            return handleCallback(callback);
        }
        if (event instanceof InputEvent.ChoiceInput choice) {
            return handleChoiceInput(choice);
        }
        throw new IllegalArgumentException("Unknown event: " + event);
    }

    private EngineResult handleTextInput(InputEvent.TextInput text) {
        ScenarioStep step = currentStep().orElse(null);

        if (step == null || step.input() == null) {
            return renderCurrent();
        }

        InteractionMode mode = RenderModelBuilder.deriveMode(
                step,
                stack.globalContext(),
                frameLocal());
        if (mode != InteractionMode.INPUT) {
            return renderCurrent();
        }
        ScenarioInputDefinition input = step.input();

        ParseResult result = inputParserRegistry.require(input.type()).parse(text.value());

        if (result instanceof ParseResult.Empty) {
            persist(stack);
            return renderCurrent();
        }
        if (result instanceof ParseResult.Failure) {
            stack.putGlobal("error.message", parseErrorMessage());
            notifyFailure(ScenarioFailure.Kind.PARSE, PARSE_ERROR_MESSAGE_KEY, null);
            persist(stack);
            return renderCurrent();
        }
        ParseResult.Success success = (ParseResult.Success) result;
        if (input.validation() != null) {
            ValidationResult validationResult =
                    inputValidatorRegistry.require(input.type()).validate(success.value(), input.validation());
            if (validationResult instanceof ValidationResult.Failure failure) {
                stack.putGlobal("error.message", failure.errorKey());
                notifyFailure(ScenarioFailure.Kind.VALIDATION, failure.errorKey(), null);
                persist(stack);
                return renderCurrent();
            }
        }
        clearParseError();
        if (input.commit() == null) {
            stack.top().putLocal(input.target(), success.value());
            String textEntities = text.textEntities();
            stack.top().putLocal(input.target() + ".entities", textEntities == null ? "" : textEntities);
            rememberFeedback(transitionAlgorithm.advanceAfterInput(stack, adapterContext));
        } else {
            rememberFeedback(transitionAlgorithm.advanceAfterInput(stack, adapterContext, success.value()));
        }

        persist(stack);
        return renderCurrent();
    }

    private EngineResult handleChoiceInput(InputEvent.ChoiceInput choice) {
        ScenarioStep step = currentStep().orElse(null);
        if (step == null || step.input() == null) {
            return renderCurrent();
        }
        ScenarioInputDefinition input = step.input();
        ScenarioInputType type = input.type();
        if (type != ScenarioInputType.CHOICE && type != ScenarioInputType.BOOLEAN) {
            return renderCurrent();
        }
        if (choice.target() == null || !choice.target().equals(input.target())) {
            return renderCurrent();
        }
        InteractionMode mode = RenderModelBuilder.deriveMode(
                step,
                stack.globalContext(),
                frameLocal());
        if (mode != InteractionMode.CHOICE) {
            return renderCurrent();
        }

        Object valueToStore;
        if (type == ScenarioInputType.BOOLEAN) {
            Optional<Boolean> converted = BooleanInputOptions.parse(choice.value());
            if (converted.isEmpty()) {
                return renderCurrent();
            }
            valueToStore = converted.get();
        } else {
            if (choiceOptionsResolver == null) {
                return renderCurrent();
            }
            if (ChoicePagination.isPageNavigation(choice.value())) {
                return handleChoicePageNavigation(step, input, choice.value());
            }
            ChoiceProviderContext providerContext =
                    buildProviderContext(step, renderOverlay.scopeForTopFrame());
            List<online.digitilius.loom.engine.model.ChoiceOption> options;
            if (input.pagination() != null) {
                ChoiceProviderContext paged = pagedProviderContext(input, providerContext);
                List<online.digitilius.loom.engine.model.ChoiceOption> resolved =
                        choiceOptionsResolver.resolve(input, paged);
                ScenarioRenderContext renderContext = ScenarioRenderContexts.fromAdapterContext(adapterContext);
                options = ChoicePagination.paginate(
                        input.pagination(),
                        resolved,
                        choiceOptionsResolver.count(input, providerContext),
                        stack.globalContext(),
                        frameLocal(),
                        renderContext).pageOptions();
            } else {
                options = choiceOptionsResolver.resolve(input, providerContext);
            }
            if (!choiceOptionsResolver.isValidSelection(choice.value(), options)) {
                return renderCurrent();
            }
            valueToStore = choice.value();
        }

        if (input.details() != null && type == ScenarioInputType.CHOICE) {
            rememberFeedback(FrameFeedback.NONE);
            ChoiceDetailsNavigation.apply(stack, input, valueToStore, transitionAlgorithm, adapterContext);
        } else if (input.commit() == null) {
            stack.top().putLocal(input.target(), valueToStore);
            rememberFeedback(transitionAlgorithm.advanceAfterInput(stack, adapterContext));
        } else {
            rememberFeedback(transitionAlgorithm.advanceAfterInput(stack, adapterContext, valueToStore));
        }
        persist(stack);
        renderOverlay.invalidateCachedOverlays();
        return renderCurrent();
    }

    private EngineResult handleCallback(InputEvent.CallbackInput callback) {
        ScenarioAction action = callback.action();
        if (action == null) {
            throw new IllegalArgumentException(
                    "CallbackInput carries no action at " + currentLocation()
                            + "; the adapter must map the callback payload to a ScenarioAction");
        }
        rememberFeedback(transitionAlgorithm.transitionReturningFeedback(stack, action, adapterContext));
        persist(stack);
        return renderCurrent();
    }

    private void rememberFeedback(FrameFeedback feedback) {
        this.frameFeedback = feedback == null ? FrameFeedback.NONE : feedback;
    }

    private EngineResult renderCurrent() {
        if (stack.isEmpty()) {
            return new EngineResult.Done();
        }
        ScenarioInstance instance = stack.top();
        ScenarioDefinition definition = registry.require(instance.scenarioId());
        ScenarioStep step = definition.steps().get(instance.stepId());
        if (step == null) {
            throw new ScenarioRuntimeException("Unknown step " + instance.stepId()
                    + " in scenario " + instance.scenarioId()
                    + "; persisted state no longer matches the definition and the host must clear it");
        }
        InteractionMode mode = RenderModelBuilder.deriveMode(
                step,
                stack.globalContext(),
                frameLocal());
        ScenarioRenderContext renderContext = ScenarioRenderContexts.fromAdapterContext(adapterContext);
        ChoiceProviderContext handlerProviderContext =
                buildProviderContext(step, handlerScopeForTopFrame());
        EngineResult autoSelected = maybeAutoSelectSingleChoice(step, mode, handlerProviderContext);
        if (autoSelected != null) {
            return autoSelected;
        }
        RenderScope bodyScope = renderOverlay.scopeForTopFrame();
        ChoiceProviderContext providerContext = buildProviderContext(step, bodyScope);
        List<HeaderSegment> headerSegments = resolveHeaderSegments(stack);
        ScenarioStepImage headerImage = resolveHeaderImage(stack);
        FrameFeedback feedback = this.frameFeedback;
        if (renderOverlay.anyLoaderFailed()) {
            feedback = mergeLoaderErrorToast(feedback);
        }
        RenderModel model = applyActionCounts(
                RenderModelBuilder.buildFromHeaderParts(
                        headerSegments,
                        headerImage,
                        step,
                        bodyScope,
                        mode,
                        renderContext,
                        choiceOptionsResolver,
                        providerContext,
                        defaultValueResolver,
                        feedback.toast(),
                        stack
                ),
                providerContext);
        List<HostEffect> effects = feedbackEffects(feedback, bodyScope, renderContext);
        this.frameFeedback = feedback.afterRender();
        return new EngineResult.Render(
                model,
                adapterContext.runtimeContext().instanceId(),
                effects
        );
    }

    private FrameFeedback mergeLoaderErrorToast(FrameFeedback feedback) {
        Toast loaderToast = Toast.error(ResolvableText.key(GENERIC_ERROR_MESSAGE_KEY));
        if (feedback == null || feedback.isEmpty()) {
            return FrameFeedback.from(ControllerResult.stay().withToast(loaderToast));
        }
        if (feedback.toast() != null) {
            return feedback;
        }
        return new FrameFeedback(loaderToast, feedback.sticker());
    }

    private List<HostEffect> feedbackEffects(
            FrameFeedback feedback,
            RenderScope scope,
            ScenarioRenderContext renderContext
    ) {
        if (feedback == null || feedback.isEmpty()) {
            return List.of();
        }
        List<HostEffect> effects = new ArrayList<>();
        Toast toast = feedback.toast();
        if (toast != null) {
            String text = ResolvableTextRenderer.render(
                    toast.message(), scope, renderContext);
            if (text.equals(GENERIC_ERROR_MESSAGE_KEY)) {
                text = genericErrorMessage();
            }
            if (toast.channel() == Toast.Channel.CALLBACK) {
                effects.add(new HostEffect.CallbackToast(text));
            } else if (toast.channel() == Toast.Channel.BUBBLE) {
                effects.add(new HostEffect.BubbleToast(text, toast.ttl()));
            }
        }
        if (feedback.sticker() != null) {
            effects.add(new HostEffect.ShowSticker(feedback.sticker()));
        }
        return List.copyOf(effects);
    }

    private RenderModel applyActionCounts(RenderModel model, ChoiceProviderContext providerContext) {
        if (countables.isEmpty()) {
            return model;
        }
        CountContext countContext = new CountContext(providerContext);
        List<List<ActionRender>> rows = new ArrayList<>();
        boolean changed = false;
        for (List<ActionRender> row : model.actionRows()) {
            List<ActionRender> newRow = new ArrayList<>(row.size());
            for (ActionRender actionRender : row) {
                ActionRender counted = applyCount(actionRender, countContext);
                changed |= counted != actionRender;
                newRow.add(counted);
            }
            rows.add(newRow);
        }
        if (!changed) {
            return model;
        }
        return new RenderModel(
                model.textBlocks(),
                model.fields(),
                rows,
                model.input(),
                model.interactionMode(),
                model.imageClasspath(),
                model.poll());
    }

    private ActionRender applyCount(ActionRender actionRender, CountContext countContext) {
        ScenarioAction action = actionRender.action();
        if (action == null || !action.count()) {
            return actionRender;
        }
        for (Countable countable : countables) {
            try {
                if (countable.supports(action, countContext)) {
                    long n = countable.count(action, countContext);
                    return new ActionRender(actionRender.text() + " (" + n + ")", action);
                }
            } catch (RuntimeException ex) {
                throw new ScenarioRuntimeException("Countable " + countable.getClass().getName()
                        + " failed for action " + action + " at " + currentLocation(), ex);
            }
        }
        return actionRender;
    }

    private String currentLocation() {
        if (stack == null || stack.isEmpty()) {
            return "an empty scenario stack";
        }
        ScenarioInstance instance = stack.top();
        return "scenario " + instance.scenarioId() + " step " + instance.stepId();
    }

    private String parseErrorMessage() {
        return ScenarioUiMessages.resolve(adapterContext, PARSE_ERROR_MESSAGE_KEY, PARSE_ERROR_MESSAGE);
    }

    private String genericErrorMessage() {
        return ScenarioUiMessages.resolve(adapterContext, GENERIC_ERROR_MESSAGE_KEY, GENERIC_ERROR_MESSAGE);
    }

    private void notifyDispatchStart() {
        try {
            diagnostics.onDispatchStart(dispatchContext());
        } catch (RuntimeException ignored) {
            // A host listener must not change dispatch.
        }
    }

    private void notifyDispatchEnd() {
        try {
            diagnostics.onDispatchEnd(dispatchContext());
        } catch (RuntimeException ignored) {
            // A host listener must not change dispatch.
        }
    }

    private void notifyFailure(ScenarioFailure.Kind kind, String failMessage, Throwable cause) {
        try {
            ScenarioInstance top = stack == null || stack.isEmpty() ? null : stack.top();
            diagnostics.onFailure(new ScenarioFailure(
                    kind,
                    adapterContext.runtimeContext().instanceId(),
                    top == null ? null : top.scenarioId(),
                    top == null ? null : top.stepId(),
                    failMessage,
                    cause));
        } catch (RuntimeException ignored) {
            // A host listener must not change dispatch.
        }
    }

    private ScenarioDispatchContext dispatchContext() {
        ScenarioRuntimeContext runtime = adapterContext.runtimeContext();
        String scenarioId = null;
        String stepId = null;
        if (stack != null && !stack.isEmpty()) {
            ScenarioInstance top = stack.top();
            scenarioId = top.scenarioId();
            stepId = top.stepId();
        }
        return new ScenarioDispatchContext(
                runtime.instanceId(),
                scenarioId,
                stepId,
                runtime.channel(),
                runtime.userId());
    }

    private static EngineResult withDismissInbound(InputEvent.TextInput text, EngineResult result) {
        if (text.inboundRef() == null) {
            return result;
        }
        if (!(result instanceof EngineResult.Render render)) {
            return result;
        }
        List<HostEffect> effects = new ArrayList<>(render.effects());
        effects.add(new HostEffect.DismissInbound(text.inboundRef()));
        return new EngineResult.Render(render.model(), render.instanceId(), List.copyOf(effects));
    }

    private EngineResult maybeAutoSelectSingleChoice(ScenarioStep step,
                                                     InteractionMode mode,
                                                     ChoiceProviderContext providerContext) {
        if (mode != InteractionMode.CHOICE || choiceOptionsResolver == null) {
            return null;
        }
        ScenarioInputDefinition input = step.input();
        if (input == null || input.type() != ScenarioInputType.CHOICE) {
            return null;
        }
        if (input.commit() != null) {
            return null;
        }
        if (input.details() != null || input.prompt() != null || input.pagination() != null) {
            return null;
        }
        if (ContextHelper.isFilled(stack.globalContext(), frameLocal(), input.target())) {
            return null;
        }
        List<online.digitilius.loom.engine.model.ChoiceOption> options =
                choiceOptionsResolver.resolve(input, providerContext);
        if (options.size() != 1) {
            return null;
        }
        return handleChoiceInput(new InputEvent.ChoiceInput(input.target(), options.get(0).value()));
    }

    private EngineResult handleChoicePageNavigation(
            ScenarioStep step,
            ScenarioInputDefinition input,
            String direction
    ) {
        if (input.pagination() == null || choiceOptionsResolver == null) {
            return renderCurrent();
        }
        RenderScope overlayScope = renderOverlay.scopeForTopFrame();
        ChoiceProviderContext providerContext = buildProviderContext(step, overlayScope);
        long totalOptions = choiceOptionsResolver.count(input, providerContext);
        int pageSize = ChoicePagination.resolvePageSize(
                stack.globalContext(),
                overlayScope.frameWithoutOverlay(),
                input.pagination().pageSizeKey());
        int page = ChoicePagination.clampPage(
                ChoicePagination.resolvePage(
                        stack.globalContext(),
                        overlayScope.frameWithoutOverlay(),
                        input.pagination().pageKey()),
                ChoicePagination.clampTotal(totalOptions),
                pageSize);
        int nextPage = ChoicePagination.nextPage(page, direction, ChoicePagination.clampTotal(totalOptions), pageSize);
        if (nextPage != page) {
            stack.top().putStep(input.pagination().pageKey(), nextPage);
            persist(stack);
            renderOverlay.invalidateCachedOverlays();
            return renderCurrent();
        }
        persist(stack);
        return renderCurrent();
    }

    private void clearParseError() {
        stack.putGlobal("error.message", "");
    }

    private List<HeaderSegment> resolveHeaderSegments(ScenarioStack stack) {
        List<ScenarioInstance> topToBottom = stack.snapshot().frames();
        List<HeaderSegment> result = new ArrayList<>();
        for (int i = topToBottom.size() - 1; i >= 0; i--) {
            ScenarioInstance frame = topToBottom.get(i);
            List<ScenarioRow> own = registry.require(frame.scenarioId()).header();
            RenderScope frameScope = renderOverlay.scopeForFrame(i);
            boolean bottomFrame = i == topToBottom.size() - 1;
            if (bottomFrame || !frame.headerInherit()) {
                result = new ArrayList<>();
                if (own != null && !own.isEmpty()) {
                    result.add(new HeaderSegment(own, frameScope));
                }
            } else if (own != null && !own.isEmpty()) {
                result.add(new HeaderSegment(own, frameScope));
            }
        }
        return result;
    }

    private ScenarioStepImage resolveHeaderImage(ScenarioStack stack) {
        return resolveHeaderPart(
                stack,
                ScenarioDefinition::headerImage,
                (inherited, own) -> own != null ? own : inherited);
    }

    /**
     * Folds one part of the header along the stack, from the bottom frame to the top one. A frame
     * that does not inherit starts the header over with its own part; an inheriting frame combines
     * what it inherited with its own through {@code inherit}.
     */
    private <T> T resolveHeaderPart(
            ScenarioStack stack,
            Function<ScenarioDefinition, T> part,
            BinaryOperator<T> inherit
    ) {
        List<ScenarioInstance> topToBottom = stack.snapshot().frames();
        T result = null;
        for (int i = topToBottom.size() - 1; i >= 0; i--) {
            ScenarioInstance frame = topToBottom.get(i);
            T own = part.apply(registry.require(frame.scenarioId()));
            boolean bottomFrame = i == topToBottom.size() - 1;
            result = bottomFrame || !frame.headerInherit() ? own : inherit.apply(result, own);
        }
        return result;
    }

    private RenderScope handlerScopeForTopFrame() {
        return RenderScope.forFrame(Map.of(), stack.top(), stack.globalContext());
    }

    private ChoiceProviderContext buildProviderContext(ScenarioStep step, RenderScope scope) {
        ScenarioInstance instance = stack.top();
        ScenarioRenderContext renderContext = ScenarioRenderContexts.fromAdapterContext(adapterContext);
        return ChoiceProviderContexts.fromRender(
                instance.scenarioId(),
                instance.stepId(),
                scope,
                renderContext,
                0,
                0);
    }

    private ChoiceProviderContext pagedProviderContext(
            ScenarioInputDefinition input,
            ChoiceProviderContext providerContext
    ) {
        int pageSize = ChoicePagination.resolvePageSize(
                stack.globalContext(),
                frameLocal(),
                input.pagination().pageSizeKey());
        long total = choiceOptionsResolver.count(input, providerContext);
        int page = ChoicePagination.clampPage(
                ChoicePagination.resolvePage(
                        stack.globalContext(),
                        frameLocal(),
                        input.pagination().pageKey()),
                ChoicePagination.clampTotal(total),
                pageSize);
        return ChoiceProviderContexts.withPage(providerContext, page, pageSize);
    }

    private Map<String, Object> frameLocal() {
        ScenarioInstance top = stack.top();
        return ContextResolver.frameCopy(top.stepContext(), top.scenarioContext());
    }

    private Optional<ScenarioStep> currentStep() {
        if (stack == null || stack.isEmpty()) {
            return Optional.empty();
        }
        ScenarioInstance top = stack.top();
        ScenarioDefinition definition = registry.require(top.scenarioId());
        return Optional.ofNullable(definition.steps().get(top.stepId()));
    }

    private void ensureStackLoaded() {
        if (stack != null) {
            return;
        }

        stack = store.find(adapterContext.runtimeContext().instanceId()).orElseGet(() -> {
            ScenarioStack fresh = new ScenarioStack();
            startRoot(fresh);
            persist(fresh);
            return fresh;
        });

        if (stack.isEmpty()) {
            bootstrapRootPreservingGlobal(stack);
        }

        transitionAlgorithm.bootstrapEnter(stack, adapterContext);
    }

    private ScenarioStack startup(ScenarioRenderer renderer) throws IOException {
        Optional<ScenarioStack> saved = store.find(adapterContext.runtimeContext().instanceId());
        if (saved.isPresent()) {
            ScenarioStack loaded = saved.get();
            ScenarioInstance top = loaded.top();
            ScenarioDefinition definition = registry.require(top.scenarioId());
            if (definition.resumable()) {
                ResumeDecision decision = renderer.promptResume();
                if (decision == ResumeDecision.CONTINUE) {
                    return loaded;
                }
            }
            store.delete(adapterContext.runtimeContext().instanceId());
        }
        ScenarioStack fresh = new ScenarioStack();
        startRoot(fresh);
        persist(fresh);
        return fresh;
    }


    private void startRoot(ScenarioStack target) {
        ScenarioDefinition root = registry.requireRoot();
        target.clear();
        target.push(new ScenarioInstance(
                root.id(),
                root.startStepId(),
                new HashMap<>(),
                null
        ));
    }

    private void bootstrapRootPreservingGlobal(ScenarioStack target) {
        Map<String, Object> preserved = new HashMap<>(target.globalContext());

        // startRoot drops the frames and the global context alike.
        startRoot(target);

        target.putAllGlobal(preserved);
    }

    private void persist(ScenarioStack target) {
        store.save(adapterContext.runtimeContext().instanceId(), target);
    }
}
