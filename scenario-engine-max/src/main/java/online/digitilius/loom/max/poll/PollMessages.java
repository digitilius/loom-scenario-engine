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

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import online.digitilius.loom.engine.model.PollKind;
import online.digitilius.loom.engine.model.PollRender;
import online.digitilius.loom.max.api.MaxApiClient;
import online.digitilius.loom.max.api.model.Attachment;
import online.digitilius.loom.max.api.model.EditMessageRequest;
import online.digitilius.loom.max.api.model.NewMessageBody;
import online.digitilius.loom.max.api.model.SendMessageRequest;
import online.digitilius.loom.max.delivery.DialogOutbox;
import online.digitilius.loom.max.render.MaxHtmlFormatter;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Renders {@link PollRender} screens as separate messages with {@code poll:} callback buttons.
 */
public final class PollMessages {


    private final MaxApiClient client;
    private final DialogOutbox outbox;
    private final ObjectMapper mapper;
    private final PollVoteHandler voteHandler;
    private final SecureRandom random = new SecureRandom();
    private final ConcurrentHashMap<String, PollState> byInstance = new ConcurrentHashMap<>();

    public PollMessages(MaxApiClient client, DialogOutbox outbox, ObjectMapper mapper) {
        this(client, outbox, mapper, PollVoteHandler.NOOP);
    }

    public PollMessages(
            MaxApiClient client,
            DialogOutbox outbox,
            ObjectMapper mapper,
            PollVoteHandler voteHandler
    ) {
        this.client = Objects.requireNonNull(client, "client");
        this.outbox = Objects.requireNonNull(outbox, "outbox");
        this.mapper = Objects.requireNonNull(mapper, "mapper");
        this.voteHandler = voteHandler == null ? PollVoteHandler.NOOP : voteHandler;
    }

    /**
     * Sends a poll message for the given screen poll (after the main screen).
     */
    public void sendPoll(String instanceId, long chatId, PollRender poll) throws Exception {
        if (poll == null) {
            return;
        }
        String pollId = randomId();
        PollState state = new PollState(pollId, poll, new LinkedHashSet<>(), null);
        byInstance.put(instanceId, state);
        outbox.enqueue(chatId, () -> {
            var message = client.sendMessage(new SendMessageRequest(chatId, null, buildBody(state, false)));
            if (message.body() != null) {
                state.messageId = message.body().mid();
            }
            return null;
        }).get();
    }

    /**
     * @return {@code true} when the payload was handled as a poll vote
     */
    public boolean tryHandleCallback(String instanceId, long chatId, String payload) throws Exception {
        if (payload == null || !payload.startsWith("poll:")) {
            return false;
        }
        PollState state = byInstance.get(instanceId);
        if (state == null) {
            return true;
        }
        String[] parts = payload.split(":", 3);
        if (parts.length < 3) {
            return true;
        }
        if (!parts[1].equals(state.pollId)) {
            return true;
        }
        int index;
        if ("done".equals(parts[2]) || "Готово".equals(parts[2])) {
            finalizePoll(instanceId, chatId, state);
            return true;
        }
        try {
            index = Integer.parseInt(parts[2]);
        } catch (NumberFormatException ex) {
            return true;
        }
        if (index < 0 || index >= state.poll.options().size()) {
            return true;
        }
        if (Boolean.TRUE.equals(state.poll.allowsMultipleAnswers())) {
            if (state.selected.contains(index)) {
                state.selected.remove(index);
            } else {
                state.selected.add(index);
            }
            refresh(chatId, state, false);
        } else {
            state.selected.clear();
            state.selected.add(index);
            finalizePoll(instanceId, chatId, state);
        }
        return true;
    }

    public void clearInstance(String instanceId) {
        byInstance.remove(instanceId);
    }

    private void finalizePoll(String instanceId, long chatId, PollState state) throws Exception {
        boolean quiz = state.poll.kind() == PollKind.QUIZ;
        voteHandler.onVote(instanceId, state.poll, List.copyOf(state.selected));
        refresh(chatId, state, true);
        if (quiz) {
            byInstance.remove(instanceId);
        }
    }

    private void refresh(long chatId, PollState state, boolean finalState) throws Exception {
        if (state.messageId == null) {
            return;
        }
        outbox.enqueue(chatId, () -> {
            client.editMessage(new EditMessageRequest(state.messageId, buildBody(state, finalState)));
            return null;
        }).get();
    }

    private NewMessageBody buildBody(PollState state, boolean finalState) {
        StringBuilder text = new StringBuilder(MaxHtmlFormatter.escapeHtml(state.poll.question()));
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < state.poll.options().size(); i++) {
            String mark = state.selected.contains(i) ? "✓ " : "  ";
            if (finalState && state.poll.kind() == PollKind.QUIZ) {
                Integer correct = state.poll.correctOptionIndex();
                if (correct != null && correct == i) {
                    mark = "✅ ";
                } else if (state.selected.contains(i)) {
                    mark = "❌ ";
                } else {
                    mark = "  ";
                }
            }
            lines.add(mark + MaxHtmlFormatter.escapeHtml(state.poll.options().get(i)));
        }
        if (!lines.isEmpty()) {
            text.append("\n").append(String.join("\n", lines));
        }
        if (finalState && state.poll.kind() == PollKind.QUIZ
                && state.poll.explanation() != null && !state.poll.explanation().isBlank()) {
            text.append("\n<blockquote>")
                    .append(MaxHtmlFormatter.escapeHtml(state.poll.explanation()))
                    .append("</blockquote>");
        }
        List<Attachment> attachments = finalState ? List.of() : List.of(keyboardAttachment(state));
        return new NewMessageBody(text.toString(), attachments, "html", false, null);
    }

    private Attachment keyboardAttachment(PollState state) {
        ArrayNode buttonRows = mapper.createArrayNode();
        if (Boolean.TRUE.equals(state.poll.allowsMultipleAnswers())) {
            for (int i = 0; i < state.poll.options().size(); i++) {
                ObjectNode button = mapper.createObjectNode();
                button.put("type", "callback");
                button.put("text", state.poll.options().get(i));
                button.put("payload", "poll:" + state.pollId + ":" + i);
                buttonRows.add(mapper.createArrayNode().add(button));
            }
            ObjectNode done = mapper.createObjectNode();
            done.put("type", "callback");
            done.put("text", "Готово");
            done.put("payload", "poll:" + state.pollId + ":done");
            buttonRows.add(mapper.createArrayNode().add(done));
        } else {
            for (int i = 0; i < state.poll.options().size(); i++) {
                ObjectNode button = mapper.createObjectNode();
                button.put("type", "callback");
                button.put("text", state.poll.options().get(i));
                button.put("payload", "poll:" + state.pollId + ":" + i);
                buttonRows.add(mapper.createArrayNode().add(button));
            }
        }
        ObjectNode payload = mapper.createObjectNode();
        payload.set("buttons", buttonRows);
        return new Attachment("inline_keyboard", payload);
    }

    private String randomId() {
        byte[] bytes = new byte[6];
        random.nextBytes(bytes);
        StringBuilder id = new StringBuilder(12);
        for (byte b : bytes) {
            id.append(String.format("%02x", b));
        }
        return id.toString();
    }

    Optional<PollState> stateFor(String instanceId) {
        return Optional.ofNullable(byInstance.get(instanceId));
    }

    private static final class PollState {
        private final String pollId;
        private final PollRender poll;
        private final Set<Integer> selected;
        private String messageId;

        private PollState(String pollId, PollRender poll, Set<Integer> selected, String messageId) {
            this.pollId = pollId;
            this.poll = poll;
            this.selected = selected;
            this.messageId = messageId;
        }
    }
}
