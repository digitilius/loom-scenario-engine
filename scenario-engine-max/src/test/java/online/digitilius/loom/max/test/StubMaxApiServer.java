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

package online.digitilius.loom.max.test;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;

/**
 * Minimal in-process Max API stub for contract-style tests.
 */
public final class StubMaxApiServer implements AutoCloseable {

    private final HttpServer server;
    private final AtomicReference<String> lastAuthorization = new AtomicReference<>();
    private final List<String> queryStrings = new ArrayList<>();
    private BiConsumer<HttpExchange, byte[]> handler = (exchange, body) -> {
        try {
            respond(exchange, 404, "{\"code\":\"not.found\"}");
        } catch (IOException ex) {
            throw new RuntimeException(ex);
        }
    };

    private StubMaxApiServer(HttpServer server) {
        this.server = server;
    }

    /**
     * Starts a stub listening on a random local port.
     */
    public static StubMaxApiServer start() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        StubMaxApiServer stub = new StubMaxApiServer(server);
        server.createContext("/", exchange -> {
            stub.lastAuthorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            String rawQuery = exchange.getRequestURI().getRawQuery();
            stub.queryStrings.add(rawQuery == null ? "" : rawQuery);
            byte[] body = exchange.getRequestBody().readAllBytes();
            stub.handler.accept(exchange, body);
        });
        server.start();
        return stub;
    }

    /**
     * Base URL of this stub (no trailing slash).
     */
    public String baseUrl() {
        int port = server.getAddress().getPort();
        return "http://127.0.0.1:" + port;
    }

    /**
     * Replaces the request handler.
     */
    public void setHandler(BiConsumer<HttpExchange, byte[]> handler) {
        this.handler = handler;
    }

    /**
     * Last {@code Authorization} header value observed.
     */
    public String lastAuthorization() {
        return lastAuthorization.get();
    }

    /**
     * Query strings from received requests.
     */
    public List<String> queryStrings() {
        return List.copyOf(queryStrings);
    }

    /**
     * Writes a UTF-8 response.
     */
    public static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    /**
     * Same as {@link #respond(HttpExchange, int, String)} for use inside lambdas.
     */
    public static void respondUnchecked(HttpExchange exchange, int status, String body) {
        try {
            respond(exchange, status, body);
        } catch (IOException ex) {
            throw new RuntimeException(ex);
        }
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
