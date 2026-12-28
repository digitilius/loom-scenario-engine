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

import online.digitilius.loom.max.api.MaxJson;
import online.digitilius.loom.max.api.model.Update;

import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

class WebhookHandlerTest {

    @Test
    void acceptsValidSecretAndDispatchesUpdate() throws Exception {
        HttpServer http = HttpServer.create(new java.net.InetSocketAddress(0), 0);
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<Update> received = new AtomicReference<>();
        WebhookHandler handler = new WebhookHandler(
                "secr3t",
                MaxJson.createMapper(),
                update -> {
                    received.set(update);
                    latch.countDown();
                },
                Executors.newVirtualThreadPerTaskExecutor());
        http.createContext("/hook", handler);
        http.start();
        try {
            int port = http.getAddress().getPort();
            String body = """
                    {"update_type":"bot_started","timestamp":1}
                    """;
            HttpURLConnection connection = (HttpURLConnection) URI.create("http://127.0.0.1:" + port + "/hook")
                    .toURL()
                    .openConnection();
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty(WebhookHandler.SECRET_HEADER, "secr3t");
            connection.setRequestProperty("Content-Type", "application/json");
            try (OutputStream out = connection.getOutputStream()) {
                out.write(body.getBytes(StandardCharsets.UTF_8));
            }
            assertThat(connection.getResponseCode()).isEqualTo(200);
            assertThat(latch.await(3, TimeUnit.SECONDS)).isTrue();
            assertThat(received.get().updateType()).isEqualTo("bot_started");
        } finally {
            http.stop(0);
        }
    }

    @Test
    void rejectsMissingOrInvalidSecret() throws Exception {
        HttpServer http = HttpServer.create(new java.net.InetSocketAddress(0), 0);
        WebhookHandler handler = new WebhookHandler(
                "secr3t",
                MaxJson.createMapper(),
                update -> {
                },
                Runnable::run);
        http.createContext("/hook", handler);
        http.start();
        try {
            int port = http.getAddress().getPort();
            HttpURLConnection connection = (HttpURLConnection) URI.create("http://127.0.0.1:" + port + "/hook")
                    .toURL()
                    .openConnection();
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json");
            try (OutputStream out = connection.getOutputStream()) {
                out.write("{}".getBytes(StandardCharsets.UTF_8));
            }
            assertThat(connection.getResponseCode()).isEqualTo(401);
        } finally {
            http.stop(0);
        }
    }

    @Test
    void malformedJsonReturns200() throws Exception {
        HttpServer http = HttpServer.create(new java.net.InetSocketAddress(0), 0);
        WebhookHandler handler = new WebhookHandler(
                "secr3t",
                MaxJson.createMapper(),
                update -> {
                },
                Runnable::run);
        http.createContext("/hook", handler);
        http.start();
        try {
            int port = http.getAddress().getPort();
            HttpURLConnection connection = (HttpURLConnection) URI.create("http://127.0.0.1:" + port + "/hook")
                    .toURL()
                    .openConnection();
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty(WebhookHandler.SECRET_HEADER, "secr3t");
            try (OutputStream out = connection.getOutputStream()) {
                out.write("not-json".getBytes(StandardCharsets.UTF_8));
            }
            assertThat(connection.getResponseCode()).isEqualTo(200);
        } finally {
            http.stop(0);
        }
    }
}
