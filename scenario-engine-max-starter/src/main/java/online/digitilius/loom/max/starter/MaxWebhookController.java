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

package online.digitilius.loom.max.starter;

import tools.jackson.databind.ObjectMapper;

import online.digitilius.loom.max.MaxAdapter;
import online.digitilius.loom.max.api.model.Update;
import online.digitilius.loom.max.transport.WebhookHandler;

import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import tools.jackson.core.JacksonException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.Executor;

/**
 * Servlet MVC endpoint that forwards Max webhook POSTs to {@link MaxAdapter}.
 */
@RestController
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass(RestController.class)
@ConditionalOnProperty(prefix = "loom.max", name = "mode", havingValue = "webhook")
public class MaxWebhookController {

    private final MaxAdapter adapter;
    private final byte[] secret;
    private final ObjectMapper mapper;
    private final Executor executor;

    public MaxWebhookController(
            MaxAdapter adapter,
            String webhookSecret,
            ObjectMapper mapper,
            Executor maxWebhookExecutor
    ) {
        this.adapter = adapter;
        this.mapper = mapper;
        this.executor = maxWebhookExecutor;
        this.secret = webhookSecret.getBytes(StandardCharsets.UTF_8);
    }

    @PostMapping("${loom.max.webhook.path:/max/webhook}")
    public ResponseEntity<Void> handle(
            @RequestHeader(value = WebhookHandler.SECRET_HEADER, required = false) String providedSecret,
            @RequestBody byte[] body
    ) {
        if (!secretMatches(providedSecret)) {
            return ResponseEntity.status(401).build();
        }
        try {
            Update update = mapper.readValue(body, Update.class);
            executor.execute(() -> adapter.onUpdate(update));
        } catch (JacksonException ignored) {
            // Malformed payloads still return 200 so Max does not retry for eight hours.
        }
        return ResponseEntity.ok().build();
    }

    private boolean secretMatches(String provided) {
        if (provided == null) {
            return false;
        }
        return MessageDigest.isEqual(secret, provided.getBytes(StandardCharsets.UTF_8));
    }
}
