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

import online.digitilius.loom.max.api.MaxApiClient;
import online.digitilius.loom.max.test.StubMaxApiServer;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

class LongPollingReceiverTest {

    @Test
    void deliversUpdatesUntilStopped() throws Exception {
        try (StubMaxApiServer server = StubMaxApiServer.start()) {
            AtomicInteger polls = new AtomicInteger();
            CountDownLatch latch = new CountDownLatch(1);
            server.setHandler((exchange, body) -> {
                if (polls.incrementAndGet() == 1) {
                    StubMaxApiServer.respondUnchecked(exchange, 200, """
                            {"updates":[{"update_type":"bot_started","timestamp":1}],"marker":9}
                            """);
                } else {
                    StubMaxApiServer.respondUnchecked(exchange, 200, "{\"updates\":[],\"marker\":9}");
                }
            });
            MaxApiClient client = MaxApiClient.builder()
                    .baseUrl(server.baseUrl())
                    .token("tok")
                    .build();
            LongPollingReceiver receiver = new LongPollingReceiver(
                    client, 0, 10, List.of(), update -> {
                        if ("bot_started".equals(update.updateType())) {
                            latch.countDown();
                        }
                    });
            receiver.start();
            assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
            receiver.close();
        }
    }

    @Test
    void backsOffOnServerError() throws Exception {
        try (StubMaxApiServer server = StubMaxApiServer.start()) {
            AtomicInteger polls = new AtomicInteger();
            server.setHandler((exchange, body) -> {
                if (polls.incrementAndGet() == 1) {
                    StubMaxApiServer.respondUnchecked(exchange, 503, "{\"code\":\"down\"}");
                } else {
                    StubMaxApiServer.respondUnchecked(exchange, 200, "{\"updates\":[],\"marker\":1}");
                }
            });
            MaxApiClient client = MaxApiClient.builder().baseUrl(server.baseUrl()).token("tok").build();
            LongPollingReceiver receiver = new LongPollingReceiver(client, 0, 1, List.of(), u -> {
            });
            receiver.start();
            Thread.sleep(1500);
            receiver.close();
            assertThat(polls.get()).isGreaterThanOrEqualTo(2);
        }
    }

    @Test
    void stopsOn401() throws Exception {
        try (StubMaxApiServer server = StubMaxApiServer.start()) {
            server.setHandler((exchange, body) -> StubMaxApiServer.respondUnchecked(exchange, 401,
                    "{\"code\":\"verify.token\"}"));
            MaxApiClient client = MaxApiClient.builder()
                    .baseUrl(server.baseUrl())
                    .token("bad")
                    .build();
            LongPollingReceiver receiver = new LongPollingReceiver(client, 0, 1, List.of(), u -> {
            });
            receiver.start();
            Thread.sleep(500);
            receiver.close();
        }
    }
}
