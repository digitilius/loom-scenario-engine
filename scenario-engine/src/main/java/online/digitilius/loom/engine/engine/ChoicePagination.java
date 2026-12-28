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
import online.digitilius.loom.engine.i18n.ScenarioRenderContext;
import online.digitilius.loom.engine.model.ChoiceOption;
import online.digitilius.loom.engine.model.ChoicePaginationDefinition;
import online.digitilius.loom.engine.model.ChoicePaginationRender;
import online.digitilius.loom.engine.model.dsl.ResolvableText;

import java.util.List;
import java.util.Map;

/**
 * Reserved callback values used by adapters for choice pagination controls, plus the paging
 * arithmetic behind them.
 *
 * <p>Hosts get the pagination row from
 * {@link online.digitilius.loom.engine.adapter.ScreenKeyboard}, which already carries these
 * values; an adapter that recognises them by hand depends on an engine internal.</p>
 */
@InternalApi
public final class ChoicePagination {

    /** Selects the first page. */
    public static final String PAGE_FIRST = "__choice:page:first";
    /** Selects the previous page. */
    public static final String PAGE_PREV = "__choice:page:prev";
    /** Selects the next page. */
    public static final String PAGE_NEXT = "__choice:page:next";
    /** Selects the last page. */
    public static final String PAGE_LAST = "__choice:page:last";
    static final int DEFAULT_PAGE_SIZE = 5;

    private ChoicePagination() {
    }

    static boolean isPageNavigation(String value) {
        return PAGE_FIRST.equals(value)
                || PAGE_PREV.equals(value)
                || PAGE_NEXT.equals(value)
                || PAGE_LAST.equals(value);
    }

    static int resolvePageSize(
            Map<String, Object> globalContext,
            Map<String, Object> localContext,
            String pageSizeKey
    ) {
        Object raw = resolveContextValue(globalContext, localContext, pageSizeKey);
        if (raw == null) {
            return DEFAULT_PAGE_SIZE;
        }
        try {
            int parsed = Integer.parseInt(raw.toString());
            return parsed > 0 ? parsed : DEFAULT_PAGE_SIZE;
        } catch (NumberFormatException ex) {
            return DEFAULT_PAGE_SIZE;
        }
    }

    static int resolvePage(
            Map<String, Object> globalContext,
            Map<String, Object> localContext,
            String pageKey
    ) {
        Object raw = resolveContextValue(globalContext, localContext, pageKey);
        if (raw == null) {
            return 0;
        }
        try {
            int parsed = Integer.parseInt(raw.toString());
            return Math.max(0, parsed);
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    static int clampPage(int page, int total, int pageSize) {
        if (total <= 0 || pageSize <= 0) {
            return 0;
        }
        int maxPage = Math.max(0, (total - 1) / pageSize);
        return Math.min(page, maxPage);
    }

    static List<ChoiceOption> slice(List<ChoiceOption> options, int page, int pageSize) {
        if (options == null || options.isEmpty() || pageSize <= 0) {
            return List.of();
        }
        int from = page * pageSize;
        if (from >= options.size()) {
            return List.of();
        }
        int to = Math.min(from + pageSize, options.size());
        return List.copyOf(options.subList(from, to));
    }

    static ChoicePaginationRender buildRender(
            ChoicePaginationDefinition pagination,
            Map<String, Object> globalContext,
            Map<String, Object> localContext,
            int total,
            int page,
            int pageSize,
            ScenarioRenderContext renderContext
    ) {
        int from = page * pageSize;
        int to = Math.min(from + pageSize, total);
        boolean prevEnabled = page > 0;
        boolean nextEnabled = to < total;
        return new ChoicePaginationRender(
                renderLabel(pagination.first(), globalContext, localContext, renderContext),
                renderLabel(pagination.prev(), globalContext, localContext, renderContext),
                renderLabel(pagination.next(), globalContext, localContext, renderContext),
                renderLabel(pagination.last(), globalContext, localContext, renderContext),
                renderLabel(pagination.inactiveLabel(), globalContext, localContext, renderContext),
                prevEnabled,
                nextEnabled,
                pagination.firstFormat(),
                pagination.prevFormat(),
                pagination.nextFormat(),
                pagination.lastFormat(),
                pagination.inactiveFormat());
    }

    /**
     * Splits {@code allOptions} into pages.
     *
     * <p>{@code totalOptions} is the authoritative number of options and comes from
     * {@link online.digitilius.loom.engine.choice.ChoiceOptionsResolver#count}, so a
     * provider that can answer the count cheaply is not forced to have the list measured for it.
     * </p>
     *
     * <p>When {@code allOptions} is longer than the page size, it is treated as the full list and
     * sliced. When it is no longer than the page size, it is treated as the page the provider
     * already selected — that is how a database-backed provider returns one window without the
     * engine cutting it again.</p>
     */
    static PaginatedChoice paginate(
            ChoicePaginationDefinition pagination,
            List<ChoiceOption> allOptions,
            long totalOptions,
            Map<String, Object> globalContext,
            Map<String, Object> localContext,
            ScenarioRenderContext renderContext
    ) {
        List<ChoiceOption> options = allOptions == null ? List.of() : allOptions;
        int total = clampTotal(totalOptions);
        int pageSize = resolvePageSize(globalContext, localContext, pagination.pageSizeKey());
        int page = clampPage(resolvePage(globalContext, localContext, pagination.pageKey()), total, pageSize);
        List<ChoiceOption> pageOptions = pageOf(options, page, pageSize);
        ChoicePaginationRender paginationRender = total <= pageSize
                ? null
                : buildRender(pagination, globalContext, localContext, total, page, pageSize, renderContext);
        return new PaginatedChoice(pageOptions, paginationRender, page, total, pageSize);
    }

    /**
     * Returns the window to show. A list longer than {@code pageSize} is the full option set and
     * is sliced; a list that already fits is the page the provider chose.
     */
    static List<ChoiceOption> pageOf(List<ChoiceOption> options, int page, int pageSize) {
        if (options == null || options.isEmpty() || pageSize <= 0) {
            return List.of();
        }
        if (options.size() > pageSize) {
            return slice(options, page, pageSize);
        }
        return List.copyOf(options);
    }

    static int clampTotal(long totalOptions) {
        if (totalOptions <= 0) {
            return 0;
        }
        return (int) Math.min(totalOptions, Integer.MAX_VALUE);
    }

    record PaginatedChoice(
            List<ChoiceOption> pageOptions,
            ChoicePaginationRender paginationRender,
            int page,
            int total,
            int pageSize) {
    }

    /**
     * Writes the human-readable page counters ({@code pageKey.current} and {@code pageKey.total})
     * into the render overlay. They are not stored on the session.
     */
    static void syncPageMetadata(
            Map<String, Object> overlay,
            String pageKey,
            PaginatedChoice paginated
    ) {
        if (overlay == null || pageKey == null || pageKey.isBlank() || paginated == null) {
            return;
        }
        overlay.put(pageKey + ".current", paginated.page() + 1);
        overlay.put(pageKey + ".total", totalPages(paginated.total(), paginated.pageSize()));
    }

    static int totalPages(int total, int pageSize) {
        if (total <= 0 || pageSize <= 0) {
            return 1;
        }
        return Math.max(1, (total + pageSize - 1) / pageSize);
    }

    static int nextPage(int page, String direction, int total, int pageSize) {
        if (PAGE_FIRST.equals(direction)) {
            return 0;
        }
        if (PAGE_PREV.equals(direction)) {
            return page > 0 ? page - 1 : page;
        }
        if (PAGE_NEXT.equals(direction)) {
            int from = (page + 1) * pageSize;
            return from < total ? page + 1 : page;
        }
        if (PAGE_LAST.equals(direction)) {
            if (total <= 0 || pageSize <= 0) {
                return 0;
            }
            return Math.max(0, (total - 1) / pageSize);
        }
        return page;
    }

    private static String renderLabel(
            ResolvableText text,
            Map<String, Object> globalContext,
            Map<String, Object> localContext,
            ScenarioRenderContext renderContext
    ) {
        return text == null ? "" : ResolvableTextRenderer.render(text, globalContext, localContext, renderContext);
    }

    private static Object resolveContextValue(
            Map<String, Object> globalContext,
            Map<String, Object> localContext,
            String key
    ) {
        if (key == null || key.isBlank()) {
            return null;
        }
        if (localContext != null && localContext.containsKey(key)) {
            return localContext.get(key);
        }
        if (globalContext != null) {
            return globalContext.get(key);
        }
        return null;
    }
}
