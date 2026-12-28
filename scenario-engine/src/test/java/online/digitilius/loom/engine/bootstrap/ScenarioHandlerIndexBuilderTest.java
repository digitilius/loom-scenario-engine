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

package online.digitilius.loom.engine.bootstrap;

import online.digitilius.loom.engine.annotation.Action;
import online.digitilius.loom.engine.annotation.OnReturn;
import online.digitilius.loom.engine.annotation.OnStepEnter;
import online.digitilius.loom.engine.annotation.OnStepExit;
import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.model.ActionInvocation;
import online.digitilius.loom.engine.parse.ScenarioParseException;
import online.digitilius.loom.engine.registry.ScenarioHandlerMethod;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScenarioHandlerIndexBuilderTest {

    @Test
    void indexesHandlersDeclaredInSuperclass() {
        ScenarioHandlerRegistry registry = new ScenarioHandlerRegistry();
        InheritingController controller = new InheritingController();

        ScenarioHandlerIndexBuilder.build(registry, Map.of("home", controller));

        ScenarioHandlerMethod inherited = registry.findActionExact("home", "answer").orElseThrow();
        assertSame(controller, inherited.controller());
        assertEquals(BaseController.class, inherited.method().getDeclaringClass());
        assertTrue(registry.findStepEnterExact("home", "main").isPresent());
        assertTrue(registry.findActionExact("home", "own").isPresent());
    }

    @Test
    void indexesDefaultMethodOfInterface() {
        ScenarioHandlerRegistry registry = new ScenarioHandlerRegistry();

        ScenarioHandlerIndexBuilder.build(registry, Map.of("home", new DefaultMethodController()));

        assertTrue(registry.findActionExact("home", "reset").isPresent());
    }

    @Test
    void overridingHandlerRegistersMostDerivedMethodOnce() {
        ScenarioHandlerRegistry registry = new ScenarioHandlerRegistry();
        OverridingController controller = new OverridingController();

        ScenarioHandlerIndexBuilder.build(registry, Map.of("home", controller));

        ScenarioHandlerMethod action = registry.findActionExact("home", "answer").orElseThrow();
        ScenarioHandlerMethod exit = registry.findStepExitExact("home", "main").orElseThrow();
        assertEquals(OverridingController.class, action.method().getDeclaringClass());
        assertEquals(OverridingController.class, exit.method().getDeclaringClass());
        assertEquals(BaseController.class,
                registry.findStepEnterExact("home", "main").orElseThrow().method().getDeclaringClass());
    }

    @Test
    void overridingHandlerWithOwnAnnotationWins() {
        ScenarioHandlerRegistry registry = new ScenarioHandlerRegistry();

        ScenarioHandlerIndexBuilder.build(registry, Map.of("home", new RenamingController()));

        assertTrue(registry.findActionExact("home", "renamed").isPresent());
        assertTrue(registry.findActionExact("home", "answer").isEmpty());
    }

    @Test
    void indexesControllerBehindCglibProxy() {
        ScenarioHandlerRegistry registry = new ScenarioHandlerRegistry();
        ProxyFactory factory = new ProxyFactory(new InheritingController());
        factory.setProxyTargetClass(true);
        Object proxy = factory.getProxy();

        ScenarioHandlerIndexBuilder.build(registry, Map.of("home", proxy));

        ScenarioHandlerMethod handler = registry.findActionExact("home", "answer").orElseThrow();
        assertSame(proxy, handler.controller());
        assertEquals(BaseController.class, handler.method().getDeclaringClass());
        assertTrue(registry.findActionExact("home", "own").isPresent());
    }

    @Test
    void rejectsTwoDifferentMethodsForTheSameAction() {
        ScenarioHandlerRegistry registry = new ScenarioHandlerRegistry();

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> ScenarioHandlerIndexBuilder.build(registry, Map.of("home", new DuplicateActionController())));

        assertTrue(ex.getMessage().contains("Duplicate @Action"));
    }

    @Test
    void rejectsActionInvocationOnStepEnterHandler() {
        ScenarioHandlerRegistry registry = new ScenarioHandlerRegistry();

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> ScenarioHandlerIndexBuilder.build(registry, Map.of("home", new EnterWithActionController())));

        assertTrue(ex.getMessage().contains("ActionInvocation without @Action"));
    }

    @Test
    void reindexRejectsDuplicateOnReturn() {
        ScenarioHandlerRegistry registry = new ScenarioHandlerRegistry();
        ScenarioHandlerIndexBuilder.build(registry, Map.of("home", new DefaultMethodController()));
        registry.freeze();

        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> ScenarioHandlerIndexBuilder.reindex(registry, "home", new DuplicateOnReturnController()));

        assertTrue(ex.getMessage().contains("Duplicate @OnReturn"));
    }

    @Test
    void reindexPublishesHierarchyHandlersAndDropsPreviousOnes() {
        ScenarioHandlerRegistry registry = new ScenarioHandlerRegistry();
        ScenarioHandlerIndexBuilder.build(registry, Map.of("home", new DefaultMethodController()));

        ScenarioHandlerIndexBuilder.reindex(registry, "home", new InheritingController());

        assertTrue(registry.findActionExact("home", "reset").isEmpty());
        assertTrue(registry.findActionExact("home", "answer").isPresent());
        assertTrue(registry.findStepEnterExact("home", "main").isPresent());
    }

    static class BaseController {

        @Action("answer")
        public ControllerResult answer() {
            return ControllerResult.stay();
        }

        @OnStepEnter("main")
        public void enterMain() {
        }

        @OnStepExit("main")
        public void exitMain() {
        }
    }

    static class InheritingController extends BaseController {

        @Action("own")
        public ControllerResult own() {
            return ControllerResult.stay();
        }
    }

    static class OverridingController extends BaseController {

        @Override
        public ControllerResult answer() {
            return ControllerResult.stay();
        }

        @Override
        public void exitMain() {
        }
    }

    static class RenamingController extends BaseController {

        @Override
        @Action("renamed")
        public ControllerResult answer() {
            return ControllerResult.stay();
        }
    }

    interface ResettableController {

        @Action("reset")
        default ControllerResult reset() {
            return ControllerResult.stay();
        }
    }

    static class DefaultMethodController implements ResettableController {
    }

    static class DuplicateOnReturnController {

        @OnReturn(step = "main", from = "child")
        public ControllerResult first() {
            return ControllerResult.stay();
        }

        @OnReturn(step = "main", from = "child")
        public ControllerResult second() {
            return ControllerResult.stay();
        }
    }

    static class DuplicateActionController {

        @Action("answer")
        public ControllerResult first() {
            return ControllerResult.stay();
        }

        @Action("answer")
        public ControllerResult second() {
            return ControllerResult.stay();
        }
    }

    static class EnterWithActionController {

        @OnStepEnter("main")
        public void enterMain(ActionInvocation action) {
        }
    }
}
