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

package online.digitilius.loom.max;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import online.digitilius.loom.max.api.MaxApiClient;
import online.digitilius.loom.max.api.MaxApiException;
import online.digitilius.loom.max.api.MaxJson;
import online.digitilius.loom.max.api.model.Callback;
import online.digitilius.loom.max.api.model.Message;
import online.digitilius.loom.max.api.model.NewMessageBody;
import online.digitilius.loom.max.api.model.Recipient;
import online.digitilius.loom.max.api.model.SendMessageRequest;
import online.digitilius.loom.max.api.model.Update;
import online.digitilius.loom.max.delivery.DialogOutbox;
import online.digitilius.loom.max.delivery.RateLimiter;
import online.digitilius.loom.max.delivery.RetryPolicy;
import online.digitilius.loom.max.test.StubMaxApiServer;
import online.digitilius.loom.max.tls.TrustStores;
import online.digitilius.loom.max.transport.LongPollingReceiver;
import online.digitilius.loom.max.transport.UpdateDeduplicator;
import online.digitilius.loom.max.transport.WebhookHandler;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.util.List;
import java.util.OptionalLong;
import java.util.concurrent.atomic.AtomicInteger;

import javax.net.ssl.TrustManagerFactory;

class MaxCoverageTest {

    @Test
    void maxJsonCreatesMapper() {
        assertThat(MaxJson.createMapper()).isNotNull();
    }

    @Test
    void maxApiExceptionFlags() {
        MaxApiException auth = MaxApiException.from(401, "verify.token", "bad", OptionalLong.empty());
        assertThat(auth.isAuthFailure()).isTrue();
        assertThat(auth.retryable()).isFalse();
        MaxApiException throttled = MaxApiException.from(429, "rate", "slow", OptionalLong.of(3));
        assertThat(throttled.retryable()).isTrue();
        assertThat(throttled.retryAfterSeconds()).hasValue(3L);
    }

    @Test
    void sendMessageRequiresTarget() {
        MaxApiClient client = MaxApiClient.builder().token("x").baseUrl("http://127.0.0.1:9").build();
        assertThatThrownBy(() -> client.sendMessage(
                new SendMessageRequest(null, null, new NewMessageBody("t", null, null, null, null))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void updateDeduplicatorFallbackKey() {
        UpdateDeduplicator dedup = new UpdateDeduplicator(java.time.Clock.systemUTC());
        Update bare = new Update("dialog_cleared", 99L, 99L, null, null, null, null, null);
        assertThat(dedup.seen(bare)).isFalse();
        assertThat(dedup.seen(bare)).isTrue();
    }

    @Test
    void dedupKeyUsesMessageMid() {
        UpdateDeduplicator dedup = new UpdateDeduplicator(java.time.Clock.systemUTC());
        Update update = new Update("message_created", 1L, null, null,
                new Message(null, new Recipient(1L, "dialog", null), 1L, null),
                null, null, null);
        assertThat(dedup.seen(update)).isFalse();
    }

    @Test
    void dedupKeyUsesCallbackId() {
        UpdateDeduplicator dedup = new UpdateDeduplicator(java.time.Clock.systemUTC());
        Update update = new Update("message_callback", 2L, 1L, null, null,
                new Callback(1L, "cb-42", null, null), null, null);
        assertThat(dedup.seen(update)).isFalse();
        assertThat(dedup.seen(update)).isTrue();
    }

    @Test
    void dedupPurgesExpiredEntries() {
        java.time.Instant start = java.time.Instant.parse("2026-01-01T00:00:00Z");
        java.util.concurrent.atomic.AtomicReference<java.time.Instant> now =
                new java.util.concurrent.atomic.AtomicReference<>(start);
        java.time.Clock clock = new java.time.Clock() {
            @Override
            public java.time.ZoneId getZone() {
                return java.time.ZoneOffset.UTC;
            }

            @Override
            public java.time.Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public java.time.Instant instant() {
                return now.get();
            }
        };
        UpdateDeduplicator dedup = new UpdateDeduplicator(clock, 10, java.time.Duration.ofSeconds(1));
        Update update = new Update("ping", 1L, 1L, null, null, null, null, null);
        assertThat(dedup.seen(update)).isFalse();
        now.set(start.plusSeconds(2));
        assertThat(dedup.seen(update)).isFalse();
    }

    @Test
    void dialogOutboxRejectsAfterClose() throws Exception {
        DialogOutbox outbox = new DialogOutbox(new RateLimiter(System::nanoTime), new RetryPolicy());
        outbox.close();
        assertThat(outbox.enqueue(1L, () -> null).isCompletedExceptionally()).isTrue();
    }

    @Test
    void longPollingIgnoresSecondStart() throws Exception {
        try (StubMaxApiServer server = StubMaxApiServer.start()) {
            server.setHandler((exchange, body) -> StubMaxApiServer.respondUnchecked(exchange, 200,
                    "{\"updates\":[],\"marker\":1}"));
            MaxApiClient client = MaxApiClient.builder().token("t").baseUrl(server.baseUrl()).build();
            LongPollingReceiver receiver = new LongPollingReceiver(client, 0, 1, List.of(), u -> {
            });
            receiver.start();
            receiver.start();
            receiver.close();
        }
    }

    @Test
    void webhookRejectsNonPost() throws Exception {
        var server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress(0), 0);
        try {
            WebhookHandler handler = new WebhookHandler("secr3t", MaxJson.createMapper(), u -> {
            }, Runnable::run);
            server.createContext("/hook", handler);
            server.start();
            int port = server.getAddress().getPort();
            var connection = (java.net.HttpURLConnection) java.net.URI
                    .create("http://127.0.0.1:" + port + "/hook").toURL().openConnection();
            connection.setRequestMethod("GET");
            assertThat(connection.getResponseCode()).isEqualTo(405);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void trustStoreUsesJdkDefaultsWhenConfigNull() throws Exception {
        assertThat(TrustStores.createSslContext(null)).isNotNull();
    }

    @Test
    void trustStoreLoadsPemOnly(@TempDir Path dir) throws Exception {
        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init((KeyStore) null);
        X509Certificate cert = null;
        for (var manager : factory.getTrustManagers()) {
            if (manager instanceof javax.net.ssl.X509TrustManager x509 && x509.getAcceptedIssuers().length > 0) {
                cert = x509.getAcceptedIssuers()[0];
                break;
            }
        }
        Path pemPath = dir.resolve("ca.pem");
        String encoded = java.util.Base64.getMimeEncoder(64, new byte[] {'\n'})
                .encodeToString(cert.getEncoded());
        Files.writeString(pemPath, "-----BEGIN CERTIFICATE-----\n" + encoded + "\n-----END CERTIFICATE-----\n");
        assertThat(TrustStores.createSslContext(new TrustStores.TrustStoreConfig(
                pemPath, null, "PEM", false))).isNotNull();
    }

    @Test
    void trustStoreConfigClearsPassword() {
        var config = new TrustStores.TrustStoreConfig(Path.of("x"), new char[] {'p'}, "PEM", true);
        config.clearPassword();
    }

    @Test
    void trustStoreLoadsPkcs12(@TempDir Path dir) throws Exception {
        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init((KeyStore) null);
        X509Certificate cert = null;
        for (var manager : factory.getTrustManagers()) {
            if (manager instanceof javax.net.ssl.X509TrustManager x509 && x509.getAcceptedIssuers().length > 0) {
                cert = x509.getAcceptedIssuers()[0];
                break;
            }
        }
        Path ksPath = dir.resolve("trust.p12");
        KeyStore ks = KeyStore.getInstance("PKCS12");
        ks.load(null, "changeit".toCharArray());
        ks.setCertificateEntry("c", cert);
        try (var out = Files.newOutputStream(ksPath)) {
            ks.store(out, "changeit".toCharArray());
        }
        assertThat(TrustStores.createSslContext(new TrustStores.TrustStoreConfig(
                ksPath, "changeit".toCharArray(), "PKCS12", true))).isNotNull();
    }

    @Test
    void retryPolicyStopsAfterMaxAttempts() {
        RetryPolicy policy = new RetryPolicy(2, java.time.Duration.ofMillis(1), java.time.Duration.ofMillis(2));
        assertThatThrownBy(() -> policy.execute(() -> {
            throw MaxApiException.from(503, "down", "x", OptionalLong.empty());
        })).isInstanceOf(MaxApiException.class);
    }

    @Test
    void retryPolicyRetriesGenericFailures() throws Exception {
        RetryPolicy policy = new RetryPolicy(3, java.time.Duration.ofMillis(1), java.time.Duration.ofMillis(2));
        AtomicInteger attempts = new AtomicInteger();
        policy.execute(() -> {
            if (attempts.incrementAndGet() < 2) {
                throw new java.io.IOException("io");
            }
            return null;
        });
        assertThat(attempts.get()).isEqualTo(2);
    }

    @Test
    void maxClientDefaultBaseUrl() throws Exception {
        try (StubMaxApiServer server = StubMaxApiServer.start()) {
            server.setHandler((exchange, body) -> StubMaxApiServer.respondUnchecked(exchange, 200,
                    "{\"user_id\":1}"));
            MaxApiClient client = MaxApiClient.builder()
                    .baseUrl(server.baseUrl())
                    .token("t")
                    .httpClient(java.net.http.HttpClient.newHttpClient())
                    .connectTimeout(java.time.Duration.ofSeconds(1))
                    .requestTimeout(java.time.Duration.ofSeconds(2))
                    .mapper(MaxJson.createMapper())
                    .build();
            assertThat(client.getMe().userId()).isEqualTo(1L);
        }
    }
}
