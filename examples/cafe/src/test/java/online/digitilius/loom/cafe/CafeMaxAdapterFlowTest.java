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

package online.digitilius.loom.cafe;

import online.digitilius.loom.cafe.max.CafeMaxApiStub;
import online.digitilius.loom.max.MaxAdapter;
import online.digitilius.loom.max.api.model.Callback;
import online.digitilius.loom.max.api.model.Message;
import online.digitilius.loom.max.api.model.MessageBody;
import online.digitilius.loom.max.api.model.Recipient;
import online.digitilius.loom.max.api.model.Update;
import online.digitilius.loom.max.api.model.User;
import online.digitilius.loom.max.starter.MaxAdapterLifecycle;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("max")
class CafeMaxAdapterFlowTest {

    private static CafeMaxApiStub stub;

    @BeforeAll
    static void startStub() throws Exception {
        stub = CafeMaxApiStub.start();
    }

    @AfterAll
    static void stopStub() {
        if (stub != null) {
            stub.close();
        }
    }

    @DynamicPropertySource
    static void maxStubUrl(DynamicPropertyRegistry registry) {
        registry.add("loom.max.base-url", () -> stub.baseUrl());
        registry.add("loom.max.token", () -> "cafe-test-token");
        registry.add("loom.max.enabled", () -> "true");
    }

    @MockitoBean
    MaxAdapterLifecycle maxAdapterLifecycle;

    @Autowired
    MaxAdapter maxAdapter;

    @Test
    void botStartedThenMenuCallbackRunsCafeCatalogStep() throws Exception {
        stub.resetRecorded();
        long chatId = 77_001L;

        maxAdapter.onUpdate(botStarted(chatId));
        awaitOutboundContaining("демо-кафе");

        String menuPayload = stub.findCallbackPayloadForButton("Меню");
        assertThat(menuPayload).isNotBlank();

        maxAdapter.onUpdate(messageCallback(chatId, menuPayload, stub.lastMessageMid()));
        awaitOutboundContaining("Что смотрим?");
    }

    private void awaitOutboundContaining(String textFragment) throws InterruptedException {
        long deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadlineNanos) {
            if (stub.recordedPostBodies().stream().anyMatch(body -> body.contains(textFragment))) {
                return;
            }
            Thread.sleep(25);
        }
        assertThat(stub.recordedPostBodies()).anyMatch(body -> body.contains(textFragment));
    }

    private static Update botStarted(long chatId) {
        return new Update("bot_started", 1L, chatId, null, null, null, "ru", null);
    }

    private static Update messageCallback(long chatId, String payload, String messageMid) {
        return new Update(
                "message_callback",
                2L,
                chatId,
                null,
                new Message(
                        new User(1L, "guest", null, false),
                        new Recipient(chatId, "dialog", null),
                        2L,
                        new MessageBody(messageMid, 1L, "screen", null, null)),
                new Callback(2L, "cb-menu", payload, new User(1L, "guest", null, false)),
                "ru",
                null);
    }
}
