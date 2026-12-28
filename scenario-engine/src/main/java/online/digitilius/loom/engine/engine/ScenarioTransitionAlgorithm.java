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

import online.digitilius.loom.engine.annotation.InternalApi;
import online.digitilius.loom.engine.context.ContextKeyRegistry;
import online.digitilius.loom.engine.controller.ControllerContext;
import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.controller.ReturnContext;
import online.digitilius.loom.engine.controller.ReturnOutcome;
import online.digitilius.loom.engine.controller.ScenarioControllerDispatcher;
import online.digitilius.loom.engine.model.ActionInvocation;
import online.digitilius.loom.engine.model.ScenarioCallDefinition;
import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.model.ScenarioInputType;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import online.digitilius.loom.engine.model.ScenarioStep;
import online.digitilius.loom.engine.model.action.CancelAction;
import online.digitilius.loom.engine.model.action.ExitAction;
import online.digitilius.loom.engine.model.action.GotoAction;
import online.digitilius.loom.engine.model.action.InvokeAction;
import online.digitilius.loom.engine.model.action.ScenarioAction;
import online.digitilius.loom.engine.model.action.CallScenarioAction;
import online.digitilius.loom.engine.bootstrap.ScenarioControllerReturns;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.registry.ScenarioControllerRegistry;

import online.digitilius.loom.engine.controller.ContextMutation;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * Applies a {@link ControllerResult} to the stack: runs exit and enter hooks, moves between steps,
 * and pushes or pops scenario frames.
 *
 * <p>Hosts obtain an instance from {@link ScenarioTransitionAlgorithmFactory} and hand it straight
 * to {@link ScenarioEngine}. The methods below are the engine's own vocabulary and change with it;
 * the observable transition semantics are documented in {@code docs/controllers.md}.</p>
 */
@InternalApi
public class ScenarioTransitionAlgorithm {

    private static final Logger LOG = Logger.getLogger(ScenarioTransitionAlgorithm.class.getName());

    private static final int MAX_INPUT_SKIP_CHAIN = 32;

    /**
     * Upper bound on step entries triggered by a single dispatch. Closes mutual {@code gotoStep}
     * recursion between {@code @OnStepEnter} handlers, which the skip-chain limit alone does not see.
     */
    private static final int MAX_TRANSITION_CHAIN = 64;

    /**
     * Upper bound on nested scenario frames, so a scenario that calls itself fails with a message
     * instead of a {@link StackOverflowError}.
     */
    static final int MAX_CALL_DEPTH = 32;

    private static final Set<String> CALL_WITH_LOCAL_WARNED = ConcurrentHashMap.newKeySet();

    private final ScenarioRegistry registry;
    private final NavigationExecutor navigationExecutor;
    private final ScenarioControllerDispatcher dispatcher;
    private final ContextWriter contextWriter;
    private final ScenarioDiagnostics diagnostics;
    private final ScenarioControllerRegistry controllerRegistry;

    public ScenarioTransitionAlgorithm(ScenarioRegistry registry,
                                       NavigationExecutor navigationExecutor,
                                       ScenarioControllerDispatcher dispatcher) {
        this(registry, navigationExecutor, dispatcher, new ContextKeyRegistry());
    }

    public ScenarioTransitionAlgorithm(ScenarioRegistry registry,
                                       NavigationExecutor navigationExecutor,
                                       ScenarioControllerDispatcher dispatcher,
                                       ScenarioDiagnostics diagnostics) {
        this(registry, navigationExecutor, dispatcher, new ContextKeyRegistry(), diagnostics);
    }

    public ScenarioTransitionAlgorithm(ScenarioRegistry registry,
                                       NavigationExecutor navigationExecutor,
                                       ScenarioControllerDispatcher dispatcher,
                                       ContextKeyRegistry contextKeyRegistry) {
        this(registry, navigationExecutor, dispatcher, contextKeyRegistry, ScenarioDiagnostics.noop());
    }

    public ScenarioTransitionAlgorithm(ScenarioRegistry registry,
                                       NavigationExecutor navigationExecutor,
                                       ScenarioControllerDispatcher dispatcher,
                                       ContextKeyRegistry contextKeyRegistry,
                                       ScenarioDiagnostics diagnostics) {
        this(registry, navigationExecutor, dispatcher, contextKeyRegistry, diagnostics, null);
    }

    public ScenarioTransitionAlgorithm(ScenarioRegistry registry,
                                       NavigationExecutor navigationExecutor,
                                       ScenarioControllerDispatcher dispatcher,
                                       ContextKeyRegistry contextKeyRegistry,
                                       ScenarioDiagnostics diagnostics,
                                       ScenarioControllerRegistry controllerRegistry) {
        this.registry = registry;
        this.navigationExecutor = navigationExecutor;
        this.dispatcher = dispatcher;
        this.contextWriter = new ContextWriter(contextKeyRegistry);
        this.diagnostics = diagnostics == null ? ScenarioDiagnostics.noop() : diagnostics;
        this.controllerRegistry = controllerRegistry;
    }

    public void bootstrapEnter(ScenarioStack stack, ScenarioAdapterContext adapterContext) {
        if (stack.isEmpty()) {
            return;
        }
        enterCurrentStepIfNeeded(stack, adapterContext);
    }

    public void apply(ScenarioStack stack, ControllerResult result, ScenarioAdapterContext adapterContext) {
        applyReturningFeedback(stack, result, adapterContext);
    }

    public FrameFeedback applyReturningFeedback(
            ScenarioStack stack,
            ControllerResult result,
            ScenarioAdapterContext adapterContext
    ) {
        return applyReturningFeedback(stack, result, adapterContext, 0);
    }

    private FrameFeedback applyReturningFeedback(
            ScenarioStack stack,
            ControllerResult result,
            ScenarioAdapterContext adapterContext,
            int depth
    ) {
        if (result.kind() == ControllerResult.Kind.FAIL) {
            applyControllerFail(stack, result, adapterContext);
            return FrameFeedback.NONE;
        }
        List<ContextMutation> resolved = result.hasPatch()
                ? contextWriter.resolve(stack, result)
                : List.of();
        FrameFeedback nested = FrameFeedback.NONE;
        switch (result.kind()) {
            case STAY, FAIL -> contextWriter.applyResolved(stack, resolved);
            case GOTO -> nested = transitionGoto(stack, result.target(), adapterContext, depth, resolved);
            case CALL -> {
                requireCallDepth(stack, result.target());
                warnCallWithLocal(stack, result);
                ControllerResult parentWrites = result.withoutLocalPatch();
                List<ContextMutation> parentResolved = parentWrites.hasPatch()
                        ? contextWriter.resolve(stack, parentWrites)
                        : List.of();
                contextWriter.applyResolved(stack, parentResolved);
                Map<String, Object> scenarioSeed = mergeSeed(result.childSeed(), callScenarioSeed(result));
                nested = transitionCall(
                        stack,
                        result.target(),
                        false,
                        List.of(),
                        scenarioSeed,
                        callStepSeed(result),
                        adapterContext,
                        depth);
            }
            case COMPLETE -> nested = transitionComplete(
                    stack, result.completeData(), adapterContext, depth, resolved);
            case EXIT -> nested = transitionExit(stack, adapterContext, depth, resolved);
        }
        return FrameFeedback.overlay(nested, FrameFeedback.from(result));
    }

    public void transition(ScenarioStack stack, ScenarioAction action, ScenarioAdapterContext adapterContext) {
        transitionReturningFeedback(stack, action, adapterContext);
    }

    public FrameFeedback transitionReturningFeedback(
            ScenarioStack stack,
            ScenarioAction action,
            ScenarioAdapterContext adapterContext
    ) {
        if (action instanceof GotoAction gotoAction) {
            return transitionGoto(stack, gotoAction.step(), adapterContext, 0, List.of());
        } else if (action instanceof CallScenarioAction callAction) {
            return transitionCall(
                    stack,
                    callAction.id(),
                    callAction.headerInherit(),
                    callAction.in(),
                    Map.of(),
                    Map.of(),
                    adapterContext,
                    0);
        } else if (action instanceof ExitAction) {
            return transitionExit(stack, adapterContext, 0, List.of());
        } else if (action instanceof CancelAction) {
            return transitionCancel(stack, adapterContext, 0);
        } else if (action instanceof InvokeAction invokeAction) {
            return applyInvokeReturningFeedback(stack, invokeAction, adapterContext);
        } else {
            throw new IllegalStateException("Unsupported scenario action: " + action);
        }
    }

    void transitionCallWithScenarioSeed(
            ScenarioStack stack,
            String scenarioId,
            boolean headerInherit,
            List<String> inKeys,
            Map<String, Object> deferredScenarioPatch,
            ScenarioAdapterContext adapterContext
    ) {
        transitionCall(stack, scenarioId, headerInherit, inKeys, deferredScenarioPatch, Map.of(), adapterContext, 0);
    }

    public void applyInvoke(ScenarioStack stack, InvokeAction invokeAction, ScenarioAdapterContext adapterContext) {
        applyInvokeReturningFeedback(stack, invokeAction, adapterContext);
    }

    public FrameFeedback applyInvokeReturningFeedback(
            ScenarioStack stack,
            InvokeAction invokeAction,
            ScenarioAdapterContext adapterContext
    ) {
        ActionInvocation action = new ActionInvocation(invokeAction.name(), invokeAction.argument());
        ScenarioInstance top = stack.top();
        ControllerContext context = ScenarioControllerDispatcher.immutableContext(
                top.scenarioId(),
                top.stepId(),
                action,
                stack.sessionContext(),
                top.stepContext(),
                top.scenarioContext(),
                adapterContext
        );
        ControllerResult actionResult = dispatcher.onAction(action, context);
        FrameFeedback applied = applyReturningFeedback(stack, actionResult, adapterContext);
        if (actionResult.kind() == ControllerResult.Kind.FAIL) {
            return FrameFeedback.NONE;
        }
        return FrameFeedback.overlay(applied, FrameFeedback.merge(ControllerResult.stay(), invokeAction));
    }

    private FrameFeedback transitionGoto(ScenarioStack stack,
                                         String stepId,
                                         ScenarioAdapterContext adapterContext,
                                         int depth) {
        return transitionGoto(stack, stepId, adapterContext, depth, List.of());
    }

    private FrameFeedback transitionGoto(ScenarioStack stack,
                                         String stepId,
                                         ScenarioAdapterContext adapterContext,
                                         int depth,
                                         List<ContextMutation> writes) {
        ScenarioInstance top = stack.top();
        requireStep(top.scenarioId(), stepId);
        if (!stepId.equals(top.stepId())) {
            if (exitCurrentStepVetoed(stack, adapterContext)) {
                return FrameFeedback.NONE;
            }
            contextWriter.applyNonStepResolved(stack, writes);
            navigationExecutor.gotoStep(stack, stepId);
            contextWriter.applyStepResolved(stack, writes);
            top.resetEnterGuard();
            return enterCurrentStepIfNeeded(stack, adapterContext, depth + 1);
        }
        contextWriter.applyResolved(stack, writes);
        return FrameFeedback.NONE;
    }

    private static Map<String, Object> callScenarioSeed(ControllerResult result) {
        Map<String, Object> seed = new HashMap<>();
        if (result.localPatch() == null) {
            return seed;
        }
        result.localPatch().forEach((key, value) -> {
            if (key == null || key.startsWith(ControllerResult.VISIBILITY_PREFIX)) {
                return;
            }
            seed.put(key, value);
        });
        return seed;
    }

    private static Map<String, Object> callStepSeed(ControllerResult result) {
        Map<String, Object> seed = new HashMap<>();
        if (result.localPatch() == null) {
            return seed;
        }
        result.localPatch().forEach((key, value) -> {
            if (key != null && key.startsWith(ControllerResult.VISIBILITY_PREFIX)) {
                seed.put(key, value);
            }
        });
        return seed;
    }

    private FrameFeedback transitionCall(
            ScenarioStack stack,
            String scenarioId,
            boolean headerInherit,
            List<String> inKeys,
            Map<String, Object> deferredScenarioPatch,
            Map<String, Object> deferredStepPatch,
            ScenarioAdapterContext adapterContext,
            int depth
    ) {
        ScenarioDefinition child = registry.require(scenarioId);
        ScenarioInstance caller = stack.top();
        String parentStepId = caller.stepId();
        requireCallDepth(stack, scenarioId);
        Map<String, Object> scenarioSeed = new LinkedHashMap<>(
                CallerInMapping.seedChildScenarioScope(caller, stack.sessionContext(), inKeys));
        if (deferredScenarioPatch != null) {
            scenarioSeed.putAll(deferredScenarioPatch);
        }
        navigationExecutor.call(
                stack,
                scenarioId,
                child.startStepId(),
                parentStepId,
                Map.of(),
                headerInherit);
        stack.top().putAllScenario(scenarioSeed);
        if (deferredStepPatch != null && !deferredStepPatch.isEmpty()) {
            stack.top().putAllStep(deferredStepPatch);
        }
        return enterCurrentStepIfNeeded(stack, adapterContext, depth + 1);
    }

    private FrameFeedback transitionComplete(ScenarioStack stack,
                                             Map<String, Object> data,
                                             ScenarioAdapterContext adapterContext,
                                             int depth,
                                             List<ContextMutation> writes) {
        validateDeclaredReturns(stack.top().scenarioId(), data);
        if (stack.size() <= 1) {
            if (exitCurrentStepVetoed(stack, adapterContext)) {
                return FrameFeedback.NONE;
            }
            applyLeavingWrites(stack, writes);
            return cancelToHome(stack, adapterContext, depth);
        }
        ScenarioInstance child = stack.top();
        String from = child.scenarioId();
        if (exitCurrentStepVetoed(stack, adapterContext)) {
            return FrameFeedback.NONE;
        }
        applyLeavingWrites(stack, writes);
        navigationExecutor.complete(stack);
        return resumeAfterChildReturn(stack, from, ReturnOutcome.COMPLETED, data, adapterContext, depth);
    }

    private FrameFeedback transitionExit(ScenarioStack stack,
                                         ScenarioAdapterContext adapterContext,
                                         int depth,
                                         List<ContextMutation> writes) {
        if (exitCurrentStepVetoed(stack, adapterContext)) {
            return FrameFeedback.NONE;
        }
        if (stack.size() <= 1) {
            if (adapterContext.runtimeContext().dismissOnRootExit()) {
                applyLeavingWrites(stack, writes);
                stack.clear();
                return FrameFeedback.NONE;
            }
            applyLeavingWrites(stack, writes);
            return cancelToHome(stack, adapterContext, depth);
        }
        applyLeavingWrites(stack, writes);
        String from = stack.top().scenarioId();
        navigationExecutor.exit(stack);
        return resumeAfterChildReturn(stack, from, ReturnOutcome.EXITED, Map.of(), adapterContext, depth);
    }

    /**
     * Writes that belong to a {@code complete} or {@code exit} result. The exit hook has already
     * run, so a veto never sees these writes and, when both touch the same key, the leaving result
     * wins. Step and scenario writes still land on the frame that is about to be removed.
     */
    private void applyLeavingWrites(ScenarioStack stack, List<ContextMutation> writes) {
        if (writes == null || writes.isEmpty()) {
            return;
        }
        contextWriter.warnIfFrameWrites(stack, writes);
        contextWriter.applyResolved(stack, writes);
    }

    private FrameFeedback transitionCancel(ScenarioStack stack, ScenarioAdapterContext adapterContext, int depth) {
        if (exitCurrentStepVetoed(stack, adapterContext)) {
            return FrameFeedback.NONE;
        }
        return cancelToHome(stack, adapterContext, depth);
    }

    private FrameFeedback resumeAfterChildReturn(
            ScenarioStack stack,
            String from,
            ReturnOutcome outcome,
            Map<String, Object> data,
            ScenarioAdapterContext adapterContext,
            int depth
    ) {
        if (stack.isEmpty()) {
            return FrameFeedback.NONE;
        }
        if (depth >= MAX_TRANSITION_CHAIN) {
            ScenarioInstance top = stack.top();
            throw new ScenarioRuntimeException("Transition chain exceeded " + MAX_TRANSITION_CHAIN
                    + " steps at scenario " + top.scenarioId() + " step " + top.stepId());
        }
        ScenarioInstance parent = stack.top();
        String callingScenario = parent.scenarioId();
        String callingStep = parent.stepId();
        int callingSize = stack.size();
        ControllerContext calling = ScenarioControllerDispatcher.immutableContext(
                parent.scenarioId(),
                parent.stepId(),
                stack.sessionContext(),
                parent.stepContext(),
                parent.scenarioContext(),
                adapterContext
        );
        ReturnContext returnContext = new ReturnContext(
                calling,
                from,
                outcome,
                data == null ? Map.of() : data);
        ControllerResult handled = dispatcher.onReturn(returnContext);
        FrameFeedback feedback = handled != null
                ? applyReturningFeedback(stack, handled, adapterContext, depth + 1)
                : applyDefaultReturn(stack, outcome, data, adapterContext, depth);
        if (!stack.isEmpty()
                && stack.size() == callingSize
                && callingScenario.equals(stack.top().scenarioId())
                && callingStep.equals(stack.top().stepId())) {
            rerenderCallingStep(stack, adapterContext);
        }
        return feedback;
    }

    private FrameFeedback applyDefaultReturn(
            ScenarioStack stack,
            ReturnOutcome outcome,
            Map<String, Object> data,
            ScenarioAdapterContext adapterContext,
            int depth
    ) {
        ScenarioInstance parent = stack.top();
        ScenarioStep step = registry.require(parent.scenarioId()).steps().get(parent.stepId());
        boolean callStep = step != null && step.call() != null;
        String next = callStep && step != null ? step.next() : null;
        boolean hasNext = next != null && !next.isBlank();
        if (callStep) {
            if (outcome == ReturnOutcome.COMPLETED) {
                if (hasNext) {
                    return transitionGoto(stack, next, adapterContext, depth, completeDataWrites(stack, data));
                }
                return transitionComplete(stack, data, adapterContext, depth + 1, List.of());
            }
            return transitionExit(stack, adapterContext, depth + 1, List.of());
        }
        if (outcome == ReturnOutcome.COMPLETED) {
            applyCompleteData(stack, data);
        }
        return FrameFeedback.NONE;
    }

    private void applyCompleteData(ScenarioStack stack, Map<String, Object> data) {
        contextWriter.applyResolved(stack, completeDataWrites(stack, data));
    }

    private void validateDeclaredReturns(String scenarioId, Map<String, Object> data) {
        if (controllerRegistry == null) {
            return;
        }
        Object controller = controllerRegistry.find(scenarioId).orElse(null);
        ScenarioControllerReturns.validateComplete(scenarioId, controller, data);
    }

    private List<ContextMutation> completeDataWrites(ScenarioStack stack, Map<String, Object> data) {
        if (data == null || data.isEmpty()) {
            return List.of();
        }
        ControllerResult writes = ControllerResult.stay();
        for (Map.Entry<String, Object> entry : data.entrySet()) {
            writes = writes.set(entry.getKey(), entry.getValue());
        }
        return contextWriter.resolve(stack, writes);
    }

    private static void requireCallDepth(ScenarioStack stack, String scenarioId) {
        if (stack.size() >= MAX_CALL_DEPTH) {
            throw new ScenarioRuntimeException("Scenario call depth exceeded " + MAX_CALL_DEPTH
                    + " frames while calling " + scenarioId
                    + " from scenario " + stack.top().scenarioId() + " step " + stack.top().stepId());
        }
    }

    private void rerenderCallingStep(ScenarioStack stack, ScenarioAdapterContext adapterContext) {
        // Loader runs at render time (spec §4.3); resume does not re-enter the calling step.
    }

    private void warnCallWithLocal(ScenarioStack stack, ControllerResult result) {
        if (result.localPatch() == null || result.localPatch().isEmpty()) {
            return;
        }
        ScenarioInstance top = stack.top();
        String scenarioId = top == null ? "?" : top.scenarioId();
        String stepId = top == null ? "?" : top.stepId();
        String warnKey = scenarioId + '\u0001' + stepId;
        if (!CALL_WITH_LOCAL_WARNED.add(warnKey)) {
            return;
        }
        LOG.warning("CALL withLocal at scenario " + scenarioId + " step " + stepId
                + " keys " + result.localPatch().keySet()
                + " moved to child scenario, switch to call().with");
    }

    private static Map<String, Object> mergeSeed(Map<String, Object> childSeed, Map<String, Object> localSeed) {
        if ((childSeed == null || childSeed.isEmpty()) && (localSeed == null || localSeed.isEmpty())) {
            return Map.of();
        }
        Map<String, Object> merged = new LinkedHashMap<>();
        if (localSeed != null) {
            merged.putAll(localSeed);
        }
        if (childSeed != null) {
            merged.putAll(childSeed);
        }
        return merged;
    }

    /**
     * Drops every frame and restarts the root scenario. Callers that already ran
     * {@code @OnStepExit} for the current step use this entry point so the handler and its
     * side effects run exactly once per operation.
     */
    private FrameFeedback cancelToHome(ScenarioStack stack, ScenarioAdapterContext adapterContext, int depth) {
        ScenarioDefinition home = registry.requireRoot();
        navigationExecutor.goHome(stack, home.id(), home.startStepId());
        stack.top().resetEnterGuard();
        return enterCurrentStepIfNeeded(stack, adapterContext, depth + 1);
    }

    /**
     * Runs {@code @OnStepExit} for the current step.
     *
     * @return {@code true} when the handler failed and the caller must keep the user on this step
     */
    private boolean exitCurrentStepVetoed(ScenarioStack stack, ScenarioAdapterContext adapterContext) {
        ScenarioInstance top = stack.top();
        ControllerContext context = ScenarioControllerDispatcher.immutableContext(
                top.scenarioId(),
                top.stepId(),
                stack.sessionContext(),
                top.stepContext(),
                top.scenarioContext(),
                adapterContext
        );
        ControllerResult exitResult = dispatcher.onStepExit(context);
        if (exitResult.kind() == ControllerResult.Kind.FAIL) {
            applyControllerFail(stack, exitResult, adapterContext);
            return true;
        }
        if (exitResult.hasPatch()) {
            contextWriter.apply(stack, exitResult);
        }
        return false;
    }

    void enterCurrentStepIfNeeded(ScenarioStack stack, ScenarioAdapterContext adapterContext) {
        enterCurrentStepIfNeeded(stack, adapterContext, 0);
    }

    private FrameFeedback enterCurrentStepIfNeeded(ScenarioStack stack, ScenarioAdapterContext adapterContext, int depth) {
        ScenarioInstance top = stack.top();
        if (top.enterExecutedForStepId() != null && top.enterExecutedForStepId().equals(top.stepId())) {
            return FrameFeedback.NONE;
        }
        if (depth >= MAX_TRANSITION_CHAIN) {
            throw new ScenarioRuntimeException("Transition chain exceeded " + MAX_TRANSITION_CHAIN
                    + " steps at scenario " + top.scenarioId() + " step " + top.stepId());
        }
        ControllerContext context = ScenarioControllerDispatcher.immutableContext(
                top.scenarioId(),
                top.stepId(),
                stack.sessionContext(),
                top.stepContext(),
                top.scenarioContext(),
                adapterContext
        );
        ControllerResult enterResult = dispatcher.onStepEnter(context);
        if (enterResult.kind() == ControllerResult.Kind.FAIL) {
            applyReturningFeedback(stack, enterResult, adapterContext, depth);
            top.markEnterExecuted();
            if (stack.size() > 1) {
                return transitionExit(stack, adapterContext, depth, List.of());
            }
            return FrameFeedback.NONE;
        }
        if (enterResult.kind() != ControllerResult.Kind.STAY) {
            // Mark before navigating: a goto back to this very step is a no-op transition, and without
            // the guard the handler would run again on every following dispatch.
            // The enter hook's own toast and sticker are not emitted (spec §5.1). Clearing them
            // here leaves feedback that the navigation itself produces, such as @OnReturn.
            top.markEnterExecuted();
            ControllerResult navigation = enterResult.withToast(null).withSticker(null);
            return applyReturningFeedback(stack, navigation, adapterContext, depth);
        }
        if (enterResult.hasPatch()) {
            contextWriter.apply(stack, enterResult);
        }
        Optional<FrameFeedback> skipped = maybeSkipFilledInputStep(stack, adapterContext, depth);
        if (skipped.isPresent()) {
            return skipped.get();
        }
        top.markEnterExecuted();
        return maybeInvokeStepCall(stack, adapterContext, depth);
    }

    public FrameFeedback advanceAfterInput(ScenarioStack stack, ScenarioAdapterContext adapterContext) {
        return advanceAfterInput(stack, adapterContext, null);
    }

    public FrameFeedback advanceAfterInput(
            ScenarioStack stack,
            ScenarioAdapterContext adapterContext,
            Object acceptedValue
    ) {
        return advanceAfterInput(stack, adapterContext, acceptedValue, 0);
    }

    private FrameFeedback advanceAfterInput(
            ScenarioStack stack,
            ScenarioAdapterContext adapterContext,
            Object acceptedValue,
            int skipDepth
    ) {
        ScenarioInstance top = stack.top();
        ScenarioStep step = registry.require(top.scenarioId()).steps().get(top.stepId());
        if (step == null) {
            return FrameFeedback.NONE;
        }
        FrameFeedback commitFeedback = FrameFeedback.NONE;
        if (step.input() != null && step.input().commit() != null) {
            ActionInvocation action = new ActionInvocation(step.input().commit(), null);
            ControllerContext context = ScenarioControllerDispatcher.immutableContext(
                    top.scenarioId(),
                    top.stepId(),
                    action,
                    stack.sessionContext(),
                    top.stepContext(),
                    top.scenarioContext(),
                    adapterContext
            );
            ControllerResult result = dispatcher.onCommitAction(action, context, acceptedValue);
            commitFeedback = applyReturningFeedback(stack, result, adapterContext, skipDepth);
            if (result.kind() != ControllerResult.Kind.STAY) {
                return commitFeedback;
            }
        }
        String next = resolveNext(step);
        if (next != null && !next.isBlank()) {
            return FrameFeedback.overlay(transitionGoto(stack, next, adapterContext, skipDepth), commitFeedback);
        }
        return commitFeedback;
    }

    private FrameFeedback maybeInvokeStepCall(ScenarioStack stack, ScenarioAdapterContext adapterContext, int depth) {
        ScenarioInstance top = stack.top();
        ScenarioDefinition definition = registry.require(top.scenarioId());
        ScenarioStep step = definition.steps().get(top.stepId());
        if (step == null || step.call() == null) {
            return FrameFeedback.NONE;
        }
        ScenarioCallDefinition call = step.call();
        return transitionCall(
                stack,
                call.childScenarioId(),
                call.headerInherit(),
                call.in(),
                Map.of(),
                Map.of(),
                adapterContext,
                depth);
    }

    private Optional<FrameFeedback> maybeSkipFilledInputStep(
            ScenarioStack stack,
            ScenarioAdapterContext adapterContext,
            int skipDepth
    ) {
        ScenarioInstance top = stack.top();
        if (skipDepth >= MAX_INPUT_SKIP_CHAIN) {
            throw new ScenarioRuntimeException("Input skip chain exceeded " + MAX_INPUT_SKIP_CHAIN
                    + " steps at scenario " + top.scenarioId() + " step " + top.stepId());
        }
        ScenarioStep step = registry.require(top.scenarioId()).steps().get(top.stepId());
        if (step == null || !shouldSkipFilledInputStep(step, stack)) {
            return Optional.empty();
        }
        return Optional.of(advanceAfterInput(stack, adapterContext, null, skipDepth));
    }

    private static boolean shouldSkipFilledInputStep(ScenarioStep step, ScenarioStack stack) {
        if (step.input() == null || step.input().type() == ScenarioInputType.NONE) {
            return false;
        }
        if (step.input().commit() != null) {
            return false;
        }
        String target = step.input().target();
        if (target == null || target.isBlank()) {
            return false;
        }
        if (step.next() == null) {
            return false;
        }
        Map<String, Object> session = step.input().details() != null
                ? Map.of()
                : stack.sessionContext();
        return ContextHelper.isFilled(stack.top().stepContext(), stack.top().scenarioContext(), session, target);
    }

    static String resolveNext(ScenarioStep step) {
        return step.next();
    }

    private void applyControllerFail(
            ScenarioStack stack,
            ControllerResult result,
            ScenarioAdapterContext adapterContext
    ) {
        ScenarioFailure.Kind kind = classifyFail(result);
        String uiMessage = switch (kind) {
            case HANDLER -> ScenarioUiMessages.resolve(
                    adapterContext,
                    ScenarioEngine.HANDLER_FAILED_MESSAGE_KEY,
                    ScenarioEngine.HANDLER_FAILED_MESSAGE);
            case UNKNOWN_ACTION -> ScenarioUiMessages.resolve(
                    adapterContext,
                    ScenarioEngine.UNKNOWN_ACTION_MESSAGE_KEY,
                    ScenarioEngine.UNKNOWN_ACTION_MESSAGE);
            default -> result.failMessage();
        };
        stack.putGlobal("error.message", uiMessage);
        ScenarioInstance top = stack.isEmpty() ? null : stack.top();
        try {
            diagnostics.onFailure(new ScenarioFailure(
                    kind,
                    instanceId(adapterContext),
                    top == null ? null : top.scenarioId(),
                    top == null ? null : top.stepId(),
                    result.failMessage(),
                    result.failCause()));
        } catch (RuntimeException ignored) {
            // A host listener must not change the transition.
        }
    }

    static ScenarioFailure.Kind classifyFail(ControllerResult result) {
        String message = result.failMessage();
        if (message != null && message.startsWith("unknown action:")) {
            return ScenarioFailure.Kind.UNKNOWN_ACTION;
        }
        if (result.failCause() != null && isHandlerFailureMessage(message)) {
            return ScenarioFailure.Kind.HANDLER;
        }
        return ScenarioFailure.Kind.BUSINESS;
    }

    private static boolean isHandlerFailureMessage(String message) {
        return message != null && message.startsWith("Handler ") && message.contains(" failed:");
    }

    private static String instanceId(ScenarioAdapterContext adapterContext) {
        if (adapterContext == null || adapterContext.runtimeContext() == null) {
            return null;
        }
        return adapterContext.runtimeContext().instanceId();
    }

    /**
     * A dangling {@code goto} is rejected when a document is loaded, so reaching this check means
     * the definition was hot-deployed or assembled in code: a runtime failure, not a parse one.
     */
    private void requireStep(String scenarioId, String stepId) {
        ScenarioDefinition definition = registry.require(scenarioId);
        if (!definition.steps().containsKey(stepId)) {
            throw new ScenarioRuntimeException("Unknown step: " + stepId + " in scenario " + scenarioId);
        }
    }
}
