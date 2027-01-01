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

import online.digitilius.loom.engine.adapter.InputEvents;
import online.digitilius.loom.engine.engine.EngineResult;
import online.digitilius.loom.engine.engine.InputEvent;
import online.digitilius.loom.engine.engine.ScenarioEngine;
import online.digitilius.loom.engine.model.InteractionMode;
import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.ScenarioStack;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Maps {@code mcp:} handles to Loom instances. Unknown and foreign handles are
 * indistinguishable. Calls on one handle are serialized.
 */
public final class LoomSessionRegistry {

    static final String PREFIX = "mcp:";

    private final LoomMcpRuntime runtime;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();
    private final ConcurrentHashMap<String, Session> sessions = new ConcurrentHashMap<>();

    /**
     * Creates a registry over the host runtime.
     *
     * @param runtime host runtime
     */
    public LoomSessionRegistry(LoomMcpRuntime runtime) {
        this(runtime, Clock.systemUTC());
    }

    LoomSessionRegistry(LoomMcpRuntime runtime, Clock clock) {
        this.runtime = Objects.requireNonNull(runtime, "runtime");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    Map<String, Object> listScenarios() {
        List<Map<String, Object>> scenarios = new ArrayList<>();
        for (ScenarioDefinition definition : runtime.registry().definitions()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", definition.id());
            item.put("start", definition.startStepId());
            scenarios.add(item);
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("scenarios", scenarios);
        body.put("root", runtime.registry().getRootScenarioId());
        return body;
    }

    Map<String, Object> start(String scenarioId, String localeTag, Map<String, Object> seedSession) {
        expireIdle();
        if (sessions.size() >= runtime.limits().maxSessions()) {
            throw RuntimeToolException.inputLimit("session limit reached");
        }
        String resolvedId = scenarioId == null || scenarioId.isBlank()
                ? runtime.registry().getRootScenarioId()
                : scenarioId;
        ScenarioDefinition definition = runtime.registry().find(resolvedId)
                .orElseThrow(() -> RuntimeToolException.toolError("Unknown scenario"));
        Map<String, Object> seed = validateSeed(seedSession);
        Locale locale = parseLocale(localeTag);
        String sessionId = newSessionId();
        seedStore(sessionId, definition, seed);
        Session session = new Session(sessionId, locale, clock.instant());
        sessions.put(sessionId, session);
        session.lock.lock();
        try {
            EngineResult result = dispatch(session, InputEvents.render());
            if (result instanceof EngineResult.Done) {
                endInternal(session);
                throw RuntimeToolException.toolError("Scenario completed before the first screen");
            }
            ScreenComposer.ComposedScreen composed = remember(session, (EngineResult.Render) result);
            session.history.add(historyEntry(composed.screen(), Map.of("event", "start")));
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("sessionId", sessionId);
            body.put("screen", composed.screen().toMap());
            return body;
        } catch (RuntimeException ex) {
            endInternal(session);
            throw ex;
        } finally {
            session.lock.unlock();
        }
    }

    Map<String, Object> state(String sessionId) {
        Session session = require(sessionId);
        session.lock.lock();
        try {
            EngineResult result = dispatch(session, InputEvents.render());
            if (result instanceof EngineResult.Done) {
                endInternal(session);
                throw RuntimeToolException.sessionNotFound();
            }
            ScreenComposer.ComposedScreen composed = remember(session, (EngineResult.Render) result);
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("screen", composed.screen().toMap());
            return body;
        } finally {
            session.lock.unlock();
        }
    }

    Map<String, Object> submit(String sessionId, Map<String, Object> arguments) {
        Session session = require(sessionId);
        session.lock.lock();
        try {
            if (session.screen == null) {
                EngineResult refreshed = dispatch(session, InputEvents.render());
                if (refreshed instanceof EngineResult.Done) {
                    endInternal(session);
                    throw RuntimeToolException.sessionNotFound();
                }
                remember(session, (EngineResult.Render) refreshed);
            }
            InputEvent event = validateSubmit(session, arguments);
            EngineResult result = dispatch(session, event);
            session.history.add(historyEntry(session.screen.screen(), submitted(arguments)));
            if (result instanceof EngineResult.Done) {
                endInternal(session);
                Map<String, Object> done = new LinkedHashMap<>();
                done.put("done", true);
                return done;
            }
            ScreenComposer.ComposedScreen composed = remember(session, (EngineResult.Render) result);
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("screen", composed.screen().toMap());
            return body;
        } finally {
            session.lock.unlock();
        }
    }

    Map<String, Object> history(String sessionId, Integer limit) {
        Session session = require(sessionId);
        session.lock.lock();
        try {
            int cap = runtime.limits().maxHistoryLimit();
            int requested = limit == null ? Math.min(20, cap) : limit;
            if (requested < 1) {
                throw RuntimeToolException.toolError("limit must be positive");
            }
            if (requested > cap) {
                requested = cap;
            }
            int from = Math.max(0, session.history.size() - requested);
            List<Map<String, Object>> entries = new ArrayList<>(session.history.subList(from, session.history.size()));
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("entries", entries);
            return body;
        } finally {
            session.lock.unlock();
        }
    }

    Map<String, Object> end(String sessionId) {
        if (sessionId != null) {
            Session session = sessions.get(sessionId);
            if (session != null) {
                session.lock.lock();
                try {
                    endInternal(session);
                } finally {
                    session.lock.unlock();
                }
            }
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ended", true);
        return body;
    }

    int liveSessions() {
        return sessions.size();
    }

    private Session require(String sessionId) {
        expireIdle();
        if (sessionId == null || sessionId.isBlank()) {
            throw RuntimeToolException.sessionNotFound();
        }
        Session session = sessions.get(sessionId);
        if (session == null) {
            throw RuntimeToolException.sessionNotFound();
        }
        if (expired(session)) {
            session.lock.lock();
            try {
                endInternal(session);
            } finally {
                session.lock.unlock();
            }
            throw RuntimeToolException.sessionNotFound();
        }
        session.lastAccess = clock.instant();
        return session;
    }

    private void expireIdle() {
        Instant now = clock.instant();
        for (Session session : sessions.values()) {
            if (session.lastAccess.plus(runtime.limits().idleTimeout()).isBefore(now)) {
                if (session.lock.tryLock()) {
                    try {
                        if (expired(session)) {
                            endInternal(session);
                        }
                    } finally {
                        session.lock.unlock();
                    }
                }
            }
        }
    }

    private boolean expired(Session session) {
        return session.lastAccess.plus(runtime.limits().idleTimeout()).isBefore(clock.instant());
    }

    private EngineResult dispatch(Session session, InputEvent event) {
        try {
            ScenarioEngine engine = runtime.engines().create(session.sessionId, session.locale);
            return engine.dispatch(event);
        } catch (RuntimeToolException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            System.err.println("loom-mcp: dispatch failed");
            ex.printStackTrace(System.err);
            throw ex;
        }
    }

    private ScreenComposer.ComposedScreen remember(Session session, EngineResult.Render render) {
        ScreenComposer.ComposedScreen composed = ScreenComposer.compose(
                session.sessionId,
                render,
                runtime.store(),
                session.locale,
                runtime.messages(),
                runtime.seedAllowlist(),
                runtime.limits().maxOptions());
        session.screen = composed;
        session.lastAccess = clock.instant();
        return composed;
    }

    private InputEvent validateSubmit(Session session, Map<String, Object> arguments) {
        Object actionId = arguments.get("actionId");
        Object choice = arguments.get("choice");
        Object text = arguments.get("text");
        Object page = arguments.get("page");
        int present = countPresent(actionId, choice, text, page);
        if (present != 1) {
            throw RuntimeToolException.actionNotAllowed("Submit exactly one of actionId, choice, text, or page");
        }
        ScreenComposer.ComposedScreen screen = session.screen;
        if (actionId != null) {
            if (!(actionId instanceof String id) || id.isBlank()) {
                throw RuntimeToolException.actionNotAllowed("actionId is not on the current screen");
            }
            ScreenComposer.BoundAction bound = screen.actions().get(id);
            if (bound == null) {
                throw RuntimeToolException.actionNotAllowed("actionId is not on the current screen");
            }
            return InputEvents.from(new online.digitilius.loom.engine.adapter.ScreenControl.Action(bound.action()));
        }
        if (choice != null) {
            String value = choiceValue(choice);
            if (screen.mode() != InteractionMode.CHOICE || !screen.choiceValues().contains(value)) {
                throw RuntimeToolException.actionNotAllowed("choice is not on the current screen");
            }
            String target = choiceTarget(session);
            return InputEvents.from(new online.digitilius.loom.engine.adapter.ScreenControl.Choice(target, value));
        }
        if (text != null) {
            if (!(text instanceof String value)) {
                throw RuntimeToolException.actionNotAllowed("text must be a string");
            }
            if (value.length() > runtime.limits().maxTextLength()) {
                throw RuntimeToolException.inputLimit("text exceeds the length limit");
            }
            if (screen.mode() != InteractionMode.INPUT) {
                throw RuntimeToolException.actionNotAllowed("text is allowed only when mode is INPUT");
            }
            return InputEvents.text(value, null);
        }
        if (!(page instanceof String pageName) || pageName.isBlank()) {
            throw RuntimeToolException.actionNotAllowed("page is not on the current screen");
        }
        String normalized = pageName.startsWith(ScreenComposer.PAGE_PREFIX)
                ? pageName.substring(ScreenComposer.PAGE_PREFIX.length())
                : pageName;
        if (!screen.pages().contains(normalized)) {
            throw RuntimeToolException.actionNotAllowed("page is not on the current screen");
        }
        String target = choiceTarget(session);
        return InputEvents.from(new online.digitilius.loom.engine.adapter.ScreenControl.Choice(
                target, ScreenComposer.PAGE_PREFIX + normalized));
    }

    private String choiceTarget(Session session) {
        ScenarioStack stack = runtime.store().find(session.sessionId).orElse(null);
        if (stack == null || stack.isEmpty()) {
            throw RuntimeToolException.sessionNotFound();
        }
        ScenarioInstance top = stack.top();
        ScenarioDefinition definition = runtime.registry().require(top.scenarioId());
        var step = definition.steps().get(top.stepId());
        if (step == null || step.input() == null || step.input().target() == null) {
            throw RuntimeToolException.actionNotAllowed("choice is not on the current screen");
        }
        return step.input().target();
    }

    private static String choiceValue(Object choice) {
        if (choice instanceof Map<?, ?> map && map.get("value") instanceof String value && !value.isBlank()) {
            return value;
        }
        throw RuntimeToolException.actionNotAllowed("choice.value is required");
    }

    private static int countPresent(Object... values) {
        int count = 0;
        for (Object value : values) {
            if (value != null) {
                count++;
            }
        }
        return count;
    }

    private Map<String, Object> validateSeed(Map<String, Object> seedSession) {
        if (seedSession == null || seedSession.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> accepted = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : seedSession.entrySet()) {
            String key = entry.getKey();
            if (key == null || key.startsWith("__ui.")) {
                throw RuntimeToolException.seedDenied("seed key is not allowed");
            }
            if (!runtime.seedAllowlist().contains(key)) {
                throw RuntimeToolException.seedDenied("seed key is not allowed");
            }
            accepted.put(key, entry.getValue());
        }
        return accepted;
    }

    private void seedStore(String sessionId, ScenarioDefinition definition, Map<String, Object> seed) {
        ScenarioStack stack = new ScenarioStack();
        stack.push(new ScenarioInstance(
                definition.id(),
                definition.startStepId(),
                new LinkedHashMap<>(),
                null));
        for (Map.Entry<String, Object> entry : seed.entrySet()) {
            stack.putSession(entry.getKey(), entry.getValue());
        }
        runtime.store().save(sessionId, stack);
    }

    private void endInternal(Session session) {
        sessions.remove(session.sessionId, session);
        try {
            runtime.store().delete(session.sessionId);
        } finally {
            runtime.engines().release(session.sessionId);
        }
        session.screen = null;
    }

    private String newSessionId() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return PREFIX + HexFormat.of().formatHex(bytes);
    }

    private static Locale parseLocale(String localeTag) {
        if (localeTag == null || localeTag.isBlank()) {
            return null;
        }
        return Locale.forLanguageTag(localeTag);
    }

    private static Map<String, Object> submitted(Map<String, Object> arguments) {
        Map<String, Object> submitted = new LinkedHashMap<>();
        if (arguments.get("actionId") != null) {
            submitted.put("actionId", arguments.get("actionId"));
        } else if (arguments.get("choice") != null) {
            submitted.put("choice", arguments.get("choice"));
        } else if (arguments.get("text") != null) {
            submitted.put("text", arguments.get("text"));
        } else if (arguments.get("page") != null) {
            submitted.put("page", arguments.get("page"));
        }
        return submitted;
    }

    private static Map<String, Object> historyEntry(AgentScreen screen, Map<String, Object> submitted) {
        Map<String, Object> entry = new LinkedHashMap<>();
        if (screen != null) {
            entry.put("scenarioId", screen.scenarioId());
            entry.put("stepId", screen.stepId());
            entry.put("mode", screen.mode());
            entry.put("text", screen.text());
        }
        entry.put("submitted", submitted);
        return entry;
    }

    private static final class Session {
        private final String sessionId;
        private final Locale locale;
        private final ReentrantLock lock = new ReentrantLock();
        private final List<Map<String, Object>> history = new ArrayList<>();
        private volatile Instant lastAccess;
        private ScreenComposer.ComposedScreen screen;

        private Session(String sessionId, Locale locale, Instant lastAccess) {
            this.sessionId = sessionId;
            this.locale = locale;
            this.lastAccess = lastAccess;
        }
    }
}
