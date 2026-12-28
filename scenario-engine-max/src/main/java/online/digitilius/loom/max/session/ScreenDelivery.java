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

package online.digitilius.loom.max.session;

import online.digitilius.loom.max.api.MaxApiClient;
import online.digitilius.loom.max.api.MaxApiException;
import online.digitilius.loom.max.api.model.EditMessageRequest;
import online.digitilius.loom.max.api.model.Message;
import online.digitilius.loom.max.api.model.NewMessageBody;
import online.digitilius.loom.max.api.model.SendMessageRequest;
import online.digitilius.loom.max.delivery.DialogOutbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.Callable;

/**
 * Applies Max live-message policies (edit on callback, resend on text) through {@link DialogOutbox}.
 */
public final class ScreenDelivery {

    private static final Logger LOG = LoggerFactory.getLogger(ScreenDelivery.class);
    private static final Duration EDIT_MAX_AGE = Duration.ofDays(7);

    private final MaxApiClient client;
    private final DialogOutbox outbox;
    private final LiveMessageRegistry registry;
    private final Duration editMaxAge;

    public ScreenDelivery(MaxApiClient client, DialogOutbox outbox, LiveMessageRegistry registry) {
        this(client, outbox, registry, EDIT_MAX_AGE);
    }

    public ScreenDelivery(
            MaxApiClient client,
            DialogOutbox outbox,
            LiveMessageRegistry registry,
            Duration editMaxAge
    ) {
        this.client = Objects.requireNonNull(client, "client");
        this.outbox = Objects.requireNonNull(outbox, "outbox");
        this.registry = Objects.requireNonNull(registry, "registry");
        this.editMaxAge = editMaxAge == null ? EDIT_MAX_AGE : editMaxAge;
    }

    /**
     * Delivers a screen after an inline button callback (prefer in-place edit).
     */
    public void deliverAfterCallback(long chatId, NewMessageBody body) throws Exception {
        var live = registry.get(chatId);
        if (live.isPresent() && !registry.isOlderThan(chatId, editMaxAge)) {
            try {
                enqueueEdit(chatId, live.get().messageId(), body).get();
                return;
            } catch (Exception ex) {
                LOG.debug("Edit after callback failed for chat {}, resending: {}", chatId, ex.toString());
            }
        }
        enqueueSend(chatId, body).get();
    }

    /**
     * Delivers a screen after free-text user input (new message below, delete previous live).
     */
    public void deliverAfterText(long chatId, NewMessageBody body) throws Exception {
        String previous = registry.get(chatId).map(LiveMessageRegistry.LiveMessage::messageId).orElse(null);
        enqueueSend(chatId, body).get();
        if (previous != null) {
            enqueueDelete(chatId, previous);
        }
    }

    /**
     * Removes the live bot message when the scenario completes.
     */
    public void finish(long chatId) {
        registry.get(chatId).ifPresent(live -> enqueueDelete(chatId, live.messageId()));
        registry.clear(chatId);
    }

    private java.util.concurrent.CompletableFuture<Void> enqueueSend(long chatId, NewMessageBody body) {
        return outbox.enqueue(chatId, sendAction(chatId, body));
    }

    private java.util.concurrent.CompletableFuture<Void> enqueueEdit(long chatId, String messageId, NewMessageBody body) {
        return outbox.enqueue(chatId, () -> {
            client.editMessage(new EditMessageRequest(messageId, body));
            return null;
        });
    }

    private void enqueueDelete(long chatId, String messageId) {
        outbox.enqueue(chatId, () -> {
            try {
                client.deleteMessage(messageId);
            } catch (MaxApiException ex) {
                if (ex.httpStatus() != 404) {
                    LOG.debug("Failed to delete message {} in chat {}: {}", messageId, chatId, ex.toString());
                }
            }
            return null;
        });
    }

    private Callable<Void> sendAction(long chatId, NewMessageBody body) {
        return () -> {
            Message message = client.sendMessage(new SendMessageRequest(chatId, null, body));
            if (message != null && message.body() != null && message.body().mid() != null) {
                registry.putNow(chatId, message.body().mid());
            }
            return null;
        };
    }
}
