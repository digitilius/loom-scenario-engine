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

package online.digitilius.loom.cafe.max;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * In-process Max API stub for cafe integration tests (no calls to {@code platform-api.max.ru}).
 */
public final class CafeMaxApiStub implements AutoCloseable {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private final HttpServer server;
    private final List<String> outboundBodies = new CopyOnWriteArrayList<>();
    private final AtomicReference<String> lastMessageMid = new AtomicReference<>("live-mid-1");
    private final AtomicInteger messageCounter = new AtomicInteger();

    private CafeMaxApiStub(HttpServer server) {
        this.server = server;
    }

    public static CafeMaxApiStub start() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        CafeMaxApiStub stub = new CafeMaxApiStub(server);
        server.createContext("/", exchange -> stub.dispatch(exchange));
        server.start();
        return stub;
    }

    public String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    public List<String> recordedPostBodies() {
        return List.copyOf(outboundBodies);
    }

    public void resetRecorded() {
        outboundBodies.clear();
        messageCounter.set(0);
        lastMessageMid.set("live-mid-1");
    }

    public String lastMessageMid() {
        return lastMessageMid.get();
    }

    public String findCallbackPayloadForButton(String buttonText) throws IOException {
        for (String body : outboundBodies) {
            String payload = payloadForButton(body, buttonText);
            if (payload != null) {
                return payload;
            }
        }
        return null;
    }

    private static String payloadForButton(String body, String buttonText) throws IOException {
        JsonNode root = MAPPER.readTree(body);
        JsonNode attachments = root.path("attachments");
        if (!attachments.isArray()) {
            return null;
        }
        for (JsonNode attachment : attachments) {
            if (!"inline_keyboard".equals(attachment.path("type").asString())) {
                continue;
            }
            JsonNode rows = attachment.path("payload").path("buttons");
            if (!rows.isArray()) {
                continue;
            }
            for (JsonNode row : rows) {
                if (!row.isArray()) {
                    continue;
                }
                for (JsonNode button : row) {
                    if (buttonText.equals(button.path("text").asString())
                            && button.hasNonNull("payload")) {
                        return button.path("payload").asString();
                    }
                }
            }
        }
        return null;
    }

    private void dispatch(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        byte[] body = exchange.getRequestBody().readAllBytes();
        String path = exchange.getRequestURI().getPath();
        if ("POST".equals(method) && "/messages".equals(path)) {
            outboundBodies.add(new String(body, StandardCharsets.UTF_8));
            String mid = "m-" + messageCounter.incrementAndGet();
            lastMessageMid.set(mid);
            writeJson(exchange, 200, "{\"message\":{\"body\":{\"mid\":\"" + mid + "\"}}}");
            return;
        }
        if ("POST".equals(method) && path.startsWith("/answers")) {
            if (body.length > 0) {
                outboundBodies.add(new String(body, StandardCharsets.UTF_8));
            }
            writeJson(exchange, 200, "{}");
            return;
        }
        if ("PUT".equals(method) && "/messages".equals(path)) {
            if (body.length > 0) {
                outboundBodies.add(new String(body, StandardCharsets.UTF_8));
            }
            writeJson(exchange, 200, "{\"success\":true}");
            return;
        }
        if ("DELETE".equals(method) && "/messages".equals(path)) {
            writeJson(exchange, 200, "{\"success\":true}");
            return;
        }
        if ("GET".equals(method) && "/updates".equals(path)) {
            writeJson(exchange, 200, "{\"updates\":[],\"marker\":0}");
            return;
        }
        writeJson(exchange, 200, "{}");
    }

    private static void writeJson(HttpExchange exchange, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
