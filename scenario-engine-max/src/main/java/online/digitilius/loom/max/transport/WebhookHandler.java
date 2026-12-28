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

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import online.digitilius.loom.max.api.model.Update;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * Framework-agnostic webhook endpoint handler for Max update push delivery.
 */
public final class WebhookHandler implements HttpHandler {

    /** Header carrying the webhook shared secret. */
    public static final String SECRET_HEADER = "X-Max-Bot-Api-Secret";

    private static final Logger LOG = LoggerFactory.getLogger(WebhookHandler.class);

    private final byte[] expectedSecret;
    private final ObjectMapper mapper;
    private final Consumer<Update> handler;
    private final Executor executor;

    /**
     * @param secret   expected webhook secret
     * @param mapper   JSON mapper
     * @param handler  asynchronous update consumer
     * @param executor executor used to dispatch updates without blocking the HTTP thread
     */
    public WebhookHandler(String secret, ObjectMapper mapper, Consumer<Update> handler, Executor executor) {
        this.expectedSecret = Objects.requireNonNull(secret, "secret").getBytes(StandardCharsets.UTF_8);
        this.mapper = Objects.requireNonNull(mapper);
        this.handler = Objects.requireNonNull(handler);
        this.executor = Objects.requireNonNull(executor);
    }

  /**
   * Handles an incoming webhook HTTP exchange.
   *
   * @param exchange HTTP exchange
   * @throws IOException on I/O failure
   */
    @Override
    public void handle(HttpExchange exchange) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            send(exchange, 405, "Method Not Allowed");
            return;
        }
        String provided = exchange.getRequestHeaders().getFirst(SECRET_HEADER);
        if (!secretMatches(provided)) {
            send(exchange, 401, "Unauthorized");
            return;
        }
        byte[] body = exchange.getRequestBody().readAllBytes();
        try {
            Update update = mapper.readValue(body, Update.class);
            executor.execute(() -> {
                try {
                    handler.accept(update);
                } catch (RuntimeException ex) {
                    LOG.error("Webhook handler failed", ex);
                }
            });
            send(exchange, 200, "");
        } catch (JacksonException ex) {
            LOG.error("Malformed webhook payload; returning 200 to avoid Max retry storm: {}", ex.toString());
            send(exchange, 200, "");
        }
    }

    private boolean secretMatches(String provided) {
        if (provided == null) {
            return false;
        }
        byte[] actual = provided.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expectedSecret, actual);
    }

    private static void send(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
