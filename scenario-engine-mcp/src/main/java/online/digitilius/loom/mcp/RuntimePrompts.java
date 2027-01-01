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

import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.util.List;

/**
 * Runtime prompt {@code continue_dialog}: read {@code screen} and submit only
 * ids from the current screen.
 */
final class RuntimePrompts {

    static final String CONTINUE_DIALOG = "continue_dialog";

    private RuntimePrompts() {
    }

    static List<McpServerFeatures.SyncPromptSpecification> specifications() {
        McpSchema.Prompt prompt = McpSchema.Prompt.builder(CONTINUE_DIALOG)
                .description("Continue a Loom dialog using only actions from the current screen.")
                .build();
        return List.of(new McpServerFeatures.SyncPromptSpecification(prompt, (exchange, request) -> {
            String text = """
                    Read the current screen from loom_get_state or the last loom_submit result.
                    Call loom_submit with the same sessionId and exactly one of:
                    actionId from screen.actions, choice.value from screen.input.options,
                    text when screen.mode is INPUT, or page when screen.input.pages is present.
                    Do not invent action ids, step names, or raw ScenarioAction values.
                    When the tool returns done: true, the dialog has ended.
                    """;
            return McpSchema.GetPromptResult.builder(List.of(
                            McpSchema.PromptMessage.builder(
                                            McpSchema.Role.USER,
                                            McpSchema.TextContent.builder(text).build())
                                    .build()))
                    .description("Continue a Loom dialog")
                    .build();
        }));
    }
}
