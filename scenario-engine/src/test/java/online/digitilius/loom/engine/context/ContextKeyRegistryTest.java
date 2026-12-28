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

package online.digitilius.loom.engine.context;

import online.digitilius.loom.engine.parse.ScenarioParseException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContextKeyRegistryTest {

    public static class SampleKeys {
        public static final ContextKey<Integer> PAGE = ContextKey.step("list.page", Integer.class);
    }

    public static final class ConflictingKeys {
        public static final ContextKey<String> PAGE = ContextKey.scenario("list.page", String.class);
    }

    @Test
    void emptyScanLeavesRegistryUsable() {
        ContextKeyRegistry registry = new ContextKeyRegistry();
        registry.scanPackages(List.of());
        registry.scanTypes(List.of());
        assertTrue(registry.isEmpty());
        registry.freeze();
    }

    @Test
    void scansStaticKeysOnAType() {
        ContextKeyRegistry registry = new ContextKeyRegistry();
        registry.scanTypes(List.of(SampleKeys.class));
        assertEquals(ContextScope.STEP, registry.find("list.page").orElseThrow().scope());
    }

    @Test
    void rejectsConflictingDeclarations() {
        ContextKeyRegistry registry = new ContextKeyRegistry();
        registry.scanTypes(List.of(SampleKeys.class));
        assertThrows(ScenarioParseException.class, () -> registry.scanTypes(List.of(ConflictingKeys.class)));
    }

    public interface InterfaceKeys {
        ContextKey<String> TITLE = ContextKey.scenario("task.title", String.class);
    }

    public static class SampleKeys$$SpringCGLIB$$0 extends SampleKeys {
    }

    @Test
    void scansKeysOnInterface() {
        ContextKeyRegistry registry = new ContextKeyRegistry();
        registry.scanTypes(List.of(InterfaceKeys.class));
        assertEquals(ContextScope.SCENARIO, registry.find("task.title").orElseThrow().scope());
    }

    @Test
    void scansCglibSubclass() {
        ContextKeyRegistry registry = new ContextKeyRegistry();
        registry.scanTypes(List.of(SampleKeys$$SpringCGLIB$$0.class));
        assertEquals(ContextScope.STEP, registry.find("list.page").orElseThrow().scope());
    }

    @Test
    void freezeAllowsAdditiveCompatibleRegister() {
        ContextKeyRegistry registry = new ContextKeyRegistry();
        registry.register(SampleKeys.PAGE);
        registry.freeze();
        registry.register(ContextKey.scenario("task.title", String.class));
        assertEquals("task.title", registry.find("task.title").orElseThrow().name());
        assertThrows(ScenarioParseException.class, () -> registry.register(
                ContextKey.scenario("list.page", String.class)));
    }
}
