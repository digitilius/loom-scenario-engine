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

package online.digitilius.loom.max.transport;

import online.digitilius.loom.max.api.model.Callback;
import online.digitilius.loom.max.api.model.Message;
import online.digitilius.loom.max.api.model.MessageBody;
import online.digitilius.loom.max.api.model.Recipient;
import online.digitilius.loom.max.api.model.Update;

import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Bounded LRU/TTL deduplicator for webhook and polling update deliveries.
 */
public final class UpdateDeduplicator {

    private final Clock clock;
    private final int maxEntries;
    private final Duration ttl;
    private final LinkedHashMap<String, Long> seen;

    /**
     * Creates a deduplicator retaining up to 10 000 keys for one hour.
     *
     * @param clock time source
     */
    public UpdateDeduplicator(Clock clock) {
        this(clock, 10_000, Duration.ofHours(1));
    }

    /**
     * @param clock      time source
     * @param maxEntries maximum tracked keys
     * @param ttl        how long a key remains remembered
     */
    public UpdateDeduplicator(Clock clock, int maxEntries, Duration ttl) {
        this.clock = Objects.requireNonNull(clock);
        this.maxEntries = maxEntries;
        this.ttl = Objects.requireNonNull(ttl);
        this.seen = new LinkedHashMap<>(maxEntries, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
                return size() > UpdateDeduplicator.this.maxEntries;
            }
        };
    }

    /**
     * Returns {@code true} when this update was already observed recently.
     *
     * @param update incoming update
     * @return whether to skip processing
     */
    public synchronized boolean seen(Update update) {
        Objects.requireNonNull(update, "update");
        purgeExpired();
        String key = keyFor(update);
        Long previous = seen.put(key, clock.millis());
        return previous != null;
    }

    private void purgeExpired() {
        long cutoff = clock.millis() - ttl.toMillis();
        seen.entrySet().removeIf(entry -> entry.getValue() < cutoff);
    }

    private static String keyFor(Update update) {
        Callback callback = update.callback();
        if (callback != null && callback.callbackId() != null) {
            return "cb:" + callback.callbackId();
        }
        Message message = update.message();
        String mid = null;
        long chatId = 0L;
        if (message != null) {
            MessageBody body = message.body();
            if (body != null) {
                mid = body.mid();
            }
            Recipient recipient = message.recipient();
            if (recipient != null) {
                chatId = recipient.chatId();
            }
        }
        if (chatId == 0L && update.chatId() != null) {
            chatId = update.chatId();
        }
        if (mid != null) {
            return update.updateType() + ":" + mid;
        }
        return update.updateType() + ":" + update.timestamp() + ":" + chatId;
    }
}
