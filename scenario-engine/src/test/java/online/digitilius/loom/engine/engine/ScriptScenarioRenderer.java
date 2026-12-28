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

import online.digitilius.loom.engine.model.RenderModel;
import online.digitilius.loom.engine.model.RenderTextBlock;
import online.digitilius.loom.engine.model.action.ScenarioAction;
import online.digitilius.loom.engine.render.ResumeDecision;
import online.digitilius.loom.engine.render.ScenarioRenderer;
import online.digitilius.loom.engine.render.ScriptExhaustedException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

public final class ScriptScenarioRenderer implements ScenarioRenderer {

    private sealed interface ScriptedAction {
        record Direct(ScenarioAction action) implements ScriptedAction {
        }

        record ByIndex(int index) implements ScriptedAction {
        }
    }

    private final Deque<String> resumeDecisions = new ArrayDeque<>();
    private final Deque<String> inputs = new ArrayDeque<>();
    private final Deque<ScriptedAction> actions = new ArrayDeque<>();
    private final Deque<String> choices = new ArrayDeque<>();
    private final StringBuilder output = new StringBuilder();

    public ScriptScenarioRenderer resumeWith(String decision) {
        resumeDecisions.add(decision);
        return this;
    }

    public ScriptScenarioRenderer input(String value) {
        inputs.add(value);
        return this;
    }

    public ScriptScenarioRenderer action(ScenarioAction action) {
        actions.add(new ScriptedAction.Direct(action));
        return this;
    }

    /**
     * Select a button action by 1-based index from the current render model.
     */
    public ScriptScenarioRenderer select(int oneBasedIndex) {
        actions.add(new ScriptedAction.ByIndex(oneBasedIndex));
        return this;
    }

    public ScriptScenarioRenderer choice(String value) {
        choices.add(value);
        return this;
    }

    public String output() {
        return output.toString();
    }

    @Override
    public ResumeDecision promptResume() {
        String value = resumeDecisions.isEmpty() ? "restart" : resumeDecisions.removeFirst();
        output.append("RESUME:").append(value).append('\n');
        return "continue".equalsIgnoreCase(value) ? ResumeDecision.CONTINUE : ResumeDecision.RESTART;
    }

    @Override
    public String readInput(RenderModel model) throws IOException {
        if (inputs.isEmpty()) {
            throw new ScriptExhaustedException();
        }
        String value = inputs.removeFirst();
        output.append("INPUT:").append(value).append('\n');
        return value;
    }

    @Override
    public ScenarioAction readAction(RenderModel model) throws IOException {
        if (actions.isEmpty()) {
            throw new ScriptExhaustedException();
        }
        ScriptedAction next = actions.removeFirst();
        ScenarioAction resolved;
        if (next instanceof ScriptedAction.Direct direct) {
            resolved = direct.action();
        } else if (next instanceof ScriptedAction.ByIndex byIndex) {
            resolved = resolveByIndex(model, byIndex.index());
        } else {
            throw new IllegalStateException("Unknown scripted action: " + next);
        }
        output.append("ACTION:").append(resolved).append('\n');
        return resolved;
    }

    @Override
    public String readChoice(RenderModel model) throws IOException {
        if (choices.isEmpty()) {
            throw new ScriptExhaustedException();
        }
        String value = choices.removeFirst();
        output.append("CHOICE:").append(value).append('\n');
        return value;
    }

    @Override
    public void display(RenderModel model) throws IOException {
        output.append("MODE:").append(model.interactionMode()).append('\n');
        for (RenderTextBlock block : model.textBlocks()) {
            if (block instanceof RenderTextBlock.Plain plain) {
                output.append(plain.text()).append('\n');
            } else if (block instanceof RenderTextBlock.Markdown markdown) {
                try (var in = Thread.currentThread().getContextClassLoader()
                        .getResourceAsStream(markdown.classpath())) {
                    if (in != null) {
                        output.append(new String(in.readAllBytes(), StandardCharsets.UTF_8)).append('\n');
                    }
                }
            }
        }
        if (model.input() != null
                && model.input().emptyMessage() != null
                && !model.input().emptyMessage().isBlank()) {
            output.append(model.input().emptyMessage()).append('\n');
        }
    }

    private static ScenarioAction resolveByIndex(RenderModel model, int oneBasedIndex) throws IOException {
        List<online.digitilius.loom.engine.model.ActionRender> available = model.actions();
        if (oneBasedIndex < 1 || oneBasedIndex > available.size()) {
            throw new IOException("Script action index out of range: " + oneBasedIndex);
        }
        return available.get(oneBasedIndex - 1).action();
    }
}
