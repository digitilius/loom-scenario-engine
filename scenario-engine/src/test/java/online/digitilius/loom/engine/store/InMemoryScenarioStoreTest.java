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

package online.digitilius.loom.engine.store;

import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Functional coverage of {@link InMemoryScenarioStore}: what a round trip preserves, how an absent
 * or emptied session reads back, and that sessions never see each other. The thread-safety of the
 * same operations is covered by {@code InMemoryScenarioStoreConcurrencyTest}.
 */
class InMemoryScenarioStoreTest {

    @Test
    void findReturnsEmptyForAnUnknownInstance() {
        assertTrue(new InMemoryScenarioStore().find("nobody").isEmpty());
    }

    @Test
    void savedStackIsFoundAgainWithEveryFrameField() {
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("home", "main", Map.of("a", 1), null));
        stack.push(new ScenarioInstance("create-task", "assignee", Map.of("b", 2), "main", true));

        store.save("instance", stack);
        ScenarioStack restored = store.find("instance").orElseThrow();

        assertEquals(2, restored.size());
        ScenarioInstance top = restored.top();
        assertEquals("create-task", top.scenarioId());
        assertEquals("assignee", top.stepId());
        assertEquals(Map.of("b", 2), top.context());
        assertEquals("main", top.callStepId());
        assertTrue(top.headerInherit());
        assertEquals("home", restored.parentOrNull().scenarioId());
    }

    @Test
    void savedStackKeepsTheGlobalContext() {
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        ScenarioStack stack = singleFrameStack("main");
        stack.putGlobal("locale", "ru");

        store.save("instance", stack);

        assertEquals(Map.of("locale", "ru"), store.find("instance").orElseThrow().globalContext());
    }

    @Test
    void savedStackKeepsTheStepEnterGuard() {
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        ScenarioStack stack = new ScenarioStack();
        ScenarioInstance guarded = new ScenarioInstance("home", "main", Map.of(), null);
        guarded.markEnterExecuted();
        stack.push(guarded);

        store.save("guarded", stack);
        store.save("plain", singleFrameStack("main"));

        assertEquals("main", store.find("guarded").orElseThrow().top().enterExecutedForStepId());
        assertNull(store.find("plain").orElseThrow().top().enterExecutedForStepId());
    }

    @Test
    void findReturnsADetachedCopy() {
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        store.save("instance", singleFrameStack("main"));

        ScenarioStack first = store.find("instance").orElseThrow();
        first.push(new ScenarioInstance("other", "second", Map.of(), "main"));
        first.putGlobal("dirty", true);

        ScenarioStack second = store.find("instance").orElseThrow();
        assertNotSame(first, second);
        assertEquals(1, second.size());
        assertEquals("main", second.top().stepId());
        assertFalse(second.globalContext().containsKey("dirty"));
    }

    @Test
    void anEmptiedStackReadsBackAsNoSession() {
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        ScenarioStack stack = singleFrameStack("main");
        store.save("instance", stack);

        stack.clearFrames();
        store.save("instance", stack);

        assertTrue(store.find("instance").isEmpty());
    }

    @Test
    void savingAgainReplacesThePreviousStack() {
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        store.save("instance", singleFrameStack("main"));
        store.save("instance", singleFrameStack("summary"));

        assertEquals("summary", store.find("instance").orElseThrow().top().stepId());
        assertEquals(1, store.find("instance").orElseThrow().size());
    }

    @Test
    void deleteDropsOnlyTheNamedSession() {
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        store.save("first", singleFrameStack("main"));
        store.save("second", singleFrameStack("summary"));

        store.delete("first");

        assertTrue(store.find("first").isEmpty());
        assertEquals("summary", store.find("second").orElseThrow().top().stepId());
    }

    @Test
    void deleteOfAnUnknownInstanceIsANoOp() {
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        store.save("instance", singleFrameStack("main"));

        store.delete("nobody");

        assertTrue(store.find("instance").isPresent());
    }

    @Test
    void sessionsAreIndependent() {
        InMemoryScenarioStore store = new InMemoryScenarioStore();
        ScenarioStack first = singleFrameStack("main");
        first.putGlobal("owner", "first");
        ScenarioStack second = singleFrameStack("summary");
        second.putGlobal("owner", "second");

        store.save("first", first);
        store.save("second", second);
        store.save("first", singleFrameStack("done"));

        assertEquals("done", store.find("first").orElseThrow().top().stepId());
        assertEquals("summary", store.find("second").orElseThrow().top().stepId());
        assertEquals("second", store.find("second").orElseThrow().globalContext().get("owner"));
    }

    private static ScenarioStack singleFrameStack(String stepId) {
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance("home", stepId, Map.of(), null));
        return stack;
    }
}
