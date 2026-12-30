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

package online.digitilius.loom.engine.parse;

import online.digitilius.loom.engine.model.Sticker;
import online.digitilius.loom.engine.model.StickerSource;
import online.digitilius.loom.engine.model.Toast;
import online.digitilius.loom.engine.model.action.CallScenarioAction;
import online.digitilius.loom.engine.model.action.CancelAction;
import online.digitilius.loom.engine.model.action.ExitAction;
import online.digitilius.loom.engine.model.action.GotoAction;
import online.digitilius.loom.engine.model.action.InvokeAction;
import online.digitilius.loom.engine.model.action.ScenarioAction;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers {@link ScenarioActionParser} directly, on the raw YAML node a button {@code action:} block
 * produces, so that the accepted forms and the wording of every rejection are pinned independently
 * of the surrounding scenario document.
 */
class ScenarioActionParserTest {

    @Test
    void parsesGoto() {
        assertEquals(new GotoAction("done"), parse("""
                type: goto
                step: done
                """));
    }

    @Test
    void rejectsGotoWithoutStep() {
        assertMessage("action.step must be a non-blank string", """
                type: goto
                """);
    }

    @Test
    void rejectsGotoWithUnknownField() {
        assertMessage("action has unknown field: scenario", """
                type: goto
                step: done
                scenario: other
                """);
    }

    @Test
    void parsesScenarioCall() {
        assertEquals(new CallScenarioAction("wizard", false, false), parse("""
                type: scenario
                id: wizard
                """));
    }

    @Test
    void parsesScenarioCallWithInheritedHeader() {
        assertEquals(new CallScenarioAction("wizard", true, false), parse("""
                type: scenario
                id: wizard
                header:
                  inherit: true
                """));
    }

    @Test
    void rejectsScenarioCallCount() {
        assertMessage("action has unknown field: count", """
                type: scenario
                id: wizard
                count: true
                """);
    }

    @Test
    void parsesScenarioCallWithInKeys() {
        assertEquals(new CallScenarioAction("wizard", false, false, List.of("task.id", "task.title")), parse("""
                type: scenario
                id: wizard
                in:
                  - task.id
                  - task.title
                """));
    }

    @Test
    void rejectsScenarioCallWithMapIn() {
        assertMessage("action.in must be a list of keys, not a mapping", """
                type: scenario
                id: wizard
                in:
                  task.id: parent.id
                """);
    }

    @Test
    void parsesScenarioCallWithHeaderInheritDisabled() {
        assertEquals(new CallScenarioAction("wizard", false, false), parse("""
                type: scenario
                id: wizard
                header:
                  inherit: false
                """));
    }

    @Test
    void rejectsScenarioCallWithUnknownHeaderField() {
        assertMessage("action.header has unknown field: reset", """
                type: scenario
                id: wizard
                header:
                  reset: true
                """);
    }

    @Test
    void rejectsScenarioCallWithNonBooleanHeaderInherit() {
        assertMessage("action.header.inherit must be a boolean", """
                type: scenario
                id: wizard
                header:
                  inherit: "yes please"
                """);
    }

    @Test
    void rejectsScenarioCallWithoutId() {
        assertMessage("action.id must be a non-blank string", """
                type: scenario
                """);
    }

    @Test
    void parsesInvokeWithArgument() {
        InvokeAction action = (InvokeAction) parse("""
                type: invoke
                name: save-task
                argument: draft
                """);

        assertEquals("save-task", action.name());
        assertEquals("draft", action.argument());
        assertFalse(action.count());
        assertNull(action.toast());
        assertNull(action.sticker());
    }

    @Test
    void parsesInvokeWithoutOptionalFields() {
        assertEquals(new InvokeAction("save-task"), parse("""
                type: invoke
                name: save-task
                """));
    }

    @Test
    void rejectsInvokeWithoutName() {
        assertMessage("action.name must be a non-blank string", """
                type: invoke
                """);
    }

    @Test
    void rejectsInvokeWithNonStringArgument() {
        assertMessage("action.argument must be a string", """
                type: invoke
                name: save
                argument: 7
                """);
    }

    @Test
    void rejectsInvokeCount() {
        assertMessage("action has unknown field: count", """
                type: invoke
                name: save
                count: true
                """);
    }

    @Test
    void parsesCancelAndExit() {
        assertEquals(new CancelAction(), parse("type: cancel\n"));
        assertEquals(new ExitAction(), parse("type: exit\n"));
    }

    @Test
    void rejectsExtraFieldsOnCancel() {
        assertMessage("action has unknown field: step", """
                type: cancel
                step: done
                """);
    }

    @Test
    void rejectsUnknownActionType() {
        assertMessage("action has unknown action type: complete", "type: complete\n");
        assertMessage("action has unknown action type: back", "type: back\n");
    }

    @Test
    void rejectsMissingType() {
        assertMessage("action.type is required", "step: done\n");
    }

    @Test
    void rejectsNonStringType() {
        assertMessage("action.type must be a non-blank string", "type: 7\n");
    }

    @Test
    void rejectsNonMappingAction() {
        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class, () -> ScenarioActionParser.parse(ParseContext.failFast("test"), "cancel", "action"));
        assertEquals("action must be a mapping", ex.getMessage());
    }

    @Test
    void parsesShortFormToastAsMessageKey() {
        Toast toast = invokeToast("""
                type: invoke
                name: save
                toast: task.saved
                """);

        assertEquals(Toast.Type.INFO, toast.type());
        assertEquals("task.saved", toast.message().textKey());
        assertNull(toast.channel());
        assertEquals(Toast.DEFAULT_TTL, toast.ttl());
        assertFalse(toast.persist());
    }

    @Test
    void parsesFullToastMapping() {
        Toast toast = invokeToast("""
                type: invoke
                name: save
                toast:
                  type: success
                  message:
                    text: "Saved"
                  channel: bubble
                  ttl: 500ms
                """);

        assertEquals(Toast.Type.SUCCESS, toast.type());
        assertEquals("Saved", toast.message().text());
        assertNull(toast.message().textKey());
        assertEquals(Toast.Channel.BUBBLE, toast.channel());
        assertEquals(Duration.ofMillis(500), toast.ttl());
    }

    @Test
    void parsesPersistentToastWithoutTtl() {
        Toast toast = invokeToast("""
                type: invoke
                name: save
                toast:
                  messageKey: task.saved
                  persist: true
                """);

        assertTrue(toast.persist());
        assertNull(toast.ttl());
    }

    @Test
    void rejectsToastWithBothMessageForms() {
        assertMessage("action.toast must not contain both message and messageKey", """
                type: invoke
                name: save
                toast:
                  message: a
                  messageKey: b
                """);
    }

    @Test
    void rejectsToastWithoutMessage() {
        assertMessage("action.toast requires message or messageKey", """
                type: invoke
                name: save
                toast:
                  type: info
                """);
    }

    @Test
    void rejectsToastMessageMappingWithBothTextForms() {
        assertMessage("action.toast.message requires exactly one of text or textKey", """
                type: invoke
                name: save
                toast:
                  message:
                    text: "Saved"
                    textKey: task.saved
                """);
    }

    @Test
    void rejectsUnknownToastType() {
        assertMessage("action.toast.type must be one of info, success, warning, error", """
                type: invoke
                name: save
                toast:
                  type: critical
                  messageKey: task.saved
                """);
    }

    @Test
    void rejectsUnknownToastChannel() {
        assertMessage("action.toast.channel must be inline, bubble, or callback", """
                type: invoke
                name: save
                toast:
                  messageKey: task.saved
                  channel: banner
                """);
    }

    @Test
    void rejectsNonBooleanToastPersist() {
        assertMessage("action.toast.persist must be a boolean", """
                type: invoke
                name: save
                toast:
                  messageKey: task.saved
                  persist: "true"
                """);
    }

    @Test
    void parsesShortFormStickerAsPool() {
        Sticker sticker = invokeSticker("""
                type: invoke
                name: save
                sticker: task.done
                """);

        assertEquals("task.done", sticker.poolKey());
        assertNull(sticker.source());
        assertEquals(Sticker.DEFAULT_TTL, sticker.ttl());
    }

    @Test
    void parsesEmojiStickerSourceWithTtl() {
        Sticker sticker = invokeSticker("""
                type: invoke
                name: save
                sticker:
                  source:
                    type: emoji
                    value: "OK"
                  ttl: 2m
                """);

        assertNull(sticker.poolKey());
        assertEquals(new StickerSource.Emoji("OK"), sticker.source());
        assertEquals(Duration.ofMinutes(2), sticker.ttl());
    }

    @Test
    void parsesFileStickerSource() {
        Sticker sticker = invokeSticker("""
                type: invoke
                name: save
                sticker:
                  source:
                    type: FILE
                    path: stickers/done.webp
                """);

        assertEquals(new StickerSource.File("stickers/done.webp"), sticker.source());
    }

    @Test
    void rejectsStickerWithNeitherPoolNorSource() {
        assertMessage("action.sticker requires exactly one of pool or source", """
                type: invoke
                name: save
                sticker:
                  ttl: 3s
                """);
    }

    @Test
    void rejectsEmojiStickerSourceWithoutValue() {
        assertMessage("action.sticker.source.value is required for emoji", """
                type: invoke
                name: save
                sticker:
                  source:
                    type: emoji
                """);
    }

    @Test
    void rejectsFileStickerSourceWithoutPath() {
        assertMessage("action.sticker.source.path is required for file", """
                type: invoke
                name: save
                sticker:
                  source:
                    type: file
                """);
    }

    @Test
    void rejectsUnknownStickerSourceType() {
        assertMessage("action.sticker.source.type must be emoji or file", """
                type: invoke
                name: save
                sticker:
                  source:
                    type: animation
                    value: x
                """);
    }

    @Test
    void parsesEveryDurationUnit() {
        assertEquals(Duration.ofMillis(250), ScenarioActionParser.parseDuration(ParseContext.failFast("test"), "250ms", "ttl"));
        assertEquals(Duration.ofSeconds(3), ScenarioActionParser.parseDuration(ParseContext.failFast("test"), "3s", "ttl"));
        assertEquals(Duration.ofMinutes(2), ScenarioActionParser.parseDuration(ParseContext.failFast("test"), "2m", "ttl"));
        assertEquals(Duration.ofHours(1), ScenarioActionParser.parseDuration(ParseContext.failFast("test"), "1H", "ttl"));
        assertEquals(Duration.ofMillis(1500), ScenarioActionParser.parseDuration(ParseContext.failFast("test"), 1500, "ttl"));
        assertEquals(Duration.ZERO, ScenarioActionParser.parseDuration(ParseContext.failFast("test"), 0, "ttl"));
    }

    @Test
    void rejectsNegativeNumericDuration() {
        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class, () -> ScenarioActionParser.parseDuration(ParseContext.failFast("test"), -1, "ttl"));
        assertEquals("ttl must be a non-negative duration", ex.getMessage());
    }

    @Test
    void rejectsMalformedDurationString() {
        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class, () -> ScenarioActionParser.parseDuration(ParseContext.failFast("test"), "3 seconds", "ttl"));
        assertEquals("ttl must be a duration string like 3s, 500ms, 2m, or 1h", ex.getMessage());
    }

    @Test
    void rejectsDurationWithSurroundingWhitespace() {
        ScenarioParseException leading = assertThrows(
                ScenarioParseException.class, () -> ScenarioActionParser.parseDuration(ParseContext.failFast("test"), " 3s", "ttl"));
        assertEquals("ttl must be a duration string like 3s, 500ms, 2m, or 1h", leading.getMessage());
        ScenarioParseException trailing = assertThrows(
                ScenarioParseException.class, () -> ScenarioActionParser.parseDuration(ParseContext.failFast("test"), "3s ", "ttl"));
        assertEquals("ttl must be a duration string like 3s, 500ms, 2m, or 1h", trailing.getMessage());
    }

    @Test
    void rejectsDurationOfUnsupportedType() {
        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class, () -> ScenarioActionParser.parseDuration(ParseContext.failFast("test"), List.of("3s"), "ttl"));
        assertEquals("ttl must be a duration string like 3s", ex.getMessage());
    }

    @Test
    void rejectsSetActionType() {
        ScenarioParseException ex = assertThrows(
                ScenarioParseException.class,
                () -> parse("""
                        type: set
                        patch:
                          tasks.viewMode: active
                        """));
        assertEquals("action has unknown action type: set", ex.getMessage());
    }

    private static Toast invokeToast(String yaml) {
        return assertInstanceOf(InvokeAction.class, parse(yaml)).toast();
    }

    private static Sticker invokeSticker(String yaml) {
        return assertInstanceOf(InvokeAction.class, parse(yaml)).sticker();
    }

    private static void assertMessage(String expectedMessage, String yaml) {
        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () -> parse(yaml));
        assertEquals(expectedMessage, ex.getMessage());
    }

    private static ScenarioAction parse(String yaml) {
        return ScenarioActionParser.parse(ParseContext.failFast("test"), ScenarioYamlFactory.newYaml().load(yaml), "action");
    }
}
