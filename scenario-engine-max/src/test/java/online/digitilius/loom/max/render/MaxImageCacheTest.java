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

package online.digitilius.loom.max.render;

import online.digitilius.loom.max.api.MaxApiClient;
import online.digitilius.loom.max.delivery.RetryPolicy;
import online.digitilius.loom.max.test.StubMaxApiServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class MaxImageCacheTest {

    private StubMaxApiServer server;
    private MaxApiClient client;

    @BeforeEach
    void setUp() throws Exception {
        server = StubMaxApiServer.start();
        client = MaxApiClient.builder().baseUrl(server.baseUrl()).token("tok").build();
    }

    @AfterEach
    void tearDown() {
        server.close();
    }

    @Test
    void deduplicatesBySha256() throws Exception {
        AtomicInteger uploads = new AtomicInteger();
        server.setHandler((exchange, body) -> {
            String path = exchange.getRequestURI().getPath();
            if (path.startsWith("/uploads")) {
                uploads.incrementAndGet();
                StubMaxApiServer.respondUnchecked(exchange, 200, "{\"url\":\""
                        + server.baseUrl()
                        + "/upload\",\"token\":\"t1\"}");
                return;
            }
            StubMaxApiServer.respondUnchecked(exchange, 200, "{\"token\":\"t1\"}");
        });
        MaxImageCache cache = new MaxImageCache(client, new RetryPolicy(3, java.time.Duration.ofMillis(1),
                java.time.Duration.ofMillis(10)), 10);
        byte[] bytes = {1, 2, 3};
        assertThat(cache.tokenFor(bytes, "a.png", "image/png")).isEqualTo("t1");
        assertThat(cache.tokenFor(bytes, "a.png", "image/png")).isEqualTo("t1");
        assertThat(uploads.get()).isEqualTo(1);
    }

    @Test
    void fallsBackToEndpointTokenWhenUploadResultHasNoToken() throws Exception {
        server.setHandler((exchange, body) -> {
            if (exchange.getRequestURI().getPath().startsWith("/uploads")) {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{\"url\":\""
                        + server.baseUrl()
                        + "/upload\",\"token\":\"endpoint-only\"}");
                return;
            }
            StubMaxApiServer.respondUnchecked(exchange, 200, "{}");
        });
        MaxImageCache cache = new MaxImageCache(client, new RetryPolicy(), 2);
        assertThat(cache.tokenFor(new byte[] {7}, "b.png", "image/png")).isEqualTo("endpoint-only");
    }

    @Test
    void usesTokenFromUploadResultBody() throws Exception {
        server.setHandler((exchange, body) -> {
            if (exchange.getRequestURI().getPath().startsWith("/uploads")) {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{\"url\":\""
                        + server.baseUrl()
                        + "/upload\",\"token\":\"from-endpoint\"}");
                return;
            }
            StubMaxApiServer.respondUnchecked(exchange, 200, "{\"token\":\"from-result\"}");
        });
        MaxImageCache cache = new MaxImageCache(client, new RetryPolicy(), 2);
        assertThat(cache.tokenFor(new byte[] {4}, "b.png", "image/png")).isEqualTo("from-result");
    }

    @Test
    void invalidateDropsCachedToken() throws Exception {
        server.setHandler((exchange, body) -> {
            if (exchange.getRequestURI().getPath().startsWith("/uploads")) {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{\"url\":\""
                        + server.baseUrl()
                        + "/upload\",\"token\":\"t\"}");
            } else {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{\"token\":\"t\"}");
            }
        });
        MaxImageCache cache = new MaxImageCache(client, new RetryPolicy(), 4);
        byte[] bytes = {9};
        cache.tokenFor(bytes, "a.png", "image/png");
        cache.invalidate(bytes);
        assertThat(cache.cachedEntries()).isZero();
        cache.invalidate(null);
    }

    @Test
    void evictsLruEntries() throws Exception {
        server.setHandler((exchange, body) -> {
            if (exchange.getRequestURI().getPath().startsWith("/uploads")) {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{\"url\":\""
                        + server.baseUrl()
                        + "/upload\",\"token\":\"t\"}");
            } else {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{\"token\":\"t\"}");
            }
        });
        MaxImageCache cache = new MaxImageCache(client, new RetryPolicy(), 1);
        cache.tokenFor(new byte[] {1}, "a.png", "image/png");
        cache.tokenFor(new byte[] {2}, "b.png", "image/png");
        assertThat(cache.cachedEntries()).isEqualTo(1);
    }
}
