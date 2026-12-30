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

package online.digitilius.loom.engine.controller;

import online.digitilius.loom.engine.model.Sticker;
import online.digitilius.loom.engine.model.Toast;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ControllerResultTest {

    @Test
    void exitSetsExitKind() {
        ControllerResult result = ControllerResult.exit();

        assertEquals(ControllerResult.Kind.EXIT, result.kind());
        assertEquals(Map.of(), result.completeData());
    }

    @Test
    void fluentWithToastAndSticker() {
        Toast toast = Toast.success("points.saved").ttl(Duration.ofSeconds(3));
        Sticker sticker = Sticker.pool("task.done").ttl(Duration.ofSeconds(8));

        ControllerResult result = ControllerResult.stay()
                .withToast(toast)
                .withSticker(sticker);

        assertEquals(toast, result.toast());
        assertEquals(sticker, result.sticker());
    }

    @Test
    void fluentToastAndStickerAreIgnoredOnFail() {
        ControllerResult result = ControllerResult.fail("nope")
                .withToast(Toast.info("x"))
                .withSticker(Sticker.pool("y"));

        assertNull(result.toast());
        assertNull(result.sticker());
    }

    @Test
    void setMutationsChainOntoStay() {
        ControllerResult result = ControllerResult.stay()
                .set("task.title", "Milk")
                .setStep("list.tab", "open")
                .setSession("role", "adult");

        assertEquals(3, result.mutations().size());
        assertEquals("task.title", result.mutations().get(0).key());
    }

    @Test
    void scopedSetsChainOntoGoto() {
        ControllerResult result = ControllerResult.gotoStep("created")
                .setScenario("invite.link", "https://example.com")
                .setSession("invite.role", "CHILD");

        assertEquals(ControllerResult.Kind.GOTO, result.kind());
        assertEquals("created", result.target());
        assertEquals(2, result.mutations().size());
    }

    @Test
    void setScenarioMergesRepeatedCalls() {
        ControllerResult result = ControllerResult.stay()
                .setScenario("a", "1")
                .setScenario(Map.of("b", "2"));

        assertEquals(2, result.mutations().size());
        assertEquals("a", result.mutations().get(0).key());
        assertEquals("b", result.mutations().get(1).key());
    }

    @Test
    void scopedWritesAreIgnoredOnFail() {
        ControllerResult result = ControllerResult.fail("nope")
                .setScenario("local", "1")
                .setSession("global", "2");

        assertEquals(ControllerResult.Kind.FAIL, result.kind());
        assertTrue(result.mutations().isEmpty());
    }

    @Test
    void visibilityPrefixMatchesPatchKeys() {
        assertEquals("__ui.visible.", ControllerResult.VISIBILITY_PREFIX);
        assertTrue(VisibilityPatch.visible("row", true).containsKey(ControllerResult.VISIBILITY_PREFIX + "row"));
    }

    @Test
    void mapOverloadsMatchChainedSingleKeyWrites() {
        Map<String, String> session = new java.util.LinkedHashMap<>();
        session.put("a", "1");
        session.put("b", "2");
        Map<String, String> scenario = Map.of("task.title", "Milk");

        ControllerResult chained = ControllerResult.stay()
                .setSession("a", "1")
                .setSession("b", "2")
                .setScenario("task.title", "Milk")
                .setStep(VisibilityPatch.visible("x", false));
        ControllerResult bulk = ControllerResult.stay()
                .setSession(session)
                .setScenario(scenario)
                .setStep(VisibilityPatch.visible("x", false));

        assertEquals(chained.mutations(), bulk.mutations());
    }

    @Test
    void setMapAcceptsWidenedMapTypes() {
        Map<String, String> values = Map.of("task.title", "Milk");
        ControllerResult result = ControllerResult.stay().set(values);
        assertEquals(1, result.mutations().size());
        assertEquals("Milk", result.mutations().get(0).value());
    }

    @Test
    void emptyOrNullMapOverloadsAreNoOp() {
        ControllerResult stay = ControllerResult.stay();
        assertSame(stay, stay.set((Map<String, ?>) null));
        assertSame(stay, stay.setSession(Map.of()));
        assertSame(stay, stay.setScenario(null));
        assertSame(stay, stay.setStep(Map.of()));

        ControllerResult fail = ControllerResult.fail("x");
        assertSame(fail, fail.setSession(Map.of("k", "v")));
    }

    @Test
    void mapOverloadLastKeyWinsAcrossChainedMaps() {
        ControllerResult result = ControllerResult.stay()
                .setSession(Map.of("k", "first"))
                .setSession(Map.of("k", "last"));
        assertEquals(2, result.mutations().size());
        assertEquals("last", result.mutations().get(1).value());
    }

    @Test
    void failMutationsReturnThisWithoutValidation() {
        ControllerResult fail = ControllerResult.fail("nope");
        assertSame(fail, fail.set("k", null));
        assertSame(fail, fail.setStep("k", null));
        assertSame(fail, fail.setScenario("k", null));
        assertSame(fail, fail.setSession("k", null));
        assertSame(fail, fail.unset(null));
        Map<String, Object> bad = new java.util.LinkedHashMap<>();
        bad.put("k", null);
        assertSame(fail, fail.set(bad));
        assertSame(fail, fail.setStep(bad));
    }

    @Test
    void setContextKeyNullThrowsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class,
                () -> ControllerResult.stay().set((online.digitilius.loom.engine.context.ContextKey<String>) null, "x"));
    }

    @Test
    void rejectsNullKeysAndValues() {
        assertThrows(IllegalArgumentException.class, () -> ControllerResult.stay().set((String) null, "x"));
        assertThrows(IllegalArgumentException.class, () -> ControllerResult.stay().set("k", null));
        assertThrows(IllegalArgumentException.class, () -> ControllerResult.stay().setScenario("k", null));
        Map<String, Object> nullValue = new java.util.LinkedHashMap<>();
        nullValue.put("k", null);
        assertThrows(IllegalArgumentException.class, () -> ControllerResult.stay().setSession(nullValue));
        assertThrows(IllegalArgumentException.class, () -> ControllerResult.complete(nullValue));
        assertThrows(IllegalArgumentException.class,
                () -> ControllerResult.stay().setSession("k", null));
    }
}