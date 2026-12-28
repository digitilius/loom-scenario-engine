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

import online.digitilius.loom.engine.choice.ChoiceProviderContext;
import online.digitilius.loom.engine.choice.DefaultChoiceProviderContext;
import online.digitilius.loom.engine.context.ScenarioContext;
import online.digitilius.loom.engine.i18n.ScenarioRenderContext;

import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Builds a {@link ChoiceProviderContext} out of the raw parts the engine holds while it renders
 * a step.
 *
 * <p>The engine calls this on every choice resolution, so a host does not need it in production
 * code. It exists on the stable surface for the other direction: a host that writes a unit test
 * for its own {@link online.digitilius.loom.engine.choice.ChoiceProvider} needs a context
 * to pass to it, and assembling one by hand means depending on the context implementation types
 * instead:</p>
 *
 * <pre class="code">
 * ChoiceProviderContext context = ChoiceProviderContexts.from(
 *         "order", "pick-city",
 *         Map.of("user.id", 42L),
 *         Map.of("order.country", "DE"),
 *         null);
 *
 * List&lt;ChoiceOption&gt; options = new CityChoiceProvider(repository).getOptions(context);
 * </pre>
 *
 * <p>A paginated input passes {@link ChoiceProviderContext#page()} and
 * {@link ChoiceProviderContext#pageSize()} on the same context. Tests that do not care about
 * paging use this five-argument form, which leaves both at {@code 0} ("return every option").
 * {@link #from(String, String, Map, Map, ScenarioRenderContext, int, int)} sets them explicitly,
 * and {@link #withPage(ChoiceProviderContext, int, int)} copies an existing context.</p>
 */
public final class ChoiceProviderContexts {

    private ChoiceProviderContexts() {
    }

    /**
     * Assembles a context for one choice resolution.
     *
     * <p>The two maps are wrapped unmodifiable and handed to the provider as a single
     * {@link ScenarioContext}, which reads a key from the local context first and falls back to
     * the global one. Pass {@link java.util.Map#of()} rather than {@code null} for a scope the
     * test does not care about; a {@code null} map is rejected.</p>
     *
     * @param scenarioId    id of the scenario being rendered, readable by the provider as
     *                      {@link ChoiceProviderContext#scenarioId()}; may be blank, the engine
     *                      does not resolve anything from it
     * @param stepId        id of the step whose input declares the choice source, readable as
     *                      {@link ChoiceProviderContext#stepId()}
     * @param globalContext values that survive the whole scenario instance, never {@code null}
     * @param localContext  values collected in the current step frame, never {@code null}; a key
     *                      present here shadows the same key in {@code globalContext}
     * @param renderContext render context to take the locale from, or {@code null} for a context
     *                      whose {@link ChoiceProviderContext#locale()} is {@code null} — that is
     *                      the shape a provider sees when the adapter renders without a locale,
     *                      so a provider that formats option labels has to tolerate it
     * @return a read-only context, safe to reuse across calls
     * @throws NullPointerException if either map is {@code null}
     */
    public static ChoiceProviderContext from(
            String scenarioId,
            String stepId,
            Map<String, Object> globalContext,
            Map<String, Object> localContext,
            ScenarioRenderContext renderContext
    ) {
        return from(scenarioId, stepId, globalContext, localContext, renderContext, 0, 0);
    }

    /**
     * Assembles a context for one choice resolution, including the page the engine is rendering.
     *
     * @param page     0-based page index; {@code 0} when the input has no pagination
     * @param pageSize page size; {@code 0} means return every option
     * @throws NullPointerException     if either map is {@code null}
     * @throws IllegalArgumentException if {@code page} or {@code pageSize} is negative
     */
    public static ChoiceProviderContext from(
            String scenarioId,
            String stepId,
            Map<String, Object> globalContext,
            Map<String, Object> localContext,
            ScenarioRenderContext renderContext,
            int page,
            int pageSize
    ) {
        ScenarioContext scenarioContext = ContextHelper.createContext(
                Collections.unmodifiableMap(globalContext),
                Collections.unmodifiableMap(localContext));
        Locale locale = renderContext == null ? null : renderContext.locale();
        return new DefaultChoiceProviderContext(
                scenarioId, stepId, locale, scenarioContext, page, pageSize);
    }

    /**
     * Assembles a context for one choice resolution with a render overlay (spec §14.2).
     */
    public static ChoiceProviderContext fromRender(
            String scenarioId,
            String stepId,
            RenderScope scope,
            ScenarioRenderContext renderContext,
            int page,
            int pageSize
    ) {
        Objects.requireNonNull(scope, "scope");
        ScenarioContext scenarioContext = ContextHelper.createContext(
                scope.immutableOverlayView(),
                scope.step(),
                scope.scenario(),
                scope.session());
        Locale locale = renderContext == null ? null : renderContext.locale();
        return new DefaultChoiceProviderContext(
                scenarioId, stepId, locale, scenarioContext, page, pageSize);
    }

    /**
     * Copies {@code context} with a different page and page size, keeping identity, locale, and
     * scenario state.
     *
     * @throws NullPointerException     if {@code context} is {@code null}
     * @throws IllegalArgumentException if {@code page} or {@code pageSize} is negative
     */
    public static ChoiceProviderContext withPage(ChoiceProviderContext context, int page, int pageSize) {
        Objects.requireNonNull(context, "context");
        if (context.page() == page && context.pageSize() == pageSize) {
            return context;
        }
        return new DefaultChoiceProviderContext(
                context.scenarioId(),
                context.stepId(),
                context.locale(),
                context.scenarioContext(),
                page,
                pageSize);
    }
}
