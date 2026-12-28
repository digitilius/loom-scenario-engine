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

package online.digitilius.loom.max.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import online.digitilius.loom.max.api.model.AnswerCallbackRequest;
import online.digitilius.loom.max.api.model.ApiActionResult;
import online.digitilius.loom.max.api.model.BotInfo;
import online.digitilius.loom.max.api.model.EditMessageRequest;
import online.digitilius.loom.max.api.model.NewMessageBody;
import online.digitilius.loom.max.api.model.SendMessageRequest;
import online.digitilius.loom.max.api.model.SubscriptionRequest;
import online.digitilius.loom.max.api.model.SubscriptionsResponse;
import online.digitilius.loom.max.api.model.UpdatesResponse;
import online.digitilius.loom.max.api.model.UploadResult;
import online.digitilius.loom.max.api.model.UploadUrlResponse;
import online.digitilius.loom.max.test.StubMaxApiServer;

import com.sun.net.httpserver.HttpExchange;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

class MaxApiClientTest {

    private StubMaxApiServer server;
    private MaxApiClient client;

    @BeforeEach
    void setUp() throws Exception {
        server = StubMaxApiServer.start();
        client = MaxApiClient.builder()
                .baseUrl(server.baseUrl())
                .token("test-token")
                .build();
    }

    @AfterEach
    void tearDown() {
        server.close();
    }

    @Test
    void getMeUsesAuthorizationHeaderOnly() throws Exception {
        server.setHandler((exchange, body) -> {
            assertPath(exchange, "/me");
            StubMaxApiServer.respondUnchecked(exchange, 200,
                    "{\"user_id\":1,\"name\":\"Bot\",\"username\":\"bot\"}");
        });
        BotInfo info = client.getMe();
        assertThat(info.userId()).isEqualTo(1);
        assertThat(server.lastAuthorization()).isEqualTo("test-token");
        assertThat(server.queryStrings()).allMatch(q -> q == null || !q.contains("token"));
    }

    @Test
    void sendMessageWithUserId() throws Exception {
        server.setHandler((exchange, body) -> {
            assertThat(exchange.getRequestURI().getRawQuery()).contains("user_id=7");
            StubMaxApiServer.respondUnchecked(exchange, 200,
                    "{\"message\":{\"body\":{\"mid\":\"m-user\"}}}");
        });
        var message = client.sendMessage(new SendMessageRequest(null, 7L,
                new NewMessageBody("hi", null, "html", true, null)));
        assertThat(message.body().mid()).isEqualTo("m-user");
    }

    @Test
    void deleteMessageWithImplicitSuccess() throws Exception {
        server.setHandler((exchange, body) -> StubMaxApiServer.respondUnchecked(exchange, 200, "{}"));
        assertThat(client.deleteMessage("mid-ok").success()).isTrue();
    }

    @Test
    void sendMessageSetsDisableLinkPreviewQueryParam() throws Exception {
        server.setHandler((exchange, body) -> {
            assertThat(exchange.getRequestURI().getRawQuery()).contains("disable_link_preview=true");
            StubMaxApiServer.respondUnchecked(exchange, 200, "{\"message\":{\"body\":{\"mid\":\"m2\"}}}");
        });
        client.sendMessage(new SendMessageRequest(9L, null,
                new NewMessageBody("hi", null, "html", true, null), true));
    }

    @Test
    void sendMessage() throws Exception {
        server.setHandler((exchange, body) -> {
            assertThat(exchange.getRequestMethod()).isEqualTo("POST");
            assertPath(exchange, "/messages");
            assertThat(exchange.getRequestURI().getRawQuery()).contains("chat_id=9");
            StubMaxApiServer.respondUnchecked(exchange, 200,
                    "{\"message\":{\"body\":{\"mid\":\"m1\"}}}");
        });
        var message = client.sendMessage(new SendMessageRequest(9L, null,
                new NewMessageBody("hi", null, "html", true, null)));
        assertThat(message.body().mid()).isEqualTo("m1");
    }

    @Test
    void editMessageTreatsHttp200SuccessFalseAsError() {
        server.setHandler((exchange, body) -> StubMaxApiServer.respondUnchecked(exchange, 200,
                "{\"success\":false,\"code\":\"message.gone\",\"message\":\"gone\"}"));
        assertThatThrownBy(() -> client.editMessage(
                new EditMessageRequest("mid-1", new NewMessageBody("x", null, null, null, null))))
                .isInstanceOf(MaxApiException.class)
                .satisfies(ex -> {
                    MaxApiException api = (MaxApiException) ex;
                    assertThat(api.httpStatus()).isEqualTo(200);
                    assertThat(api.code()).isEqualTo("message.gone");
                    assertThat(api.retryable()).isFalse();
                });
    }

    @Test
    void deleteMessageSuccessFalse() {
        server.setHandler((exchange, body) -> StubMaxApiServer.respondUnchecked(exchange, 200,
                "{\"success\":false,\"code\":\"forbidden\"}"));
        assertThatThrownBy(() -> client.deleteMessage("mid-2"))
                .isInstanceOf(MaxApiException.class);
    }

    @Test
    void editMessageSuccessTrue() throws Exception {
        server.setHandler((exchange, body) -> StubMaxApiServer.respondUnchecked(exchange, 200,
                "{\"success\":true}"));
        ApiActionResult result = client.editMessage(
                new EditMessageRequest("mid-3", new NewMessageBody("ok", List.of(), "html", false, null)));
        assertThat(result.success()).isTrue();
    }

    @Test
    void maps429AsRetryable() {
        server.setHandler((exchange, body) -> {
            exchange.getResponseHeaders().add("Retry-After", "2");
            StubMaxApiServer.respondUnchecked(exchange, 429, "{\"code\":\"rate.limit\",\"message\":\"slow down\"}");
        });
        assertThatThrownBy(() -> client.getMe())
                .isInstanceOf(MaxApiException.class)
                .satisfies(ex -> {
                    MaxApiException api = (MaxApiException) ex;
                    assertThat(api.retryable()).isTrue();
                    assertThat(api.retryAfterSeconds()).hasValue(2L);
                });
    }

    @Test
    void maps403AsNonRetryable() {
        server.setHandler((exchange, body) -> StubMaxApiServer.respondUnchecked(exchange, 403,
                "{\"code\":\"forbidden\"}"));
        assertThatThrownBy(() -> client.getMe())
                .isInstanceOf(MaxApiException.class)
                .satisfies(ex -> assertThat(((MaxApiException) ex).isAuthFailure()).isTrue());
    }

    @Test
    void maps401AsNonRetryable() {
        server.setHandler((exchange, body) -> StubMaxApiServer.respondUnchecked(exchange, 401,
                "{\"code\":\"verify.token\"}"));
        assertThatThrownBy(() -> client.getMe())
                .isInstanceOf(MaxApiException.class)
                .satisfies(ex -> assertThat(((MaxApiException) ex).retryable()).isFalse());
    }

    @Test
    void maps5xxAsRetryable() {
        server.setHandler((exchange, body) -> StubMaxApiServer.respondUnchecked(exchange, 503, "{\"code\":\"unavailable\"}"));
        assertThatThrownBy(() -> client.getMe())
                .isInstanceOf(MaxApiException.class)
                .satisfies(ex -> assertThat(((MaxApiException) ex).retryable()).isTrue());
    }

    @Test
    void attachmentNotReadyIsRetryable() {
        server.setHandler((exchange, body) -> StubMaxApiServer.respondUnchecked(exchange, 400,
                "{\"code\":\"attachment.not.ready\",\"message\":\"wait\"}"));
        assertThatThrownBy(() -> client.getMe())
                .isInstanceOf(MaxApiException.class)
                .satisfies(ex -> assertThat(((MaxApiException) ex).retryable()).isTrue());
    }

    @Test
    void answerCallback() throws Exception {
        AtomicReference<String> path = new AtomicReference<>();
        server.setHandler((exchange, body) -> {
            path.set(exchange.getRequestURI().getPath());
            assertThat(exchange.getRequestURI().getRawQuery()).contains("callback_id=cb-9");
            StubMaxApiServer.respondUnchecked(exchange, 200, "{}");
        });
        client.answerCallback("cb-9", new AnswerCallbackRequest(null));
        assertThat(path.get()).isEqualTo("/answers");
    }

    @Test
    void getUpdates() throws Exception {
        server.setHandler((exchange, body) -> {
            assertThat(exchange.getRequestURI().getRawQuery()).contains("timeout=30");
            StubMaxApiServer.respondUnchecked(exchange, 200,
                    "{\"updates\":[],\"marker\":42}");
        });
        UpdatesResponse response = client.getUpdates(null, 30, 100, List.of("message_created"));
        assertThat(response.marker()).isEqualTo(42L);
    }

    @Test
    void subscriptions() throws Exception {
        server.setHandler((exchange, body) -> {
            if ("POST".equals(exchange.getRequestMethod())) {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{}");
                return;
            }
            if ("DELETE".equals(exchange.getRequestMethod())) {
                StubMaxApiServer.respondUnchecked(exchange, 200, "{}");
                return;
            }
            StubMaxApiServer.respondUnchecked(exchange, 200, "{\"subscriptions\":[]}");
        });
        client.subscribe(new SubscriptionRequest("https://example.com/hook", List.of("message_created"), "secret"));
        client.unsubscribe(new SubscriptionRequest("https://example.com/hook", List.of("message_created"), "secret"));
        SubscriptionsResponse listed = client.listSubscriptions();
        assertThat(listed.subscriptions()).isEmpty();
    }

    @Test
    void createUploadAndMultipart() throws Exception {
        StubMaxApiServer uploadServer = StubMaxApiServer.start();
        try {
            AtomicReference<byte[]> multipartBody = new AtomicReference<>();
            server.setHandler((exchange, body) -> {
                if (exchange.getRequestURI().getPath().endsWith("/uploads")) {
                    StubMaxApiServer.respondUnchecked(exchange, 200,
                            "{\"url\":\"" + uploadServer.baseUrl() + "/upload\",\"token\":\"tok\"}");
                    return;
                }
                StubMaxApiServer.respondUnchecked(exchange, 404, "{}");
            });
            uploadServer.setHandler((exchange, body) -> {
                multipartBody.set(body);
                assertThat(exchange.getRequestHeaders().getFirst("Content-Type")).contains("multipart/form-data");
                StubMaxApiServer.respondUnchecked(exchange, 200, "{\"token\":\"uploaded-tok\"}");
            });
            UploadUrlResponse upload = client.createUpload("image");
            assertThat(upload.token()).isEqualTo("tok");
            UploadResult result = client.uploadMultipart(
                    URI.create(upload.url()), new byte[] {1, 2, 3}, "weird\"name\r\n.png", "image/png");
            String raw = new String(multipartBody.get(), StandardCharsets.UTF_8);
            assertThat(raw).contains("name=\"data\"");
            assertThat(raw).doesNotContain("name=\"file\"");
            assertThat(raw).contains("filename=\"weird\\\"name.png\"");
            assertThat(result.token()).isEqualTo("uploaded-tok");
        } finally {
            uploadServer.close();
        }
    }

    @Test
    void preservesHttpStatusWhenErrorBodyIsHtml() {
        server.setHandler((exchange, body) -> StubMaxApiServer.respondUnchecked(exchange, 401,
                "<html><body>Unauthorized</body></html>"));
        assertThatThrownBy(() -> client.getMe())
                .isInstanceOf(MaxApiException.class)
                .satisfies(ex -> {
                    MaxApiException api = (MaxApiException) ex;
                    assertThat(api.httpStatus()).isEqualTo(401);
                    assertThat(api.getMessage()).contains("Unauthorized");
                });
        server.setHandler((exchange, body) -> StubMaxApiServer.respondUnchecked(exchange, 502,
                "<html>Bad Gateway</html>"));
        assertThatThrownBy(() -> client.getMe())
                .isInstanceOf(MaxApiException.class)
                .satisfies(ex -> assertThat(((MaxApiException) ex).httpStatus()).isEqualTo(502));
    }

    private static void assertPath(HttpExchange exchange, String suffix) {
        assertThat(exchange.getRequestURI().getPath()).isEqualTo(suffix);
    }
}
