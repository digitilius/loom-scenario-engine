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

import online.digitilius.loom.engine.model.ChoiceOption;
import online.digitilius.loom.engine.model.ChoicePaginationDefinition;
import online.digitilius.loom.engine.model.dsl.ResolvableText;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChoicePaginationTest {

    private static final ChoicePaginationDefinition PAGINATION = new ChoicePaginationDefinition(
            "items.page",
            "list.pageSize",
            ResolvableText.key("nav.first_page"),
            ResolvableText.key("nav.prev_page"),
            ResolvableText.key("nav.next_page"),
            ResolvableText.key("nav.last_page"),
            ResolvableText.key("nav.no_page"));

    @Test
    void sliceReturnsPageWindow() {
        List<ChoiceOption> all = IntStream.range(0, 12)
                .mapToObj(i -> new ChoiceOption("v" + i, null, "Item " + i))
                .toList();

        assertEquals(5, ChoicePagination.slice(all, 0, 5).size());
        assertEquals(2, ChoicePagination.slice(all, 2, 5).size());
    }

    @Test
    void clampPageReturnsZeroWhenTotalOrPageSizeIsNotPositive() {
        assertEquals(0, ChoicePagination.clampPage(3, 0, 5));
        assertEquals(0, ChoicePagination.clampPage(3, 10, 0));
        assertEquals(0, ChoicePagination.clampPage(3, -1, 5));
        assertEquals(0, ChoicePagination.clampPage(0, 10, 5));
    }

    @Test
    void clampPageCapsAtTheLastOccupiedPage() {
        assertEquals(1, ChoicePagination.clampPage(9, 10, 5));
        assertEquals(0, ChoicePagination.clampPage(9, 5, 5));
        assertEquals(2, ChoicePagination.clampPage(2, 12, 5));
    }

    @Test
    void pageOfSlicesAListLongerThanThePageSize() {
        List<ChoiceOption> all = IntStream.range(0, 12)
                .mapToObj(i -> new ChoiceOption("v" + i, null, "Item " + i))
                .toList();

        List<ChoiceOption> page = ChoicePagination.pageOf(all, 1, 5);

        assertEquals(List.of("v5", "v6", "v7", "v8", "v9"),
                page.stream().map(ChoiceOption::value).toList());
    }

    @Test
    void pageOfKeepsAListThatAlreadyFitsThePage() {
        List<ChoiceOption> page = IntStream.range(10, 12)
                .mapToObj(i -> new ChoiceOption("v" + i, null, "Item " + i))
                .toList();

        List<ChoiceOption> shown = ChoicePagination.pageOf(page, 2, 5);

        assertEquals(List.of("v10", "v11"),
                shown.stream().map(ChoiceOption::value).toList());
    }

    @Test
    void paginateBuildsEnabledFlags() {
        List<ChoiceOption> all = IntStream.range(0, 6)
                .mapToObj(i -> new ChoiceOption("v" + i, null, "Item " + i))
                .toList();
        Map<String, Object> global = Map.of("items.page", 1, "list.pageSize", 3);

        ChoicePagination.PaginatedChoice paginated = ChoicePagination.paginate(
                PAGINATION, all, all.size(), global, Map.of(), null);

        assertEquals(3, paginated.pageOptions().size());
        assertTrue(paginated.paginationRender().prevEnabled());
        assertFalse(paginated.paginationRender().nextEnabled());
    }

    @Test
    void paginateTrustsTheSuppliedTotalOverTheListSize() {
        List<ChoiceOption> all = IntStream.range(0, 6)
                .mapToObj(i -> new ChoiceOption("v" + i, null, "Item " + i))
                .toList();
        Map<String, Object> global = Map.of("items.page", 1, "list.pageSize", 3);

        ChoicePagination.PaginatedChoice paginated = ChoicePagination.paginate(
                PAGINATION, all, 30L, global, Map.of(), null);

        assertEquals(30, paginated.total());
        assertTrue(paginated.paginationRender().nextEnabled());
    }

    @Test
    void paginateOmitsRenderWhenTotalWithinPageSize() {
        List<ChoiceOption> all = IntStream.range(0, 3)
                .mapToObj(i -> new ChoiceOption("v" + i, null, "Item " + i))
                .toList();
        Map<String, Object> global = Map.of("list.pageSize", 12);

        ChoicePagination.PaginatedChoice paginated = ChoicePagination.paginate(
                PAGINATION, all, all.size(), global, Map.of(), null);

        assertEquals(3, paginated.pageOptions().size());
        assertNull(paginated.paginationRender());
    }

    @Test
    void nextPageNoOpsAtBounds() {
        assertEquals(0, ChoicePagination.nextPage(0, ChoicePagination.PAGE_PREV, 10, 5));
        assertEquals(1, ChoicePagination.nextPage(0, ChoicePagination.PAGE_NEXT, 10, 5));
        assertEquals(1, ChoicePagination.nextPage(1, ChoicePagination.PAGE_NEXT, 10, 5));
        assertEquals(0, ChoicePagination.nextPage(1, ChoicePagination.PAGE_FIRST, 10, 5));
        assertEquals(1, ChoicePagination.nextPage(0, ChoicePagination.PAGE_LAST, 10, 5));
        assertEquals(1, ChoicePagination.nextPage(1, ChoicePagination.PAGE_LAST, 10, 5));
    }

    @Test
    void totalPagesUsesAtLeastOnePage() {
        assertEquals(1, ChoicePagination.totalPages(0, 5));
        assertEquals(1, ChoicePagination.totalPages(3, 5));
        assertEquals(2, ChoicePagination.totalPages(6, 5));
    }

    @Test
    void syncPageMetadataWritesCurrentAndTotal() {
        ChoicePagination.PaginatedChoice paginated = new ChoicePagination.PaginatedChoice(
                List.of(), null, 1, 6, 5);

        java.util.Map<String, Object> overlay = new java.util.HashMap<>();
        ChoicePagination.syncPageMetadata(overlay, "family.page", paginated);

        assertEquals(2, overlay.get("family.page.current"));
        assertEquals(2, overlay.get("family.page.total"));
    }

    @Test
    void syncPageMetadataWithoutStackWritesNothing() {
        ChoicePagination.PaginatedChoice paginated = new ChoicePagination.PaginatedChoice(
                List.of(), null, 1, 6, 5);

        assertDoesNotThrow(() -> ChoicePagination.syncPageMetadata(null, "family.page", paginated));
    }
}
