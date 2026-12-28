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

import static org.assertj.core.api.Assertions.assertThat;

import online.digitilius.loom.max.api.model.Callback;
import online.digitilius.loom.max.api.model.Message;
import online.digitilius.loom.max.api.model.MessageBody;
import online.digitilius.loom.max.api.model.Recipient;
import online.digitilius.loom.max.api.model.Update;
import online.digitilius.loom.max.api.model.User;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

class UpdateDeduplicatorTest {

    @Test
    void deduplicatesByCallbackIdAndMessageMid() {
        Clock clock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);
        UpdateDeduplicator dedup = new UpdateDeduplicator(clock);
        Update callback = new Update("message_callback", 1L, null, null,
                new Message(null, new Recipient(5L, "dialog", null), 1L, new MessageBody("mid", null, null, null, null)),
                new Callback(1L, "cb-1", "x", new User(1L, "u", null, false)),
                null, null);
        assertThat(dedup.seen(callback)).isFalse();
        assertThat(dedup.seen(callback)).isTrue();

        Update created = new Update("message_created", 2L, null, null,
                new Message(null, new Recipient(5L, "dialog", null), 2L, new MessageBody("mid-2", null, "t", null, null)),
                null, null, null);
        assertThat(dedup.seen(created)).isFalse();
        assertThat(dedup.seen(created)).isTrue();
    }

    @Test
    void deduplicationFallsBackToTopLevelChatIdWhenRecipientMissing() {
        Clock clock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);
        UpdateDeduplicator dedup = new UpdateDeduplicator(clock);
        Update withChat = new Update("dialog_cleared", 9L, 55L, null, null, null, null, null);
        assertThat(dedup.seen(withChat)).isFalse();
        assertThat(dedup.seen(withChat)).isTrue();
    }

    @Test
    void lifecycleDeduplicationUsesTopLevelChatId() {
        Clock clock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);
        UpdateDeduplicator dedup = new UpdateDeduplicator(clock);
        long ts = 42L;
        Update chatOne = new Update("bot_started", ts, 101L, null, null, null, null, null);
        Update chatTwo = new Update("bot_started", ts, 202L, null, null, null, null, null);
        assertThat(dedup.seen(chatOne)).isFalse();
        assertThat(dedup.seen(chatTwo)).isFalse();
        assertThat(dedup.seen(chatOne)).isTrue();
        assertThat(dedup.seen(chatTwo)).isTrue();
    }

    @Test
    void expiresEntriesAfterTtl() {
        AtomicReference<Instant> instant = new AtomicReference<>(Instant.EPOCH);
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
                return instant.get();
            }
        };
        UpdateDeduplicator dedup = new UpdateDeduplicator(clock, 10, Duration.ofMillis(1));
        Update update = new Update("bot_stopped", 1L, 5L, null, null, null, null, null);
        assertThat(dedup.seen(update)).isFalse();
        instant.set(Instant.EPOCH.plusMillis(5));
        assertThat(dedup.seen(update)).isFalse();
    }
}
