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
                            Toast toast,
                            Sticker sticker) {
        this(kind, target, completeData, failMessage, toast, sticker, List.of(), Map.of(), null);
    }

    public ControllerResult(Kind kind,
                            String target,
                            Map<String, Object> completeData,
                            String failMessage,
                            Toast toast,
                            Sticker sticker,
                            Throwable failCause) {
        this(kind, target, completeData, failMessage, toast, sticker, List.of(), Map.of(), failCause);
    }

    public ControllerResult(Kind kind,
                            String target,
                            Map<String, Object> completeData,
                            String failMessage,
                            Toast toast,
                            Sticker sticker,
                            List<ContextMutation> mutations,
                            Throwable failCause) {
        this(kind, target, completeData, failMessage, toast, sticker, mutations, Map.of(), failCause);
    }

    public static ControllerResult stay() {
        return new ControllerResult(Kind.STAY, null, Map.of(), null, null, null);
    }

    public static ControllerResult gotoStep(String stepId) {
        return new ControllerResult(Kind.GOTO, stepId, Map.of(), null, null, null);
    }

    public static ControllerResult call(String scenarioId) {
        return new ControllerResult(Kind.CALL, scenarioId, Map.of(), null, null, null);
    }

    public static ControllerResult complete(Map<String, Object> data) {
        return new ControllerResult(Kind.COMPLETE, null, data, null, null, null);
    }

    public static ControllerResult complete() {
        return complete(Collections.emptyMap());
    }

    /**
     * Pop current scenario frame (same as YAML {@code type: exit} / Back).
     */
    public static ControllerResult exit() {
        return new ControllerResult(Kind.EXIT, null, Map.of(), null, null, null);
    }

    public static ControllerResult fail(String message) {
        return new ControllerResult(Kind.FAIL, null, Map.of(), message, null, null);
    }

    /**
     * Failure that keeps the throwable behind it. The engine delivers the cause
     * to {@link online.digitilius.loom.engine.engine.ScenarioDiagnostics}
     * and does not persist it.
     */
    public static ControllerResult fail(String message, Throwable cause) {
        return new ControllerResult(Kind.FAIL, null, Map.of(), message, null, null, cause);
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
        return copy(mutations, childSeed, toast, sticker);
    }

    /**
     * Attach sticker feedback for the result frame. {@link Kind#FAIL} is returned unchanged.
     */
    public ControllerResult withSticker(Sticker sticker) {
        if (kind == Kind.FAIL) {
            return this;
        }
        return copy(mutations, childSeed, toast, sticker);
    }

    ControllerResult withChildSeed(Map<String, Object> childSeed) {
        if (kind == Kind.FAIL) {
            return this;
        }
        return copy(mutations, childSeed, toast, sticker);
    }

    public boolean hasPatch() {
        return !mutations.isEmpty();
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
        return copy(next, childSeed, toast, sticker);
    }

    private ControllerResult copy(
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
                nextToast,
                nextSticker,
                nextMutations,
                nextChildSeed,
                failCause);
    }
}