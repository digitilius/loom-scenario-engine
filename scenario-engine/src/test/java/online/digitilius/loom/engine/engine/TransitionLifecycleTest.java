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
import online.digitilius.loom.engine.annotation.OnReturn;
import online.digitilius.loom.engine.annotation.OnStepEnter;
import online.digitilius.loom.engine.annotation.OnStepExit;
import online.digitilius.loom.engine.controller.ControllerContext;
import online.digitilius.loom.engine.controller.CallBuilder;
import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.controller.ReturnContext;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import online.digitilius.loom.engine.model.Toast;
import online.digitilius.loom.engine.model.action.CallScenarioAction;
import online.digitilius.loom.engine.model.action.ExitAction;
import online.digitilius.loom.engine.model.action.GotoAction;
import online.digitilius.loom.engine.model.action.InvokeAction;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Enter applies a patch once, a veto drops complete/exit writes, and feedback that is not an
 * enter-hook toast reaches the caller.
 */
class TransitionLifecycleTest {

    private static final String DEMO = """
            id: demo
            start: a
            steps:
              a:
                body: []
              b:
                body: []
            """;

    private static final String CHILD = """
            id: child
            start: start
            steps:
              start:
                body: []
            """;

    private static final String PARENT = """
            id: parent
            start: list
            steps:
              list:
                body: []
            """;

    @Test
    void enterCallWithLocalSeedsChildAndLeavesParent(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = Stage2Support.load(tempDir, Map.of(
                "scenario-demo.yaml", DEMO,
                "scenario-child.yaml", CHILD));
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("demo", "a", Map.of("keep", "parent"), null));

        Stage2Support.algorithm(registry, new EnterCallsChild(), "demo").bootstrapEnter(stack, null);

        assertEquals("child", stack.top().scenarioId());
        assertEquals("Milk", stack.top().scenarioContext().get("task.title"));
        ScenarioInstance parent = stack.parentOrNull();
        assertEquals("demo", parent.scenarioId());
        assertEquals("parent", parent.scenarioContext().get("keep"));
        assertFalse(parent.scenarioContext().containsKey("task.title"));
        assertFalse(parent.stepContext().containsKey("task.title"));
    }

    @Test
    void enterGotoSetStepIsInvisibleToExitAndLandsOnTheTarget(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = Stage2Support.load(tempDir, Map.of("scenario-demo.yaml", DEMO));
        ExitSeesTab exit = new ExitSeesTab();
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("demo", "a", Map.of(), null));

        Stage2Support.algorithm(registry, Map.of("demo", new EnterGotoAndExit(exit))).bootstrapEnter(stack, null);

        assertNull(exit.tabDuringExit.get());
        assertEquals("b", stack.top().stepId());
        assertEquals("from-enter", stack.top().stepContext().get("list.tab"));
    }

    @Test
    void vetoedEnterGotoAppliesNoWrites(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = Stage2Support.load(tempDir, Map.of("scenario-demo.yaml", DEMO));
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("demo", "a", Map.of(), null));

        FrameFeedback feedback = Stage2Support.algorithm(registry, new EnterGotoVetoed(), "demo")
                .bootstrapEnter(stack, null);

        assertEquals("a", stack.top().stepId());
        assertFalse(stack.top().stepContext().containsKey("list.tab"));
        assertFalse(stack.sessionContext().containsKey("role"));
        assertFalse(stack.sessionContext().containsKey("error.message"));
        assertEquals("no", feedback.toast().message().text());
    }

    @Test
    void enterStayPatchIsAppliedAndItsToastIsNotEmitted(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = Stage2Support.load(tempDir, Map.of("scenario-demo.yaml", DEMO));
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("demo", "b", Map.of(), null));

        FrameFeedback feedback = Stage2Support.algorithm(registry, new EnterStayWithToast(), "demo")
                .transitionReturningFeedback(stack, new GotoAction("a"), null);

        assertEquals("a", stack.top().stepId());
        assertEquals("once", stack.top().scenarioContext().get("marker"));
        assertTrue(feedback.isEmpty());
    }

    @Test
    void vetoedCompleteAndExitDropLegacyAndScopedWrites(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = Stage2Support.load(tempDir, Map.of("scenario-demo.yaml", DEMO));
        ScenarioTransitionAlgorithm algorithm = Stage2Support.algorithm(registry, new VetoExit(), "demo");

        ScenarioStack completed = childFrame();
        algorithm.apply(completed, ControllerResult.complete().setSession("role", "adult"), null);
        assertEquals("demo", completed.top().scenarioId());
        assertEquals("a", completed.top().stepId());
        assertFalse(completed.sessionContext().containsKey("role"));

        ScenarioStack exited = childFrame();
        algorithm.apply(exited, ControllerResult.exit().setSession("role", "adult"), null);
        assertEquals("a", exited.top().stepId());
        assertFalse(exited.sessionContext().containsKey("role"));

        ScenarioStack withData = childFrame();
        algorithm.apply(withData, ControllerResult.complete(Map.of("task.deleted", true)), null);
        assertEquals("demo", withData.top().scenarioId());
        assertFalse(withData.parentOrNull().scenarioContext().containsKey("task.deleted"));
        assertFalse(withData.top().scenarioContext().containsKey("task.deleted"));
    }

    @Test
    void vetoedRootCompleteStaysAndDropsTheSessionWrite(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = Stage2Support.load(tempDir, Map.of("scenario-demo.yaml", DEMO));
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("demo", "a", Map.of(), null));

        Stage2Support.algorithm(registry, new VetoExit(), "demo")
                .apply(stack, ControllerResult.complete().setSession("role", "adult"), null);

        assertEquals("demo", stack.top().scenarioId());
        assertEquals("a", stack.top().stepId());
        assertFalse(stack.sessionContext().containsKey("role"));
    }

    @Test
    void successfulCompleteSessionWriteSurvivesAndWinsOverTheExitHandler(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = Stage2Support.load(tempDir, Map.of("scenario-demo.yaml", DEMO));
        ExitWritesFlag exit = new ExitWritesFlag();
        ScenarioStack stack = childFrame();

        Stage2Support.algorithm(registry, Map.of("demo", exit))
                .apply(stack, ControllerResult.complete()
                        .setSession("flag", "from-complete")
                        .setSession("role", "adult"), null);

        assertEquals("home", stack.top().scenarioId());
        assertNull(exit.flagDuringExit.get());
        assertEquals("from-complete", stack.sessionContext().get("flag"));
        assertEquals("adult", stack.sessionContext().get("role"));
    }

    @Test
    void yamlExitReturnsOnReturnToast(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = Stage2Support.load(tempDir, Map.of(
                "scenario-parent.yaml", PARENT,
                "scenario-child.yaml", CHILD));
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("parent", "list", Map.of(), null));
        stack.push(new ScenarioInstance("child", "start", Map.of(), "list"));

        FrameFeedback feedback = Stage2Support.algorithm(registry, new ReturnsToast(), "parent")
                .transitionReturningFeedback(stack, new ExitAction(), null);

        assertEquals("parent", stack.top().scenarioId());
        assertEquals("list", stack.top().stepId());
        assertEquals("task.deleted", feedback.toast().message().textKey());
    }

    @Test
    void invokeExitPrefersOnReturnToastAndKeepsYamlToastAsFallback(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = Stage2Support.load(tempDir, Map.of(
                "scenario-parent.yaml", PARENT,
                "scenario-child.yaml", CHILD));
        InvokeAction action = new InvokeAction("leave", null, Toast.info("from-yaml"), null);

        LeaveAndReturn leaveAndReturn = new LeaveAndReturn();
        ScenarioStack withReturn = childOnParent();
        FrameFeedback returned = Stage2Support.algorithm(
                        registry, Map.of("child", leaveAndReturn, "parent", leaveAndReturn))
                .transitionReturningFeedback(withReturn, action, null);
        assertEquals("parent", withReturn.top().scenarioId());
        assertEquals("from-return", returned.toast().message().textKey());

        ScenarioStack yamlOnly = childOnParent();
        FrameFeedback yaml = Stage2Support.algorithm(registry, new LeaveQuietly(), "child")
                .transitionReturningFeedback(yamlOnly, action, null);
        assertEquals("parent", yamlOnly.top().scenarioId());
        assertEquals("from-yaml", yaml.toast().message().textKey());
    }

    @Test
    void invokeFailEmitsErrorToastAndIgnoresYamlToast(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = Stage2Support.load(tempDir, Map.of("scenario-demo.yaml", DEMO));
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("demo", "a", Map.of(), null));
        InvokeAction action = new InvokeAction("leave", null, Toast.info("from-yaml"), null);

        FrameFeedback feedback = Stage2Support.algorithm(registry, new LeaveFails(), "demo")
                .transitionReturningFeedback(stack, action, null);

        assertEquals("nope", feedback.toast().message().text());
        assertEquals("a", stack.top().stepId());
        assertFalse(stack.sessionContext().containsKey("error.message"));
    }

    @Test
    void commitStayToastIsReturnedAndStepAdvances(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = Stage2Support.load(tempDir, Map.of("scenario-edit.yaml", """
                id: edit
                start: title
                steps:
                  title:
                    body: []
                    next: menu
                    input:
                      type: text
                      target: task.titleDraft
                      commit: apply-title
                  menu:
                    body: []
                """));
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("edit", "title", Map.of("task.titleDraft", "prefill"), null));
        stack.top().markEnterExecuted();

        FrameFeedback feedback = Stage2Support.algorithm(registry, new CommitToast(), "edit")
                .advanceAfterInput(stack, null, "Hello");

        assertEquals("menu", stack.top().stepId());
        assertEquals("task.saved", feedback.toast().message().textKey());
    }

    @Test
    void commitFailStaysAndEmitsErrorToast(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = Stage2Support.load(tempDir, Map.of("scenario-edit.yaml", """
                id: edit
                start: title
                steps:
                  title:
                    body: []
                    next: menu
                    input:
                      type: text
                      target: task.titleDraft
                      commit: apply-title
                  menu:
                    body: []
                """));
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("edit", "title", Map.of(), null));
        stack.top().markEnterExecuted();

        FrameFeedback feedback = Stage2Support.algorithm(registry, new CommitFail(), "edit")
                .advanceAfterInput(stack, null, "bad");

        assertEquals("nope", feedback.toast().message().text());
        assertEquals("title", stack.top().stepId());
        assertFalse(stack.sessionContext().containsKey("error.message"));
    }

    @Test
    void yamlCallDropsTheChildEnterToast(@TempDir Path tempDir) throws Exception {
        ScenarioRegistry registry = Stage2Support.load(tempDir, Map.of(
                "scenario-demo.yaml", DEMO,
                "scenario-child.yaml", CHILD));
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("demo", "a", Map.of(), null));
        stack.top().markEnterExecuted();

        FrameFeedback feedback = Stage2Support.algorithm(registry, new ChildEnterToast(), "child")
                .transitionReturningFeedback(stack, new CallScenarioAction("child"), null);

        assertEquals("child", stack.top().scenarioId());
        assertTrue(feedback.isEmpty());
    }

    private static ScenarioStack childFrame() {
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("home", "main", Map.of(), null));
        stack.push(new ScenarioInstance("demo", "a", Map.of(), "main"));
        return stack;
    }

    private static ScenarioStack childOnParent() {
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("parent", "list", Map.of(), null));
        stack.push(new ScenarioInstance("child", "start", Map.of(), "list"));
        return stack;
    }

    public static final class EnterCallsChild {
        @OnStepEnter("a")
        public ControllerResult onA() {
            return new CallBuilder("child").with("task.title", "Milk").toResult();
        }
    }

    public static final class ExitSeesTab {
        final AtomicReference<Object> tabDuringExit = new AtomicReference<>();

        @OnStepExit("a")
        public ControllerResult onExit(ControllerContext context) {
            tabDuringExit.set(context.get("list.tab"));
            return ControllerResult.stay();
        }
    }

    public static final class EnterGotoAndExit {
        private final ExitSeesTab exit;

        EnterGotoAndExit(ExitSeesTab exit) {
            this.exit = exit;
        }

        @OnStepEnter("a")
        public ControllerResult onA() {
            return ControllerResult.gotoStep("b").setStep("list.tab", "from-enter");
        }

        @OnStepExit("a")
        public ControllerResult onExit(ControllerContext context) {
            return exit.onExit(context);
        }
    }

    public static final class EnterGotoVetoed {
        @OnStepEnter("a")
        public ControllerResult onA() {
            return ControllerResult.gotoStep("b").setStep("list.tab", "from-enter").setSession("role", "x");
        }

        @OnStepExit("a")
        public ControllerResult onExit() {
            return ControllerResult.fail("no");
        }
    }

    public static final class EnterStayWithToast {
        @OnStepEnter("a")
        public ControllerResult onA() {
            return ControllerResult.stay().setScenario("marker", "once").withToast(Toast.success("saved"));
        }
    }

    public static final class VetoExit {
        @OnStepExit("a")
        public ControllerResult onExit() {
            return ControllerResult.fail("no");
        }
    }

    public static final class ExitWritesFlag {
        final AtomicReference<Object> flagDuringExit = new AtomicReference<>();

        @OnStepExit("a")
        public ControllerResult onExit(ControllerContext context) {
            flagDuringExit.set(context.get("flag"));
            return ControllerResult.stay().setSession("flag", "from-exit");
        }
    }

    public static final class ReturnsToast {
        @OnReturn
        public ControllerResult back(ReturnContext context) {
            return context.stay().withToast(Toast.success("task.deleted"));
        }
    }

    public static final class LeaveAndReturn {
        @Action("leave")
        public ControllerResult leave() {
            return ControllerResult.exit();
        }

        @OnReturn
        public ControllerResult back(ReturnContext context) {
            return context.stay().withToast(Toast.success("from-return"));
        }
    }

    public static final class LeaveQuietly {
        @Action("leave")
        public ControllerResult leave() {
            return ControllerResult.exit();
        }
    }

    public static final class LeaveFails {
        @Action("leave")
        public ControllerResult leave() {
            return ControllerResult.fail("nope");
        }
    }

    public static final class CommitToast {
        @Action("apply-title")
        public ControllerResult apply(String value) {
            return ControllerResult.stay().withToast(Toast.success("task.saved"));
        }
    }

    public static final class CommitFail {
        @Action("apply-title")
        public ControllerResult apply(String value) {
            return ControllerResult.fail("nope");
        }
    }

    public static final class ChildEnterToast {
        @OnStepEnter("start")
        public ControllerResult onStart() {
            return ControllerResult.stay().withToast(Toast.success("entered"));
        }
    }
}
