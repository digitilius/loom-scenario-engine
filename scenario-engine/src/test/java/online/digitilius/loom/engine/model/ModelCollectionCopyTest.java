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

import online.digitilius.loom.engine.model.action.GotoAction;
import online.digitilius.loom.engine.model.dsl.PollDefinition;
import online.digitilius.loom.engine.model.dsl.ResolvableText;
import online.digitilius.loom.engine.model.dsl.ScenarioItem;
import online.digitilius.loom.engine.model.dsl.ScenarioRow;
import online.digitilius.loom.engine.model.dsl.ScenarioTextItem;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Public model records are built from programmatic collections as well as from YAML, so they copy
 * what the caller passes and keep the order the caller declared.
 */
class ModelCollectionCopyTest {

    @Test
    void scenarioDefinitionCopiesHeaderAndSteps() {
        List<ScenarioRow> header = new ArrayList<>(List.of(row("Header")));
        Map<String, ScenarioStep> steps = new LinkedHashMap<>();
        steps.put("main", step("Main"));
        ScenarioDefinition definition = new ScenarioDefinition("demo", "main", false, header, null, steps);

        header.add(row("Added later"));
        steps.put("extra", step("Extra"));

        assertEquals(1, definition.header().size());
        assertEquals(List.of("main"), List.copyOf(definition.steps().keySet()));
        assertThrows(UnsupportedOperationException.class, () -> definition.header().add(row("No")));
        assertThrows(UnsupportedOperationException.class, () -> definition.steps().put("no", step("No")));
    }

    @Test
    void scenarioDefinitionKeepsStepDeclarationOrder() {
        Map<String, ScenarioStep> steps = new LinkedHashMap<>();
        steps.put("third", step("Third"));
        steps.put("first", step("First"));
        steps.put("second", step("Second"));

        ScenarioDefinition definition = new ScenarioDefinition("demo", "third", false, steps);

        assertEquals(List.of("third", "first", "second"), List.copyOf(definition.steps().keySet()));
    }

    @Test
    void scenarioStepCopiesBodyAndActions() {
        List<ScenarioRow> body = new ArrayList<>(List.of(row("Body")));
        List<ScenarioRow> actions = new ArrayList<>(List.of(row("Action")));
        ScenarioStep step = new ScenarioStep(body, actions, null);

        body.add(row("Added later"));
        actions.add(row("Added later"));

        assertEquals(1, step.body().size());
        assertEquals(1, step.actions().size());
    }

    @Test
    void scenarioRowCopiesItems() {
        List<ScenarioItem> items = new ArrayList<>(List.of(new ScenarioTextItem("First")));
        ScenarioRow row = new ScenarioRow(items);

        items.add(new ScenarioTextItem("Added later"));

        assertEquals(1, row.items().size());
        assertThrows(UnsupportedOperationException.class, () -> row.items().add(new ScenarioTextItem("No")));
    }

    @Test
    void renderModelCopiesActionRowsIncludingInnerLists() {
        List<ActionRender> firstRow = new ArrayList<>(List.of(new ActionRender("Next", new GotoAction("b"))));
        List<List<ActionRender>> rows = new ArrayList<>(List.of(firstRow));
        RenderModel model = new RenderModel(
                new ArrayList<>(List.of(new RenderTextBlock.Plain("Body"))),
                new ArrayList<>(),
                rows,
                null,
                InteractionMode.COMMAND);

        firstRow.add(new ActionRender("Added later", new GotoAction("c")));
        rows.add(List.of(new ActionRender("Added later", new GotoAction("d"))));

        assertEquals(1, model.actionRows().size());
        assertEquals(1, model.actionRows().get(0).size());
        assertThrows(UnsupportedOperationException.class,
                () -> model.actionRows().get(0).add(new ActionRender("No", new GotoAction("e"))));
    }

    @Test
    void renderModelKeepsButtonOrder() {
        RenderModel model = new RenderModel(
                List.of(),
                List.of(),
                List.of(
                        List.of(
                                new ActionRender("Third", new GotoAction("c")),
                                new ActionRender("First", new GotoAction("a"))),
                        List.of(new ActionRender("Second", new GotoAction("b")))),
                null,
                InteractionMode.COMMAND);

        assertEquals(List.of("Third", "First", "Second"), model.actions().stream()
                .map(ActionRender::text)
                .toList());
    }

    @Test
    void pollDefinitionCopiesOptionsAndKeepsOrder() {
        List<ResolvableText> options = new ArrayList<>(List.of(
                ResolvableText.literal("Third"),
                ResolvableText.literal("First"),
                ResolvableText.literal("Second")));
        PollDefinition poll = new PollDefinition(
                PollKind.REGULAR,
                ResolvableText.literal("Pick one"),
                options,
                null,
                null,
                null,
                null);

        options.add(ResolvableText.literal("Added later"));

        assertEquals(List.of("Third", "First", "Second"), poll.options().stream()
                .map(ResolvableText::text)
                .toList());
        assertThrows(UnsupportedOperationException.class,
                () -> poll.options().add(ResolvableText.literal("No")));
    }

    @Test
    void pollRenderCopiesOptionsAndKeepsOrder() {
        List<String> options = new ArrayList<>(List.of("Third", "First", "Second"));
        PollRender poll = new PollRender(
                PollKind.REGULAR, "Pick one", options, null, null, null, null);

        options.add("Added later");

        assertEquals(List.of("Third", "First", "Second"), poll.options());
    }

    @Test
    void stackSnapshotCopiesContextAndFrames() {
        Map<String, Object> globalContext = new LinkedHashMap<>();
        globalContext.put("session.user", "user-1");
        List<ScenarioInstance> frames = new ArrayList<>(
                List.of(new ScenarioInstance("demo", "main", Map.of(), null)));

        StackSnapshot snapshot = new StackSnapshot(globalContext, frames);

        globalContext.put("session.user", "user-2");
        frames.add(new ScenarioInstance("demo", "second", Map.of(), null));

        assertEquals("user-1", snapshot.globalContext().get("session.user"));
        assertEquals(1, snapshot.frames().size());
        assertThrows(UnsupportedOperationException.class,
                () -> snapshot.globalContext().put("session.user", "user-3"));
    }

    @Test
    void stackSnapshotKeepsNullContextValues() {
        Map<String, Object> globalContext = new LinkedHashMap<>();
        globalContext.put("task.title", null);

        StackSnapshot snapshot = new StackSnapshot(globalContext, List.of());

        assertEquals(1, snapshot.globalContext().size());
        assertNull(snapshot.globalContext().get("task.title"));
    }

    private static ScenarioRow row(String text) {
        return new ScenarioRow(List.of(new ScenarioTextItem(text)));
    }

    private static ScenarioStep step(String text) {
        return new ScenarioStep(List.of(row(text)), List.of(), null);
    }
}
