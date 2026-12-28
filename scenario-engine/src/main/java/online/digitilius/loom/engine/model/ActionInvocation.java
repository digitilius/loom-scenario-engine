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

package online.digitilius.loom.engine.model;

/**
 * Structured representation of an action command after runtime parsing.
 * <p>
 * {@link #argument()} returns {@code null} when the action has no payload.
 * <p>
 * {@code @Action} handlers receive a non-null {@code ActionInvocation} via
 * {@link online.digitilius.loom.engine.controller.ControllerContext#action()}.
 * Lifecycle callbacks ({@code @OnStepEnter}, {@code @OnStepExit}) receive
 * {@code null} action.
 */
public record ActionInvocation(String name, String argument) {

    /**
     * Parses an action payload (the part after the {@code action:} prefix).
     * Splits on the first {@code :} only; everything after it is the argument.
     */
    public static ActionInvocation parse(String payload) {
        if (payload == null || payload.isBlank()) {
            throw new IllegalArgumentException("Action payload must not be blank");
        }
        int colon = payload.indexOf(':');
        if (colon < 0) {
            return new ActionInvocation(payload, null);
        }
        String name = payload.substring(0, colon);
        if (name.isEmpty()) {
            throw new IllegalArgumentException("Action name must not be empty");
        }
        return new ActionInvocation(name, payload.substring(colon + 1));
    }
}
