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

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import online.digitilius.loom.max.api.model.AnswerCallbackRequest;
import online.digitilius.loom.max.api.model.ApiActionResult;
import online.digitilius.loom.max.api.model.BotInfo;
import online.digitilius.loom.max.api.model.EditMessageRequest;
import online.digitilius.loom.max.api.model.Message;
import online.digitilius.loom.max.api.model.NewMessageBody;
import online.digitilius.loom.max.api.model.SendMessageRequest;
import online.digitilius.loom.max.api.model.SubscriptionRequest;
import online.digitilius.loom.max.api.model.SubscriptionsResponse;
import online.digitilius.loom.max.api.model.UpdatesResponse;
import online.digitilius.loom.max.api.model.UploadResult;
import online.digitilius.loom.max.api.model.UploadUrlResponse;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * Thin HTTP client for the Max Bot API ({@code platform-api2.max.ru}).
 */
public final class MaxApiClient {

    /** Default production API origin. */
    public static final String DEFAULT_BASE_URL = "https://platform-api2.max.ru";

    private final URI baseUrl;
    private final String token;
    private final HttpClient httpClient;
    private final ObjectMapper mapper;
    private final Duration requestTimeout;

    private MaxApiClient(Builder builder) {
        this.baseUrl = URI.create(builder.baseUrl.endsWith("/")
                ? builder.baseUrl.substring(0, builder.baseUrl.length() - 1)
                : builder.baseUrl);
        this.token = Objects.requireNonNull(builder.token, "token");
        this.mapper = builder.mapper == null ? MaxJson.createMapper() : builder.mapper;
        if (builder.httpClient == null) {
            HttpClient.Builder httpBuilder = HttpClient.newBuilder()
                    .connectTimeout(builder.connectTimeout);
            if (builder.sslContext != null) {
                httpBuilder.sslContext(builder.sslContext);
            }
            this.httpClient = httpBuilder.build();
        } else {
            this.httpClient = builder.httpClient;
        }
        this.requestTimeout = builder.requestTimeout;
    }

    /**
     * Creates a builder for {@link MaxApiClient}.
     *
     * @return new builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * {@code GET /me}.
     *
     * @return bot profile
     * @throws MaxApiException when the API returns an error
     * @throws IOException     on transport failure
     * @throws InterruptedException when interrupted
     */
    public BotInfo getMe() throws MaxApiException, IOException, InterruptedException {
        return readJson(get(path("/me")), BotInfo.class);
    }

    /**
     * {@code POST /messages} with {@code chat_id} or {@code user_id} query parameters.
     *
     * @param request send target and body
     * @return created message
     */
    public Message sendMessage(SendMessageRequest request)
            throws MaxApiException, IOException, InterruptedException {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(request.body(), "body");
        List<String> query = new ArrayList<>();
        if (request.chatId() != null) {
            query.add("chat_id=" + request.chatId());
        }
        if (request.userId() != null) {
            query.add("user_id=" + request.userId());
        }
        if (query.isEmpty()) {
            throw new IllegalArgumentException("chatId or userId is required");
        }
        if (Boolean.TRUE.equals(request.disableLinkPreview())) {
            query.add("disable_link_preview=true");
        }
        String path = path("/messages?" + String.join("&", query));
        JsonNode root = postJson(path, request.body());
        return mapper.treeToValue(root.path("message"), Message.class);
    }

    /**
     * {@code PUT /messages?message_id=…}.
     *
     * @param request edit target and body
     * @return action result after validating {@code success}
     */
    public ApiActionResult editMessage(EditMessageRequest request)
            throws MaxApiException, IOException, InterruptedException {
        Objects.requireNonNull(request, "request");
        String path = path("/messages?message_id=" + encode(request.messageId()));
        return mutatingAction(putJson(path, request.body()));
    }

    /**
     * {@code DELETE /messages?message_id=…}.
     *
     * @param messageId message id ({@code mid})
     * @return action result after validating {@code success}
     */
    public ApiActionResult deleteMessage(String messageId)
            throws MaxApiException, IOException, InterruptedException {
        String path = path("/messages?message_id=" + encode(messageId));
        return mutatingAction(delete(path));
    }

    /**
     * {@code POST /answers?callback_id=…}.
     *
     * @param callbackId callback id from the update
     * @param request    optional replacement message body
     */
    public void answerCallback(String callbackId, AnswerCallbackRequest request)
            throws MaxApiException, IOException, InterruptedException {
        String path = path("/answers?callback_id=" + encode(callbackId));
        postJson(path, request == null ? new AnswerCallbackRequest(null) : request);
    }

    /**
     * {@code POST /uploads?type=…} to obtain an upload URL and token.
     *
     * @param type upload type such as {@code image}
     */
    public UploadUrlResponse createUpload(String type)
            throws MaxApiException, IOException, InterruptedException {
        String path = path("/uploads?type=" + encode(type));
        return readJson(post(path, HttpRequest.BodyPublishers.noBody()), UploadUrlResponse.class);
    }

    /**
     * Uploads file bytes to the URL returned by {@link #createUpload(String)}.
     *
     * @param uploadUrl   absolute upload URL (may be on a different host)
     * @param bytes       file content
     * @param fileName    multipart file name
     * @param contentType MIME type
     * @return upload response body and optional attachment token
     */
    public UploadResult uploadMultipart(URI uploadUrl, byte[] bytes, String fileName, String contentType)
            throws MaxApiException, IOException, InterruptedException {
        String boundary = "----MaxBoundary" + UUID.randomUUID();
        byte[] body = buildMultipart(boundary, bytes, fileName, contentType);
        HttpRequest request = HttpRequest.newBuilder(uploadUrl)
                .timeout(requestTimeout)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        ensureHttpSuccess(response);
        String responseBody = response.body() == null ? "" : response.body();
        String token = extractUploadToken(responseBody);
        return new UploadResult(responseBody, token);
    }

    /**
     * {@code GET /updates} long-polling call.
     *
     * @param marker  optional cursor from a previous response
     * @param timeout seconds to wait (0–90)
     * @param limit   maximum updates (1–1000)
     * @param types   optional type filter
     */
    public UpdatesResponse getUpdates(Long marker, int timeout, int limit, List<String> types)
            throws MaxApiException, IOException, InterruptedException {
        List<String> query = new ArrayList<>();
        query.add("timeout=" + timeout);
        query.add("limit=" + limit);
        if (marker != null) {
            query.add("marker=" + marker);
        }
        if (types != null && !types.isEmpty()) {
            query.add("types=" + encode(String.join(",", types)));
        }
        return readJson(get(path("/updates?" + String.join("&", query))), UpdatesResponse.class);
    }

    /**
     * {@code POST /subscriptions}.
     *
     * @param request subscription body
     */
    public void subscribe(SubscriptionRequest request)
            throws MaxApiException, IOException, InterruptedException {
        postJson(path("/subscriptions"), Objects.requireNonNull(request));
    }

    /**
     * {@code DELETE /subscriptions} with the same JSON body as subscribe.
     *
     * @param request subscription to remove
     */
    public void unsubscribe(SubscriptionRequest request)
            throws MaxApiException, IOException, InterruptedException {
        deleteJson(path("/subscriptions"), Objects.requireNonNull(request));
    }

    /**
     * {@code GET /subscriptions}.
     *
     * @return active subscriptions
     */
    public SubscriptionsResponse listSubscriptions()
            throws MaxApiException, IOException, InterruptedException {
        return readJson(get(path("/subscriptions")), SubscriptionsResponse.class);
    }

    private ApiActionResult mutatingAction(JsonNode body) throws MaxApiException {
        if (!body.has("success")) {
            return new ApiActionResult(true, null, null);
        }
        ApiActionResult result = mapper.convertValue(body, ApiActionResult.class);
        if (!result.success()) {
            throw MaxApiException.from(200, result.code(), result.message(), OptionalLong.empty());
        }
        return result;
    }

    private JsonNode postJson(String path, Object body)
            throws MaxApiException, IOException, InterruptedException {
        byte[] json = mapper.writeValueAsBytes(body);
        return readTree(post(path, HttpRequest.BodyPublishers.ofByteArray(json)));
    }

    private void deleteJson(String path, Object body)
            throws MaxApiException, IOException, InterruptedException {
        byte[] json = mapper.writeValueAsBytes(body);
        HttpRequest request = authorized(HttpRequest.newBuilder(URI.create(path))
                .timeout(requestTimeout)
                .header("Content-Type", "application/json")
                .method("DELETE", HttpRequest.BodyPublishers.ofByteArray(json)));
        ensureHttpSuccess(httpClient.send(request, HttpResponse.BodyHandlers.ofString()));
    }

    private JsonNode putJson(String path, Object body)
            throws MaxApiException, IOException, InterruptedException {
        byte[] json = mapper.writeValueAsBytes(body);
        HttpRequest request = authorized(HttpRequest.newBuilder(URI.create(path))
                .timeout(requestTimeout)
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofByteArray(json)));
        return readTree(httpClient.send(request, HttpResponse.BodyHandlers.ofString()));
    }

    private JsonNode delete(String path) throws MaxApiException, IOException, InterruptedException {
        HttpRequest request = authorized(HttpRequest.newBuilder(URI.create(path))
                .timeout(requestTimeout)
                .DELETE());
        return readTree(httpClient.send(request, HttpResponse.BodyHandlers.ofString()));
    }

    private HttpResponse<String> post(String path, HttpRequest.BodyPublisher body)
            throws MaxApiException, IOException, InterruptedException {
        HttpRequest request = authorized(HttpRequest.newBuilder(URI.create(path))
                .timeout(requestTimeout)
                .header("Content-Type", "application/json")
                .POST(body));
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        ensureHttpSuccess(response);
        return response;
    }

    private HttpResponse<String> get(String path) throws MaxApiException, IOException, InterruptedException {
        HttpRequest request = authorized(HttpRequest.newBuilder(URI.create(path))
                .timeout(requestTimeout)
                .GET());
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        ensureHttpSuccess(response);
        return response;
    }

    private HttpRequest authorized(HttpRequest.Builder builder) {
        return builder.header("Authorization", token).build();
    }

    private JsonNode readTree(HttpResponse<String> response) throws MaxApiException, IOException {
        ensureHttpSuccess(response);
        String body = response.body();
        if (body == null || body.isBlank()) {
            return mapper.createObjectNode();
        }
        JsonNode root = mapper.readTree(body);
        if (root.has("success") && !root.path("success").asBoolean(true)) {
            throw MaxApiException.from(
                    response.statusCode(),
                    textOrNull(root, "code"),
                    textOrNull(root, "message"),
                    retryAfter(response));
        }
        return root;
    }

    private <T> T readJson(HttpResponse<String> response, Class<T> type)
            throws MaxApiException, IOException {
        return mapper.treeToValue(readTree(response), type);
    }

    private void ensureHttpSuccess(HttpResponse<String> response) throws MaxApiException, IOException {
        String body = response.body();
        if (response.statusCode() >= 200 && response.statusCode() < 300) {
            if (body == null || body.isBlank()) {
                return;
            }
            try {
                JsonNode root = mapper.readTree(body);
                if (root.has("success") && !root.path("success").asBoolean(true)) {
                    throw MaxApiException.from(
                            response.statusCode(),
                            textOrNull(root, "code"),
                            textOrNull(root, "message"),
                            retryAfter(response));
                }
            } catch (JacksonException ex) {
                return;
            }
            return;
        }
        String code = null;
        String message = body;
        if (body != null && !body.isBlank()) {
            try {
                JsonNode root = mapper.readTree(body);
                code = textOrNull(root, "code");
                message = textOrNull(root, "message");
                if (message == null) {
                    message = body;
                }
            } catch (JacksonException ex) {
                message = snippet(body);
            }
        }
        throw MaxApiException.from(response.statusCode(), code, message, retryAfter(response));
    }

    private String extractUploadToken(String responseBody) throws IOException {
        if (responseBody == null || responseBody.isBlank()) {
            return null;
        }
        try {
            JsonNode root = mapper.readTree(responseBody);
            JsonNode token = root.path("token");
            return token.isMissingNode() || token.isNull() ? null : token.asString();
        } catch (JacksonException ex) {
            return null;
        }
    }

    private static String snippet(String body) {
        String trimmed = body.strip();
        return trimmed.length() <= 500 ? trimmed : trimmed.substring(0, 499) + "…";
    }

    private static OptionalLong retryAfter(HttpResponse<String> response) {
        return response.headers().firstValue("Retry-After").map(String::trim).flatMap(value -> {
            try {
                long seconds = Long.parseLong(value);
                return java.util.Optional.of(seconds);
            } catch (NumberFormatException ex) {
                return java.util.Optional.empty();
            }
        }).map(OptionalLong::of).orElseGet(OptionalLong::empty);
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode child = node.path(field);
        return child.isMissingNode() || child.isNull() ? null : child.asString();
    }

    private String path(String suffix) {
        return baseUrl + suffix;
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static byte[] buildMultipart(String boundary, byte[] bytes, String fileName, String contentType) {
        String safeName = sanitizeMultipartFileName(fileName);
        String header = "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"data\"; filename=\"" + safeName + "\"\r\n"
                + "Content-Type: " + contentType + "\r\n\r\n";
        String footer = "\r\n--" + boundary + "--\r\n";
        byte[] prefix = header.getBytes(StandardCharsets.UTF_8);
        byte[] suffix = footer.getBytes(StandardCharsets.UTF_8);
        byte[] body = new byte[prefix.length + bytes.length + suffix.length];
        System.arraycopy(prefix, 0, body, 0, prefix.length);
        System.arraycopy(bytes, 0, body, prefix.length, bytes.length);
        System.arraycopy(suffix, 0, body, prefix.length + bytes.length, suffix.length);
        return body;
    }

    private static String sanitizeMultipartFileName(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return "upload.bin";
        }
        String stripped = fileName.replace("\r", "").replace("\n", "");
        return stripped.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /**
     * Builder for {@link MaxApiClient}.
     */
    public static final class Builder {
        private String baseUrl = DEFAULT_BASE_URL;
        private String token;
        private HttpClient httpClient;
        private ObjectMapper mapper;
        private Duration connectTimeout = Duration.ofSeconds(10);
        private Duration requestTimeout = Duration.ofSeconds(30);
        private javax.net.ssl.SSLContext sslContext;

        private Builder() {
        }

        /**
         * API origin without a trailing slash.
         *
         * @param baseUrl base URL
         * @return this builder
         */
        public Builder baseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
            return this;
        }

        /**
         * Access token sent only in the {@code Authorization} header.
         *
         * @param token bot token
         * @return this builder
         */
        public Builder token(String token) {
            this.token = token;
            return this;
        }

        /**
         * Optional pre-configured {@link HttpClient} (for tests).
         *
         * @param httpClient HTTP client
         * @return this builder
         */
        public Builder httpClient(HttpClient httpClient) {
            this.httpClient = httpClient;
            return this;
        }

        /**
         * Optional Jackson mapper (defaults to {@link MaxJson#createMapper()}).
         *
         * @param mapper object mapper
         * @return this builder
         */
        public Builder mapper(ObjectMapper mapper) {
            this.mapper = mapper;
            return this;
        }

        /**
         * Connect timeout when building the default client.
         *
         * @param connectTimeout timeout
         * @return this builder
         */
        public Builder connectTimeout(Duration connectTimeout) {
            this.connectTimeout = connectTimeout;
            return this;
        }

        /**
         * Per-request timeout.
         *
         * @param requestTimeout timeout
         * @return this builder
         */
        public Builder requestTimeout(Duration requestTimeout) {
            this.requestTimeout = requestTimeout;
            return this;
        }

        /**
         * Optional {@link javax.net.ssl.SSLContext} (for example from {@code TrustStores}).
         *
         * @param sslContext SSL context
         * @return this builder
         */
        public Builder sslContext(javax.net.ssl.SSLContext sslContext) {
            this.sslContext = sslContext;
            return this;
        }

        /**
         * Builds the client.
         *
         * @return configured client
         */
        public MaxApiClient build() {
            return new MaxApiClient(this);
        }
    }
}
