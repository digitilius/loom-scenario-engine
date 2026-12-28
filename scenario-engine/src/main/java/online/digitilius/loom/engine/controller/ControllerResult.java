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

package online.digitilius.loom.engine.controller;

import online.digitilius.loom.engine.context.ContextCodec;
import online.digitilius.loom.engine.context.ContextKey;
import online.digitilius.loom.engine.context.ContextScope;
import online.digitilius.loom.engine.model.Sticker;
import online.digitilius.loom.engine.model.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Transition and context changes returned by a scenario controller handler.
 *
 * @param kind requested transition
 * @param target target step or scenario identifier
 * @param completeData data returned to a parent scenario
 * @param failMessage failure message
 * @param globalPatch session-scope entries merged by legacy {@link #withGlobal(Map)}; prefer
 *        {@link #setSession(String, Object)} and {@link #setSession(Map)}
 * @param localPatch scenario-scope entries merged by legacy {@link #withLocal(Map)}; prefer
 *        {@link #setScenario(String, Object)} and step writes via {@link #setStep(String, Object)}
 * @param toast optional toast feedback
 * @param sticker optional sticker feedback
 * @param mutations scoped {@code set}/{@code unset} operations
 * @param childSeed values written into the child {@code scenario} scope on {@link Kind#CALL}
 * @param failCause throwable that caused the failure, when the failure came from a handler exception
 */
public record ControllerResult(
        Kind kind,
        String target,
        Map<String, Object> completeData,
        String failMessage,
        Map<String, Object> globalPatch,
        Map<String, Object> localPatch,
        Toast toast,
        Sticker sticker,
        List<ContextMutation> mutations,
        Map<String, Object> childSeed,
        Throwable failCause
) {

    /** Prefix for step-scope visibility override keys ({@code __ui.visible.<id>}). */
    public static final String VISIBILITY_PREFIX = "__ui.visible.";

    public enum Kind {
        STAY, GOTO, CALL, COMPLETE, EXIT, FAIL
    }

    public ControllerResult {
        ContextWriteMaps.validateWriteMap(completeData);
        if (completeData == null || completeData.isEmpty()) {
            completeData = Map.of();
        } else {
            java.util.HashMap<String, Object> completeDataCopy = new java.util.HashMap<>(completeData.size());
            completeData.forEach(completeDataCopy::put);
            completeData = Map.copyOf(completeDataCopy);
        }
        ContextWriteMaps.validateWriteMap(globalPatch);
        if (globalPatch == null || globalPatch.isEmpty()) {
            globalPatch = Map.of();
        } else {
            java.util.HashMap<String, Object> globalPatchCopy = new java.util.HashMap<>(globalPatch.size());
            globalPatch.forEach(globalPatchCopy::put);
            globalPatch = Map.copyOf(globalPatchCopy);
        }
        ContextWriteMaps.validateWriteMap(localPatch);
        if (localPatch == null || localPatch.isEmpty()) {
            localPatch = Map.of();
        } else {
            java.util.HashMap<String, Object> localPatchCopy = new java.util.HashMap<>(localPatch.size());
            localPatch.forEach(localPatchCopy::put);
            localPatch = Map.copyOf(localPatchCopy);
        }
        mutations = mutations == null ? List.of() : List.copyOf(mutations);
        ContextWriteMaps.validateWriteMap(childSeed);
        if (childSeed == null || childSeed.isEmpty()) {
            childSeed = Map.of();
        } else {
            java.util.HashMap<String, Object> childSeedCopy = new java.util.HashMap<>(childSeed.size());
            childSeed.forEach(childSeedCopy::put);
            childSeed = Map.copyOf(childSeedCopy);
        }
    }

    public ControllerResult(Kind kind,
                            String target,
                            Map<String, Object> completeData,
                            String failMessage,
                            Map<String, Object> globalPatch,
                            Map<String, Object> localPatch,
                            Toast toast,
                            Sticker sticker) {
        this(kind, target, completeData, failMessage, globalPatch, localPatch, toast, sticker, List.of(), Map.of(), null);
    }

    public ControllerResult(Kind kind,
                            String target,
                            Map<String, Object> completeData,
                            String failMessage,
                            Map<String, Object> globalPatch,
                            Map<String, Object> localPatch,
                            Toast toast,
                            Sticker sticker,
                            Throwable failCause) {
        this(kind, target, completeData, failMessage, globalPatch, localPatch, toast, sticker, List.of(), Map.of(), failCause);
    }

    public ControllerResult(Kind kind,
                            String target,
                            Map<String, Object> completeData,
                            String failMessage,
                            Map<String, Object> globalPatch,
                            Map<String, Object> localPatch,
                            Toast toast,
                            Sticker sticker,
                            List<ContextMutation> mutations,
                            Throwable failCause) {
        this(kind, target, completeData, failMessage, globalPatch, localPatch, toast, sticker, mutations, Map.of(), failCause);
    }

    public static ControllerResult stay() {
        return new ControllerResult(Kind.STAY, null, Map.of(), null, Map.of(), Map.of(), null, null);
    }

    public static ControllerResult gotoStep(String stepId) {
        return new ControllerResult(Kind.GOTO, stepId, Map.of(), null, Map.of(), Map.of(), null, null);
    }

    public static ControllerResult call(String scenarioId) {
        return new ControllerResult(Kind.CALL, scenarioId, Map.of(), null, Map.of(), Map.of(), null, null);
    }

    public static ControllerResult complete(Map<String, Object> data) {
        return new ControllerResult(Kind.COMPLETE, null, data, null, Map.of(), Map.of(), null, null);
    }

    public static ControllerResult complete() {
        return complete(Collections.emptyMap());
    }

    /**
     * Pop current scenario frame (same as YAML {@code type: exit} / Back).
     */
    public static ControllerResult exit() {
        return new ControllerResult(Kind.EXIT, null, Map.of(), null, Map.of(), Map.of(), null, null);
    }

    public static ControllerResult fail(String message) {
        return new ControllerResult(Kind.FAIL, null, Map.of(), message, Map.of(), Map.of(), null, null);
    }

    /**
     * Failure that keeps the throwable behind it. The engine delivers the cause
     * to {@link online.digitilius.loom.engine.engine.ScenarioDiagnostics}
     * and does not persist it.
     */
    public static ControllerResult fail(String message, Throwable cause) {
        return new ControllerResult(Kind.FAIL, null, Map.of(), message, Map.of(), Map.of(), null, null, cause);
    }

    /**
     * @deprecated Legacy patch API; use {@link #gotoStep(String)}{@code .setSession(globalPatch)}.
     * Supported for compatibility; not scheduled for removal.
     */
    @Deprecated(forRemoval = false)
    public static ControllerResult gotoStepWithGlobalPatch(String stepId, Map<String, Object> globalPatch) {
        return gotoStep(stepId).withGlobal(globalPatch);
    }

    /**
     * @deprecated Legacy patch API; use {@link #gotoStep(String)}{@code .setScenario(localPatch)}.
     * Supported for compatibility; not scheduled for removal.
     */
    @Deprecated(forRemoval = false)
    public static ControllerResult gotoStepWithLocalPatch(String stepId, Map<String, Object> localPatch) {
        return gotoStep(stepId).withLocal(localPatch);
    }

    /**
     * @deprecated Legacy patch API; use {@link #stay()}{@code .setScenario(localPatch)}.
     * Supported for compatibility; not scheduled for removal.
     */
    @Deprecated(forRemoval = false)
    public static ControllerResult stayWithLocalPatch(Map<String, Object> localPatch) {
        return stay().withLocal(localPatch);
    }

    /**
     * @deprecated Legacy patch API; use {@link #complete()}{@code .setSession(globalPatch)}.
     * Supported for compatibility; not scheduled for removal.
     */
    @Deprecated(forRemoval = false)
    public static ControllerResult completeWithGlobalPatch(Map<String, Object> globalPatch) {
        return complete().withGlobal(globalPatch);
    }

    /**
     * Merge {@code globalPatch} onto this result. {@link Kind#FAIL} is returned unchanged.
     *
     * @deprecated Legacy session patch merge; use {@link #setSession(Map)} or {@link #setSession(String, Object)}.
     * Supported for compatibility; not scheduled for removal.
     */
    @Deprecated(forRemoval = false)
    public ControllerResult withGlobal(Map<String, Object> globalPatch) {
        return withGlobalPatch(this, globalPatch);
    }

    /**
     * Put one session-scope key onto this result. {@link Kind#FAIL} is returned unchanged.
     *
     * @deprecated Legacy session patch; use {@link #setSession(String, Object)}.
     * Supported for compatibility; not scheduled for removal.
     */
    @Deprecated(forRemoval = false)
    public ControllerResult withGlobal(String key, Object value) {
        if (kind == Kind.FAIL) {
            return this;
        }
        ContextWriteMaps.requireWriteEntry(key, value);
        return withGlobal(Map.of(key, value));
    }

    /**
     * Merge {@code localPatch} onto this result. {@link Kind#FAIL} is returned unchanged.
     *
     * @deprecated Legacy scenario patch merge; use {@link #setScenario(Map)} or {@link #setStep(Map)}
     * for step-scoped keys such as visibility. Supported for compatibility; not scheduled for removal.
     */
    @Deprecated(forRemoval = false)
    public ControllerResult withLocal(Map<String, Object> localPatch) {
        return withLocalPatch(this, localPatch);
    }

    /**
     * Put one scenario-scope key onto this result. {@link Kind#FAIL} is returned unchanged.
     *
     * @deprecated Legacy scenario patch; use {@link #setScenario(String, Object)} or
     * {@link #setStep(String, Object)} for step-scoped keys. Supported for compatibility;
     * not scheduled for removal.
     */
    @Deprecated(forRemoval = false)
    public ControllerResult withLocal(String key, Object value) {
        if (kind == Kind.FAIL) {
            return this;
        }
        ContextWriteMaps.requireWriteEntry(key, value);
        return withLocal(Map.of(key, value));
    }

    public ControllerResult set(String key, Object value) {
        if (kind == Kind.FAIL) {
            return this;
        }
        ContextWriteMaps.requireWriteEntry(key, value);
        return mutate(ContextMutation.set(key, value));
    }

    public ControllerResult set(Map<String, ?> values) {
        if (kind == Kind.FAIL) {
            return this;
        }
        if (values == null || values.isEmpty()) {
            return this;
        }
        ControllerResult next = this;
        for (Map.Entry<String, ?> entry : values.entrySet()) {
            next = next.set(entry.getKey(), entry.getValue());
        }
        return next;
    }

    public <T> ControllerResult set(ContextKey<T> key, T value) {
        if (kind == Kind.FAIL) {
            return this;
        }
        if (key == null) {
            throw new IllegalArgumentException("context key must not be null");
        }
        ContextWriteMaps.requireNonNullValue(key.name(), value);
        return mutate(ContextMutation.set(key.name(), value, key.scope()));
    }

    public ControllerResult setStep(String key, Object value) {
        if (kind == Kind.FAIL) {
            return this;
        }
        ContextWriteMaps.requireWriteEntry(key, value);
        return mutate(ContextMutation.put(ContextScope.STEP, key, value));
    }

    public ControllerResult setStep(Map<String, ?> values) {
        if (kind == Kind.FAIL) {
            return this;
        }
        if (values == null || values.isEmpty()) {
            return this;
        }
        ControllerResult next = this;
        for (Map.Entry<String, ?> entry : values.entrySet()) {
            next = next.setStep(entry.getKey(), entry.getValue());
        }
        return next;
    }

    public ControllerResult setScenario(String key, Object value) {
        if (kind == Kind.FAIL) {
            return this;
        }
        ContextWriteMaps.requireWriteEntry(key, value);
        return mutate(ContextMutation.put(ContextScope.SCENARIO, key, value));
    }

    public ControllerResult setScenario(Map<String, ?> values) {
        if (kind == Kind.FAIL) {
            return this;
        }
        if (values == null || values.isEmpty()) {
            return this;
        }
        ControllerResult next = this;
        for (Map.Entry<String, ?> entry : values.entrySet()) {
            next = next.setScenario(entry.getKey(), entry.getValue());
        }
        return next;
    }

    public ControllerResult setSession(String key, Object value) {
        if (kind == Kind.FAIL) {
            return this;
        }
        ContextWriteMaps.requireWriteEntry(key, value);
        return mutate(ContextMutation.put(ContextScope.SESSION, key, value));
    }

    public ControllerResult setSession(Map<String, ?> values) {
        if (kind == Kind.FAIL) {
            return this;
        }
        if (values == null || values.isEmpty()) {
            return this;
        }
        ControllerResult next = this;
        for (Map.Entry<String, ?> entry : values.entrySet()) {
            next = next.setSession(entry.getKey(), entry.getValue());
        }
        return next;
    }

    public ControllerResult unset(String key) {
        if (kind == Kind.FAIL) {
            return this;
        }
        ContextWriteMaps.requireNonNullKey(key);
        return mutate(ContextMutation.unset(key));
    }

    /**
     * Attach toast feedback for the result frame. {@link Kind#FAIL} is returned unchanged.
     */
    public ControllerResult withToast(Toast toast) {
        if (kind == Kind.FAIL) {
            return this;
        }
        return copy(globalPatch, localPatch, mutations, childSeed, toast, sticker);
    }

    /**
     * Attach sticker feedback for the result frame. {@link Kind#FAIL} is returned unchanged.
     */
    public ControllerResult withSticker(Sticker sticker) {
        if (kind == Kind.FAIL) {
            return this;
        }
        return copy(globalPatch, localPatch, mutations, childSeed, toast, sticker);
    }

    ControllerResult withChildSeed(Map<String, Object> childSeed) {
        if (kind == Kind.FAIL) {
            return this;
        }
        return copy(globalPatch, localPatch, mutations, childSeed, toast, sticker);
    }

    public ControllerResult withoutLocalPatch() {
        return copy(globalPatch, Map.of(), mutations, childSeed, toast, sticker);
    }

    /**
     * @deprecated Legacy combined patch; use {@link #set(String, Object)}, {@link #setStep(String, Object)},
     * {@link #setScenario(String, Object)}, and {@link #setSession(String, Object)} instead.
     * Supported for compatibility; not scheduled for removal.
     */
    @Deprecated(forRemoval = false)
    public static ControllerResult withPatch(ControllerResult base,
                                               Map<String, Object> globalPatch,
                                               Map<String, Object> localPatch) {
        if (base.kind == Kind.FAIL) {
            return base;
        }
        Map<String, Object> mergedGlobal = mergePatch(base.globalPatch, globalPatch);
        Map<String, Object> mergedLocal = mergePatch(base.localPatch, localPatch);
        return base.copy(mergedGlobal, mergedLocal, base.mutations, base.childSeed, base.toast, base.sticker);
    }

    /**
     * @deprecated Legacy session patch merge; use chained {@link #setSession(Map)} on {@code base}.
     * Supported for compatibility; not scheduled for removal.
     */
    @Deprecated(forRemoval = false)
    public static ControllerResult withGlobalPatch(
            ControllerResult base,
            Map<String, Object> globalPatch
    ) {
        if (base.kind() == Kind.FAIL) {
            return base;
        }
        return base.copy(
                mergePatch(base.globalPatch(), globalPatch),
                base.localPatch(),
                base.mutations(),
                base.childSeed(),
                base.toast(),
                base.sticker());
    }

    /**
     * @deprecated Legacy scenario patch merge; use chained {@link #setScenario(Map)} or
     * {@link #setStep(Map)} on {@code base}. Supported for compatibility; not scheduled for removal.
     */
    @Deprecated(forRemoval = false)
    public static ControllerResult withLocalPatch(
            ControllerResult base,
            Map<String, Object> localPatch
    ) {
        if (base.kind() == Kind.FAIL) {
            return base;
        }
        return base.copy(
                base.globalPatch(),
                mergePatch(base.localPatch(), localPatch),
                base.mutations(),
                base.childSeed(),
                base.toast(),
                base.sticker());
    }

    public boolean hasPatch() {
        return !globalPatch.isEmpty() || !localPatch.isEmpty() || !mutations.isEmpty();
    }

    private ControllerResult mutate(ContextMutation mutation) {
        if (kind == Kind.FAIL) {
            return this;
        }
        if (!mutation.unset()) {
            ContextWriteMaps.requireWriteEntry(mutation.key(), mutation.value());
        } else {
            ContextWriteMaps.requireNonNullKey(mutation.key());
        }
        ContextCodec.requireSupported(mutation.key(), mutation.value());
        List<ContextMutation> next = new ArrayList<>(mutations);
        next.add(mutation);
        return copy(globalPatch, localPatch, next, childSeed, toast, sticker);
    }

    private ControllerResult copy(
            Map<String, Object> global,
            Map<String, Object> local,
            List<ContextMutation> nextMutations,
            Map<String, Object> nextChildSeed,
            Toast nextToast,
            Sticker nextSticker
    ) {
        return new ControllerResult(
                kind,
                target,
                completeData,
                failMessage,
                global,
                local,
                nextToast,
                nextSticker,
                nextMutations,
                nextChildSeed,
                failCause);
    }

    private static Map<String, Object> mergePatch(Map<String, Object> existing, Map<String, Object> patch) {
        if (patch == null || patch.isEmpty()) {
            return existing;
        }
        ContextWriteMaps.validateWriteMap(patch);
        patch.forEach(ContextCodec::requireSupported);
        if (existing == null || existing.isEmpty()) {
            return Map.copyOf(patch);
        }
        java.util.HashMap<String, Object> merged = new java.util.HashMap<>(existing);
        merged.putAll(patch);
        return Map.copyOf(merged);
    }
}
