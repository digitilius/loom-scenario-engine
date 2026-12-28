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

package online.digitilius.loom.engine.context;

import java.util.Collections;
import java.util.Map;

/**
 * The {@link ScenarioContext} a controller sees. The maps stay live views of engine state, so
 * a handler reads what the current transition has written, but they are read-only: context is
 * written through {@code ControllerResult} patches, never through the map a handler was handed.
 *
 * <p>{@link #get(String)} and typed {@link #get(ContextKey)} return read-only nested
 * {@link java.util.List}, {@link java.util.Map}, and {@link java.util.Set} views when the stored
 * value is a collection. Values read through
 * {@link ScopeView#asMap()} or the direct map accessors are not re-wrapped: do not mutate nested
 * collections obtained that way.
 */
public final class DefaultScenarioContext implements ScenarioContext {

    private final Map<String, Object> overlay;
    private final Map<String, Object> step;
    private final Map<String, Object> scenario;
    private final Map<String, Object> session;

    /**
     * Two-map form used by older call sites: {@code global} is session, {@code local} is scenario.
     */
    public DefaultScenarioContext(Map<String, Object> globalContext, Map<String, Object> localContext) {
        this(Map.of(), Map.of(), localContext, globalContext);
    }

    public DefaultScenarioContext(
            Map<String, Object> overlay,
            Map<String, Object> step,
            Map<String, Object> scenario,
            Map<String, Object> session
    ) {
        this.overlay = wrap(overlay);
        this.step = wrap(step);
        this.scenario = wrap(scenario);
        this.session = wrap(session);
    }

    private static Map<String, Object> wrap(Map<String, Object> values) {
        return values == null ? Map.of() : Collections.unmodifiableMap(values);
    }

    @Override
    public Object get(String key) {
        return ContextImmutability.readOnlyView(
                ContextResolver.get(overlay, step, scenario, session, key));
    }

    @Override
    public <T> T get(ContextKey<T> key) {
        Object value = get(key.name());
        if (value == null) {
            return null;
        }
        if (!key.type().isInstance(value)) {
            throw new ClassCastException(
                    "Context key '" + key.name() + "' expected " + key.type().getName()
                            + " but was " + value.getClass().getName());
        }
        return key.type().cast(value);
    }

    @Override
    public boolean isFilled(String key) {
        return ContextResolver.isFilled(overlay, step, scenario, session, key);
    }

    @Override
    public ScopeView step() {
        return new ScopeView(step);
    }

    @Override
    public ScopeView scenario() {
        return new ScopeView(scenario);
    }

    @Override
    public ScopeView session() {
        return new ScopeView(session);
    }

    /**
     * @return read-only view of the session context
     */
    public Map<String, Object> globalContext() {
        return session;
    }

    /**
     * @return read-only view of the scenario (frame) context
     */
    public Map<String, Object> localContext() {
        return scenario;
    }

    public Map<String, Object> overlay() {
        return overlay;
    }

    public Map<String, Object> stepContext() {
        return step;
    }

    public Map<String, Object> scenarioContext() {
        return scenario;
    }

    public Map<String, Object> sessionContext() {
        return session;
    }
}
