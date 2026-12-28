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

import online.digitilius.loom.engine.annotation.ScenarioController;
import online.digitilius.loom.engine.engine.ScenarioRuntimeException;
import online.digitilius.loom.engine.choice.ChoiceProviderRegistry;
import online.digitilius.loom.engine.fragment.FragmentRegistry;
import online.digitilius.loom.engine.load.ScenarioLoadRegistry;
import online.digitilius.loom.engine.parse.ScenarioParseException;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.registry.ScenarioControllerRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScenarioControllerReturnsTest {

    @Test
    void bootstrapRejectsBlankReturnKey() {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.register(BootstrapTestConfiguration.class, BlankReturnsScenarioController.class);
        try {
            ScenarioParseException ex = assertThrows(ScenarioParseException.class, context::refresh);
            assertTrue(ex.getMessage().contains("@ScenarioController returns must not be blank on "
                    + BlankReturnsScenarioController.class.getName()), ex.getMessage());
        } finally {
            context.close();
        }
    }

    @Test
    void deduplicatesDeclaredKeys() {
        ScenarioController annotation = DedupSample.class.getAnnotation(ScenarioController.class);
        List<String> keys = ScenarioControllerReturns.normalize(DedupSample.class, annotation);
        assertEquals(List.of("a", "b"), keys);
    }

    @Test
    void genericControllerIgnoresReturns() {
        ScenarioController annotation = GenericSample.class.getAnnotation(ScenarioController.class);
        assertTrue(ScenarioControllerReturns.declaredReturns(new GenericSample()).isEmpty());
        assertTrue(ScenarioControllerReturns.normalize(GenericSample.class, annotation).isEmpty());
    }

    @Test
    void validateCompleteUsesExactMessage() {
        DeclaredSample controller = new DeclaredSample();
        ScenarioRuntimeException ex = assertThrows(
                ScenarioRuntimeException.class,
                () -> ScenarioControllerReturns.validateComplete(
                        "child",
                        controller,
                        Map.of("task.points", 1, "unexpected", 2)));
        assertEquals(
                "Scenario child returned undeclared key unexpected; declared: [task.points]",
                ex.getMessage());
    }

    @ScenarioController(id = "x", returns = {"a", "a", "b"})
    static class DedupSample {
    }

    @ScenarioController(generic = true, returns = {"ignored"})
    static class GenericSample {
    }

    @ScenarioController(id = "child", returns = {"task.points"})
    static class DeclaredSample {
    }

    @Configuration
    @Import({ScenarioRegistry.class, ScenarioControllerRegistry.class, ScenarioHandlerRegistry.class,
            ChoiceProviderRegistry.class, FragmentRegistry.class, ScenarioLoadRegistry.class,
            online.digitilius.loom.engine.context.ContextCodec.class,
            online.digitilius.loom.engine.context.ContextKeyRegistry.class, ScenarioBootstrap.class})
    static class BootstrapTestConfiguration {
    }
}