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

import java.util.ArrayList;
import java.util.List;

/**
 * Channel-neutral representation of one scenario screen.
 *
 * @param textBlocks ordered text content
 * @param fields rendered field values
 * @param actionRows action controls grouped by row
 * @param input input definition for the active interaction
 * @param interactionMode expected adapter interaction
 * @param imageClasspath optional classpath image
 * @param poll optional poll definition
 */
public record RenderModel(
        List<RenderTextBlock> textBlocks,
        List<FieldRender> fields,
        List<List<ActionRender>> actionRows,
        InputRender input,
        InteractionMode interactionMode,
        String imageClasspath,
        PollRender poll
) {
    public RenderModel {
        textBlocks = List.copyOf(textBlocks);
        fields = List.copyOf(fields);
        actionRows = copyRows(actionRows);
    }

    private static List<List<ActionRender>> copyRows(List<List<ActionRender>> rows) {
        List<List<ActionRender>> copy = new ArrayList<>(rows.size());
        for (List<ActionRender> row : rows) {
            copy.add(List.copyOf(row));
        }
        return List.copyOf(copy);
    }

    public RenderModel(
            List<RenderTextBlock> textBlocks,
            List<FieldRender> fields,
            List<List<ActionRender>> actionRows,
            InputRender input,
            InteractionMode interactionMode
    ) {
        this(textBlocks, fields, actionRows, input, interactionMode, null, null);
    }

    public RenderModel(
            List<RenderTextBlock> textBlocks,
            List<FieldRender> fields,
            List<List<ActionRender>> actionRows,
            InputRender input,
            InteractionMode interactionMode,
            String imageClasspath
    ) {
        this(textBlocks, fields, actionRows, input, interactionMode, imageClasspath, null);
    }

    /**
     * Returns all actions in display order.
     *
     * @return flattened action rows
     */
    public List<ActionRender> actions() {
        return actionRows.stream().flatMap(List::stream).toList();
    }
}
