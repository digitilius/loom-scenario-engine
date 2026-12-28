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

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory registry of each dialog's active bot message (live screen).
 */
public final class LiveMessageRegistry {

    /**
     * Tracked bot message in a dialog.
     *
     * @param messageId Max message id ({@code mid})
     * @param createdAt when the message was first sent (for edit-age policy)
     */
    public record LiveMessage(String messageId, Instant createdAt) {
        public LiveMessage {
            Objects.requireNonNull(messageId, "messageId");
            Objects.requireNonNull(createdAt, "createdAt");
        }
    }

    private final ConcurrentHashMap<Long, LiveMessage> byChatId = new ConcurrentHashMap<>();
    private final Clock clock;

    public LiveMessageRegistry() {
        this(Clock.systemUTC());
    }

    public LiveMessageRegistry(Clock clock) {
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public Optional<LiveMessage> get(long chatId) {
        return Optional.ofNullable(byChatId.get(chatId));
    }

    public void put(long chatId, String messageId, Instant createdAt) {
        byChatId.put(chatId, new LiveMessage(messageId, createdAt));
    }

    public void putNow(long chatId, String messageId) {
        put(chatId, messageId, clock.instant());
    }

    public void remove(long chatId) {
        byChatId.remove(chatId);
    }

    public void clear(long chatId) {
        byChatId.remove(chatId);
    }

    /**
     * Clears state for an engine instance id ({@code max:<chatId>}).
     *
     * @param instanceId runtime instance id
     */
    public void onEvicted(String instanceId) {
        Long chatId = chatIdFromInstance(instanceId);
        if (chatId != null) {
            clear(chatId);
        }
    }

  /**
   * Returns {@code true} when the live message is older than the given duration.
   *
   * @param chatId dialog id
   * @param maxAge maximum age allowed for in-place edits
   * @return whether the message should be re-sent instead of edited
   */
    public boolean isOlderThan(long chatId, Duration maxAge) {
        LiveMessage live = byChatId.get(chatId);
        if (live == null) {
            return false;
        }
        Instant cutoff = clock.instant().minus(maxAge);
        return live.createdAt().isBefore(cutoff);
    }

    static Long chatIdFromInstance(String instanceId) {
        if (instanceId == null || !instanceId.startsWith("max:")) {
            return null;
        }
        try {
            return Long.parseLong(instanceId.substring("max:".length()));
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
