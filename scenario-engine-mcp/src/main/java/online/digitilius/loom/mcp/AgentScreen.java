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

package online.digitilius.loom.mcp;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Agent-facing screen assembled from {@code ScreenView}. Action ids are valid
 * only for this screen of this session.
 *
 * @param sessionId MCP handle
 * @param scenarioId current scenario
 * @param stepId current step
 * @param done always {@code false} on a live screen
 * @param mode {@code INPUT}, {@code CHOICE}, or {@code COMMAND}
 * @param text joined body text
 * @param prompt input prompt, or {@code null}
 * @param input input descriptor, or {@code null}
 * @param actions allowed actions
 * @param notices runtime notices
 * @param context allowlisted session keys, empty by default
 */
public record AgentScreen(
        String sessionId,
        String scenarioId,
        String stepId,
        boolean done,
        String mode,
        String text,
        String prompt,
        Map<String, Object> input,
        List<Map<String, Object>> actions,
        List<Map<String, Object>> notices,
        Map<String, Object> context
) {

    public AgentScreen {
        actions = actions == null ? List.of() : List.copyOf(actions);
        notices = notices == null ? List.of() : List.copyOf(notices);
        context = context == null ? Map.of() : Map.copyOf(context);
        input = input == null ? null : Map.copyOf(input);
    }

    /**
     * JSON object for MCP {@code structuredContent}.
     *
     * @return ordered map
     */
    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("sessionId", sessionId);
        map.put("scenarioId", scenarioId);
        map.put("stepId", stepId);
        map.put("done", done);
        map.put("mode", mode);
        map.put("text", text);
        map.put("prompt", prompt);
        map.put("input", input);
        map.put("actions", new ArrayList<>(actions));
        map.put("notices", new ArrayList<>(notices));
        if (!context.isEmpty()) {
            map.put("context", new LinkedHashMap<>(context));
        }
        return map;
    }
}
