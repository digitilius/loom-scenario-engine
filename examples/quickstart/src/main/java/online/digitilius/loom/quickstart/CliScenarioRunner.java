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

package online.digitilius.loom.quickstart;

import online.digitilius.loom.engine.adapter.HostEffects;
import online.digitilius.loom.engine.adapter.InputEvents;
import online.digitilius.loom.engine.adapter.ScreenButton;
import online.digitilius.loom.engine.adapter.ScreenView;
import online.digitilius.loom.engine.engine.EngineResult;
import online.digitilius.loom.engine.engine.InputEvent;
import online.digitilius.loom.engine.engine.ScenarioEngine;
import online.digitilius.loom.engine.model.InteractionMode;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Scanner;

@Component
public class CliScenarioRunner implements CommandLineRunner {

    private static final String INSTANCE_ID = "quickstart-cli";

    private final ScenarioEngineFactory engines;

    public CliScenarioRunner(ScenarioEngineFactory engines) {
        this.engines = engines;
    }

    @Override
    public void run(String... args) {
        try {
            converse();
        } finally {
            // The session is over: drop the engine so the cache does not keep it forever. An adapter
            // with opaque callback tokens releases its ControlBinding at the same point.
            engines.release(INSTANCE_ID);
        }
    }

    private void converse() {
        ScenarioEngine engine = engines.forInstance(INSTANCE_ID);
        InputEvent event = InputEvents.render();

        try (Scanner scanner = new Scanner(System.in)) {
            while (true) {
                EngineResult result = engine.dispatch(event);
                HostEffects.apply(result, ignored -> {
                });

                if (!(result instanceof EngineResult.Render render)) {
                    System.out.println("Scenario completed.");
                    return;
                }

                ScreenView view = ScreenView.compose(render.model(), null);
                List<ScreenButton> controls = enabledControls(view);
                print(view, controls);

                if (!scanner.hasNextLine()) {
                    return;
                }
                String line = scanner.nextLine().trim();
                if ("quit".equalsIgnoreCase(line)) {
                    return;
                }
                event = nextEvent(view.mode(), controls, line);
            }
        }
    }

    private static List<ScreenButton> enabledControls(ScreenView view) {
        return view.keyboard().rows().stream()
                .flatMap(List::stream)
                .filter(ScreenButton::enabled)
                .toList();
    }

    private static void print(ScreenView view, List<ScreenButton> controls) {
        System.out.println();
        if (!view.joinedPlain().isBlank()) {
            System.out.println(view.joinedPlain());
        }
        if (view.promptMessage() != null && !view.promptMessage().isBlank()) {
            System.out.println(view.promptMessage());
        }
        if (view.emptyMessage() != null && !view.emptyMessage().isBlank()) {
            System.out.println(view.emptyMessage());
        }
        for (int i = 0; i < controls.size(); i++) {
            System.out.printf("%d) %s%n", i + 1, controls.get(i).label());
        }
        System.out.print("> ");
    }

    private static InputEvent nextEvent(
            InteractionMode mode,
            List<ScreenButton> controls,
            String line
    ) {
        if (mode == InteractionMode.INPUT) {
            return InputEvents.text(line, null);
        }
        try {
            int selected = Integer.parseInt(line);
            if (selected >= 1 && selected <= controls.size()) {
                return InputEvents.from(controls.get(selected - 1).control());
            }
        } catch (NumberFormatException ignored) {
            // Fall through to a safe re-render.
        }
        System.out.println("Choose a numbered control or type 'quit'.");
        return InputEvents.render();
    }
}
