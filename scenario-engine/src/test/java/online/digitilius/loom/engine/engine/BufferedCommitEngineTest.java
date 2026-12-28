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

import online.digitilius.loom.engine.annotation.Action;
import online.digitilius.loom.engine.bootstrap.ScenarioHandlerIndexBuilder;
import online.digitilius.loom.engine.choice.ChoiceProviderRegistry;
import online.digitilius.loom.engine.choice.DefaultChoiceOptionsResolver;
import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.controller.ScenarioControllerDispatcher;
import online.digitilius.loom.engine.input.InputParserRegistry;
import online.digitilius.loom.engine.validation.InputValidatorRegistry;
import online.digitilius.loom.engine.model.InteractionMode;
import online.digitilius.loom.engine.model.ScenarioInputType;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import online.digitilius.loom.engine.parse.ScenarioDirectoryLoader;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import online.digitilius.loom.engine.store.InMemoryScenarioStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;

class BufferedCommitEngineTest {

    @Test
    void textCommitDoesNotWriteTargetOrEntities(@TempDir Path tempDir) throws Exception {
        writeHome(tempDir);
        Files.writeString(tempDir.resolve("scenario-edit.yaml"), yaml("""
                start: title
                steps:
                  title:
                    body: []
                    next: menu
                    input:
                      type: text
                      target: task.titleDraft
                      commit: apply
                  menu:
                    body: []
                """));
        CaptureText capture = new CaptureText();
        Harness harness = harness(tempDir, "title", Map.of(), capture);

        harness.engine().dispatch(new InputEvent.TextInput("Hello", null, "<b>"));

        ScenarioStack stack = harness.store().find("user-1").orElseThrow();
        assertNull(stack.top().context().get("task.titleDraft"));
        assertNull(stack.top().context().get("task.titleDraft.entities"));
        assertEquals("Hello", capture.last);
        assertEquals("menu", stack.top().stepId());
    }

    @Test
    void filledCommitTargetStaysAwaiting(@TempDir Path tempDir) throws Exception {
        writeHome(tempDir);
        Files.writeString(tempDir.resolve("scenario-edit.yaml"), yaml("""
                start: title
                steps:
                  title:
                    body: []
                    next: menu
                    input:
                      type: text
                      target: task.titleDraft
                      commit: apply
                  menu:
                    body: []
                """));
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance(
                "edit", "title", new HashMap<>(Map.of("task.titleDraft", "filled")), null));
        Harness harness = harness(tempDir, stack, new CaptureText());

        EngineResult.Render render = assertInstanceOf(
                EngineResult.Render.class,
                harness.engine().dispatch(new InputEvent.TextInput("", null)));

        assertEquals(InteractionMode.INPUT, render.model().interactionMode());
    }

    @Test
    void commitChoiceWithEnumParameter(@TempDir Path tempDir) throws Exception {
        writeHome(tempDir);
        Files.writeString(tempDir.resolve("scenario-edit.yaml"), yaml("""
                start: pick
                steps:
                  pick:
                    body: []
                    input:
                      type: choice
                      target: task.mode
                      commit: apply
                      source:
                        enum: %s
                """.formatted(Mode.class.getName())));
        CaptureEnum capture = new CaptureEnum();
        Harness harness = harness(tempDir, "pick", Map.of(), capture);

        harness.engine().dispatch(new InputEvent.ChoiceInput("task.mode", Mode.B.name()));

        assertEquals(Mode.B, capture.last);
    }

    @Test
    void stayWithoutNextRepromptsCurrentStep(@TempDir Path tempDir) throws Exception {
        writeHome(tempDir);
        Files.writeString(tempDir.resolve("scenario-edit.yaml"), yaml("""
                start: title
                steps:
                  title:
                    body: []
                    input:
                      type: text
                      target: task.titleDraft
                      commit: apply
                """));
        Harness harness = harness(tempDir, "title", Map.of(), new StayPatch());

        harness.engine().dispatch(new InputEvent.TextInput("Hello", null));

        ScenarioStack stack = harness.store().find("user-1").orElseThrow();
        assertEquals("title", stack.top().stepId());
        assertEquals("patched", stack.top().scenarioContext().get("task.titleDraft"));
    }

    @Test
    void numberCommitBindsLong(@TempDir Path tempDir) throws Exception {
        assertTypedCommit(tempDir, ScenarioInputType.NUMBER, "84", new SaveNumber(), 84L);
    }

    @Test
    void dateCommitBindsLocalDate(@TempDir Path tempDir) throws Exception {
        assertTypedCommit(tempDir, ScenarioInputType.DATE, "04.03.2026", new SaveDate(), LocalDate.parse("2026-03-04"));
    }

    @Test
    void timeCommitBindsLocalTime(@TempDir Path tempDir) throws Exception {
        assertTypedCommit(tempDir, ScenarioInputType.TIME, "08:30", new SaveTime(), LocalTime.parse("08:30"));
    }

    @Test
    void dateTimeCommitBindsLocalDateTime(@TempDir Path tempDir) throws Exception {
        assertTypedCommit(
                tempDir,
                ScenarioInputType.DATE_TIME,
                "04.03.2026 08:30",
                new SaveDateTime(),
                LocalDateTime.parse("2026-03-04T08:30"));
    }

    @Test
    void booleanCommitBindsBoolean(@TempDir Path tempDir) throws Exception {
        assertTypedCommitChoice(tempDir, new SaveBoolean(), Boolean.TRUE);
    }

    private void assertTypedCommit(
            Path tempDir,
            ScenarioInputType type,
            String raw,
            Object controller,
            Object expected
    ) throws Exception {
        writeHome(tempDir);
        String typeLabel = switch (type) {
            case NUMBER -> "number";
            case DATE -> "date";
            case TIME -> "time";
            case DATE_TIME -> "datetime";
            default -> throw new IllegalArgumentException(type.name());
        };
        Files.writeString(tempDir.resolve("scenario-edit.yaml"), yaml("""
                start: main
                steps:
                  main:
                    body: []
                    input:
                      type: %s
                      target: task.value
                      commit: save
                """.formatted(typeLabel)));
        Harness harness = harness(tempDir, "main", Map.of(), controller);
        harness.engine().dispatch(new InputEvent.TextInput(raw, null));
        if (controller instanceof SaveNumber save) {
            assertEquals(expected, save.value);
        } else if (controller instanceof SaveDate save) {
            assertEquals(expected, save.value);
        } else if (controller instanceof SaveTime save) {
            assertEquals(expected, save.value);
        } else if (controller instanceof SaveDateTime save) {
            assertEquals(expected, save.value);
        }
    }

    private void assertTypedCommitChoice(Path tempDir, SaveBoolean controller, Boolean expected)
            throws Exception {
        writeHome(tempDir);
        Files.writeString(tempDir.resolve("scenario-edit.yaml"), yaml("""
                start: main
                steps:
                  main:
                    body: []
                    input:
                      type: boolean
                      target: task.flag
                      commit: save
                """));
        Harness harness = harness(tempDir, "main", Map.of(), controller);
        harness.engine().dispatch(new InputEvent.ChoiceInput("task.flag", "true"));
        assertEquals(expected, controller.value);
    }

    @Test
    void singleChoiceAutoSelectSkippedWhenCommitSet(@TempDir Path tempDir) throws Exception {
        writeHome(tempDir);
        Files.writeString(tempDir.resolve("scenario-edit.yaml"), yaml("""
                start: pick
                steps:
                  pick:
                    body: []
                    input:
                      type: choice
                      target: task.mode
                      commit: apply
                      source:
                        options:
                          - value: ONLY
                            text: Only
                """));
        CaptureText capture = new CaptureText();
        Harness harness = harness(tempDir, "pick", Map.of(), capture);

        EngineResult.Render render = assertInstanceOf(
                EngineResult.Render.class,
                harness.engine().dispatch(new InputEvent.TextInput("", null)));

        assertEquals(InteractionMode.CHOICE, render.model().interactionMode());
        assertNull(capture.last);
    }

    private record Harness(ScenarioEngine engine, InMemoryScenarioStore store) {
    }

    private static String yaml(String body) {
        return "id: edit\n" + body;
    }

    private static void writeHome(Path tempDir) throws Exception {
        Files.writeString(tempDir.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body: []
                """);
    }

    private static Harness harness(Path tempDir, String stepId, Map<String, Object> local, Object controller)
            throws Exception {
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("edit", stepId, new HashMap<>(local), null));
        return harness(tempDir, stack, controller);
    }

    private static Harness harness(Path tempDir, ScenarioStack stack, Object controller) throws Exception {
        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, tempDir);
        registry.freeze();
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        store.save("user-1", stack);
        ChoiceProviderRegistry providers = new ChoiceProviderRegistry();
        providers.freeze();
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        ScenarioHandlerIndexBuilder.build(handlers, Map.of("edit", controller));
        handlers.freeze();
        Clock clock = Clock.fixed(Instant.parse("2026-01-02T00:00:00Z"), ZoneOffset.UTC);
        ScenarioEngine engine = new ScenarioEngine(
                registry,
                store,
                new ScenarioTransitionAlgorithm(
                        registry,
                        new NavigationExecutor(),
                        ScenarioControllerDispatcher.forTesting(handlers)),
                stubAdapter("user-1"),
                new DefaultChoiceOptionsResolver(providers),
                InputParserRegistry.createDefault(clock),
                InputValidatorRegistry.createDefault(clock));
        return new Harness(engine, store);
    }

    private static ScenarioAdapterContext stubAdapter(String instanceId) {
        return new ScenarioAdapterContext() {
            @Override
            public online.digitilius.loom.engine.i18n.ScenarioRenderContext renderContext() {
                return null;
            }

            @Override
            public ScenarioRuntimeContext runtimeContext() {
                return () -> instanceId;
            }
        };
    }

    enum Mode {
        A, B
    }

    static final class CaptureText {
        String last;

        @Action("apply")
        public ControllerResult apply(String value) {
            last = value;
            return ControllerResult.stay();
        }
    }

    static final class CaptureEnum {
        Mode last;

        @Action("apply")
        public ControllerResult apply(Mode value) {
            last = value;
            return ControllerResult.stay();
        }
    }

    static final class StayPatch {
        @Action("apply")
        public ControllerResult apply(String value) {
            return ControllerResult.stay().setScenario("task.titleDraft", "patched");
        }
    }

    static final class SaveNumber {
        Long value;

        @Action("save")
        public ControllerResult save(Long v) {
            value = v;
            return ControllerResult.stay();
        }
    }

    static final class SaveDate {
        LocalDate value;

        @Action("save")
        public ControllerResult save(LocalDate v) {
            value = v;
            return ControllerResult.stay();
        }
    }

    static final class SaveTime {
        LocalTime value;

        @Action("save")
        public ControllerResult save(LocalTime v) {
            value = v;
            return ControllerResult.stay();
        }
    }

    static final class SaveDateTime {
        LocalDateTime value;

        @Action("save")
        public ControllerResult save(LocalDateTime v) {
            value = v;
            return ControllerResult.stay();
        }
    }

    static final class SaveBoolean {
        Boolean value;

        @Action("save")
        public ControllerResult save(Boolean v) {
            value = v;
            return ControllerResult.stay();
        }
    }
}