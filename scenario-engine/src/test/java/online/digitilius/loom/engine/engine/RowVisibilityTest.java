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

import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.dsl.ScenarioRow;
import online.digitilius.loom.engine.model.dsl.ScenarioTextItem;
import online.digitilius.loom.engine.model.dsl.VisibleWhen;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RowVisibilityTest {

    @Test
    void filledAndEmptyUseBlankStringForm() {
        VisibleWhen filled = new VisibleWhen("name", VisibleWhen.Operator.FILLED);
        VisibleWhen empty = new VisibleWhen("name", VisibleWhen.Operator.EMPTY);
        Map<String, Object> local = Map.of();

        assertFalse(RowVisibility.matches(filled, Map.of(), local));
        assertTrue(RowVisibility.matches(empty, Map.of(), local));

        Map<String, Object> nullName = new java.util.HashMap<>();
        nullName.put("name", null);
        assertFalse(RowVisibility.matches(filled, nullName, local));
        assertTrue(RowVisibility.matches(empty, nullName, local));

        assertFalse(RowVisibility.matches(filled, Map.of("name", ""), local));
        assertTrue(RowVisibility.matches(empty, Map.of("name", ""), local));
        assertFalse(RowVisibility.matches(filled, Map.of("name", "  "), local));
        assertTrue(RowVisibility.matches(empty, Map.of("name", "  "), local));

        assertTrue(RowVisibility.matches(filled, Map.of("name", Boolean.FALSE), local));
        assertFalse(RowVisibility.matches(empty, Map.of("name", Boolean.FALSE), local));
        assertTrue(RowVisibility.matches(filled, Map.of("name", 0), local));
        assertFalse(RowVisibility.matches(empty, Map.of("name", 0), local));
        assertTrue(RowVisibility.matches(filled, Map.of("name", "Ada"), local));
        assertFalse(RowVisibility.matches(empty, Map.of("name", "Ada"), local));
    }

    @Test
    void localContextWinsForVisibleWhenKey() {
        VisibleWhen when = new VisibleWhen("role", VisibleWhen.Operator.FILLED);
        assertFalse(RowVisibility.matches(when, Map.of("role", "parent"), Map.of("role", "")));
        assertTrue(RowVisibility.matches(when, Map.of("role", ""), Map.of("role", "child")));
    }

    @Test
    void uiOverrideWinsAndMustBeBoolean() {
        String id = "pause-row";
        VisibleWhen when = new VisibleWhen("status", VisibleWhen.Operator.FILLED);
        Map<String, Object> local = Map.of(RowVisibility.key(id), Boolean.FALSE);

        assertFalse(RowVisibility.isVisible(id, true, when, Map.of("status", "ACTIVE"), local));

        Map<String, Object> badType = Map.of(RowVisibility.key(id), "yes");
        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> RowVisibility.isVisible(id, true, when, Map.of("status", "ACTIVE"), badType));
        assertTrue(ex.getMessage().contains("must be Boolean"), ex.getMessage());
    }

    @Test
    void defaultVisibleWhenNoRules() {
        assertFalse(RowVisibility.isVisible("row", false, null, Map.of(), Map.of()));
        assertTrue(RowVisibility.isVisible("row", true, null, Map.of(), Map.of()));
        assertFalse(RowVisibility.isVisible(null, false, null, Map.of(), Map.of()));
    }

    @Test
    void visibleRowsFiltersAndHandlesNull() {
        assertEquals(List.of(), RowVisibility.visibleRows(null, Map.of(), Map.of()));
        assertEquals(List.of(), RowVisibility.visibleRows(List.of(), Map.of(), Map.of()));

        ScenarioRow hidden = new ScenarioRow("hidden", false, null, List.of());
        ScenarioRow shown = new ScenarioRow("shown", true, null, List.of());
        List<ScenarioRow> rows = List.of(hidden, shown);

        assertEquals(List.of(shown), RowVisibility.visibleRows(rows, Map.of(), Map.of()));
    }

    @Test
    void isVisibleOnRowUsesOverridesAndVisibleWhen() {
        ScenarioRow row = new ScenarioRow(
                "body",
                false,
                new VisibleWhen("x", VisibleWhen.Operator.FILLED),
                List.of(new ScenarioTextItem("text")));
        Map<String, Object> local = new LinkedHashMap<>();
        local.put(RowVisibility.key("body"), Boolean.TRUE);

        assertTrue(RowVisibility.isVisible(row, Map.of("x", Boolean.FALSE), local));
    }

    @Test
    void shorthandIsVisibleUsesLocalOnly() {
        assertTrue(RowVisibility.isVisible("id", true, Map.of(RowVisibility.key("id"), Boolean.TRUE)));
        assertFalse(RowVisibility.isVisible("id", true, Map.of(RowVisibility.key("id"), Boolean.FALSE)));
    }

    @Test
    void visibleRowsReturnsImmutableCopy() {
        ScenarioRow row = new ScenarioRow("only", true, null, List.of());
        List<ScenarioRow> source = new ArrayList<>();
        source.add(row);
        List<ScenarioRow> visible = RowVisibility.visibleRows(source, Map.of(), Map.of());

        assertEquals(List.of(row), visible);
        assertThrows(UnsupportedOperationException.class, () -> visible.add(row));
    }

    @Test
    void renderOverlayDrivesFilledVisibleWhen() {
        VisibleWhen filled = new VisibleWhen("ui.showPause", VisibleWhen.Operator.FILLED);

        assertTrue(matchesWithOverlay(filled, Map.of(), Map.of("ui.showPause", "yes")));
        Map<String, Object> nullOverlay = new LinkedHashMap<>();
        nullOverlay.put("ui.showPause", null);
        assertFalse(matchesWithOverlay(filled, nullOverlay, Map.of()));
        assertFalse(matchesWithOverlay(filled, Map.of("ui.showPause", ""), Map.of("ui.showPause", "yes")));
        assertFalse(matchesWithOverlay(filled, Map.of("ui.showPause", "   "), Map.of()));

        assertTrue(matchesWithOverlay(filled, Map.of("ui.showPause", "yes"), Map.of()));
        assertTrue(matchesWithOverlay(filled, Map.of("ui.showPause", Boolean.TRUE), Map.of()));
        assertTrue(matchesWithOverlay(filled, Map.of("ui.showPause", Boolean.FALSE), Map.of()));
        assertTrue(matchesWithOverlay(filled, Map.of("ui.showPause", 1), Map.of()));
    }

    @Test
    void renderOverlayEmptyVisibleWhen() {
        VisibleWhen empty = new VisibleWhen("ui.banner", VisibleWhen.Operator.EMPTY);
        assertTrue(matchesWithOverlay(empty, Map.of(), Map.of()));
        Map<String, Object> nullBanner = new LinkedHashMap<>();
        nullBanner.put("ui.banner", null);
        assertTrue(matchesWithOverlay(empty, nullBanner, Map.of("ui.banner", "x")));
        assertTrue(matchesWithOverlay(empty, Map.of("ui.banner", ""), Map.of("ui.banner", "x")));
    }

    @Test
    void uiOverrideWinsOverVisibleWhenOnRenderScope() {
        VisibleWhen filled = new VisibleWhen("ui.flag", VisibleWhen.Operator.FILLED);
        ScenarioInstance frame = new ScenarioInstance("s", "step", Map.of(RowVisibility.key("row"), Boolean.FALSE), null);
        RenderScope scope = RenderScope.forFrame(Map.of("ui.flag", "on"), frame, Map.of());
        assertFalse(RowVisibility.isVisible("row", true, filled, scope));
    }

    private static boolean matchesWithOverlay(
            VisibleWhen when,
            Map<String, Object> overlay,
            Map<String, Object> step
    ) {
        ScenarioInstance frame = new ScenarioInstance("s", "step", step, null);
        RenderScope scope = RenderScope.forFrame(overlay, frame, Map.of());
        return RowVisibility.matches(when, scope);
    }
}
