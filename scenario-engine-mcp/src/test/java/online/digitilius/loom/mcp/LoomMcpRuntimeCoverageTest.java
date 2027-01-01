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

package online.digitilius.loom.mcp;

import online.digitilius.loom.engine.adapter.EngineProvider;
import online.digitilius.loom.engine.engine.ScenarioEngine;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LoomMcpRuntimeCoverageTest {

    @Test
    void limitsRejectNonPositiveValuesAndCanBeNarrowed() {
        assertThatThrownBy(() -> new LoomMcpLimits(0, 1, 1, 1, Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new LoomMcpLimits(1, 0, 1, 1, Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new LoomMcpLimits(1, 1, 0, 1, Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new LoomMcpLimits(1, 1, 51, 1, Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new LoomMcpLimits(1, 1, 1, 0, Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new LoomMcpLimits(1, 1, 1, 1, Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new LoomMcpLimits(1, 1, 1, 1, Duration.ofSeconds(-1)))
                .isInstanceOf(IllegalArgumentException.class);
        LoomMcpLimits narrowed = LoomMcpLimits.defaults().narrow(
                new LoomMcpLimits(10, 5, 10, 2, Duration.ofSeconds(5)));
        assertThat(narrowed.maxTextLength()).isEqualTo(10);
        assertThat(narrowed.maxSessions()).isEqualTo(2);
        LoomMcpLimits widerIdle = LoomMcpLimits.defaults().narrow(
                new LoomMcpLimits(10, 5, 10, 2, Duration.ofHours(2)));
        assertThat(widerIdle.idleTimeout()).isEqualTo(LoomMcpLimits.DEFAULT_IDLE_TIMEOUT);
        assertThat(LoomMcpLimits.defaults().narrow(null)).isEqualTo(LoomMcpLimits.defaults());
    }

    @Test
    void builderRequiresHostCollaborators() {
        assertThatThrownBy(() -> LoomMcpRuntime.builder().build())
                .isInstanceOf(NullPointerException.class);
        TestRuntimeHost host = new TestRuntimeHost();
        assertThat(host.runtime.controllers()).containsKey("home");
        EngineProvider<ScenarioEngine> engines = new EngineProvider<>() {
            @Override
            public ScenarioEngine forInstance(String instanceId) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void release(String instanceId) {
            }
        };
        assertThat(LoomMcpEngineFactory.of(engines)).isNotNull();
        LoomMcpRuntime built = LoomMcpRuntime.builder()
                .registry(new online.digitilius.loom.engine.parse.ScenarioRegistry())
                .store(host.store)
                .engines(engines)
                .controllers(null)
                .seedAllowlist(null)
                .build();
        assertThat(built.controllers()).isEmpty();
        AgentScreen screen = new AgentScreen(
                "mcp:1", "home", "menu", false, "COMMAND", "Menu", null, null, null, null, null);
        assertThat(screen.actions()).isEmpty();
        assertThat(screen.toMap()).doesNotContainKey("context");
    }

    @Test
    void registryRejectsUnknownHandlesAndUnsafeSubmitShapes() {
        TestRuntimeHost host = new TestRuntimeHost();
        LoomSessionRegistry sessions = new LoomSessionRegistry(host.runtime);
        assertThatThrownBy(() -> sessions.state("mcp:missing"))
                .isInstanceOf(RuntimeToolException.class)
                .extracting(ex -> ((RuntimeToolException) ex).code())
                .isEqualTo(RuntimeExceptionCodes.SESSION_NOT_FOUND);

        Map<String, Object> started = sessions.start("home", "en", Map.of());
        String sessionId = started.get("sessionId").toString();
        assertThatThrownBy(() -> sessions.submit(sessionId, Map.of("sessionId", sessionId)))
                .isInstanceOf(RuntimeToolException.class)
                .extracting(ex -> ((RuntimeToolException) ex).code())
                .isEqualTo(RuntimeExceptionCodes.ACTION_NOT_ALLOWED);
        assertThatThrownBy(() -> sessions.start("missing", null, Map.of()))
                .isInstanceOf(RuntimeToolException.class);
        assertThat(sessions.end(sessionId).get("ended")).isEqualTo(true);
        assertThat(sessions.end(sessionId).get("ended")).isEqualTo(true);
        assertThat(sessions.history(startedSession(sessions), 100).get("entries")).isNotNull();
    }

    @Test
    void defaultSeedAllowlistIsEmpty() {
        TestRuntimeHost host = new TestRuntimeHost();
        LoomSessionRegistry sessions = new LoomSessionRegistry(host.runtime);
        assertThatThrownBy(() -> sessions.start("home", null, Map.of("tenant", "x")))
                .isInstanceOf(RuntimeToolException.class)
                .extracting(ex -> ((RuntimeToolException) ex).code())
                .isEqualTo(RuntimeExceptionCodes.SEED_DENIED);
        assertThat(host.runtime.seedAllowlist()).isEqualTo(Set.of());
    }

    @Test
    void submitChoicePageTextLimitsAndDoneAreEnforced() {
        TestRuntimeHost host = new TestRuntimeHost(
                new LoomMcpLimits(4, 100, 50, 8, Duration.ofMinutes(5)),
                Set.of());
        LoomSessionRegistry sessions = new LoomSessionRegistry(host.runtime);
        Map<String, Object> started = sessions.start("home", "", Map.of());
        String sessionId = started.get("sessionId").toString();
        @SuppressWarnings("unchecked")
        Map<String, Object> menu = (Map<String, Object>) started.get("screen");
        String pick = actionId(menu, "Pick");
        sessions.submit(sessionId, Map.of("actionId", pick));
        assertThatThrownBy(() -> sessions.submit(sessionId, Map.of("choice", Map.of("value", "zzz"))))
                .isInstanceOf(RuntimeToolException.class);
        assertThatThrownBy(() -> sessions.submit(sessionId, Map.of("choice", "a")))
                .isInstanceOf(RuntimeToolException.class);
        sessions.submit(sessionId, Map.of("choice", Map.of("value", "b")));

        String pagesSession = sessions.start("home", "en", Map.of()).get("sessionId").toString();
        @SuppressWarnings("unchecked")
        Map<String, Object> pagesMenu = (Map<String, Object>) sessions.state(pagesSession).get("screen");
        sessions.submit(pagesSession, Map.of("actionId", actionId(pagesMenu, "Pages")));
        Map<String, Object> paged = sessions.submit(pagesSession, Map.of("page", "next"));
        assertThat(paged.get("screen")).isNotNull();
        assertThatThrownBy(() -> sessions.submit(pagesSession, Map.of("page", "nope")))
                .isInstanceOf(RuntimeToolException.class);

        String askSession = sessions.start("home", null, Map.of()).get("sessionId").toString();
        @SuppressWarnings("unchecked")
        Map<String, Object> askMenu = (Map<String, Object>) sessions.state(askSession).get("screen");
        sessions.submit(askSession, Map.of("actionId", actionId(askMenu, "Ask")));
        assertThatThrownBy(() -> sessions.submit(askSession, Map.of("text", "too-long")))
                .isInstanceOf(RuntimeToolException.class)
                .extracting(ex -> ((RuntimeToolException) ex).code())
                .isEqualTo(RuntimeExceptionCodes.INPUT_LIMIT);
        assertThatThrownBy(() -> sessions.submit(askSession, Map.of("text", 12)))
                .isInstanceOf(RuntimeToolException.class);

        String leaveSession = sessions.start("home", null, Map.of()).get("sessionId").toString();
        @SuppressWarnings("unchecked")
        Map<String, Object> leaveMenu = (Map<String, Object>) sessions.state(leaveSession).get("screen");
        Map<String, Object> done = sessions.submit(leaveSession, Map.of("actionId", actionId(leaveMenu, "Leave")));
        assertThat(done.get("done")).isEqualTo(true);

        String otherSession = sessions.start("home", null, Map.of()).get("sessionId").toString();
        @SuppressWarnings("unchecked")
        Map<String, Object> otherMenu = (Map<String, Object>) sessions.state(otherSession).get("screen");
        assertThat(actionId(otherMenu, "Other")).isNotBlank();
        assertThat(actionId(otherMenu, "Abort")).isNotBlank();
        sessions.submit(otherSession, Map.of("actionId", actionId(otherMenu, "Other")));

        assertThatThrownBy(() -> sessions.history(otherSession, 0))
                .isInstanceOf(RuntimeToolException.class);
        assertThatThrownBy(() -> sessions.state(" "))
                .isInstanceOf(RuntimeToolException.class);
        assertThat(sessions.end(null).get("ended")).isEqualTo(true);
        assertThatThrownBy(() -> sessions.submit(otherSession, Map.of("actionId", " ")))
                .isInstanceOf(RuntimeToolException.class);
    }

    @Test
    void sessionCapAndIdleTimeoutDropHandles() {
        TestRuntimeHost capped = new TestRuntimeHost(
                new LoomMcpLimits(4096, 100, 50, 1, Duration.ofMinutes(5)),
                Set.of());
        LoomSessionRegistry cappedSessions = new LoomSessionRegistry(capped.runtime);
        cappedSessions.start("home", null, Map.of());
        assertThatThrownBy(() -> cappedSessions.start("home", null, Map.of()))
                .isInstanceOf(RuntimeToolException.class)
                .extracting(ex -> ((RuntimeToolException) ex).code())
                .isEqualTo(RuntimeExceptionCodes.INPUT_LIMIT);

        TestRuntimeHost host = new TestRuntimeHost(
                new LoomMcpLimits(4096, 100, 50, 8, Duration.ofSeconds(5)),
                Set.of());
        AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-01-01T00:00:00Z"));
        Clock clock = new Clock() {
            @Override
            public ZoneOffset getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return now.get();
            }
        };
        LoomSessionRegistry sessions = new LoomSessionRegistry(host.runtime, clock);
        String sessionId = sessions.start("home", null, Map.of()).get("sessionId").toString();
        now.set(now.get().plusSeconds(6));
        assertThatThrownBy(() -> sessions.state(sessionId))
                .isInstanceOf(RuntimeToolException.class)
                .extracting(ex -> ((RuntimeToolException) ex).code())
                .isEqualTo(RuntimeExceptionCodes.SESSION_NOT_FOUND);
    }

    @SuppressWarnings("unchecked")
    private static String actionId(Map<String, Object> screen, String label) {
        List<Map<String, Object>> actions = (List<Map<String, Object>>) screen.get("actions");
        return actions.stream()
                .filter(action -> label.equals(action.get("label")))
                .map(action -> action.get("id").toString())
                .findFirst()
                .orElseThrow();
    }

    private static String startedSession(LoomSessionRegistry sessions) {
        return sessions.start(null, null, Map.of()).get("sessionId").toString();
    }
}
