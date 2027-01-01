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

package online.digitilius.loom.mcp.authoring;

import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.json.TypeRef;
import io.modelcontextprotocol.spec.McpClientTransport;
import io.modelcontextprotocol.spec.McpSchema;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

/**
 * Official {@link McpClientTransport} over in-process stdio streams. The SDK client
 * talks JSON-RPC lines; this transport does not spawn a process.
 */
final class InProcessStdioClientTransport implements McpClientTransport {

    private final McpJsonMapper jsonMapper;
    private final InputStream inbound;
    private final OutputStream outbound;
    private final Sinks.Many<McpSchema.JSONRPCMessage> inboundSink =
            Sinks.many().unicast().onBackpressureBuffer();
    private final AtomicBoolean closing = new AtomicBoolean();
    private Thread reader;

    InProcessStdioClientTransport(McpJsonMapper jsonMapper, InputStream inbound, OutputStream outbound) {
        this.jsonMapper = Objects.requireNonNull(jsonMapper, "jsonMapper");
        this.inbound = Objects.requireNonNull(inbound, "inbound");
        this.outbound = Objects.requireNonNull(outbound, "outbound");
    }

    @Override
    public Mono<Void> connect(Function<Mono<McpSchema.JSONRPCMessage>, Mono<McpSchema.JSONRPCMessage>> handler) {
        return Mono.fromRunnable(() -> {
            inboundSink.asFlux()
                    .flatMap(message -> handler.apply(Mono.just(message)))
                    .subscribe();
            reader = new Thread(this::readLoop, "mcp-in-process-client");
            reader.setDaemon(true);
            reader.start();
        });
    }

    @Override
    public Mono<Void> sendMessage(McpSchema.JSONRPCMessage message) {
        return Mono.fromRunnable(() -> {
            try {
                String json = jsonMapper.writeValueAsString(message)
                        .replace("\r\n", "\\n")
                        .replace("\n", "\\n")
                        .replace("\r", "\\n");
                synchronized (outbound) {
                    outbound.write(json.getBytes(StandardCharsets.UTF_8));
                    outbound.write('\n');
                    outbound.flush();
                }
            } catch (IOException ex) {
                throw new RuntimeException("Failed to write JSON-RPC", ex);
            }
        });
    }

    @Override
    public Mono<Void> closeGracefully() {
        return Mono.fromRunnable(this::close);
    }

    @Override
    public void close() {
        closing.set(true);
        inboundSink.tryEmitComplete();
        try {
            inbound.close();
        } catch (IOException ignored) {
            // Closing the pipe is enough to stop the reader.
        }
        try {
            outbound.close();
        } catch (IOException ignored) {
            // Closing the pipe is enough to stop the server.
        }
    }

    @Override
    public <T> T unmarshalFrom(Object data, TypeRef<T> typeRef) {
        return jsonMapper.convertValue(data, typeRef);
    }

    private void readLoop() {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(inbound, StandardCharsets.UTF_8))) {
            String line;
            while (!closing.get() && (line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                McpSchema.JSONRPCMessage message = McpSchema.deserializeJsonRpcMessage(jsonMapper, line);
                inboundSink.tryEmitNext(message);
            }
        } catch (IOException ex) {
            if (!closing.get()) {
                inboundSink.tryEmitError(ex);
            }
        } finally {
            inboundSink.tryEmitComplete();
        }
    }
}
