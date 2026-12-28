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

package online.digitilius.loom.max.poll;

import online.digitilius.loom.engine.model.PollKind;
import online.digitilius.loom.engine.model.PollRender;
import online.digitilius.loom.max.api.MaxApiClient;
import online.digitilius.loom.max.api.MaxJson;
import online.digitilius.loom.max.delivery.DialogOutbox;
import online.digitilius.loom.max.delivery.RateLimiter;
import online.digitilius.loom.max.delivery.RetryPolicy;
import online.digitilius.loom.max.test.StubMaxApiServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class PollMessagesTest {

    private StubMaxApiServer server;
    private MaxApiClient client;
    private DialogOutbox outbox;

    @BeforeEach
    void setUp() throws Exception {
        server = StubMaxApiServer.start();
        client = MaxApiClient.builder().baseUrl(server.baseUrl()).token("tok").build();
        outbox = new DialogOutbox(new RateLimiter(System::nanoTime), new RetryPolicy());
    }

    @AfterEach
    void tearDown() {
        server.close();
    }

    @Test
    void sendPollNoOpsForNullPoll() throws Exception {
        PollMessages polls = new PollMessages(client, outbox, MaxJson.createMapper());
        polls.sendPoll("max:0", 0L, null);
    }

    @Test
    void escapesHtmlInPollText() throws Exception {
        AtomicReference<String> firstPost = new AtomicReference<>();
        server.setHandler((exchange, body) -> {
            if ("POST".equals(exchange.getRequestMethod())) {
                firstPost.compareAndSet(null, new String(body));
                StubMaxApiServer.respondUnchecked(exchange, 200, "{\"message\":{\"body\":{\"mid\":\"p1\"}}}");
            } else {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{\"success\":true}");
            }
        });
        PollMessages polls = new PollMessages(client, outbox, MaxJson.createMapper());
        PollRender poll = new PollRender(
                PollKind.QUIZ,
                "Q <b>?",
                List.of("A & B", "C"),
                false,
                false,
                0,
                "because <x>");
        polls.sendPoll("max:2", 2L, poll);
        assertThat(firstPost.get()).contains("Q &lt;b&gt;?").contains("A &amp; B");
    }

    @Test
    void handlesPollVoteCallback() throws Exception {
        AtomicReference<String> firstPost = new AtomicReference<>();
        server.setHandler((exchange, body) -> {
            if ("POST".equals(exchange.getRequestMethod())) {
                firstPost.compareAndSet(null, new String(body));
                StubMaxApiServer.respondUnchecked(exchange, 200, "{\"message\":{\"body\":{\"mid\":\"p1\"}}}");
            } else {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{\"success\":true}");
            }
        });
        List<Integer> votes = new ArrayList<>();
        PollMessages polls = new PollMessages(
                client,
                outbox,
                MaxJson.createMapper(),
                (instanceId, poll, indexes) -> votes.addAll(indexes));
        PollRender poll = new PollRender(PollKind.REGULAR, "Q?", List.of("A", "B"), true, false, null, null);
        polls.sendPoll("max:1", 1L, poll);
        assertThat(firstPost.get()).contains("inline_keyboard");
        assertThat(polls.tryHandleCallback("max:1", 1L, "poll:dead:0")).isTrue();
        // Wrong poll id ignored
        assertThat(votes).isEmpty();
    }

    @Test
    void multiAnswerPollSupportsToggleAndDone() throws Exception {
        final String[] pollIdHolder = new String[1];
        server.setHandler((exchange, body) -> {
            String payload = new String(body);
            if (payload.contains("poll:") && pollIdHolder[0] == null) {
                int start = payload.indexOf("poll:") + 5;
                int end = payload.indexOf(':', start);
                pollIdHolder[0] = payload.substring(start, end);
            }
            if ("POST".equals(exchange.getRequestMethod())) {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{\"message\":{\"body\":{\"mid\":\"p1\"}}}");
            } else {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{\"success\":true}");
            }
        });
        List<Integer> votes = new ArrayList<>();
        PollMessages polls = new PollMessages(
                client,
                outbox,
                MaxJson.createMapper(),
                (instanceId, poll, indexes) -> votes.addAll(indexes));
        PollRender poll = new PollRender(PollKind.REGULAR, "Pick", List.of("1", "2"), true, true, null, null);
        polls.sendPoll("max:3", 3L, poll);
        String id = pollIdHolder[0];
        polls.tryHandleCallback("max:3", 3L, "poll:" + id + ":0");
        polls.tryHandleCallback("max:3", 3L, "poll:" + id + ":0");
        polls.tryHandleCallback("max:3", 3L, "poll:" + id + ":0");
        polls.tryHandleCallback("max:3", 3L, "poll:" + id + ":done");
        assertThat(votes).containsExactly(0);
    }

    @Test
    void multiAnswerDoneButtonInRussian() throws Exception {
        final String[] pollIdHolder = new String[1];
        server.setHandler((exchange, body) -> {
            String payload = new String(body);
            if (payload.contains("poll:") && pollIdHolder[0] == null) {
                int start = payload.indexOf("poll:") + 5;
                int end = payload.indexOf(':', start);
                pollIdHolder[0] = payload.substring(start, end);
            }
            StubMaxApiServer.respondUnchecked(exchange, 200,
                    "{\"message\":{\"body\":{\"mid\":\"p1\"}}}");
        });
        List<Integer> votes = new ArrayList<>();
        PollMessages polls = new PollMessages(
                client, outbox, MaxJson.createMapper(),
                (instanceId, poll, indexes) -> votes.addAll(indexes));
        polls.sendPoll("max:6", 6L, new PollRender(PollKind.REGULAR, "Q", List.of("A"), true, true, null, null));
        polls.tryHandleCallback("max:6", 6L, "poll:" + pollIdHolder[0] + ":Готово");
        assertThat(votes).isEmpty();
    }

    @Test
    void rejectsOutOfRangeOptionIndex() throws Exception {
        final String[] pollIdHolder = new String[1];
        server.setHandler((exchange, body) -> {
            String payload = new String(body);
            if (payload.contains("poll:")) {
                int start = payload.indexOf("poll:") + 5;
                pollIdHolder[0] = payload.substring(start, start + 12);
            }
            StubMaxApiServer.respondUnchecked(exchange, 200,
                    "{\"message\":{\"body\":{\"mid\":\"p1\"}}}");
        });
        PollMessages polls = new PollMessages(client, outbox, MaxJson.createMapper());
        polls.sendPoll("max:5", 5L, new PollRender(PollKind.REGULAR, "Q", List.of("only"), true, false, null, null));
        polls.tryHandleCallback("max:5", 5L, "poll:" + pollIdHolder[0] + ":9");
    }

    @Test
    void ignoresMalformedPollPayloads() throws Exception {
        PollMessages polls = new PollMessages(client, outbox, MaxJson.createMapper());
        assertThat(polls.tryHandleCallback("max:1", 1L, "poll:onlytwo")).isTrue();
        assertThat(polls.tryHandleCallback("max:1", 1L, "poll:id:notanint")).isTrue();
    }

    @Test
    void singleAnswerPollFinalizesImmediately() throws Exception {
        final String[] pollIdHolder = new String[1];
        List<Integer> votes = new ArrayList<>();
        server.setHandler((exchange, body) -> {
            String payload = new String(body);
            if (payload.contains("poll:")) {
                int start = payload.indexOf("poll:") + 5;
                int end = payload.indexOf(':', start);
                pollIdHolder[0] = payload.substring(start, end);
            }
            StubMaxApiServer.respondUnchecked(exchange, 200,
                    "{\"message\":{\"body\":{\"mid\":\"p1\"}}}");
        });
        PollMessages polls = new PollMessages(
                client, outbox, MaxJson.createMapper(),
                (instanceId, poll, indexes) -> votes.addAll(indexes));
        PollRender poll = new PollRender(PollKind.REGULAR, "Pick", List.of("A", "B"), true, false, null, null);
        polls.sendPoll("max:7", 7L, poll);
        polls.tryHandleCallback("max:7", 7L, "poll:" + pollIdHolder[0] + ":0");
        assertThat(votes).containsExactly(0);
    }

    @Test
    void quizMarksCorrectAnswer() throws Exception {
        final String[] pollIdHolder = new String[1];
        AtomicReference<String> editBody = new AtomicReference<>();
        server.setHandler((exchange, body) -> {
            String payload = new String(body);
            if (payload.contains("poll:") && pollIdHolder[0] == null) {
                int start = payload.indexOf("poll:") + 5;
                int end = payload.indexOf(':', start);
                pollIdHolder[0] = payload.substring(start, end);
            }
            if ("PUT".equals(exchange.getRequestMethod())) {
                editBody.set(payload);
            }
            StubMaxApiServer.respondUnchecked(exchange, 200,
                    "{\"message\":{\"body\":{\"mid\":\"p1\"}}}");
        });
        PollMessages polls = new PollMessages(client, outbox, MaxJson.createMapper());
        PollRender poll = new PollRender(PollKind.QUIZ, "Q", List.of("A", "B"), true, false, 0, "ok");
        polls.sendPoll("max:8", 8L, poll);
        polls.tryHandleCallback("max:8", 8L, "poll:" + pollIdHolder[0] + ":0");
        assertThat(editBody.get()).contains("✅");
    }

    @Test
    void quizMarksWrongAnswersOnFinalize() throws Exception {
        final String[] pollIdHolder = new String[1];
        AtomicReference<String> editBody = new AtomicReference<>();
        server.setHandler((exchange, body) -> {
            String payload = new String(body);
            if (payload.contains("poll:") && pollIdHolder[0] == null) {
                int start = payload.indexOf("poll:") + 5;
                int end = payload.indexOf(':', start);
                pollIdHolder[0] = payload.substring(start, end);
            }
            if ("PUT".equals(exchange.getRequestMethod())) {
                editBody.set(payload);
            }
            if ("POST".equals(exchange.getRequestMethod())) {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{\"message\":{\"body\":{\"mid\":\"p1\"}}}");
            } else {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{\"success\":true}");
            }
        });
        PollMessages polls = new PollMessages(client, outbox, MaxJson.createMapper());
        PollRender poll = new PollRender(PollKind.QUIZ, "Q?", List.of("A", "B"), true, false, 0, "nope");
        polls.sendPoll("max:4", 4L, poll);
        polls.tryHandleCallback("max:4", 4L, "poll:" + pollIdHolder[0] + ":1");
        assertThat(editBody.get()).contains("❌");
    }

    @Test
    void quizVoteFinalizesAndNotifiesHandler() throws Exception {
        final String[] pollIdHolder = new String[1];
        server.setHandler((exchange, body) -> {
            String payload = new String(body);
            if (payload.contains("poll:")) {
                int start = payload.indexOf("poll:") + 5;
                int end = payload.indexOf(':', start);
                pollIdHolder[0] = payload.substring(start, end);
            }
            if ("POST".equals(exchange.getRequestMethod())) {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{\"message\":{\"body\":{\"mid\":\"p1\"}}}");
            } else {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{\"success\":true}");
            }
        });
        java.util.List<Integer> votes = new java.util.ArrayList<>();
        PollMessages polls = new PollMessages(
                client,
                outbox,
                MaxJson.createMapper(),
                (instanceId, poll, indexes) -> votes.addAll(indexes));
        PollRender poll = new PollRender(PollKind.QUIZ, "Q?", List.of("A", "B"), true, false, 0, "ok");
        polls.sendPoll("max:2", 2L, poll);
        assertThat(pollIdHolder[0]).isNotBlank();
        polls.tryHandleCallback("max:2", 2L, "poll:" + pollIdHolder[0] + ":1");
        assertThat(votes).containsExactly(1);
    }
}
