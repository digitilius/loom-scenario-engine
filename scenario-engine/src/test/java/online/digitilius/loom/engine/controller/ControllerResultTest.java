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

@SuppressWarnings("deprecation")
class ControllerResultTest {

    @Test
    void gotoStepWithGlobalPatchSetsKindTargetAndGlobalPatch() {
        Map<String, Object> globalPatch = Map.of("invite.role", "CHILD");
        ControllerResult result = ControllerResult.gotoStepWithGlobalPatch("confirm", globalPatch);

        assertEquals(ControllerResult.Kind.GOTO, result.kind());
        assertEquals("confirm", result.target());
        assertEquals(globalPatch, result.globalPatch());
        assertEquals(Map.of(), result.localPatch());
    }

    @Test
    void gotoStepWithLocalPatchSetsKindTargetAndLocalPatch() {
        Map<String, Object> localPatch = Map.of("invite.link", "https://example.com");
        ControllerResult result = ControllerResult.gotoStepWithLocalPatch("created", localPatch);

        assertEquals(ControllerResult.Kind.GOTO, result.kind());
        assertEquals("created", result.target());
        assertEquals(Map.of(), result.globalPatch());
        assertEquals(localPatch, result.localPatch());
    }

    @Test
    void stayWithLocalPatchSetsLocalPatch() {
        Map<String, Object> localPatch = Map.of("onboarding.errorBanner", "");
        ControllerResult result = ControllerResult.stayWithLocalPatch(localPatch);

        assertEquals(ControllerResult.Kind.STAY, result.kind());
        assertEquals(localPatch, result.localPatch());
    }

    @Test
    void exitSetsExitKind() {
        ControllerResult result = ControllerResult.exit();

        assertEquals(ControllerResult.Kind.EXIT, result.kind());
        assertEquals(Map.of(), result.completeData());
    }

    @Test
    void completeWithGlobalPatchSetsGlobalPatch() {
        Map<String, Object> globalPatch = Map.of("onboarding.followUp", "invite-member");
        ControllerResult result = ControllerResult.completeWithGlobalPatch(globalPatch);

        assertEquals(ControllerResult.Kind.COMPLETE, result.kind());
        assertEquals(globalPatch, result.globalPatch());
    }

    @Test
    void withGlobalPatchMergesOntoBase() {
        ControllerResult result = ControllerResult.withGlobalPatch(
                ControllerResult.stayWithLocalPatch(Map.of("local", "1")),
                Map.of("global", "2"));

        assertEquals(Map.of("global", "2"), result.globalPatch());
        assertEquals(Map.of("local", "1"), result.localPatch());
    }

    @Test
    void withLocalPatchMergesOntoBase() {
        ControllerResult result = ControllerResult.withLocalPatch(
                ControllerResult.withGlobalPatch(ControllerResult.stay(), Map.of("global", "1")),
                Map.of("local", "2"));

        assertEquals(Map.of("global", "1"), result.globalPatch());
        assertEquals(Map.of("local", "2"), result.localPatch());
    }

    @Test
    void fluentWithLocalAndGlobalChainOntoGoto() {
        ControllerResult result = ControllerResult.gotoStep("created")
                .withLocal("invite.link", "https://example.com")
                .withGlobal("invite.role", "CHILD");

        assertEquals(ControllerResult.Kind.GOTO, result.kind());
        assertEquals("created", result.target());
        assertEquals(Map.of("invite.link", "https://example.com"), result.localPatch());
        assertEquals(Map.of("invite.role", "CHILD"), result.globalPatch());
    }

    @Test
    void fluentWithLocalMergesRepeatedCalls() {
        ControllerResult result = ControllerResult.stay()
                .withLocal("a", "1")
                .withLocal(Map.of("b", "2"));

        assertEquals(Map.of("a", "1", "b", "2"), result.localPatch());
    }

    @Test
    void fluentPatchesAreIgnoredOnFail() {
        ControllerResult result = ControllerResult.fail("nope")
                .withLocal("local", "1")
                .withGlobal("global", "2");

        assertEquals(ControllerResult.Kind.FAIL, result.kind());
        assertEquals(Map.of(), result.localPatch());
        assertEquals(Map.of(), result.globalPatch());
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
        assertSame(fail, fail.withGlobal("k", null));
        assertSame(fail, fail.withLocal("k", null));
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
                () -> ControllerResult.stay().withLocal("k", null));
        assertThrows(IllegalArgumentException.class, () -> ControllerResult.stay().withGlobal(nullValue));
    }
}
