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

package online.digitilius.loom.cafe.cli;

import online.digitilius.loom.cafe.ScenarioEngineFactory;
import online.digitilius.loom.engine.adapter.BodySegment;
import online.digitilius.loom.engine.adapter.HostEffects;
import online.digitilius.loom.engine.adapter.InputEvents;
import online.digitilius.loom.engine.adapter.ScreenButton;
import online.digitilius.loom.engine.adapter.ScreenView;
import online.digitilius.loom.engine.engine.EngineResult;
import online.digitilius.loom.engine.engine.InputEvent;
import online.digitilius.loom.engine.engine.ScenarioEngine;
import online.digitilius.loom.engine.model.InteractionMode;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Scanner;

@Component
@Profile("cli")
public class CliScenarioRunner implements CommandLineRunner {

    static final String INSTANCE_ID = "cli:local";

    private final ScenarioEngineFactory engines;

    public CliScenarioRunner(ScenarioEngineFactory engines) {
        this.engines = engines;
    }

    @Override
    public void run(String... args) {
        try {
            converse();
        } finally {
            engines.release(INSTANCE_ID);
        }
    }

    private void converse() {
        ScenarioEngine engine = engines.forInstance(INSTANCE_ID);
        InputEvent event = InputEvents.render();

        try (Scanner scanner = new Scanner(System.in)) {
            while (true) {
                EngineResult result = engine.dispatch(event);
                HostEffects.apply(result, new CliHostEffectSink());

                if (!(result instanceof EngineResult.Render render)) {
                    System.out.println("Сценарий завершён.");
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
        for (BodySegment segment : view.body()) {
            printSegment(segment);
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
        if (view.mode() == InteractionMode.INPUT && !controls.isEmpty()) {
            System.out.println("Текст или #номер кнопки.");
        }
        System.out.print("> ");
    }

    private static void printSegment(BodySegment segment) {
        switch (segment) {
            case BodySegment.Plain plain -> System.out.println(plain.text());
            case BodySegment.Rich rich -> System.out.println(rich.text());
            case BodySegment.Markdown markdown -> System.out.println(markdown.source());
            case BodySegment.Quote quote -> System.out.println("> " + quote.text());
            case BodySegment.Pre pre -> System.out.println(pre.text());
        }
    }

    private static InputEvent nextEvent(
            InteractionMode mode,
            List<ScreenButton> controls,
            String line
    ) {
        if (line.startsWith("#")) {
            InputEvent fromNumber = fromNumberedControl(controls, line.substring(1));
            if (fromNumber != null) {
                return fromNumber;
            }
        }
        if (mode == InteractionMode.INPUT) {
            return InputEvents.text(line, null);
        }
        InputEvent fromNumber = fromNumberedControl(controls, line);
        if (fromNumber != null) {
            return fromNumber;
        }
        System.out.println("Номер кнопки, #номер на вводе текста, или quit.");
        return InputEvents.render();
    }

    private static InputEvent fromNumberedControl(List<ScreenButton> controls, String line) {
        try {
            int selected = Integer.parseInt(line);
            if (selected >= 1 && selected <= controls.size()) {
                return InputEvents.from(controls.get(selected - 1).control());
            }
        } catch (NumberFormatException ignored) {
            return null;
        }
        return null;
    }
}
