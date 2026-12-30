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

import online.digitilius.loom.engine.adapter.SimpleAdapterContext;
import online.digitilius.loom.engine.choice.ChoiceProvider;
import online.digitilius.loom.engine.choice.ChoiceProviderRegistry;
import online.digitilius.loom.engine.choice.DefaultChoiceOptionsResolver;
import online.digitilius.loom.engine.controller.ControllerContext;
import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.controller.ScenarioControllerDispatcher;
import online.digitilius.loom.engine.input.InputParserRegistry;
import online.digitilius.loom.engine.load.LoaderContext;
import online.digitilius.loom.engine.load.ScenarioLoadMethod;
import online.digitilius.loom.engine.load.ScenarioLoadRegistry;
import online.digitilius.loom.engine.model.ChoiceOption;
import online.digitilius.loom.engine.model.InteractionMode;
import online.digitilius.loom.engine.model.RenderTextBlock;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import online.digitilius.loom.engine.parse.ScenarioDirectoryLoader;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerMethod;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import online.digitilius.loom.engine.store.InMemoryScenarioStore;
import online.digitilius.loom.engine.validation.InputValidatorRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StepLoadEngineTest {

    private static final Clock CLOCK = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);

    @BeforeEach
    void resetLoaderCalls() {
        ItemsLoader.CALLS.set(0);
        VisibilityFlagLoader.VALUE.remove();
    }

    @Test
    void overlayVisibleOnRenderEnterDoesNotSeeLoader(@TempDir Path tempDir) throws Exception {
        writeScenarios(tempDir, """
                view:
                  load: items
                  body:
                    - row:
                        items:
                          - field:
                              source: profile.header
                """);
        ScenarioRegistry registry = load(tempDir);
        ScenarioLoadRegistry loads = loads(new ItemsLoader());
        EnterStub stub = new EnterStub();
        ScenarioHandlerRegistry handlers = handlers(stub);
        ScenarioStack stack = stackOnView();
        new ScenarioTransitionAlgorithm(
                registry,
                new NavigationExecutor(),
                ScenarioControllerDispatcher.forTesting(handlers))
                .bootstrapEnter(stack, null);

        assertEquals(1, stub.calls);
        assertNull(stack.globalContext().get("profile.name"));

        EngineResult.Render render = dispatchRender(registry, loads, stack);
        assertEquals(1, ItemsLoader.CALLS.get());
        assertEquals("loaded:Ada", render.model().fields().get(0).value());
        assertNull(stack.globalContext().get("profile.name"));
        assertEquals("loaded:null", stack.globalContext().get("profile.header"));
    }

    @Test
    void loaderFailureShowsGenericToastNoErrorMessageEnterStillRuns(@TempDir Path tempDir) throws Exception {
        writeScenarios(tempDir, """
                view:
                  load: items
                  body: []
                """);
        ScenarioRegistry registry = load(tempDir);
        ScenarioLoadRegistry loads = new ScenarioLoadRegistry();
        loads.register(
                "items",
                new ScenarioLoadMethod(
                        new FailingLoader(),
                        FailingLoader.class.getMethod("load", LoaderContext.class)));
        EnterStub stub = new EnterStub();
        ScenarioHandlerRegistry handlers = handlers(stub);
        RecordingDiagnostics diagnostics = new RecordingDiagnostics();
        ScenarioStack stack = stackOnView();
        new ScenarioTransitionAlgorithm(
                registry,
                new NavigationExecutor(),
                ScenarioControllerDispatcher.forTesting(handlers))
                .bootstrapEnter(stack, null);

        assertEquals(1, stub.calls);
        EngineResult.Render render = dispatchRender(registry, loads, stack, diagnostics);
        assertTrue(hasInlineGenericError(render));
        assertTrue(render.effects().stream().noneMatch(e -> e instanceof HostEffect.BubbleToast));
        assertEquals(ScenarioFailure.Kind.LOADER, diagnostics.failures.get(0).kind());
        assertFalse(stack.sessionContext().containsKey("error.message"));
    }

    @Test
    void overlayReflectsPostMutationStateWithinOneDispatch(@TempDir Path tempDir) throws Exception {
        writePagedOverlayScenario(tempDir);
        ScenarioRegistry registry = load(tempDir);
        ScenarioLoadRegistry loads = loads(new PageEchoLoader());
        ChoiceProviderRegistry providers = new ChoiceProviderRegistry();
        providers.register("items", itemsProvider(12));
        providers.freeze();
        ScenarioStack stack = stackOnPagedView();
        ScenarioEngine engine = engine(registry, loads, providers, stack);
        EngineResult.Render afterNext = assertInstanceOf(
                EngineResult.Render.class,
                engine.dispatch(new InputEvent.ChoiceInput("item.id", ChoicePagination.PAGE_NEXT)));
        assertEquals("page:1", afterNext.model().fields().get(0).value());
    }

    @Test
    void ancestorLoaderFailureEmitsGenericToast(@TempDir Path tempDir) throws Exception {
        writeAncestorFailureScenarios(tempDir);
        ScenarioRegistry registry = load(tempDir);
        ScenarioLoadRegistry loads = loads(new FailingLoader());
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("inherit-parent", "caller", new HashMap<>(), null, false));
        stack.push(new ScenarioInstance("inherit-child", "detail", new HashMap<>(), "caller", true));
        RecordingDiagnostics diagnostics = new RecordingDiagnostics();
        EngineResult.Render render = dispatchRender(registry, loads, stack, diagnostics);
        assertEquals(ScenarioFailure.Kind.LOADER, diagnostics.failures.get(0).kind());
        assertEquals("inherit-parent", diagnostics.failures.get(0).scenarioId());
        assertTrue(hasInlineGenericError(render));
    }

    @Test
    void overlayDependentChoiceAcceptedOnSubmit(@TempDir Path tempDir) throws Exception {
        writeScenarios(tempDir, """
                view:
                  load: items
                  next: done
                  input:
                    type: choice
                    target: pick
                    source: sized
                  body: []
                done:
                  body: []
                """);
        ScenarioRegistry registry = load(tempDir);
        ScenarioLoadRegistry loads = loads(new OverlayPickLoader());
        ChoiceProviderRegistry providers = new ChoiceProviderRegistry();
        providers.register("sized", sizedProvider());
        providers.freeze();
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        store.save("inst", stackOnView());
        ScenarioEngine engine = engine(registry, loads, providers, store);
        EngineResult.Render initial = assertInstanceOf(
                EngineResult.Render.class,
                engine.dispatch(new InputEvent.SystemEvent.Render()));
        assertEquals(List.of("ov1", "ov2"),
                initial.model().input().options().stream().map(ChoiceOption::value).toList());
        assertInstanceOf(EngineResult.Render.class, engine.dispatch(new InputEvent.ChoiceInput("pick", "ov2")));
        ScenarioStack persisted = store.find("inst").orElseThrow();
        assertEquals("done", persisted.top().stepId());
        assertEquals("ov2", persisted.top().context().get("pick"));
    }

    @Test
    void singleOptionAutoSelectIgnoresRenderOverlay(@TempDir Path tempDir) throws Exception {
        writeScenarios(tempDir, """
                view:
                  load: items
                  next: done
                  input:
                    type: choice
                    target: pick
                    source: sized
                  body: []
                done:
                  body: []
                """);
        ScenarioRegistry registry = load(tempDir);
        ScenarioLoadRegistry loads = loads(new SingleOptionOverlayLoader());
        ChoiceProviderRegistry providers = new ChoiceProviderRegistry();
        providers.register("sized", sizedProvider());
        providers.freeze();
        ScenarioStack stack = stackOnView();
        EngineResult.Render render = dispatchRender(
                registry, loads, stack, ScenarioDiagnostics.noop(), providers);
        assertEquals(InteractionMode.CHOICE, render.model().interactionMode());
        assertEquals("view", stack.top().stepId());
        assertNull(stack.top().context().get("pick"));
        assertEquals(1, render.model().input().options().size());
    }

    @Test
    void loaderOverlayDrivesVisibleWhenFilled(@TempDir Path tempDir) throws Exception {
        writeScenarios(tempDir, """
                view:
                  load: items
                  body:
                    - row:
                        id: pause-row
                        visibleWhen:
                          filled: ui.showPause
                        items:
                          - field:
                              source: ui.showPause
                """);
        ScenarioRegistry registry = load(tempDir);
        ScenarioLoadRegistry loads = loads(new VisibilityFlagLoader());
        ScenarioStack stack = stackOnView();
        EngineResult.Render hidden = dispatchRender(registry, loads, stack);
        assertTrue(hidden.model().fields().isEmpty());

        VisibilityFlagLoader.VALUE.set("yes");
        EngineResult.Render shown = dispatchRender(registry, loads, stack);
        assertEquals(1, shown.model().fields().size());
        assertEquals("yes", shown.model().fields().get(0).value());

        VisibilityFlagLoader.VALUE.set("");
        EngineResult.Render blankOverlay = dispatchRender(registry, loads, stack);
        assertTrue(blankOverlay.model().fields().isEmpty());

        VisibilityFlagLoader.VALUE.set(Boolean.FALSE);
        EngineResult.Render falseSentinel = dispatchRender(registry, loads, stack);
        assertEquals(1, falseSentinel.model().fields().size());
    }

    @Test
    void memoizedWithinOneDispatch(@TempDir Path tempDir) throws Exception {
        writeScenarios(tempDir, """
                view:
                  load: items
                  body:
                    - row:
                        items:
                          - field:
                              source: profile.name
                    - row:
                        items:
                          - field:
                              source: profile.header
                """);
        ScenarioRegistry registry = load(tempDir);
        ScenarioLoadRegistry loads = loads(new ItemsLoader());
        ScenarioStack stack = stackOnView();
        dispatchRender(registry, loads, stack);
        assertEquals(1, ItemsLoader.CALLS.get());
    }

    @Test
    void reservedKeysDroppedAndReported(@TempDir Path tempDir) throws Exception {
        writeScenarios(tempDir, """
                view:
                  input:
                    type: choice
                    target: pick
                    source:
                      enum: java.lang.Boolean
                  load: items
                  body:
                    - row:
                        items:
                          - field:
                              source: ok.count
                """);
        ScenarioRegistry registry = load(tempDir);
        ScenarioLoadRegistry loads = loads(new ReservedLoader());
        RecordingDiagnostics diagnostics = new RecordingDiagnostics();
        EngineResult.Render render = dispatchRender(registry, loads, stackOnView(), diagnostics);
        assertEquals("3", render.model().fields().get(0).value());
        assertTrue(diagnostics.reservedKeys.contains("pick"));
        assertTrue(diagnostics.reservedKeys.contains("pick.entities"));
        assertTrue(diagnostics.reservedKeys.stream().anyMatch(k -> k.startsWith("__ui.")));
    }

    private static EngineResult.Render dispatchRender(
            ScenarioRegistry registry,
            ScenarioLoadRegistry loads,
            ScenarioStack stack
    ) {
        return dispatchRender(registry, loads, stack, ScenarioDiagnostics.noop());
    }

    private static EngineResult.Render dispatchRender(
            ScenarioRegistry registry,
            ScenarioLoadRegistry loads,
            ScenarioStack stack,
            ScenarioDiagnostics diagnostics
    ) {
        return dispatchRender(registry, loads, stack, diagnostics, null);
    }

    private static EngineResult.Render dispatchRender(
            ScenarioRegistry registry,
            ScenarioLoadRegistry loads,
            ScenarioStack stack,
            ScenarioDiagnostics diagnostics,
            ChoiceProviderRegistry providers
    ) {
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        store.save("inst", stack);
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        handlers.freeze();
        ScenarioEngine engine = engine(registry, loads, providers, stack, store, diagnostics, handlers);
        return assertInstanceOf(
                EngineResult.Render.class,
                engine.dispatch(new InputEvent.SystemEvent.Render()));
    }

    private static ScenarioEngine engine(
            ScenarioRegistry registry,
            ScenarioLoadRegistry loads,
            ChoiceProviderRegistry providers,
            ScenarioStack stack
    ) {
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        store.save("inst", stack);
        return engine(registry, loads, providers, store);
    }

    private static ScenarioEngine engine(
            ScenarioRegistry registry,
            ScenarioLoadRegistry loads,
            ChoiceProviderRegistry providers,
            InMemoryScenarioStore store
    ) {
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        handlers.freeze();
        return engine(
                registry,
                loads,
                providers,
                null,
                store,
                ScenarioDiagnostics.noop(),
                handlers);
    }

    private static ScenarioEngine engine(
            ScenarioRegistry registry,
            ScenarioLoadRegistry loads,
            ChoiceProviderRegistry providers,
            ScenarioStack stack,
            InMemoryScenarioStore store,
            ScenarioDiagnostics diagnostics,
            ScenarioHandlerRegistry handlers
    ) {
        DefaultChoiceOptionsResolver resolver = providers == null
                ? null
                : new DefaultChoiceOptionsResolver(providers);
        return new ScenarioEngine(
                registry,
                store,
                ScenarioTransitionAlgorithmFactory.forTesting(
                        registry, ScenarioControllerDispatcher.forTesting(handlers)),
                SimpleAdapterContext.of("inst"),
                resolver,
                InputParserRegistry.createDefault(CLOCK),
                InputValidatorRegistry.createDefault(CLOCK),
                diagnostics,
                loads);
    }

    private static boolean hasInlineGenericError(EngineResult.Render render) {
        return render.model().textBlocks().stream().anyMatch(StepLoadEngineTest::isGenericErrorText);
    }

    private static boolean isGenericErrorText(RenderTextBlock block) {
        String text = switch (block) {
            case RenderTextBlock.Quote quote -> quote.text();
            case RenderTextBlock.Plain plain -> plain.text();
            default -> null;
        };
        return text != null
                && (ScenarioEngine.GENERIC_ERROR_MESSAGE.equals(text)
                || ScenarioEngine.GENERIC_ERROR_MESSAGE_KEY.equals(text));
    }

    private static ScenarioLoadRegistry loads(Object loader) throws Exception {
        ScenarioLoadRegistry loads = new ScenarioLoadRegistry();
        loads.register(
                "items",
                new ScenarioLoadMethod(loader, loader.getClass().getMethod("load", LoaderContext.class)));
        return loads;
    }

    private static ScenarioHandlerRegistry handlers(EnterStub stub) throws Exception {
        ScenarioHandlerRegistry handlers = new ScenarioHandlerRegistry();
        handlers.registerStepEnter(
                "profile",
                "view",
                new ScenarioHandlerMethod(stub, EnterStub.class.getMethod("onEnter", ControllerContext.class)));
        handlers.freeze();
        return handlers;
    }

    private static ScenarioStack stackOnView() {
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("profile", "view", new HashMap<>(), null));
        return stack;
    }

    private static ScenarioStack stackOnPagedView() {
        ScenarioStack stack = new ScenarioStack();
        stack.putGlobal("list.pageSize", 2);
        stack.push(new ScenarioInstance("paged-overlay", "main", new HashMap<>(), null));
        return stack;
    }

    private static void writePagedOverlayScenario(Path tempDir) throws Exception {
        Files.writeString(tempDir.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body: []
                """);
        Files.writeString(tempDir.resolve("scenario-paged-overlay.yaml"), """
                id: paged-overlay
                start: main
                steps:
                  main:
                    load: items
                    body:
                      - row:
                          items:
                            - field:
                                source: ui.pageLabel
                    input:
                      type: choice
                      target: item.id
                      source: items
                      pagination:
                        page: items.page
                        first: nav.first_page
                        prev: nav.prev_page
                        next: nav.next_page
                        last: nav.last_page
                """);
    }

    private static void writeAncestorFailureScenarios(Path tempDir) throws Exception {
        Files.writeString(tempDir.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body: []
                """);
        Files.writeString(tempDir.resolve("scenario-inherit-parent.yaml"), """
                id: inherit-parent
                start: caller
                header:
                  - row:
                      items:
                        - field:
                            source: banner.text
                steps:
                  caller:
                    load: items
                    body: []
                """);
        Files.writeString(tempDir.resolve("scenario-inherit-child.yaml"), """
                id: inherit-child
                start: detail
                steps:
                  detail:
                    body:
                      - row:
                          items:
                            - message:
                                text: child
                """);
    }

    private static ChoiceProvider itemsProvider(int count) {
        return context -> IntStream.range(0, count)
                .mapToObj(i -> new ChoiceOption("v" + i, null, "Item " + i))
                .toList();
    }

    private static ChoiceProvider sizedProvider() {
        return context -> {
            if (context.scenarioContext().isFilled("overlay.single")) {
                return List.of(new ChoiceOption("only", null, "Only"));
            }
            if (context.scenarioContext().isFilled("overlay.pick")) {
                return List.of(
                        new ChoiceOption("ov1", null, "One"),
                        new ChoiceOption("ov2", null, "Two"));
            }
            return List.of(
                    new ChoiceOption("a", null, "A"),
                    new ChoiceOption("b", null, "B"));
        };
    }

    private static ScenarioRegistry load(Path tempDir) throws Exception {
        ScenarioRegistry registry = new ScenarioRegistry();
        new ScenarioDirectoryLoader().loadInto(registry, tempDir);
        registry.freeze();
        return registry;
    }

    private static void writeScenarios(Path tempDir, String viewBody) throws Exception {
        Files.writeString(tempDir.resolve("scenario-home.yaml"), """
                id: home
                start: main
                steps:
                  main:
                    body: []
                """);
        String indentedStep = viewBody.lines()
                .map(line -> line.isBlank() ? line : "  " + line)
                .reduce((a, b) -> a + "\n" + b)
                .orElse("");
        Files.writeString(tempDir.resolve("scenario-profile.yaml"), """
                id: profile
                start: view
                steps:
                %s
                """.formatted(indentedStep));
    }

    public static final class VisibilityFlagLoader {
        static final ThreadLocal<Object> VALUE = ThreadLocal.withInitial(() -> null);

        public Map<String, Object> load(LoaderContext context) {
            Object value = VALUE.get();
            if (value == null) {
                return Map.of();
            }
            return Map.of("ui.showPause", value);
        }
    }

    public static final class ItemsLoader {
        static final AtomicInteger CALLS = new AtomicInteger();

        public Map<String, Object> load(LoaderContext context) {
            CALLS.incrementAndGet();
            return Map.of("profile.name", "Ada", "profile.header", "loaded:Ada");
        }
    }

    public static final class FailingLoader {
        public Map<String, Object> load(LoaderContext context) {
            throw new IllegalStateException("boom");
        }
    }

    public static final class PageEchoLoader {
        public Map<String, Object> load(LoaderContext context) {
            Object page = context.context().get("items.page");
            int index = page instanceof Number number ? number.intValue() : 0;
            return Map.of("ui.pageLabel", "page:" + index);
        }
    }

    public static final class SingleOptionOverlayLoader {
        public Map<String, Object> load(LoaderContext context) {
            return Map.of("overlay.single", true);
        }
    }

    public static final class OverlayPickLoader {
        public Map<String, Object> load(LoaderContext context) {
            return Map.of("overlay.pick", true);
        }
    }

    public static final class ReservedLoader {
        public Map<String, Object> load(LoaderContext context) {
            return new HashMap<>(Map.of(
                    "pick", "x",
                    "pick.entities", "y",
                    "__ui.visible.row", true,
                    "ok.count", 3));
        }
    }

    public static final class EnterStub {
        int calls;

        public ControllerResult onEnter(ControllerContext context) {
            calls++;
            Object name = context.scenarioContext().get("profile.name");
            return ControllerResult.stay()
                    .setSession(Map.of("profile.header", "loaded:" + name));
        }
    }

    static final class RecordingDiagnostics implements ScenarioDiagnostics {
        final List<ScenarioFailure> failures = new ArrayList<>();
        final List<String> reservedKeys = new ArrayList<>();

        @Override
        public void onFailure(ScenarioFailure failure) {
            failures.add(failure);
        }

        @Override
        public void onOverlayReservedKey(
                ScenarioDispatchContext context,
                String scenarioId,
                String stepId,
                String key
        ) {
            reservedKeys.add(key);
        }
    }
}
