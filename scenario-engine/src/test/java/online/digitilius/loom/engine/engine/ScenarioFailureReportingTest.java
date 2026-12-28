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
import online.digitilius.loom.engine.annotation.OnStepExit;
import online.digitilius.loom.engine.bootstrap.ScenarioHandlerIndexBuilder;
import online.digitilius.loom.engine.choice.ChoiceProviderRegistry;
import online.digitilius.loom.engine.choice.DefaultChoiceOptionsResolver;
import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.controller.ScenarioControllerDispatcher;
import online.digitilius.loom.engine.i18n.ScenarioMessageResolver;
import online.digitilius.loom.engine.i18n.ScenarioRenderContext;
import online.digitilius.loom.engine.input.InputParserRegistry;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import online.digitilius.loom.engine.model.action.InvokeAction;
import online.digitilius.loom.engine.parse.ScenarioDirectoryLoader;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import online.digitilius.loom.engine.store.InMemoryScenarioStore;
import online.digitilius.loom.engine.validation.InputValidatorRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScenarioFailureReportingTest {

    @Test
    void handlerExceptionUsesSafeUiTextAndKeepsCauseForDiagnostics(@TempDir Path tempDir) throws IOException {
        writeHome(tempDir);
        RecordingDiagnostics diagnostics = new RecordingDiagnostics();
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        ScenarioEngine engine = engine(tempDir, store, new ThrowingController(), diagnostics, null);

        engine.dispatch(new InputEvent.CallbackInput(new InvokeAction("explode")));

        assertEquals(
                ScenarioEngine.HANDLER_FAILED_MESSAGE,
                store.find("user-1").orElseThrow().globalContext().get("error.message"));
        assertEquals(1, diagnostics.failures.size());
        ScenarioFailure failure = diagnostics.failures.get(0);
        assertEquals(ScenarioFailure.Kind.HANDLER, failure.kind());
        assertTrue(failure.failMessage().contains("boom"), failure.failMessage());
        assertEquals("boom", failure.cause().getMessage());
        assertEquals(1, diagnostics.starts.size());
        assertEquals(1, diagnostics.ends.size());
    }

    @Test
    void unknownActionUsesSafeUiText(@TempDir Path tempDir) throws IOException {
        writeHome(tempDir);
        RecordingDiagnostics diagnostics = new RecordingDiagnostics();
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        ScenarioEngine engine = engine(tempDir, store, new Object(), diagnostics, null);

        engine.dispatch(new InputEvent.CallbackInput(new InvokeAction("missing")));

        assertEquals(
                ScenarioEngine.UNKNOWN_ACTION_MESSAGE,
                store.find("user-1").orElseThrow().globalContext().get("error.message"));
        assertEquals(ScenarioFailure.Kind.UNKNOWN_ACTION, diagnostics.failures.get(0).kind());
        assertTrue(diagnostics.failures.get(0).failMessage().contains("missing"));
        assertNull(diagnostics.failures.get(0).cause());
    }

    @Test
    void businessFailKeepsHostMessage(@TempDir Path tempDir) throws IOException {
        writeHome(tempDir);
        RecordingDiagnostics diagnostics = new RecordingDiagnostics();
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        ScenarioEngine engine = engine(tempDir, store, new BusinessFailController(), diagnostics, null);

        engine.dispatch(new InputEvent.CallbackInput(new InvokeAction("reject")));

        assertEquals("not today", store.find("user-1").orElseThrow().globalContext().get("error.message"));
        assertEquals(ScenarioFailure.Kind.BUSINESS, diagnostics.failures.get(0).kind());
        assertNull(diagnostics.failures.get(0).cause());
    }

    @Test
    void explicitFailWithCauseKeepsHostMessage(@TempDir Path tempDir) throws IOException {
        writeHome(tempDir);
        RecordingDiagnostics diagnostics = new RecordingDiagnostics();
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        ScenarioEngine engine = engine(tempDir, store, new CausedFailController(), diagnostics, null);

        engine.dispatch(new InputEvent.CallbackInput(new InvokeAction("reject")));

        assertEquals("shown to user", store.find("user-1").orElseThrow().globalContext().get("error.message"));
        ScenarioFailure failure = diagnostics.failures.get(0);
        assertEquals(ScenarioFailure.Kind.BUSINESS, failure.kind());
        assertEquals("backend", failure.cause().getMessage());
    }

    @Test
    void parseFailureIsReported(@TempDir Path tempDir) throws IOException {
        writeNumber(tempDir);
        RecordingDiagnostics diagnostics = new RecordingDiagnostics();
        InMemoryScenarioStore store = storeOn("amount", "enter");
        ScenarioEngine engine = engine(tempDir, store, new Object(), diagnostics, null);

        engine.dispatch(new InputEvent.TextInput("not-a-number"));

        assertEquals(
                ScenarioEngine.PARSE_ERROR_MESSAGE,
                store.find("user-1").orElseThrow().globalContext().get("error.message"));
        assertEquals(ScenarioFailure.Kind.PARSE, diagnostics.failures.get(0).kind());
    }

    @Test
    void exitVetoIsReportedAsBusinessFail(@TempDir Path tempDir) throws Exception {
        writeHome(tempDir);
        Files.writeString(tempDir.resolve("scenario-demo.yaml"), """
                id: demo
                start: a
                steps:
                  a:
                    next: b
                    body: []
                  b:
                    body: []
                """);
        RecordingDiagnostics diagnostics = new RecordingDiagnostics();
        ScenarioRegistry registry = loadRegistry(tempDir);
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        ScenarioHandlerIndexBuilder.build(handlers, Map.of("demo", new VetoExitController()));
        handlers.freeze();
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("demo", "a", Map.of(), null));

        new ScenarioTransitionAlgorithm(
                registry,
                new NavigationExecutor(),
                ScenarioControllerDispatcher.forTesting(handlers),
                diagnostics)
                .apply(stack, ControllerResult.gotoStep("b"), null);

        assertEquals("stay", stack.globalContext().get("error.message"));
        assertEquals("a", stack.top().stepId());
        assertEquals(ScenarioFailure.Kind.BUSINESS, diagnostics.failures.get(0).kind());
    }

    @Test
    void handlerFailureResolvesLocalizedUiKey(@TempDir Path tempDir) throws IOException {
        writeHome(tempDir);
        RecordingDiagnostics diagnostics = new RecordingDiagnostics();
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        ScenarioEngine engine = engine(tempDir, store, new ThrowingController(), diagnostics, localized());

        engine.dispatch(new InputEvent.CallbackInput(new InvokeAction("explode")));

        assertEquals("Сбой", store.find("user-1").orElseThrow().globalContext().get("error.message"));
        assertInstanceOf(IllegalStateException.class, diagnostics.failures.get(0).cause());
    }

    private static void writeHome(Path tempDir) throws IOException {
        Files.writeString(tempDir.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body: []
                """);
    }

    private static void writeNumber(Path tempDir) throws IOException {
        Files.writeString(tempDir.resolve("scenario-amount.yaml"), """
                id: amount
                start: enter
                steps:
                  enter:
                    body: []
                    input:
                      type: number
                      target: order.amount
                """);
    }

    private static InMemoryScenarioStore storeOn(String scenarioId, String stepId) {
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance(scenarioId, stepId, Map.of(), null));
        store.save("user-1", stack);
        return store;
    }

    private static ScenarioEngine engine(
            Path tempDir,
            InMemoryScenarioStore store,
            Object controller,
            ScenarioDiagnostics diagnostics,
            ScenarioRenderContext renderContext
    ) throws IOException {
        ScenarioRegistry registry = loadRegistry(tempDir);
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        ScenarioHandlerIndexBuilder.build(handlers, Map.of("home", controller, "amount", controller));
        handlers.freeze();
        ChoiceProviderRegistry providers = new ChoiceProviderRegistry();
        providers.freeze();
        Clock clock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);
        ScenarioTransitionAlgorithm algorithm = new ScenarioTransitionAlgorithm(
                registry,
                new NavigationExecutor(),
                ScenarioControllerDispatcher.forTesting(handlers),
                diagnostics);
        return new ScenarioEngine(
                registry,
                store,
                algorithm,
                stubAdapter(renderContext),
                new DefaultChoiceOptionsResolver(providers),
                InputParserRegistry.createDefault(clock),
                InputValidatorRegistry.createDefault(clock),
                List.of(),
                diagnostics);
    }

    private static ScenarioRegistry loadRegistry(Path tempDir) throws IOException {
        Path home = tempDir.resolve("scenario-home.yaml");
        if (!Files.exists(home)) {
            Files.writeString(home, """
                    id: home
                    start: main
                    steps:
                      main:
                        body: []
                    """);
        }
        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, tempDir);
        registry.freeze();
        return registry;
    }

    private static ScenarioRenderContext localized() {
        return new ScenarioRenderContext() {
            @Override
            public Locale locale() {
                return Locale.of("ru");
            }

            @Override
            public ScenarioMessageResolver messages() {
                return (key, locale) -> ScenarioEngine.HANDLER_FAILED_MESSAGE_KEY.equals(key)
                        ? "Сбой"
                        : key;
            }
        };
    }

    private static ScenarioAdapterContext stubAdapter(ScenarioRenderContext renderContext) {
        return new ScenarioAdapterContext() {
            @Override
            public ScenarioRenderContext renderContext() {
                return renderContext;
            }

            @Override
            public ScenarioRuntimeContext runtimeContext() {
                return () -> "user-1";
            }
        };
    }

    static final class RecordingDiagnostics implements ScenarioDiagnostics {
        final List<ScenarioDispatchContext> starts = new ArrayList<>();
        final List<ScenarioDispatchContext> ends = new ArrayList<>();
        final List<ScenarioFailure> failures = new ArrayList<>();

        @Override
        public void onDispatchStart(ScenarioDispatchContext context) {
            starts.add(context);
        }

        @Override
        public void onDispatchEnd(ScenarioDispatchContext context) {
            ends.add(context);
        }

        @Override
        public void onFailure(ScenarioFailure failure) {
            failures.add(failure);
        }
    }

    static final class ThrowingController {
        @Action("explode")
        ControllerResult explode() {
            throw new IllegalStateException("boom");
        }
    }

    static final class BusinessFailController {
        @Action("reject")
        ControllerResult reject() {
            return ControllerResult.fail("not today");
        }
    }

    static final class CausedFailController {
        @Action("reject")
        ControllerResult reject() {
            return ControllerResult.fail("shown to user", new IllegalStateException("backend"));
        }
    }

    static final class VetoExitController {
        @OnStepExit("a")
        ControllerResult exit() {
            return ControllerResult.fail("stay");
        }
    }
}
